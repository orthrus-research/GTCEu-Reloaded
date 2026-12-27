package gregtech.client.renderer.look;

import dev.orthlib.api.mesh.PartLayer;
import dev.orthlib.api.mesh.PartSelection;
import gregtech.api.block.machines.BlockMachine;
import gregtech.api.look.MachineLook;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.client.renderer.CapturedQuads;
import gregtech.client.renderer.EmissiveLayer;
import gregtech.client.renderer.handler.MetaTileEntityRenderer;
import gregtech.client.utils.RenderUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ItemOverrideList;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.common.property.IExtendedBlockState;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The machine block's model: it draws a machine from the {@link MachineLook} in its extended state. The cube looks
 * come from the looks baked last, each part in its layer: a game layer's parts while Forge meshes that layer, the
 * emissive layer's while a renderer meshes it or with the layer it falls back to, and every part where no layer is
 * set, as for the breaking overlay. Each look face of the whole block is culled by its side, and a face of a box by
 * its side where it lies on it; the rest come with no side. What the look does not describe, the body of
 * a machine that does not describe it and the covers, is captured from the machine's drawing on the meshing thread and
 * drawn with no side; a machine gone by then draws without it until it is meshed again.
 * <p>
 * It is one model for the game's life: it reads the looks baked last on each request, so a new bake needs no new
 * model.
 */
@SideOnly(Side.CLIENT)
public final class MachineModel implements IBakedModel {

    public static final MachineModel INSTANCE = new MachineModel();

    private MachineModel() {}

    @Override
    public @NotNull List<BakedQuad> getQuads(@Nullable IBlockState state, @Nullable EnumFacing side, long rand) {
        MachineLook look = look(state);
        LookCatalog.Baked baked = LookCatalog.baked();
        if (look == null || baked == null) return List.of();
        boolean emissive = EmissiveLayer.isMeshing();
        BlockRenderLayer layer = MinecraftForgeClient.getRenderLayer();
        List<BakedQuad> quads = new ArrayList<>();
        for (MachineLook.Entry entry : look.entries()) {
            addLook(quads, baked, entry, look.colours()[MachineLook.PAINT], side, layer, emissive);
        }
        if (side == null && (look.capture() || look.covers()) && look.body() instanceof MetaTileEntity machine) {
            if (machine.isValid()) {
                quads.addAll(CapturedQuads.of(MetaTileEntityRenderer.capture(machine, look, layer, emissive)));
            }
        }
        return quads;
    }

    /** @return the look in a state, or {@code null} for a state without one */
    static @Nullable MachineLook look(@Nullable IBlockState state) {
        if (state instanceof IExtendedBlockState extended) {
            return extended.getValue(BlockMachine.LOOK);
        }
        return null;
    }

    /** Adds an entry's quads culled by a side, or with no side those never culled. */
    private static void addLook(
            List<BakedQuad> quads,
            LookCatalog.Baked baked,
            MachineLook.Entry entry,
            int paint,
            @Nullable EnumFacing side,
            @Nullable BlockRenderLayer layer,
            boolean emissive) {
        PartSelection selection = baked.selection(
                MeshLook.drawn(baked, entry.key(), paint),
                new LookState(entry.front(), entry.active(), entry.working()));
        if (selection == null) return;
        for (int i = 0; i < selection.size(); i++) {
            int part = selection.part(i);
            if (!draws(baked.parts().get(part).layer(), layer, emissive)) continue;
            List<BakedQuad> partQuads = baked.quads(part, entry.tint(), entry.lift(), entry.steps(), entry.turn());
            for (int q = 0; q < partQuads.size(); q++) {
                if (baked.cull(part, q, entry.turn()) == side) quads.add(partQuads.get(q));
            }
        }
    }

    /** Whether a part's quads are drawn now, as OrthLib's selecting models answer for a layer. */
    static boolean draws(PartLayer partLayer, @Nullable BlockRenderLayer layer, boolean emissive) {
        if (partLayer instanceof PartLayer.Game game) {
            return !emissive
                    && (layer == null || layer.name().equals(game.layer().name()));
        }
        if (emissive) return true;
        return layer == null || layer == EmissiveLayer.gameLayer();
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
