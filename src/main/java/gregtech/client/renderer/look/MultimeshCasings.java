package gregtech.client.renderer.look;

import dev.orthlib.api.mesh.PartLayer;
import gregtech.api.block.MultimeshSlices;
import gregtech.api.block.VariantActiveBlock;
import gregtech.api.util.GTLog;
import gregtech.api.util.Mods;
import gregtech.client.renderer.EmissiveLayer;
import gregtech.integration.ctm.ConnectedLayers;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.WeightedBakedModel;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.property.IExtendedBlockState;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * What the blocks of one block model show by themselves, under the settings of one bake: the layers of the cube, and
 * the quads of each side for the faces of a slice that are not a whole side. Any thread may ask.
 */
@SideOnly(Side.CLIENT)
final class MultimeshCasings {

    /** Follows the bits of the game's layers. */
    private static final int EMISSIVE = 1 << BlockRenderLayer.values().length;

    /** Where the bits begin of the layers that the Connected Textures Mod draws the cube in. */
    private static final int CONNECTED = BlockRenderLayer.values().length + 1;

    private static final Set<Block> UNSIDED = ConcurrentHashMap.newKeySet();

    private final IBakedModel cube;
    private final Predicate<IBlockState> emissive;
    private final int bakes;
    /**
     * The layers of each clean state asked about, which are single instances. Never changed once published, so that it
     * is read without a lock and without hashing a state's properties.
     * A state whose clean state is built anew at every ask would add an entry each time, until the next bake.
     */
    private volatile Map<IBlockState, Integer> layers = new IdentityHashMap<>();

    private final Map<Shown, MultimeshCatalog.Casing> casings = new ConcurrentHashMap<>();

    /** @param emissive whether a state's cube is drawn in the emissive layer */
    MultimeshCasings(IBakedModel cube, Predicate<IBlockState> emissive, int bakes) {
        this.cube = cube;
        this.emissive = emissive;
        this.bakes = bakes;
    }

    int bakes() {
        return bakes;
    }

    /**
     * @return the layers the cube is drawn in: read them with {@link #draws}, {@link #glows} and {@link #connects}. One
     *         lookup answers all of them
     */
    int layers(IBlockState state) {
        IBlockState clean = clean(state);
        Integer known = layers.get(clean);
        return known != null ? known : find(clean);
    }

    /** @return whether the cube is drawn in a game layer, apart from what glows and only falls back to it */
    static boolean draws(int layers, BlockRenderLayer layer) {
        return (layers >> layer.ordinal() & 1) != 0;
    }

    /** @return whether the cube is drawn in the emissive layer */
    static boolean glows(int layers) {
        return (layers & EMISSIVE) != 0;
    }

    /** @return whether the cube's model is one of the Connected Textures Mod's and draws in the layer */
    static boolean connects(int layers, BlockRenderLayer layer) {
        return (layers >> CONNECTED + layer.ordinal() & 1) != 0;
    }

    private int find(IBlockState clean) {
        int found = 0;
        for (BlockRenderLayer layer : BlockRenderLayer.values()) {
            // apart, or the answer kept would be that of the pass which happened to ask first
            if (MultimeshSlices.ofCube(
                    () -> EmissiveLayer.apart(() -> clean.getBlock().canRenderInLayer(clean, layer)))) {
                found |= 1 << layer.ordinal();
            }
            if (Mods.CTM.isModLoaded() && Boolean.TRUE.equals(ConnectedLayers.of(unweighted(), clean, layer))) {
                found |= 1 << CONNECTED + layer.ordinal();
            }
        }
        if (MultimeshSlices.ofCube(() -> emissive.test(clean))) found |= EMISSIVE;
        synchronized (this) {
            Map<IBlockState, Integer> next = new IdentityHashMap<>(layers);
            next.put(clean, found);
            layers = next;
        }
        return found;
    }

