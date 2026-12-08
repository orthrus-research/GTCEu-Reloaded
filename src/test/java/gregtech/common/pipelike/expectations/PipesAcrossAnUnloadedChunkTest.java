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

    private static final int LENGTH = 6;
    /** The first pipe of the half that unloads; the pipe before it stays loaded. */
    private static final int BORDER = 3;

    private CurrentPipeBed bed;
    private FluidFeed feed;
    private FluidTap tap;
    private BlockPos origin;
    private EnumFacing direction;

    /**
     * Where a line that runs this way starts for its two halves to stand in two chunks, the border between them at
     * this coordinate: a chunk's columns run from a multiple of sixteen to fifteen past it.
     */
    private static BlockPos startFor(EnumFacing direction, int border) {
        boolean rising = direction.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE;
        int stays = rising ? border - 1 : border;
        int start = stays - (BORDER - 1) * direction.getAxisDirection().getOffset();
        return direction.getAxis() == EnumFacing.Axis.X ? new BlockPos(start, 64, 5) : new BlockPos(5, 64, start);
    }

    @BeforeEach
    void line() {
        line(EnumFacing.EAST, 16);
    }

    private void line(EnumFacing direction, int border) {
        this.direction = direction;
        this.origin = startFor(direction, border);
        bed = new CurrentPipeBed();
        bed.fluidLine(origin, direction, LENGTH, 1);
        feed = bed.attach(origin, direction.getOpposite(), new FluidFeed(direction, FluidRegistry.WATER, 50, false));
        tap = bed.attach(at(LENGTH - 1), direction, new FluidTap(Integer.MAX_VALUE, null));
    }

    private BlockPos at(int along) {
        return origin.offset(direction, along);
    }

    private BlockPos[] farHalf() {
        BlockPos[] half = new BlockPos[LENGTH - BORDER];
        for (int i = 0; i < half.length; i++) half[i] = at(BORDER + i);
        return half;
    }

    private Runnable unloadTheFarHalf() {
        return bed.unload(farHalf());
    }

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) bed.tick();
    }

    /** Runs a check on a line each way across a border, and across the one where the coordinates turn negative. */
    private void eachWayAcrossABorder(Runnable check) {
        for (EnumFacing way : EnumFacing.HORIZONTALS) {
            for (int border : new int[] {16, 0, -32}) {
                line(way, border);
                check.run();
            }
        }
    }

    @Test
    void aPipeLooksAtThePipeThatLoadedBesideItAndNotAtTheOneThatUnloaded() {
        eachWayAcrossABorder(() -> {
            String where = "running " + direction + " from " + origin;
            run(100);
            TileEntityPipeBase<?, ?> stays = bed.pipeAt(at(BORDER - 1));
            TileEntityPipeBase<?, ?> before = bed.pipeAt(at(BORDER));
            assertSame(before, stays.getNeighbor(direction), where);

            Runnable load = unloadTheFarHalf();
            assertNull(stays.getNeighbor(direction), "nothing stands there while it is unloaded, " + where);
            load.run();
            assertNotSame(before, bed.pipeAt(at(BORDER)), where);
            assertSame(bed.pipeAt(at(BORDER)), stays.getNeighbor(direction), where);
        });
    }

    @Test
    void aPipeThatDidNotLookWhileItsNeighbourWasUnloadedLooksAtTheOneThatLoaded() {
        eachWayAcrossABorder(() -> {
            String where = "running " + direction + " from " + origin;
            run(100);
            TileEntityPipeBase<?, ?> stays = bed.pipeAt(at(BORDER - 1));
            TileEntityPipeBase<?, ?> before = bed.pipeAt(at(BORDER));
            assertSame(before, stays.getNeighbor(direction), where);

            unloadTheFarHalf().run();
            assertNotSame(before, bed.pipeAt(at(BORDER)), where);
            assertSame(bed.pipeAt(at(BORDER)), stays.getNeighbor(direction), where);
        });
    }

    @Test
    void aPipeKeepsThePipeOfAChunkTheGameKeptOnceThatChunkIsBack() {
        run(100);
        TileEntityPipeBase<?, ?> stays = bed.pipeAt(at(BORDER - 1));
        TileEntityPipeBase<?, ?> kept = bed.pipeAt(at(BORDER));
        assertSame(kept, stays.getNeighbor(direction));

        Runnable back = bed.unloadKept(farHalf());
        assertNull(stays.getNeighbor(direction), "nothing stands there while it is unloaded");
        back.run();
        assertSame(kept, stays.getNeighbor(direction));
        long reads = bed.tileReads();
        for (int i = 0; i < 5; i++) assertSame(kept, stays.getNeighbor(direction));
        assertEquals(reads, bed.tileReads(), "it holds on to the pipe it found and does not ask the world each time");

        long before = tap.received;
        run(400);
        assertTrue(tap.received > before + 1000, "fluid arrives again");
        assertEquals(feed.pushed, tap.received + bed.fluidHeld(), "none is lost");
    }

    @Test
    void fluidCrossesTheBorderAgainAndNoneIsLostWhenTheFarSideLoads() {
        for (int ticksUnloaded : new int[] {0, 1, 100}) {
            line();
            run(200);
            assertTrue(tap.received > 0);

            Runnable load = unloadTheFarHalf();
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
