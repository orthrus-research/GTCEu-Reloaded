package gregtech.common.pipelike.expectations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.api.pipenet.tile.TileEntityPipeBase;
import gregtech.common.pipelike.expectations.PipeProbes.FluidFeed;
import gregtech.common.pipelike.expectations.PipeProbes.FluidTap;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fluids.FluidRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A line of pipes of which one end unloads and loads again while the other stays loaded, as a line across a chunk
 * border does when a player walks away from one side of it. The tiles that load are other objects than those that
 * unloaded, nothing was invalidated in between, and no neighbour was told.
 */
class PipesAcrossAnUnloadedChunkTest {

    private static final BlockPos ORIGIN = new BlockPos(0, 64, 0);
    private static final int LENGTH = 6;
    /** The first pipe of the half that unloads; the pipe west of it stays loaded. */
    private static final int BORDER = 3;

    private CurrentPipeBed bed;
    private FluidFeed feed;
    private FluidTap tap;

    @BeforeEach
    void line() {
        bed = new CurrentPipeBed();
        bed.fluidLine(ORIGIN, EnumFacing.EAST, LENGTH, 1);
        feed = bed.attach(ORIGIN, EnumFacing.WEST, new FluidFeed(EnumFacing.EAST, FluidRegistry.WATER, 50, false));
        tap = bed.attach(ORIGIN.east(LENGTH - 1), EnumFacing.EAST, new FluidTap(Integer.MAX_VALUE, null));
    }

    private static BlockPos at(int east) {
        return ORIGIN.east(east);
    }

    private Runnable unloadTheEastHalf() {
        BlockPos[] half = new BlockPos[LENGTH - BORDER];
        for (int i = 0; i < half.length; i++) half[i] = at(BORDER + i);
        return bed.unload(half);
    }

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) bed.tick();
    }

    @Test
    void aPipeLooksAtThePipeThatLoadedBesideItAndNotAtTheOneThatUnloaded() {
        run(100);
        TileEntityPipeBase<?, ?> stays = bed.pipeAt(at(BORDER - 1));
        TileEntityPipeBase<?, ?> before = bed.pipeAt(at(BORDER));
        assertSame(before, stays.getNeighbor(EnumFacing.EAST));

        Runnable load = unloadTheEastHalf();
        assertNull(stays.getNeighbor(EnumFacing.EAST), "nothing stands there while it is unloaded");
        load.run();
        assertNotSame(before, bed.pipeAt(at(BORDER)));
        assertSame(bed.pipeAt(at(BORDER)), stays.getNeighbor(EnumFacing.EAST));
    }

    @Test
    void aPipeThatDidNotLookWhileItsNeighbourWasUnloadedLooksAtTheOneThatLoaded() {
        run(100);
        TileEntityPipeBase<?, ?> stays = bed.pipeAt(at(BORDER - 1));
        TileEntityPipeBase<?, ?> before = bed.pipeAt(at(BORDER));
        assertSame(before, stays.getNeighbor(EnumFacing.EAST));

        unloadTheEastHalf().run();
        assertNotSame(before, bed.pipeAt(at(BORDER)));
        assertSame(bed.pipeAt(at(BORDER)), stays.getNeighbor(EnumFacing.EAST));
    }

    @Test
    void fluidCrossesTheBorderAgainAndNoneIsLostWhenTheFarSideLoads() {
        for (int ticksUnloaded : new int[] {0, 1, 100}) {
            line();
            run(200);
            assertTrue(tap.received > 0);

            Runnable load = unloadTheEastHalf();
            run(ticksUnloaded);
            long whileUnloaded = tap.received;
            load.run();
            run(400);

            String when = "after " + ticksUnloaded + " ticks unloaded";
            assertTrue(tap.received > whileUnloaded + 1000, "fluid arrives again " + when);
            assertEquals(feed.pushed, tap.received + bed.fluidHeld(), "none is lost " + when);
        }
    }
}
