package gregtech.common.pipelike.expectations;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.Bootstrap;
import gregtech.api.pipenet.WorldPipeGraphs;
import gregtech.api.pipenet.engine.PipeGraph;
import gregtech.api.pipenet.engine.PipeNode;
import gregtech.api.pipenet.engine.RouteSearch;
import gregtech.api.pipenet.tile.TileEntityPipeBase;
import gregtech.common.pipelike.cable.Insulation;
import gregtech.common.pipelike.itempipe.ItemPipeType;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** How the pipe graphs of a world come, are kept tidy, and go. */
class WorldPipeGraphsTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    void aKindOfPipeHasOneGraphInEachWorldThatKeepsData() {
        PipeBedWorld world = new PipeBedWorld();
        PipeGraph cables = WorldPipeGraphs.graph(world, Insulation.class);
        assertNotNull(cables, "made when first asked for");
        assertSame(cables, WorldPipeGraphs.graph(world, Insulation.class));
        assertNotSame(cables, WorldPipeGraphs.graph(world, ItemPipeType.class), "another kind has its own");
        assertNotSame(cables, WorldPipeGraphs.graph(new PipeBedWorld(), Insulation.class), "and so has another world");
    }

    @Test
    void aWorldThatKeepsNoDataHasNoGraphs() {
        PipeBedWorld preview = new PipeBedWorld(false);
        assertNull(WorldPipeGraphs.graph(preview, Insulation.class));
        WorldPipeGraphs.tick(preview);
        WorldPipeGraphs.unload(preview);
        assertNull(WorldPipeGraphs.graph(preview, Insulation.class), "neither its tick nor its unloading makes one");
    }

    @Test
    void anUnloadedWorldsGraphsStartEmptyAgain() {
        PipeBedWorld world = new PipeBedWorld();
        PipeGraph before = WorldPipeGraphs.graph(world, Insulation.class);
        before.add(0, 64, 0, 0, 0, PipeGraph.DEFAULT_MARK, 1);
        WorldPipeGraphs.unload(world);
        PipeGraph after = WorldPipeGraphs.graph(world, Insulation.class);
        assertNotSame(before, after);
        assertEquals(0, after.size(), "with no pipe in it");
    }

    @Test
    void routesNobodyAskedForInAMinuteAreDroppedOnTheTick() {
        PipeBedWorld world = new PipeBedWorld();
        PipeGraph graph = WorldPipeGraphs.graph(world, Insulation.class);
        PipeNode node = graph.add(0, 64, 0, 0, 0, PipeGraph.DEFAULT_MARK, 1);
        RouteSearch search = graph.routes(node);
        search.lastUsed = 100;
        world.setTotalWorldTime(100 + WorldPipeGraphs.SEARCH_KEEP_TICKS - 1);
        WorldPipeGraphs.tick(world);
        assertSame(search, graph.routes(node), "not on a tick that is no multiple of the interval");
        world.setTotalWorldTime(1200);
        WorldPipeGraphs.tick(world);
        assertSame(search, graph.routes(node), "kept while it was used within the last minute");
        world.setTotalWorldTime(1400);
        WorldPipeGraphs.tick(world);
        assertNotSame(search, graph.routes(node), "dropped once it was not");
    }

    private static final BlockPos ORIGIN = new BlockPos(0, 64, 0);

    private static TileEntityPipeBase<?, ?> pipe(CurrentPipeBed bed, BlockPos pos) {
        return (TileEntityPipeBase<?, ?>) bed.world.getTileEntity(pos);
    }

    private static Set<BlockPos> paintedAlike(CurrentPipeBed bed, BlockPos from) {
        Set<BlockPos> reached = new HashSet<>();
        pipe(bed, from).forEachPaintedAlike(joined -> reached.add(joined.getPos()));
        return reached;
    }

    private static Set<BlockPos> line(int from, int to) {
        Set<BlockPos> line = new HashSet<>();
        for (int x = from; x <= to; x++) line.add(ORIGIN.east(x));
        return line;
    }

    /** What a central monitor shows for the cables behind it, and how far a lit line glows. */
    @Test
    void whatIsReadOffALineOfPipesStopsWhereTheirPaintChangesColour() {
        CurrentPipeBed bed = new CurrentPipeBed(true);
        bed.cableLine(ORIGIN, EnumFacing.EAST, 6, 32, 4, 1);
        assertEquals(line(0, 5), paintedAlike(bed, ORIGIN.east(2)), "unpainted, the whole line");
        bed.paint(ORIGIN.east(1), 0xFF0000);
        bed.paint(ORIGIN.east(2), 0xFF0000);
        assertEquals(line(0, 5), paintedAlike(bed, ORIGIN), "paint beside bare cable parts nothing");
        bed.paint(ORIGIN.east(3), 0x0000FF);
        assertEquals(line(0, 2), paintedAlike(bed, ORIGIN), "red does not go on into blue");
        assertEquals(line(0, 2), paintedAlike(bed, ORIGIN.east(2)));
        assertEquals(line(3, 5), paintedAlike(bed, ORIGIN.east(5)), "nor blue into red");
        assertEquals(line(3, 5), paintedAlike(bed, ORIGIN.east(3)));
        bed.paint(ORIGIN.east(3), 0xFF0000);
        assertEquals(line(0, 5), paintedAlike(bed, ORIGIN.east(4)), "one colour again");
    }

    @Test
    void fluidPipesKeepOutOfTheGraphs() {
        CurrentPipeBed bed = new CurrentPipeBed(true);
        bed.fluidPipe(ORIGIN, 1);
        bed.cable(ORIGIN.east(2), 32, 4, 1);
        assertNull(pipe(bed, ORIGIN).pipeGraph());
        assertNotNull(pipe(bed, ORIGIN.east(2)).pipeGraph());
        assertTrue(paintedAlike(bed, ORIGIN).isEmpty(), "and nothing is read off a pipe that is in none");
    }

    @Test
    void aPipeInAWorldThatKeepsNoDataIsInNoGraph() {
        CurrentPipeBed bed = new CurrentPipeBed(false);
        bed.cable(ORIGIN, 32, 4, 1);
        assertNull(pipe(bed, ORIGIN).pipeGraph());
        assertDoesNotThrow(() -> pipe(bed, ORIGIN).onLoad());
        assertTrue(paintedAlike(bed, ORIGIN).isEmpty());
    }
}
