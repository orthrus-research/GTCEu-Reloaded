package gregtech.api.pipenet;

import gregtech.api.pipenet.engine.PipeGraph;
import gregtech.api.pipenet.tile.TileEntityPipeBase;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.storage.WorldSavedData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The pipe graphs of one world, one for each kind of pipe that joins one. It hangs on the world's data so that
 * it lives as long as the world does, and it is never saved: a graph is made of the pipes that are loaded, each of
 * which enters it when its tile loads and leaves when its tile unloads or is removed.
 */
public final class WorldPipeGraphs extends WorldSavedData {

    private static final String DATA_ID_BASE = "gregtech.pipe_graphs";
    /** How often, in ticks, every pipe looks again at what stands at its open faces. */
    public static final int ENDPOINT_CHECK_TICKS = 200;
    /** How long, in ticks, the routes from a pipe are kept after they were last asked for. */
    public static final int SEARCH_KEEP_TICKS = 1200;

    private final Map<Class<?>, PipeGraph> graphs = new IdentityHashMap<>();

    public WorldPipeGraphs(String name) {
        super(name);
    }

    private static @Nullable WorldPipeGraphs of(World world, boolean create) {
        int dimension = world.provider.getDimension();
        String id = dimension == 0 ? DATA_ID_BASE : DATA_ID_BASE + '.' + dimension;
        WorldPipeGraphs graphs = (WorldPipeGraphs) world.loadData(WorldPipeGraphs.class, id);
        if (graphs == null && create) {
            graphs = new WorldPipeGraphs(id);
            world.setData(id, graphs);
        }
        return graphs;
    }

    /**
     * The graph of a kind of pipe in a world, named by the pipe type's class and made when first asked for; null on
     * the client and in a world that keeps no data, such as the one a preview is drawn from, where pipes carry
     * nothing.
     */
    public static @Nullable PipeGraph graph(World world, Class<?> pipeTypeClass) {
        if (world.isRemote || world.getMapStorage() == null) return null;
        return of(world, true).graphs.computeIfAbsent(pipeTypeClass, ignored -> new PipeGraph());
    }

    /**
     * To be called once a tick for a world: every {@value #ENDPOINT_CHECK_TICKS} ticks each pipe with a face open
     * to something that is no pipe looks again at what stands there, which finds what appeared without the pipe being
     * told, and the routes that no pipe has asked for in the last {@value #SEARCH_KEEP_TICKS} ticks are dropped.
     */
    public static void tick(World world) {
        long now = world.getTotalWorldTime();
        if (now % ENDPOINT_CHECK_TICKS != 0) return;
        WorldPipeGraphs graphs = world.getMapStorage() == null ? null : of(world, false);
        if (graphs == null) return;
        for (PipeGraph graph : graphs.graphs.values()) {
            // only a pipe with a face open to something that is no pipe has anything to look at
            graph.forEachOpenToOthers(node -> {
                if (node.payload instanceof TileEntityPipeBase<?, ?> pipe) pipe.checkEndpoints();
            });
            graph.forgetSearchesUnusedSince(now - SEARCH_KEEP_TICKS);
        }
    }

    /**
     * To be called when a world is unloaded: its graphs start empty again. The data a graph hangs on outlives a
     * dimension that is unloaded while the server runs, and the pipes of a world that goes away are not each told to
     * leave.
     */
    public static void unload(World world) {
        WorldPipeGraphs graphs = world.getMapStorage() == null ? null : of(world, false);
        if (graphs != null) graphs.graphs.replaceAll((pipeTypeClass, old) -> new PipeGraph());
    }

    @Override
    public void readFromNBT(@NotNull NBTTagCompound nbt) {}

    @Override
    public @NotNull NBTTagCompound writeToNBT(@NotNull NBTTagCompound compound) {
        return compound;
    }
}
