package gregtech.common.pipelike.expectations;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

/**
 * A pipe taken away and put back within one tick is a new tile on the server, and the same block to a client: the
 * client keeps the tile it had, and is sent only what the new pipe queues. What the new pipe queues as it is placed
 * must leave the client's tile showing the new pipe, not the faces, paint and covers of the one taken away.
 */
class PipePutBackWithinOneTickTest {

    private static final BlockPos PLACED = new BlockPos(0, 64, 0);
    private static final BlockPos HELD_BY_CLIENT = new BlockPos(40, 64, 0);

    @Test
    void theClientsTileShowsThePipeThatWasPutBack() {
        CurrentPipeBed bed = new CurrentPipeBed();
        // the tile the client holds is that of the pipe taken away: joined, blocked, painted and covered
        bed.itemPipe(HELD_BY_CLIENT, 1, 1);
        bed.itemPipe(HELD_BY_CLIENT.east(), 1, 1);
        bed.block(HELD_BY_CLIENT, EnumFacing.UP);
        bed.paint(HELD_BY_CLIENT, 0x123456);
        bed.shutter(HELD_BY_CLIENT, EnumFacing.NORTH);
        assertEquals(
                "open " + (1 << EnumFacing.EAST.getIndex()) + ", blocked " + (1 << EnumFacing.UP.getIndex())
                        + ", painted true, covered true",
                bed.shown(HELD_BY_CLIENT));

        // the pipe put back stands alone, and tells its clients what it is
        bed.itemPipe(PLACED, 1, 1);
        bed.send(PLACED, HELD_BY_CLIENT);

        assertEquals(bed.shown(PLACED), bed.shown(HELD_BY_CLIENT));
        assertEquals("open 0, blocked 0, painted false, covered false", bed.shown(HELD_BY_CLIENT));
    }

    @Test
    void whatThePipeComesToBeAfterItIsPlacedStillReachesTheClient() {
        CurrentPipeBed bed = new CurrentPipeBed();
        bed.itemPipe(HELD_BY_CLIENT, 1, 1);
        bed.itemPipe(PLACED.east(), 1, 1);
        // placed against another pipe, it joins it in the tick it is placed in, and is painted
        bed.itemPipe(PLACED, 1, 1);
        bed.paint(PLACED, 0x654321);

        bed.send(PLACED, HELD_BY_CLIENT);

        assertEquals(
                "open " + (1 << EnumFacing.EAST.getIndex()) + ", blocked 0, painted true, covered false",
                bed.shown(HELD_BY_CLIENT));
    }
}
