package gregtech.common.pipelike.expectations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.Bootstrap;
import gregtech.common.pipelike.expectations.PipeProbes.ItemBin;
import java.util.List;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * What an inventory of another mod can rely on when it stands at the end of item pipes. An item pipe holds nothing: an
 * insert into a pipe's face either reaches an inventory during that call or comes back to the caller.
 */
class ItemPipeExpectationsTest {

    private static final BlockPos ORIGIN = new BlockPos(0, 64, 0);
    /** Stacks a second; the pipes here pass 64 items a second. */
    private static final float RATE = 1.0f;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    static List<PipeBeds.Named> beds() {
        return PipeBeds.all();
    }

    private static ItemStack cobble(int count) {
        return new ItemStack(Blocks.COBBLESTONE, count);
    }

    /** The face a machine standing west of the line's first pipe inserts into. */
    private static IItemHandler entry(PipeBed bed) {
        bed.open(ORIGIN, EnumFacing.WEST);
        IItemHandler face = bed.face(ORIGIN, EnumFacing.WEST, CapabilityItemHandler.ITEM_HANDLER_CAPABILITY);
        assertNotNull(face, "an open pipe face offers an item handler");
        return face;
    }

    @ParameterizedTest
    @MethodSource("beds")
    void anInsertReachesTheInventoryDuringTheCall(PipeBeds.Named named) {
        for (int length : new int[] {1, 5, 40}) {
            PipeBed bed = named.make().get();
            bed.itemLine(ORIGIN, EnumFacing.EAST, length, RATE);
            ItemBin bin = bed.attach(ORIGIN.east(length - 1), EnumFacing.EAST, new ItemBin(64));
            IItemHandler face = entry(bed);
            bed.tick();
            ItemStack rest = face.insertItem(0, cobble(10), false);
            assertTrue(rest.isEmpty(), "all ten items are taken on a line of " + length);
            assertEquals(10, bin.received, "and are in the inventory when the call returns");
        }
    }

