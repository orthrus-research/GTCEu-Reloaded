package gregtech.client.renderer.look;

import dev.orthlib.api.render.DeclaredLayer;
import dev.orthlib.minecraft.appearance.LayerSet;
import gregtech.api.block.IMultimeshBlock;
import gregtech.api.block.MultimeshSlice;
import gregtech.api.block.MultimeshSliceSource;
import gregtech.api.block.MultimeshSlices;
import gregtech.api.util.GTLog;
import gregtech.client.renderer.EmissiveLayer;
import gregtech.common.ConfigHolder;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.common.property.IExtendedBlockState;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Which cell of which model each block of the client's world draws. A formed machine is one hold under one id: it is
 * put, replaced and removed as a whole. Where machines share a block, the lowest id has it. A preview is no part of
 * this: it carries its own machine, see {@link MultimeshPreviewAccess}.
 *
 * <p>The client thread changes the holds. Any thread may read, without a lock.
 */
@SideOnly(Side.CLIENT)
public final class MultimeshCells implements MultimeshSliceSource {

    private static final BlockRenderLayer[] LAYERS = BlockRenderLayer.values();

    private static final MultimeshCells CLIENT = new MultimeshCells(new MultimeshClient(), Multimeshes::catalogs);

    private final MultimeshGame game;
    private final Supplier<Map<ResourceLocation, MultimeshCatalog>> catalogs;

    /** What each id holds and the cells it has for it. Client thread. */
    private final Map<Long, Held> holds = new HashMap<>();
    /** The hold of each controller, for what draws its moving parts. Client thread. */
    private final Map<BlockPos, MultimeshHold> controllers = new HashMap<>();
    /** Counts the changes of the holds and the bakes. */
    private int revision;
    /** The claims on each position, by id: the first is the one that counts. Never an empty array. */
    private final Map<BlockPos, MultimeshClaim[]> claims = new ConcurrentHashMap<>();
    /** The cells whose block could not draw them, each logged once. */
    private final Set<String> refused = ConcurrentHashMap.newKeySet();
    /** The cells that are looked at again once their machine block says what it is. Client thread. */
    private final Set<BlockPos> waiting = new HashSet<>();
    /** The previews that could not show their model since the last bake, each logged once. */
    private final Set<String> unshown = ConcurrentHashMap.newKeySet();

    /** The game layers of the loaded models' faces that blocks draw, without the glowing ones: a bit for each. */
    private volatile int layers;

    private volatile boolean glows;
    /** Counts the bakes, so that what was read from a casing under other settings is known to be old. */
    private volatile int bakes;

    MultimeshCells(MultimeshGame game, Supplier<Map<ResourceLocation, MultimeshCatalog>> catalogs) {
        this.game = game;
        this.catalogs = catalogs;
    }

    /** Draws a machine from its model, instead of what the id held before. Client thread. */
    public static void put(long id, MultimeshHold hold) {
        CLIENT.hold(id, hold);
    }

    /** Draws a machine as its blocks again; nothing happens if the id holds nothing. Client thread. */
    public static void remove(long id) {
        CLIENT.release(id);
    }

    /** To be called each tick: looks at the machine blocks that had not said what they are. Client thread. */
    static void tick() {
        CLIENT.lookAgain();
    }

    /** Forgets every machine, as the client's world unloads. Client thread. */
    public static void clear() {
        CLIENT.forget();
    }

    /** @return a machine to be shown by a preview alone, or {@code null} while no model can be drawn */
    @Nullable
    static MultimeshPreview preview(MultimeshHold hold, Set<BlockPos> blocks) {
        return MultimeshModels.installed() ? CLIENT.previewOf(hold, blocks) : null;
    }

    MultimeshPreview previewOf(MultimeshHold hold, Set<BlockPos> blocks) {
        return new MultimeshPreview(this, hold, blocks);
    }

