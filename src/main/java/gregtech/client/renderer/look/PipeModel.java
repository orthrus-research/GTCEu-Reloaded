package gregtech.client.renderer.look;

import gregtech.api.look.LookTurn;
import gregtech.api.look.PipeLookState;
import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.api.util.GTLog;
import gregtech.api.util.GTUtility;
import gregtech.client.renderer.CapturedQuads;
import gregtech.client.renderer.EmissiveLayer;
import gregtech.client.renderer.pipe.PipeRenderer;
import gregtech.client.utils.RenderUtil;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ItemOverrideList;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.common.property.IExtendedBlockState;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The pipe blocks' model: it draws a pipe from the {@link PipeLookState} in its extended state. The faces its
 * connections and blocked sides call for ({@link PipeFaces}) come from the pipe looks baked last, each part in its
 * layer as the machine model draws them; the frame it stands in is drawn on each side without a cover. A face lying on
 * a side of the block is culled by that side, and the rest come with no side. The covers, which are not described, are
 * captured from their drawing on the meshing thread and drawn with no side; a pipe gone by then draws without them
 * until it is meshed again.
 * <p>
 * A pipe whose block describes no look of its own ({@link BlockPipe#describesOwnLook}) and has a renderer, an addon's,
 * has its body, frame, emissive faces and covers captured from that renderer's drawing instead, in the layer being
 * meshed. A renderer that throws is logged once and the pipe draws its covers alone. A cover that throws is logged once
 * and left out. A pipe with neither a look nor a renderer is logged once and draws its frame and covers.
 * <p>
 * It is one model for the game's life: it reads the looks baked last on each request.
 */
@SideOnly(Side.CLIENT)
public final class PipeModel implements IBakedModel {

    /** Where every pipe block's states find their model. Pipe items keep their own renderers' models. */
    public static final ModelResourceLocation LOCATION =
            new ModelResourceLocation(GTUtility.gregtechId("pipe_block"), "normal");

    public static final PipeModel INSTANCE = new PipeModel();

    private final ItemLooks.Failures failures = new ItemLooks.Failures(
            (id, failure) -> GTLog.logger.error("Could not draw the pipe block {}", id, failure));
    private final Set<String> unknownLooks = ConcurrentHashMap.newKeySet();
    private final Set<Block> undrawable = ConcurrentHashMap.newKeySet();

    private PipeModel() {}

    /** Logs afresh what fails from now on: the looks and renderers may have changed. */
    public void forgetFailures() {
        failures.clear();
        unknownLooks.clear();
        undrawable.clear();
        PipeRenderer.forgetCoverFailures();
    }

    @Override
    public @NotNull List<BakedQuad> getQuads(@Nullable IBlockState state, @Nullable EnumFacing side, long rand) {
        PipeLookState look = look(state);
        LookCatalog.Baked baked = LookCatalog.baked();
        if (state == null || look == null || baked == null) return List.of();
        boolean emissive = EmissiveLayer.isMeshing();
        BlockRenderLayer layer = MinecraftForgeClient.getRenderLayer();
        if (state.getBlock() instanceof BlockPipe<?, ?> block && !block.describesOwnLook()) {
            List<BakedQuad> own = drawn(block, look, side, layer, emissive);
            if (own != null) return own;
            if (look.key() == null && undrawable.add(block)) {
                GTLog.logger.error(
                        "The pipe block {} describes no look (BlockPipe.describeLook) and has no renderer"
                                + " (BlockPipe.getPipeRenderer); it draws its frame and covers alone",
                        block.getRegistryName());
            }
        }
        List<BakedQuad> quads = new ArrayList<>();
        Int2ObjectMap<int[]> pipe =
                look.key() == null ? null : baked.pipes().get(look.key().key());
        if (pipe == null && look.key() != null && unknownLooks.add(look.key().key())) {
            GTLog.logger.error(
                    "The pipe block {} names the look {}, which is no pipe look; it draws its frame and covers alone",
                    state.getBlock().getRegistryName(),
                    look.key().key());
        }
        if (pipe != null) {
            PipeFaces.faces(
                    look.connections(),
                    look.blocked(),
                    code -> addParts(quads, baked, pipe.get(code), side, layer, emissive));
            if (look.active()) {
                PipeFaces.emissiveFaces(
                        look.connections(), code -> addParts(quads, baked, pipe.get(code), side, layer, emissive));
            }
        }
        int[][] frame = look.frame() == null ? null : baked.frames().get(look.frame());
        if (frame != null) {
            for (EnumFacing face : EnumFacing.VALUES) {
                if ((look.connections() >> 12 + face.getIndex() & 1) == 0) {
                    addParts(quads, baked, frame[face.getIndex()], side, layer, emissive);
                }
            }
        }
        IPipeTile<?, ?> pipeTile = side == null && look.covers() ? tile(look) : null;
        if (pipeTile != null) {
            quads.addAll(CapturedQuads.of(PipeRenderer.captureCovers(pipeTile, look, layer, emissive)));
        }
        return quads;
    }

    /**
     * What a pipe's renderer draws of it now, with its covers. The drawing culls nothing, so all of it comes with no
     * side.
     *
     * @return the quads for the side, or {@code null} for a pipe without a renderer
     */
    private @Nullable List<BakedQuad> drawn(
            BlockPipe<?, ?> block,
            PipeLookState look,
            @Nullable EnumFacing side,
            @Nullable BlockRenderLayer layer,
            boolean emissive) {
        try {
            PipeRenderer renderer = block.getPipeRenderer();
            if (renderer == null) return null;
            IPipeTile<?, ?> pipeTile = side == null ? tile(look) : null;
            if (pipeTile == null) return List.of();
            return CapturedQuads.of(
                    renderer.captureDrawing(pipeTile, look.connections(), look.blocked(), null, layer, emissive, look));
        } catch (RuntimeException | LinkageError e) {
            failures.report(block.getRegistryName(), e);
            IPipeTile<?, ?> pipeTile = side == null && look.covers() ? tile(look) : null;
            return pipeTile == null
                    ? List.of()
                    : CapturedQuads.of(PipeRenderer.captureCovers(pipeTile, look, layer, emissive));
        }
    }

    /** @return the tile a look was made from, or {@code null} once it is gone */
    private static @Nullable IPipeTile<?, ?> tile(PipeLookState look) {
        return look.holder() instanceof IPipeTile<?, ?> pipeTile
                        && pipeTile instanceof TileEntity tile
                        && !tile.isInvalid()
                ? pipeTile
                : null;
    }

    /** @return the look in a state, or {@code null} for a state without one */
    static @Nullable PipeLookState look(@Nullable IBlockState state) {
        if (state instanceof IExtendedBlockState extended) {
            return extended.getValue(BlockPipe.LOOK);
        }
        return null;
    }

    /** Adds parts' quads culled by a side, or with no side those never culled, in the layer being meshed. */
    private static void addParts(
            List<BakedQuad> quads,
            LookCatalog.Baked baked,
            int @Nullable [] parts,
            @Nullable EnumFacing side,
            @Nullable BlockRenderLayer layer,
            boolean emissive) {
        if (parts == null) return;
        for (int part : parts) {
            if (!MachineModel.draws(baked.parts().get(part).layer(), layer, emissive)) continue;
            List<BakedQuad> partQuads = baked.quads(part, -1, null, 0, LookTurn.NONE);
            for (int q = 0; q < partQuads.size(); q++) {
                if (baked.cull(part, q, LookTurn.NONE) == side) quads.add(partQuads.get(q));
            }
        }
    }

    @Override
    public boolean isAmbientOcclusion() {
        return true;
    }

    @Override
    public boolean isGui3d() {
        return true;
    }

    @Override
    public boolean isBuiltInRenderer() {
        return false;
    }

    @Override
    public @NotNull TextureAtlasSprite getParticleTexture() {
        return RenderUtil.getMissingSprite();
    }

    @Override
    public @NotNull ItemOverrideList getOverrides() {
        return ItemOverrideList.NONE;
    }
}
