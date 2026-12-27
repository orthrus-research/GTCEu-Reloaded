package gregtech.client.renderer.look;

import gregtech.api.look.LookKey;
import gregtech.api.look.LookTurn;
import gregtech.api.look.PipeLookState;
import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.pipenet.block.IPipeType;
import gregtech.api.pipenet.block.ItemBlockPipe;
import gregtech.api.pipenet.block.material.BlockMaterialPipe;
import gregtech.api.unification.material.Material;
import gregtech.api.util.GTLog;
import gregtech.client.renderer.CapturedQuads;
import gregtech.client.renderer.pipe.PipeRenderer;
import gregtech.client.utils.ItemRenderCompat;
import gregtech.client.utils.RenderUtil;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The pipe item's model. On every draw it takes the stack a pattern stands for, has the pipe block describe the item's
 * look ({@link BlockPipe#describeOwnItemLook}) and draws it from the pipe looks baked last, as a pipe connected north
 * and south. The geometry is kept under the look's key and colours. The item of a block that does not describe it is
 * drawn by the block's renderer ({@link BlockPipe#getPipeRenderer}) on every draw. A block with neither, and one that
 * throws while describing or drawing, draws the missing model. Client thread; off it the missing model is answered.
 */
@SideOnly(Side.CLIENT)
public final class PipeItemModel extends LookItemModel {

    public static final PipeItemModel INSTANCE = new PipeItemModel(new ItemLooks.Failures(), null);

    /** The visual connections an item is drawn with. */
    static final int CONNECTIONS = 1 << EnumFacing.NORTH.getIndex() | 1 << EnumFacing.SOUTH.getIndex();

    /** The models made to be kept since the game began. A test reads it. */
    static long built;

    private final ItemLooks.Failures failures;
    private final Set<Object> undescribed = ConcurrentHashMap.newKeySet();
    private final Supplier<IBakedModel> standIn;
    private final LiveBuffers buffers = new LiveBuffers();
    // one for each depth of drawing, made once: a draw of a model already kept allocates nothing to find it
    private final List<Draw> draws = new ArrayList<>();
    private int depth;
    private @Nullable IBakedModel empty;

    /** @param standIn what a failing drawing answers, or {@code null} for the game's missing model */
    PipeItemModel(ItemLooks.Failures failures, @Nullable Supplier<IBakedModel> standIn) {
        this.failures = failures;
        this.standIn = standIn == null ? this::missing : standIn;
    }

    /** Logs failures again: the models have been baked anew, as on a resource reload. */
    public void forgetFailures() {
        failures.clear();
        undescribed.clear();
        empty = null;
    }

    @Override
    @NotNull
    IBakedModel model(@NotNull ItemStack rawStack) {
        ItemStack stack = ItemRenderCompat.getRepresentedStack(rawStack);
        if (!(stack.getItem() instanceof ItemBlockPipe<?, ?> item)
                || !(item.getBlock() instanceof BlockPipe<?, ?> block)) {
            return empty();
        }
        LookCatalog.Baked baked = LookCatalog.baked();
        if (baked == null || !Minecraft.getMinecraft().isCallingFromMinecraftThread()) return missing();
        return draw(baked, block, stack);
    }

    /** The model of a pipe's stack, drawn from those looks; a failure draws the stand-in. */
    IBakedModel draw(LookCatalog.Baked baked, BlockPipe<?, ?> block, ItemStack stack) {
        ResourceLocation id = block.getRegistryName();
        if (depth == draws.size()) draws.add(new Draw());
        Draw draw = draws.get(depth++);
        draw.baked = baked;
        draw.block = block;
        draw.stack = stack;
        try {
            return failures.contain(id == null ? block : id, draw, standIn);
        } finally {
            depth--;
            draw.baked = null;
            draw.block = null;
            draw.stack = null;
        }
    }

    /** @return the look the block gives the stack, or {@code null} for a block that does not describe its item */
    static @Nullable PipeLookState state(BlockPipe<?, ?> block, ItemStack stack) {
        PipeLookState.Look look = new PipeLookState.Look();
        return block.describeOwnItemLook(stack, look) ? build(block, look) : null;
    }

    private static PipeLookState build(BlockPipe<?, ?> block, PipeLookState.Look look) {
        return look.build(CONNECTIONS, 0, null, 0, 0, false, block);
    }

    /**
     * The model of a look that has a key, made once for each key and colours.
     *
     * @param probe filled with what the look is kept under; a copy of it is what stays in the cache
     */
    static IBakedModel kept(
            ItemLooks<Object, IBakedModel> items,
            Key probe,
            PipeLookState.Look look,
            TextureAtlasSprite particle,
            Supplier<IBakedModel> make) {
        probe.key = look.key();
        probe.colour = look.colour(PipeLookState.COLOUR);
        probe.insulation = look.colour(PipeLookState.INSULATION);
        probe.particle = particle;
        IBakedModel model = items.get(probe);
        if (model == null) {
            model = make.get();
            items.put(probe.copy(), model);
        }
        return model;
    }

    static List<BakedQuad> quads(LookCatalog.Baked baked, PipeLookState state) {
        Int2ObjectMap<int[]> pipe = baked.pipes().get(state.key().key());
        if (pipe == null) throw new IllegalStateException("no pipe look " + state.key());
        List<BakedQuad> quads = new ArrayList<>();
        PipeFaces.faces(state.connections(), state.blocked(), code -> {
            int[] parts = pipe.get(code);
            if (parts == null) return;
            for (int part : parts) {
                for (BakedQuad quad : baked.quads(part, -1, null, 0, LookTurn.NONE)) {
                    quads.add(ItemQuads.item(quad, state.colours()));
                }
            }
        });
        return quads;
    }

    /** The sprite the pipe's renderer gives its kind, the one a placed pipe of this stack breaks into. */
    private static TextureAtlasSprite particle(BlockPipe<?, ?> block, ItemStack stack) {
        try {
            PipeRenderer renderer = block.getPipeRenderer();
            IPipeType<?> type = (IPipeType<?>) block.getItemPipeType(stack);
            TextureAtlasSprite sprite =
                    renderer == null || type == null ? null : renderer.getParticleTexture(type, material(block, stack));
            return sprite == null ? RenderUtil.getMissingSprite() : sprite;
        } catch (RuntimeException | LinkageError e) {
            // only break particles use it
            return RenderUtil.getMissingSprite();
        }
    }

    private IBakedModel empty() {
        if (empty == null) empty = drawn(List.of(), RenderUtil.getMissingSprite());
        return empty;
    }

    /** What a model is kept under. One already in the cache is never changed. */
    static final class Key {

        private @Nullable LookKey key;
        private int colour, insulation;
        private @Nullable TextureAtlasSprite particle;

        private Key copy() {
            Key copy = new Key();
            copy.key = key;
            copy.colour = colour;
            copy.insulation = insulation;
            copy.particle = particle;
            return copy;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Key that
                    && Objects.equals(key, that.key)
                    && colour == that.colour
                    && insulation == that.insulation
                    && particle == that.particle;
        }

        @Override
        public int hashCode() {
            return ((Objects.hashCode(key) * 31 + colour) * 31 + insulation) * 31 + System.identityHashCode(particle);
        }
    }

    /** One depth of drawing: what is being drawn there, and what finding its model is done with. */
    private final class Draw implements Supplier<IBakedModel> {

        private final PipeLookState.Look look = new PipeLookState.Look();
        private final Key probe = new Key();
        private LookCatalog.Baked baked;
        private BlockPipe<?, ?> block;
        private ItemStack stack;
        private final Supplier<IBakedModel> make = () -> {
            built++;
            return drawn(quads(baked, build(block, look)), probe.particle);
        };

        @Override
        public IBakedModel get() {
            if (!block.describeOwnItemLook(stack, look.reset())) return live(block, stack);
            if (look.key() == null) return empty();
            return kept(baked.items(), probe, look, particle(block, stack), make);
        }
    }

    /** The model of an item its block does not describe: what the block's renderer draws of it now. */
    private IBakedModel live(BlockPipe<?, ?> block, ItemStack stack) {
        PipeRenderer renderer = block.getPipeRenderer();
        if (renderer == null) {
            if (undescribed.add(block)) {
                GTLog.logger.error(
                        "The pipe block {} does not describe its item (BlockPipe.describeItemLook) and has no"
                                + " renderer (BlockPipe.getPipeRenderer), so it draws the missing model",
                        block.getRegistryName());
            }
            return standIn.get();
        }
        IPipeType<?> type = (IPipeType<?>) block.getItemPipeType(stack);
        if (type == null) return empty();
        Material material = material(block, stack);
        List<BakedQuad> quads = buffers.draw(
                buffer -> renderer.drawItem(buffer, block, CONNECTIONS, type, material), CapturedQuads::items);
        return drawn(quads, particle(block, stack));
    }

    private static @Nullable Material material(BlockPipe<?, ?> block, ItemStack stack) {
        return block instanceof BlockMaterialPipe<?, ?> pipe ? pipe.getItemMaterial(stack) : null;
    }

    private IBakedModel missing() {
        return Minecraft.getMinecraft()
                .getRenderItem()
                .getItemModelMesher()
                .getModelManager()
                .getMissingModel();
    }
}
