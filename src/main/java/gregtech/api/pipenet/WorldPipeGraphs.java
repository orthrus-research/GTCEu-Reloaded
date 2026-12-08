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
 * The pipe graphs of one world, one for each kind of pipe that runs on a graph there. It hangs on the world's data
 * so that it lives as long as the world does, and it is never saved: a graph is made of the pipes that are loaded,
 * each of which enters it when its tile loads and leaves when its tile unloads or is removed.
 */
public final class WorldPipeGraphs extends WorldSavedData {

    private static final String DATA_ID_BASE = "gregtech.pipe_graphs";
    /** How often, in ticks, every pipe looks again at what stands at its open faces. */
    public static final int ENDPOINT_CHECK_TICKS = 200;

    private final Map<Class<?>, PipeGraph> graphs = new IdentityHashMap<>();

    public WorldPipeGraphs(String name) {
        super(name);
    }

    private static @Nullable WorldPipeGraphs of(World world, boolean create) {
        String id = WorldPipeNet.getDataID(DATA_ID_BASE, world);
        WorldPipeGraphs graphs = (WorldPipeGraphs) world.loadData(WorldPipeGraphs.class, id);
        if (graphs == null && create) {
            graphs = new WorldPipeGraphs(id);
            world.setData(id, graphs);
        }
        return graphs;
    }

    /**
     * The graph of a kind of pipe in a world, named by the pipe type's class; null where pipes of that kind do not
     * run on a graph.
     */
    public static @Nullable PipeGraph graph(World world, Class<?> pipeTypeClass) {
        WorldPipeGraphs graphs = of(world, false);
        return graphs == null ? null : graphs.graphs.get(pipeTypeClass);
    }

    /** Puts a kind of pipe on a graph in a world. Only for a world that has no pipe of that kind loaded yet. */
    public static PipeGraph enable(World world, Class<?> pipeTypeClass) {
        return of(world, true).graphs.computeIfAbsent(pipeTypeClass, ignored -> new PipeGraph());
    }

    /**
     * To be called once a tick for a world: every {@value #ENDPOINT_CHECK_TICKS} ticks each pipe looks again at what
     * stands at its open faces, which finds what appeared there without the pipe being told.
     */
    public static void tick(World world) {
        if (world.getTotalWorldTime() % ENDPOINT_CHECK_TICKS != 0) return;
        WorldPipeGraphs graphs = of(world, false);
        if (graphs == null) return;
        for (PipeGraph graph : graphs.graphs.values()) {
            graph.forEach(node -> {
                if (node.payload instanceof TileEntityPipeBase<?, ?> pipe) pipe.checkEndpoints();
            });
        }
    }

    @Override
    public void readFromNBT(@NotNull NBTTagCompound nbt) {}

    @Override
    public @NotNull NBTTagCompound writeToNBT(@NotNull NBTTagCompound compound) {
        return compound;
    }
}
