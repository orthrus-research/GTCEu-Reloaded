package gregtech.client.renderer.look;

import dev.orthlib.api.mesh.PartSelection;
import gregtech.api.look.MachineLook;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.util.GTUtility;
import gregtech.client.renderer.CapturedQuads;
import gregtech.client.renderer.handler.MetaTileEntityRenderer;
import gregtech.client.utils.ItemRenderCompat;
import gregtech.client.utils.RenderUtil;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The machine item's model. On every draw it takes the stack a pattern stands for, finds its machine, describes the
 * machine's look with the stack as context and answers in one of two ways. Where the look describes all the machine
 * draws, the model is made from the looks baked last and kept under the look's entries and colours. Where the machine's
 * body is taken from its drawing, or it draws every frame, the drawing runs now into an {@code ITEM} buffer and its
 * quads are the model; a class that says its drawing does not change ({@link MetaTileEntity#bakesItemDrawing}) has
 * that model kept under its id, the stack's tag and the colour it paints with. Client thread: the machine drawn is the registry's own sample, so
 * off it the missing model is answered.
 */
@SideOnly(Side.CLIENT)
public final class MachineItemModel extends LookItemModel {

    public static final MachineItemModel INSTANCE = new MachineItemModel();

    /** What a model drawn from a look is kept under. */
    private record Described(
            List<MachineLook.Entry> entries, int first, int second, int third, TextureAtlasSprite particle) {}

    /** What a model taken from an opted-in machine's drawing is kept under; the tag is a copy. */
    private record Opted(ResourceLocation id, @Nullable NBTTagCompound tag, int colour) {}

    /** What a machine's last drawing from its look was made of, handed back while nothing changes. */
    private static final class Last {

        private @Nullable MachineLook look;
        private @Nullable Described key;
    }

    /** The models made to be kept, and the drawings run afresh, since the game began. A test reads them. */
    static long built, drawnAfresh;

    private final ItemLooks.Failures failures = new ItemLooks.Failures();
    private final LiveBuffers buffers = new LiveBuffers();
    // one for each depth of drawing, made once: a draw allocates nothing of its own to get at its model
    private final List<Drawing> drawings = new ArrayList<>();
    private final Map<MetaTileEntity, Last> last = new IdentityHashMap<>();
    private final Supplier<IBakedModel> standIn = this::missing;
    private int depth;
    private @Nullable IBakedModel empty;

    private MachineItemModel() {}

    /** Logs failures again: the models have been baked anew, as on a resource reload. */
    public void forgetFailures() {
        failures.clear();
        last.clear();
        empty = null;
    }

    @Override
    @NotNull
    IBakedModel model(@NotNull ItemStack rawStack) {
        ItemStack stack = ItemRenderCompat.getRepresentedStack(rawStack);
        MetaTileEntity machine = GTUtility.getMetaTileEntity(stack);
        if (machine == null) {
            if (empty == null) empty = drawn(List.of(), RenderUtil.getMissingSprite());
            return empty;
        }
        LookCatalog.Baked baked = LookCatalog.baked();
        if (baked == null || !Minecraft.getMinecraft().isCallingFromMinecraftThread()) return missing();
        if (depth == drawings.size()) drawings.add(new Drawing());
        Drawing drawing = drawings.get(depth++);
        drawing.baked = baked;
        drawing.machine = machine;
        drawing.stack = stack;
        try {
            return failures.contain(machine.metaTileEntityId, drawing, standIn);
        } finally {
            depth--;
            // a drawing that drew the same sample again hands it back the stack it was drawing
            ItemStack outer = null;
            for (int i = 0; i < depth; i++) {
                if (drawings.get(i).machine == machine) outer = drawings.get(i).stack;
            }
            machine.setRenderContextStack(outer);
            drawing.baked = null;
            drawing.machine = null;
            drawing.stack = null;
        }
    }

    private IBakedModel missing() {
        return Minecraft.getMinecraft()
                .getRenderItem()
                .getItemModelMesher()
                .getModelManager()
                .getMissingModel();
    }

    /** One depth of drawing: what is being drawn there, and the builder its look is collected in. */
    private final class Drawing implements Supplier<IBakedModel> {

        private final MachineLook.Builder builder = new MachineLook.Builder();
        private LookCatalog.Baked baked;
        private MetaTileEntity machine;
        private ItemStack stack;
        private final Supplier<IBakedModel> taken = () -> drawn(draw(machine), particle(machine));

        @Override
        public IBakedModel get() {
            machine.setRenderContextStack(stack);
            Last had = null;
            MachineLook look = null;
            // what draws every frame is drawn live whatever it describes, so it is not asked to
            if (!machine.drawsEveryFrame()) {
                had = last.get(machine);
                if (had == null) {
                    had = new Last();
                    last.put(machine, had);
                }
                builder.again(had.look).colour(MachineLook.PAINT, machine.getPaintingColorForRendering());
                machine.describeOwnLook(builder);
                look = builder.build(machine, false, 0x3F, 0);
            }
            if (isBaked(look)) return described(baked, machine, look, had);
            // handed back to the builder, so that finding this out again allocates nothing
            if (had != null) had.look = look;
            if (!machine.bakesOwnItemDrawing()) {
                drawnAfresh++;
                return drawn(draw(machine), particle(machine));
            }
            return kept(baked.items(), machine, stack, taken);
        }
    }

    /**
     * The model of an opted-in machine's item, drawn only where none is kept for it. The machine holds the stack as its
     * context: the colour is asked of the machine, which a subclass may answer from more than the stack's tag.
     */
    static IBakedModel kept(
            ItemLooks<Object, IBakedModel> items,
            MetaTileEntity machine,
            ItemStack stack,
            Supplier<IBakedModel> drawing) {
        NBTTagCompound tag = stack.getTagCompound();
        Opted key = new Opted(
                machine.metaTileEntityId, tag == null ? null : tag.copy(), machine.getPaintingColorForRendering());
        IBakedModel model = items.get(key);
        if (model == null) {
            model = drawing.get();
            items.put(key, model);
            built++;
        }
        return model;
    }

    /**
     * @param look what the machine describes, or {@code null} where it draws every frame and was not asked
     * @return whether its item is drawn from the look: the look describes the machine's body
     */
    static boolean isBaked(@Nullable MachineLook look) {
        return look != null && !look.capture();
    }

    private IBakedModel described(LookCatalog.Baked baked, MetaTileEntity machine, MachineLook look, Last had) {
        int[] colours = look.colours();
        TextureAtlasSprite particle = particle(machine);
        Described key = had.key;
        if (key == null || had.look != look || key.particle() != particle) {
            key = new Described(look.entries(), colours[0], colours[1], colours[2], particle);
            had.look = look;
            had.key = key;
        }
        IBakedModel model = baked.items().get(key);
        if (model != null) return model;
        model = drawn(quads(baked, look), key.particle());
        baked.items().put(key, model);
        built++;
        return model;
    }

    /** The quads of a machine's item drawn from its look. */
    static List<BakedQuad> quads(LookCatalog.Baked baked, MachineLook look) {
        int[] colours = look.colours();
        List<BakedQuad> quads = new ArrayList<>();
        for (MachineLook.Entry entry : look.entries()) {
            PartSelection selection = baked.selection(
                    MeshLook.drawn(baked, entry.key(), colours[MachineLook.PAINT]),
                    new LookState(entry.front(), entry.active(), entry.working()));
            if (selection == null) continue;
            int from = quads.size();
            for (int i = 0; i < selection.size(); i++) {
                for (BakedQuad quad :
                        baked.quads(selection.part(i), entry.tint(), entry.lift(), entry.steps(), entry.turn())) {
                    quads.add(ItemQuads.item(quad, colours));
                }
            }
            // one part is one layer, already in the order drawn
            if (selection.size() > 1) byFace(quads.subList(from, quads.size()));
        }
        return quads;
    }

    /**
     * Puts every layer of a face before the next face, the faces in the order the first layer draws them: where the
     * look holds a drawing layer by layer, the drawing went face by face, and the order of quads is the order they
     * blend in.
     */
    private static void byFace(List<BakedQuad> layers) {
        Map<EnumFacing, Integer> order = new EnumMap<>(EnumFacing.class);
        for (BakedQuad quad : layers) {
            order.putIfAbsent(quad.getFace(), order.size());
        }
        layers.sort(Comparator.comparing(quad -> order.get(quad.getFace())));
    }

    /** Runs the machine's drawing for the stack set as context, and takes its quads. */
    private List<BakedQuad> draw(MetaTileEntity machine) {
        return buffers.draw(buffer -> MetaTileEntityRenderer.drawItem(machine, buffer), CapturedQuads::items);
    }

    private static TextureAtlasSprite particle(MetaTileEntity machine) {
        try {
            return machine.getParticleTexture().getLeft();
        } catch (RuntimeException | LinkageError e) {
            // only break particles use it: a machine that cannot say without a world still draws its item
            return RenderUtil.getMissingSprite();
        }
    }
}