    /** @return the cells a preview draws, none if its structure is not the block map of the model */
    Map<BlockPos, MultimeshCell> previewCells(MultimeshHold hold, Set<BlockPos> blocks) {
        if (!catalogs.get().containsKey(hold.model())) {
            if (unshown.add(hold.model().toString())) {
                GTLog.logger.warn(
                        "A preview of multimesh {} is shown as its blocks: no model of that name is loaded",
                        hold.model());
            }
            return Map.of();
        }
        Map<BlockPos, MultimeshCell> cells = cells(hold, true);
        // none for a size the model does not have, which is logged already
        if (cells.isEmpty() || cells.keySet().equals(blocks)) return cells;
        if (unshown.add(hold.model() + " " + hold.count())) {
            GTLog.logger.warn(
                    "A preview of multimesh {} at size {} is shown as its blocks: the structure has {} blocks, the"
                            + " model's block map {}, or they stand elsewhere",
                    hold.model(),
                    hold.count(),
                    blocks.size(),
                    cells.size());
        }
        return Map.of();
    }

    int baked() {
        return bakes;
    }

    /** @return how many previews were logged as shown without their model */
    int unshown() {
        return unshown.size();
    }

    /** Takes the models as baked last. Client thread. */
    static void rebaked() {
        CLIENT.expand();
        CLIENT.serve();
    }

    /** Answers the blocks' questions from now on if there is a model, and leaves them to themselves if not. */
    private void serve() {
        MultimeshSlices.use(MultimeshModels.installed() && !catalogs.get().isEmpty() ? this : null);
    }

    /** @return a number that changes whenever {@link #holdAt} may answer differently, or the models were baked anew */
    static int revision() {
        return CLIENT.revision;
    }

    /** @return the formed machine with a model whose controller is there, or {@code null}. Client thread. */
    static @Nullable MultimeshHold holdAt(BlockPos controller) {
        return CLIENT.controllers.get(controller);
    }

    static int bakes() {
        return CLIENT.bakes;
    }

    void hold(long id, MultimeshHold hold) {
        Held before = holds.get(id);
        if (before != null && before.hold.equals(hold)) return;
        replace(id, new Held(hold, cells(hold, false)));
    }

    void release(long id) {
        replace(id, null);
    }

    void forget() {
        // the world goes with its sections, so there is nothing to mesh again
        holds.clear();
        controllers.clear();
        revision++;
        claims.clear();
        refused.clear();
        waiting.clear();
    }

    /** Expands every hold with the models as they are now. */
    void expand() {
        bakes++;
        revision++;
        int used = 0;
        boolean glowing = false;
        for (MultimeshCatalog catalog : catalogs.get().values()) {
            for (MultimeshMaterial material : sliceMaterials(catalog.model()).toList()) {
                if (material.role() == LookSink.Surface.GLOW) glowing = true;
                else used |= 1 << layer(material).ordinal();
            }
        }
        this.layers = used;
        this.glows = glowing;
        refused.clear();
        unshown.clear();
        for (Long id : Set.copyOf(holds.keySet())) {
            MultimeshHold hold = holds.get(id).hold;
            replace(id, new Held(hold, cells(hold, false)));
        }
    }

    private static Stream<MultimeshMaterial> sliceMaterials(MultimeshFile model) {
        return model.pieces().values().stream()
                .flatMap(piece -> piece.body().stream())
                .filter(group -> !group.stateGroup() || group.when().states().contains(MultimeshCondition.State.IDLE))
                .flatMap(group -> group.faces().keySet().stream())
                .distinct()
                .map(model.materials()::get)
                .filter(material -> !material.casing() && !material.fluid());
    }

    private static BlockRenderLayer layer(MultimeshMaterial material) {
        return switch (material.layer()) {
            case SOLID -> BlockRenderLayer.SOLID;
            case CUTOUT -> BlockRenderLayer.CUTOUT_MIPPED;
            case TRANSLUCENT -> BlockRenderLayer.TRANSLUCENT;
        };
    }

