package gregtech.common.pipelike.expectations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import gregtech.Bootstrap;
import gregtech.api.pipenet.WorldPipeGraphs;
import gregtech.api.pipenet.engine.PipeGraph;
import gregtech.api.pipenet.engine.PipeNode;
import gregtech.api.pipenet.engine.RouteSearch;
import gregtech.common.pipelike.cable.Insulation;
import gregtech.common.pipelike.itempipe.ItemPipeType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** How the pipe graphs of a world come, are kept tidy, and go. */
class WorldPipeGraphsTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    void aKindOfPipeRunsOnAGraphOnlyWhereItWasPutOnOne() {
        PipeBedWorld world = new PipeBedWorld();
        assertNull(WorldPipeGraphs.graph(world, Insulation.class));
        PipeGraph cables = WorldPipeGraphs.enable(world, Insulation.class);
        assertSame(cables, WorldPipeGraphs.graph(world, Insulation.class));
        assertSame(cables, WorldPipeGraphs.enable(world, Insulation.class), "putting it there twice changes nothing");
        assertNull(WorldPipeGraphs.graph(world, ItemPipeType.class), "another kind is not on one for that");
        assertNull(WorldPipeGraphs.graph(new PipeBedWorld(), Insulation.class), "nor is another world's");
    }

    @Test
    void anUnloadedWorldsGraphsStartEmptyAgain() {
        PipeBedWorld world = new PipeBedWorld();
        PipeGraph before = WorldPipeGraphs.enable(world, Insulation.class);
        before.add(0, 64, 0, 0, 0, PipeGraph.DEFAULT_MARK, 1);
        WorldPipeGraphs.unload(world);
        PipeGraph after = WorldPipeGraphs.graph(world, Insulation.class);
        assertNotSame(before, after);
        assertEquals(0, after.size(), "the kind still runs on a graph, with no pipe in it");
    }

    @Test
    void routesNobodyAskedForInAMinuteAreDroppedOnTheTick() {
        PipeBedWorld world = new PipeBedWorld();
        PipeGraph graph = WorldPipeGraphs.enable(world, Insulation.class);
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
}
