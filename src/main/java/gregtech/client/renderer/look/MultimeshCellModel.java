package gregtech.client.renderer.look;

import gregtech.api.block.IMultimeshBlock;
import gregtech.api.block.MultimeshSlices;
import gregtech.api.util.Mods;
import gregtech.client.renderer.EmissiveLayer;
import gregtech.integration.ctm.ConnectedLayers;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.WeightedBakedModel;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.common.property.IExtendedBlockState;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A block's own model, except where the block draws its slice of a machine. There the sides that the slice leaves to
 * the casing are still the model's own answer, and the rest are the slice's faces.
 */
@SideOnly(Side.CLIENT)
public final class MultimeshCellModel extends BakedModelWrapper<IBakedModel> {

    private final Predicate<IBlockState> emissive;

    private volatile MultimeshCasings casings;

    MultimeshCellModel(IBakedModel cube) {
        this(cube, EmissiveLayer::isMember);
    }

    MultimeshCellModel(IBakedModel cube, Predicate<IBlockState> emissive) {
        super(cube);
        this.emissive = emissive;
        this.casings = new MultimeshCasings(cube, emissive, MultimeshCells.bakes());
    }

    /** @return the block's own model */
    public IBakedModel cube() {
        return originalModel;
    }

    /** @return the block's own model behind {@code model} */
    public static IBakedModel cubeOf(IBakedModel model) {
        return model instanceof MultimeshCellModel cellModel ? cellModel.cube() : model;
    }

    /**
     * What the Connected Textures Mod answers for a block in a layer. It looks at the class of the block's model, which
     * it cannot see through this one.
     */
    @Nullable
    static Boolean connectedLayer(IBlockState state, BlockRenderLayer layer) {
        if (!Mods.CTM.isModLoaded()) return null;
        IBakedModel model =
                Minecraft.getMinecraft().getBlockRendererDispatcher().getModelForState(state);
        if (!(model instanceof MultimeshCellModel cellModel)) return null;
        IBakedModel cube = cellModel.cube();
        return ConnectedLayers.of(
                cube instanceof WeightedBakedModel weighted ? weighted.baseModel : cube, state, layer);
    }

    /** @return whether the state holds a slice to draw instead of the cube */
    public boolean drawsSlice(@Nullable IBlockState state) {
        return slice(state) != null;
    }

    @Nullable
    private static MultimeshCell slice(@Nullable IBlockState state) {
        if (!(state instanceof IExtendedBlockState extended)) return null;
        // another block's state may be asked about, and has no such property
        Optional<?> slice = extended.getUnlistedProperties().get(IMultimeshBlock.SLICE);
        return slice != null && slice.orElse(null) instanceof MultimeshCell cell ? cell : null;
    }

    @NotNull
    @Override
    public List<BakedQuad> getQuads(@Nullable IBlockState state, @Nullable EnumFacing side, long rand) {
        MultimeshCell cell = slice(state);
        if (cell == null) return cubeDrawn(state) ? originalModel.getQuads(state, side, rand) : List.of();
        if (side == null) return faces(cell, state);
        return cell.hands(side) && cubeDrawn(state) ? originalModel.getQuads(state, side, rand) : List.of();
    }

    /** @return whether the pass this thread is in is one of the cube's own, and not one asked for the slices alone */
    private boolean cubeDrawn(@Nullable IBlockState state) {
        if (state == null || !(state.getBlock() instanceof IMultimeshBlock)) return true;
        if (EmissiveLayer.isMeshing())
            return !MultimeshSlices.glows() || MultimeshCasings.glows(casings().layers(state));
        BlockRenderLayer layer = MinecraftForgeClient.getRenderLayer();
        if (layer == null || !MultimeshSlices.addsLayer(layer)) return true;
        int own = casings().layers(state);
        // where no renderer meshes the emissive layer, what glows is drawn in the game layer it falls back to
        return MultimeshCasings.draws(own, layer) || MultimeshCasings.glows(own) && layer == EmissiveLayer.gameLayer();
    }

    /**
     * @return what the block at a position shows by itself, or {@code null} for a block whose model draws no slices,
     *         such as air
     */
    static MultimeshCatalog.@Nullable Casing casingAt(World world, BlockPos pos) {
        IBlockState state = world.getBlockState(pos).getActualState(world, pos);
        IBakedModel model =
                Minecraft.getMinecraft().getBlockRendererDispatcher().getModelForState(state);
        if (!(model instanceof MultimeshCellModel cellModel)) return null;
        return cellModel.casings().casing(state.getBlock().getExtendedState(state, world, pos));
    }

    /** @return what the block shows by itself, under the settings of the last bake */
    MultimeshCasings casings() {
        MultimeshCasings known = casings;
        int bakes = MultimeshCells.bakes();
        if (known.bakes() != bakes) this.casings = known = new MultimeshCasings(originalModel, emissive, bakes);
        return known;
    }

    private List<BakedQuad> faces(MultimeshCell cell, IBlockState state) {
        if (cell.parts.isEmpty()) return List.of();
        List<BakedQuad> only = List.of();
        List<BakedQuad> all = null;
        for (MultimeshCatalog.Part part : cell.parts) {
            MultimeshCatalog.Casing casing = part.casing() ? casings().casing(state) : null;
            for (MultimeshPass pass : MultimeshPass.current()) {
                List<BakedQuad> quads = cell.catalog.quads(part, cell.turn, casing, pass.layer());
                if (quads.isEmpty()) continue;
                if (only.isEmpty()) {
                    only = quads;
                    continue;
                }
                if (all == null) all = new ArrayList<>(only);
                all.addAll(quads);
            }
        }
        return all == null ? only : all;
    }
}