    /** @param preview whether no controller draws, so that the cells show the machine at rest whole */
    private Map<BlockPos, MultimeshCell> cells(MultimeshHold hold, boolean preview) {
        MultimeshCatalog catalog = catalogs.get().get(hold.model());
        if (catalog == null) return Map.of();
        Map<BlockPos, MultimeshCell> cells = MultimeshExpansion.of(hold, catalog, preview);
        if (cells == null) {
            if (refused.add(hold.model() + " " + hold.count())) {
                GTLog.logger.error(
                        "Multimesh {} has no size {}: the machine is drawn as plain cubes", hold.model(), hold.count());
            }
            return Map.of();
        }
        return cells;
    }

    private void replace(long id, @Nullable Held next) {
        Held before = next == null ? holds.remove(id) : holds.put(id, next);
        if (before == null && next == null) return;
        revision++;
        if (before != null) controllers.remove(before.hold.controller(), before.hold);
        if (next != null) controllers.put(next.hold.controller(), next.hold);
        Set<BlockPos> positions = new HashSet<>();
        if (before != null) positions.addAll(before.cells.keySet());
        if (next != null) positions.addAll(next.cells.keySet());

        Set<BlockPos> sections = new HashSet<>();
        for (BlockPos pos : positions) {
            MultimeshCell old = drawn(claims.get(pos));
            MultimeshCell cell = next == null ? null : next.cells.get(pos);
            MultimeshClaim[] now = claims.compute(pos, (at, known) -> claim(known, id, cell));
            MultimeshCell shown = drawn(now);
            if (old == shown || old != null && shown != null && old.draws(shown)) continue;
            touch(pos, sections);
        }
        sections.forEach(section -> game.rebuild(section.getX(), section.getY(), section.getZ()));
        if (next != null) next.cells.forEach(this::check);
    }

    /** @return the claims with this id's replaced, or {@code null} for none */
    private static MultimeshClaim @Nullable [] claim(
            MultimeshClaim @Nullable [] known, long id, @Nullable MultimeshCell cell) {
        Stream<MultimeshClaim> others =
                known == null ? Stream.empty() : Arrays.stream(known).filter(claim -> claim.id() != id);
        MultimeshClaim[] now = (cell == null ? others : Stream.concat(others, Stream.of(new MultimeshClaim(id, cell))))
                .sorted((a, b) -> Long.compare(a.id(), b.id()))
                .toArray(MultimeshClaim[]::new);
        return now.length == 0 ? null : now;
    }

    /** @return the cell the block at a position with these claims draws, or {@code null} for its cube */
    @Nullable
    private static MultimeshCell drawn(MultimeshClaim @Nullable [] claims) {
        return claims != null && claims[0].cell().kind.drawn() ? claims[0].cell() : null;
    }

    /** Adds the section of a block, and of its neighbours, whose sides and shading depend on it. */
    private static void touch(BlockPos pos, Set<BlockPos> sections) {
        for (int x = pos.getX() - 1 >> 4; x <= pos.getX() + 1 >> 4; x++) {
            for (int y = pos.getY() - 1 >> 4; y <= pos.getY() + 1 >> 4; y++) {
                for (int z = pos.getZ() - 1 >> 4; z <= pos.getZ() + 1 >> 4; z++) {
                    sections.add(new BlockPos(x, y, z));
                }
            }
        }
    }

    /**
     * Logs the cells whose block never asks for a slice; the others are found out as they ask. A hatch in a wall is
     * where the formed structure takes it, and keeps its own look without a word. What a machine block is comes after
     * the block, so one that has not said it yet is looked at again.
     */
    private void check(BlockPos pos, MultimeshCell cell) {
        if (!cell.kind.drawn()) return;
        IBlockState state = game.loaded(pos);
        // the block of an empty place may still be on its way
        if (state == null
                || state.getMaterial() == Material.AIR
                || state.getBlock() instanceof IMultimeshBlock
                || game.part(pos)) return;
        if (game.arriving(pos)) waiting.add(pos);
        else refuse(cell, state, "it draws no slices");
    }

    void lookAgain() {
        if (waiting.isEmpty()) return;
        Set<BlockPos> positions = Set.copyOf(waiting);
        waiting.clear();
        for (BlockPos pos : positions) {
            MultimeshCell cell = drawn(claims.get(pos));
            if (cell != null) check(pos, cell);
        }
    }