    private IBakedModel unweighted() {
        return cube instanceof WeightedBakedModel weighted ? weighted.baseModel : cube;
    }

    /** @return what the block shows in a state, standing alone */
    MultimeshCatalog.Casing casing(IBlockState state) {
        Shown shown = new Shown(clean(state), active(state));
        MultimeshCatalog.Casing known = casings.get(shown);
        if (known != null) return known;
        // not in computeIfAbsent: the block's model may ask others
        MultimeshCatalog.Casing made = read(shown);
        MultimeshCatalog.Casing first = casings.putIfAbsent(shown, made);
        return first == null ? made : first;
    }

    private static IBlockState clean(IBlockState state) {
        return state instanceof IExtendedBlockState extended ? extended.getClean() : state;
    }

    private static boolean active(IBlockState state) {
        return state.getBlock() instanceof VariantActiveBlock<?>
                && state instanceof IExtendedBlockState extended
                && Boolean.TRUE.equals(extended.getValue(VariantActiveBlock.ACTIVE));
    }

    private MultimeshCatalog.Casing read(Shown shown) {
        // without the wrapper of connected textures, which would join the looks to the neighbours'
        IBlockState plain = shown.active
                ? ((IExtendedBlockState) shown.state).withProperty(VariantActiveBlock.ACTIVE, true)
                : shown.state;
        int drawn = layers(shown.state);
        checkSides(plain, drawn);
        return MultimeshCatalog.Casing.of(side -> shown(plain, side, drawn));
    }

    private List<MultimeshCatalog.Shown> shown(IBlockState plain, EnumFacing side, int drawn) {
        Set<MultimeshCatalog.Shown> shown = new LinkedHashSet<>();
        for (MultimeshPass pass : MultimeshPass.values()) {
            if ((drawn >> pass.ordinal() & 1) == 0) continue;
            // with the emissive layer not declared, what glows is drawn in the game layer it falls back to
            PartLayer layer = pass == MultimeshPass.EMISSIVE && EmissiveLayer.declaredLayer() == null
                    ? MultimeshPass.CUTOUT.layer()
                    : pass.layer();
            for (BakedQuad quad : EmissiveLayer.read(cube, plain, side, game(pass))) {
                MultimeshCatalog.Look look = new MultimeshCatalog.Look(
                        quad.getSprite(),
                        layer,
                        Math.max(quad.getTintIndex(), -1),
                        light(quad),
                        quad.shouldApplyDiffuseLighting());
                shown.add(new MultimeshCatalog.Shown(look, MultimeshSpot.of(quad, side)));
            }
        }
        return List.copyOf(shown);
    }

    /** Logs once for each block what its model draws without a side, since a slice cannot show it. */
    private void checkSides(IBlockState plain, int drawn) {
        for (MultimeshPass pass : MultimeshPass.values()) {
            if ((drawn >> pass.ordinal() & 1) == 0) continue;
            if (EmissiveLayer.read(cube, plain, null, game(pass)).isEmpty()) continue;
            if (UNSIDED.add(plain.getBlock())) {
                GTLog.logger.warn(
                        "The model of {} has faces that belong to no side; they are not drawn on the slices of"
                                + " multimeshes",
                        plain);
            }
            return;
        }
    }

    @Nullable
    private static BlockRenderLayer game(MultimeshPass pass) {
        return pass == MultimeshPass.EMISSIVE ? null : BlockRenderLayer.valueOf(pass.name());
    }

    /** @return the light a quad brings along, 0 to 15 */
    private static int light(BakedQuad quad) {
        VertexFormat format = quad.getFormat();
        if (!format.hasUvOffset(1)) return 0;
        // the block's light in the low half and the sky's in the high half, each 16 to a level
        int packed = quad.getVertexData()[format.getUvOffsetById(1) / Integer.BYTES];
        return Math.min(Math.max(packed & 0xFFFF, packed >>> 16) >> 4, 15);
    }

    private record Shown(IBlockState state, boolean active) {}
}