    @ParameterizedTest
    @MethodSource("beds")
    void whatAnInventoryRefusesComesBack(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.itemLine(ORIGIN, EnumFacing.EAST, 6, RATE);
        ItemBin bin = bed.attach(ORIGIN.east(5), EnumFacing.EAST, new ItemBin(3));
        IItemHandler face = entry(bed);
        bed.tick();
        ItemStack rest = face.insertItem(0, cobble(10), false);
        assertEquals(10, bin.received + rest.getCount(), "items taken plus items returned are the items offered");
        assertEquals(3, bin.received, "the inventory took what it accepts");
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aLineWithNoInventoryTakesNothing(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.itemLine(ORIGIN, EnumFacing.EAST, 6, RATE);
        IItemHandler face = entry(bed);
        bed.tick();
        assertEquals(10, face.insertItem(0, cobble(10), false).getCount(), "every item comes back");
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aSimulatedInsertMovesNothingAndPredictsTheRealOne(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.itemLine(ORIGIN, EnumFacing.EAST, 6, RATE);
        ItemBin bin = bed.attach(ORIGIN.east(5), EnumFacing.EAST, new ItemBin(7));
        IItemHandler face = entry(bed);
        bed.tick();
        int predicted = face.insertItem(0, cobble(10), true).getCount();
        for (int i = 0; i < 20; i++)
            assertEquals(predicted, face.insertItem(0, cobble(10), true).getCount());
        assertEquals(0, bin.received, "simulating puts nothing into the inventory");
        assertEquals(predicted, face.insertItem(0, cobble(10), false).getCount(), "the real insert does as predicted");
    }

    /**
     * The rating is counted in windows of twenty ticks that are not tied to when the offering starts, so a span of ticks
     * can touch one window more than its length holds: the count is exact only to within one window.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void aLinePassesItsRatingEachSecondAndReturnsTheRest(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.itemLine(ORIGIN, EnumFacing.EAST, 6, RATE);
        ItemBin bin = bed.attach(ORIGIN.east(5), EnumFacing.EAST, new ItemBin(64));
        IItemHandler face = entry(bed);
        int rating = bed.itemRating(ORIGIN);
        assertEquals(64, rating, "one stack a second");
        int seconds = 100;
        long offered = 0;
        long returned = 0;
        long[] passedAt = new long[seconds * 20];
        for (int tick = 0; tick < seconds * 20; tick++) {
            bed.tick();
            long before = bin.received;
            offered += 64;
            returned += face.insertItem(0, cobble(64), false).getCount();
            passedAt[tick] = bin.received - before;
        }
        assertEquals(offered, bin.received + returned, "items taken plus items returned are the items offered");
        assertTrue(
                bin.received >= (long) rating * seconds && bin.received <= (long) rating * (seconds + 1),
                "one rating of items passes each second, to within one window: " + bin.received);
        long inWindow = 0;
        for (int tick = 0; tick < passedAt.length; tick++) {
            inWindow += passedAt[tick];
            if (tick >= 20) inWindow -= passedAt[tick - 20];
            assertTrue(inWindow <= 2L * rating, "no twenty ticks pass more than two ratings");
        }
    }

    @ParameterizedTest
    @MethodSource("beds")
    void theNearestInventoryIsFilledFirst(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.itemLine(ORIGIN, EnumFacing.EAST, 10, RATE);
        ItemBin near = bed.attach(ORIGIN.east(2), EnumFacing.UP, new ItemBin(4));
        ItemBin far = bed.attach(ORIGIN.east(9), EnumFacing.EAST, new ItemBin(64));
        IItemHandler face = entry(bed);
        bed.tick();
        assertTrue(face.insertItem(0, cobble(10), false).isEmpty());
        assertEquals(4, near.received, "the nearer inventory takes what it accepts");
        assertEquals(6, far.received, "the rest goes on to the farther one");
    }

    /**
     * "Nearest" is not counted in blocks. Each pipe says how reluctant items are to cross it, a route's reluctance is
     * the sum over its pipes, and the least reluctant route is served first: an inventory one restrictive pipe away
     * comes after one six ordinary pipes away.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void theLeastReluctantRouteIsServedFirstHoweverLong(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.itemLine(ORIGIN, EnumFacing.EAST, 6, RATE);
        bed.itemPipe(ORIGIN.south(), RATE, 100);
        ItemBin behindTheRestrictivePipe = bed.attach(ORIGIN.south(), EnumFacing.SOUTH, new ItemBin(64));
        ItemBin alongTheLine = bed.attach(ORIGIN.east(5), EnumFacing.EAST, new ItemBin(4));
        IItemHandler face = entry(bed);
        bed.tick();
        assertTrue(face.insertItem(0, cobble(10), false).isEmpty());
        assertEquals(4, alongTheLine.received, "the inventory along the ordinary pipes is served first");
        assertEquals(6, behindTheRestrictivePipe.received, "the rest goes through the restrictive pipe");
    }

    /**
     * A route passes no more each second than its slowest pipe is rated for, wherever on the route that pipe is; an
     * inventory before the slow pipe still gets the line's own rating.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void aRoutePassesWhatItsSlowestPipeIsRatedFor(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        for (int i = 0; i < 6; i++) bed.itemPipe(ORIGIN.east(i), i == 3 ? 0.25f : RATE);
        ItemBin beyond = bed.attach(ORIGIN.east(5), EnumFacing.EAST, new ItemBin(64));
        IItemHandler face = entry(bed);
        int seconds = 20;
        for (int tick = 0; tick < seconds * 20; tick++) {
            bed.tick();
            face.insertItem(0, cobble(64), false);
        }
        assertTrue(
                beyond.received >= 16L * seconds && beyond.received <= 16L * (seconds + 1),
                "a quarter of a stack a second, to within one window: " + beyond.received);

        bed = named.make().get();
        for (int i = 0; i < 6; i++) bed.itemPipe(ORIGIN.east(i), i == 3 ? 0.25f : RATE);
        ItemBin before = bed.attach(ORIGIN.east(1), EnumFacing.UP, new ItemBin(64));
        face = entry(bed);
        for (int tick = 0; tick < seconds * 20; tick++) {
            bed.tick();
            face.insertItem(0, cobble(64), false);
        }
        assertTrue(
                before.received >= 64L * seconds && before.received <= 64L * (seconds + 1),
                "a stack a second before the slow pipe, to within one window: " + before.received);
    }

    /** An inventory that touches the line at two pipes is offered the stack at each of them, in one insert. */
    @ParameterizedTest
    @MethodSource("beds")
    void anInventoryTouchingTwoPipesIsOfferedTheStackAtEach(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.itemPipe(ORIGIN, RATE);
        bed.itemPipe(ORIGIN.east(), RATE);
        bed.itemPipe(ORIGIN.east().south(), RATE);
        ItemBin corner = new ItemBin(10);
        bed.endpoint(ORIGIN.south(), corner);
        bed.open(ORIGIN, EnumFacing.SOUTH);
        bed.open(ORIGIN.east().south(), EnumFacing.WEST);
        IItemHandler face = entry(bed);
        bed.tick();
        assertEquals(44, face.insertItem(0, cobble(64), false).getCount(), "what neither face took comes back");
        assertEquals(20, corner.received, "ten through each of the two faces");
        assertEquals(2, corner.inserts, "one insert at each face");
    }

    @ParameterizedTest
    @MethodSource("beds")
    void itemsDoNotReturnToTheInventoryTheyCameFrom(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.itemLine(ORIGIN, EnumFacing.EAST, 4, RATE);
        ItemBin origin = bed.attach(ORIGIN, EnumFacing.WEST, new ItemBin(64)); // the machine that inserts
        IItemHandler face = bed.face(ORIGIN, EnumFacing.WEST, CapabilityItemHandler.ITEM_HANDLER_CAPABILITY);
        bed.tick();
        assertEquals(10, face.insertItem(0, cobble(10), false).getCount(), "with nowhere else to go, all come back");
        assertEquals(0, origin.received, "and none are put back into the inventory behind the entry face");
        ItemBin far = bed.attach(ORIGIN.east(3), EnumFacing.EAST, new ItemBin(4));
        for (int tick = 0; tick <= 200; tick++) bed.tick();
        assertEquals(6, face.insertItem(0, cobble(10), false).getCount(), "only the other inventory takes");
        assertEquals(4, far.received);
        assertEquals(0, origin.received, "though the inventory behind the entry face is nearer and has room");
    }

    @ParameterizedTest
    @MethodSource("beds")
    void anInventoryPlacedLaterIsFoundWithinTenSeconds(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.itemLine(ORIGIN, EnumFacing.EAST, 6, RATE);
        bed.open(ORIGIN.east(5), EnumFacing.EAST); // an open face with nothing behind it yet
        IItemHandler face = entry(bed);
        bed.tick();
        assertEquals(1, face.insertItem(0, cobble(1), false).getCount(), "nowhere to go yet");
        ItemBin late = new ItemBin(64);
        bed.endpoint(ORIGIN.east(6), late); // placed without touching any pipe
        boolean arrived = false;
        for (int tick = 0; tick <= 200 && !arrived; tick++) {
            bed.tick();
            arrived = face.insertItem(0, cobble(1), false).isEmpty();
        }
        assertTrue(arrived, "the new inventory receives items within 200 ticks");
        assertEquals(1, late.received);
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aBrokenLineStopsDeliveringAtOnce(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.itemLine(ORIGIN, EnumFacing.EAST, 8, RATE);
        ItemBin bin = bed.attach(ORIGIN.east(7), EnumFacing.EAST, new ItemBin(64));
        IItemHandler face = entry(bed);
        bed.tick();
        assertTrue(face.insertItem(0, cobble(1), false).isEmpty());
        bed.breakPipe(ORIGIN.east(4));
        assertEquals(1, face.insertItem(0, cobble(1), false).getCount(), "nothing crosses the gap");
        assertEquals(1, bin.received);
    }
}