    /** @return how many cells were logged as not drawable since the last bake or world */
    int refusals() {
        return refused.size();
    }

    private void refuse(MultimeshCell cell, IBlockState state, String why) {
        if (!refused.add(cell.toString())) return;
        GTLog.logger.warn(
                "The block {} cannot draw the cell {} {} {} of multimesh {} and keeps its cube: {}."
                        + " The block there may just have been changed",
                state,
                cell.cell.getX(),
                cell.cell.getY(),
                cell.cell.getZ(),
                cell.model,
                why);
    }

    @Override
    @Nullable
    public MultimeshSlice at(@NotNull IBlockAccess world, @NotNull BlockPos pos, @NotNull IBlockState state) {
        if (world instanceof MultimeshPreviewAccess access) {
            MultimeshPreview preview = access.multimeshPreview();
            if (preview == null) return null;
            MultimeshCell cell = preview.cells().get(access.previewPosition(pos));
            return cell == null || !cell.kind.drawn() ? null : fitting(cell, state);
        }
        if (claims.isEmpty()) return null;
        MultimeshCell cell = drawn(claims.get(pos));
        if (cell == null || !game.owns(world)) return null;
        return fitting(cell, state);
    }

    /** @return the cell if the block there can draw it, or {@code null} for its cube */
    @Nullable
    private MultimeshCell fitting(MultimeshCell cell, IBlockState state) {
        IBlockState clean = state instanceof IExtendedBlockState extended ? extended.getClean() : state;
        Boolean fits = cell.fits(clean);
        if (fits == null) {
            String why = game.refusal(cell, clean);
            fits = why == null;
            if (why != null) refuse(cell, clean, why);
            cell.keep(clean, fits);
        }
        return fits ? cell : null;
    }

    @Override
    public boolean addsLayer(@NotNull BlockRenderLayer layer) {
        return (layers >> layer.ordinal() & 1) != 0 || glows && layer == glowLayer();
    }

    /** @return the game layer glowing faces are drawn in now, or {@code null} where a renderer meshes theirs */
    @Nullable
    private static BlockRenderLayer glowLayer() {
        return ConfigHolder.client.machinesEmissiveTextures
                ? EmissiveLayer.gameLayer()
                : BlockRenderLayer.CUTOUT_MIPPED;
    }

    @Override
    public boolean glows() {
        return glows;
    }

    @Override
    @Nullable
    public Boolean modelLayer(@NotNull IBlockState state, @NotNull BlockRenderLayer layer) {
        return MultimeshCellModel.connectedLayer(state, layer);
    }

    @Override
    public void narrow(
            @NotNull IBlockAccess world, @NotNull BlockPos pos, @NotNull IBlockState state, @NotNull LayerSet set) {
        // the layers added for the models, without those what glows may fall back to
        BlockRenderLayer glow = glowLayer();
        int added = 0;
        for (BlockRenderLayer layer : LAYERS) {
            if (layer != glow && layer != EmissiveLayer.FALLBACK && addsLayer(layer)) added |= 1 << layer.ordinal();
        }
        DeclaredLayer<?> emissive = glows ? EmissiveLayer.declaredLayer() : null;
        if (added == 0 && emissive == null) return;
        MultimeshCasings cube = game.casings(state);
        if (cube == null) return;
        int own = cube.layers(state);
        MultimeshCell cell = (MultimeshCell) at(world, pos, state);
        for (BlockRenderLayer layer : LAYERS) {
            if ((added >> layer.ordinal() & 1) != 0
                    && !MultimeshCasings.draws(own, layer)
                    && !MultimeshCasings.connects(own, layer)
                    && (cell == null || !cell.drawsIn(layer))) {
                set.remove(layer);
            }
        }
        if (emissive != null && !MultimeshCasings.glows(own) && (cell == null || !cell.glows())) set.remove(emissive);
    }

    private record Held(MultimeshHold hold, Map<BlockPos, MultimeshCell> cells) {}
}
