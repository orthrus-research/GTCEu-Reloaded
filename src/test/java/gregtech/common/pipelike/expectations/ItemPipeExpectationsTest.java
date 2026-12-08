package gregtech.common.pipelike.expectations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.Bootstrap;
import gregtech.common.pipelike.expectations.PipeBed.FilterWay;
import gregtech.common.pipelike.expectations.PipeBed.Gate;
import gregtech.common.pipelike.expectations.PipeBed.Sharing;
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

    private static ItemStack dirt(int count) {
        return new ItemStack(Blocks.DIRT, count);
    }

    private static boolean isCobble(ItemStack stack) {
        return stack.getItem() == cobble(1).getItem();
    }

    /**
     * A filter on a face between two pipes looks at what crosses that face in the way it is set to: on the pipe an
     * item is leaving it must look at what goes out, on the pipe an item is entering at what comes in. Set the other
     * way it lets everything by.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void aFilterBetweenTwoPipesStopsWhatItDoesNotAllowOnTheRoutesThroughIt(PipeBeds.Named named) {
        record Case(int pipe, EnumFacing side, FilterWay way, boolean stops) {}
        List<Case> cases = List.of(
                new Case(2, EnumFacing.EAST, FilterWay.OUT_OF_PIPE, true),
                new Case(2, EnumFacing.EAST, FilterWay.BOTH, true),
                new Case(2, EnumFacing.EAST, FilterWay.INTO_PIPE, false),
                new Case(3, EnumFacing.WEST, FilterWay.INTO_PIPE, true),
                new Case(3, EnumFacing.WEST, FilterWay.BOTH, true),
                new Case(3, EnumFacing.WEST, FilterWay.OUT_OF_PIPE, false));
        for (Case filter : cases) {
            PipeBed bed = named.make().get();
            bed.itemLine(ORIGIN, EnumFacing.EAST, 6, RATE);
            ItemBin before = bed.attach(ORIGIN.east(1), EnumFacing.UP, new ItemBin(2));
            ItemBin beyond = bed.attach(ORIGIN.east(5), EnumFacing.EAST, new ItemBin(64));
            bed.itemFilter(ORIGIN.east(filter.pipe), filter.side, filter.way, ItemPipeExpectationsTest::isCobble);
            IItemHandler face = entry(bed);
            bed.tick();
            assertTrue(face.insertItem(0, cobble(10), false).isEmpty(), "what the filter allows passes: " + filter);
            assertEquals(2, before.received);
            assertEquals(8, beyond.received);
            int back = face.insertItem(0, dirt(10), false).getCount();
            assertEquals(4, before.received, "the inventory before the filter takes of anything: " + filter);
            if (filter.stops) {
                assertEquals(8, back, "what the filter does not allow comes back: " + filter);
                assertEquals(8, beyond.received);
            } else {
                assertEquals(0, back, "a filter looking the other way lets everything by: " + filter);
                assertEquals(16, beyond.received);
            }
        }
    }

    /**
     * A line crossed from either end, with one filter in the middle that looks at what leaves its pipe: it stops the
     * items that come to it from its own pipe's side and lets by those that come the other way.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void aFilterOnALineCrossedFromEitherEndLooksAtWhatLeavesItsOwnPipe(PipeBeds.Named named) {
        for (boolean filterLooksEast : new boolean[] {true, false}) {
            PipeBed bed = named.make().get();
            bed.itemLine(ORIGIN, EnumFacing.EAST, 9, RATE);
            ItemBin westBin = bed.attach(ORIGIN, EnumFacing.UP, new ItemBin(1));
            ItemBin eastBin = bed.attach(ORIGIN.east(8), EnumFacing.UP, new ItemBin(1));
            bed.itemFilter(
                    ORIGIN.east(filterLooksEast ? 2 : 6),
                    filterLooksEast ? EnumFacing.EAST : EnumFacing.WEST,
                    FilterWay.OUT_OF_PIPE,
                    ItemPipeExpectationsTest::isCobble);
            IItemHandler west = entry(bed);
            bed.open(ORIGIN.east(8), EnumFacing.EAST);
            IItemHandler east =
                    bed.face(ORIGIN.east(8), EnumFacing.EAST, CapabilityItemHandler.ITEM_HANDLER_CAPABILITY);
            bed.tick();
            for (boolean fromWest : new boolean[] {true, false}) {
                IItemHandler face = fromWest ? west : east;
                ItemBin near = fromWest ? westBin : eastBin;
                ItemBin far = fromWest ? eastBin : westBin;
                long nearHad = near.received;
                long farHad = far.received;
                boolean stopped = fromWest == filterLooksEast;
                String when = (fromWest ? "from the west" : "from the east") + ", the filter looking "
                        + (filterLooksEast ? "east" : "west");
                assertEquals(stopped ? 4 : 3, face.insertItem(0, dirt(5), false).getCount(), "dirt " + when);
                assertEquals(nearHad + 1, near.received, when);
                assertEquals(farHad + (stopped ? 0 : 1), far.received, when);
                assertEquals(3, face.insertItem(0, cobble(5), false).getCount(), "cobble passes " + when);
            }
        }
    }

    /**
     * A filter fitted after items have been passing takes effect with the next insert, on a pipe in the middle of a
     * line as on one that an inventory stands at, and so does taking it off the way it looks.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void aFilterFittedLaterTakesEffectAtOnce(PipeBeds.Named named) {
        for (int onPipe : new int[] {1, 3}) {
            PipeBed bed = named.make().get();
            bed.itemLine(ORIGIN, EnumFacing.EAST, 6, RATE);
            ItemBin beside = bed.attach(ORIGIN.east(1), EnumFacing.UP, new ItemBin(1));
            ItemBin beyond = bed.attach(ORIGIN.east(5), EnumFacing.EAST, new ItemBin(64));
            IItemHandler face = entry(bed);
            bed.tick();
            assertTrue(face.insertItem(0, dirt(5), false).isEmpty());
            assertEquals(4, beyond.received);
            bed.itemFilter(
                    ORIGIN.east(onPipe), EnumFacing.EAST, FilterWay.OUT_OF_PIPE, ItemPipeExpectationsTest::isCobble);
            assertEquals(4, face.insertItem(0, dirt(5), false).getCount(), "stopped by the filter just fitted");
            assertEquals(2, beside.received, "the inventory before it still takes its one");
            assertTrue(face.insertItem(0, cobble(5), false).isEmpty());
            assertEquals(8, beyond.received);
        }
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aClosedShutterBetweenTwoPipesStopsEverythingBeyondItUntilItIsOpened(PipeBeds.Named named) {
        for (int onPipe : new int[] {2, 3}) {
            PipeBed bed = named.make().get();
            bed.itemLine(ORIGIN, EnumFacing.EAST, 6, RATE);
            ItemBin before = bed.attach(ORIGIN.east(1), EnumFacing.UP, new ItemBin(2));
            ItemBin beyond = bed.attach(ORIGIN.east(5), EnumFacing.EAST, new ItemBin(64));
            // on the face of the pipe that items leave, or on the facing one of the pipe they enter
            Gate shutter = bed.shutter(ORIGIN.east(onPipe), onPipe == 2 ? EnumFacing.EAST : EnumFacing.WEST);
            IItemHandler face = entry(bed);
            bed.tick();
            assertTrue(face.insertItem(0, cobble(10), false).isEmpty(), "an open shutter lets items by");
            assertEquals(8, beyond.received);
            shutter.close(true);
            assertEquals(8, face.insertItem(0, cobble(10), false).getCount(), "closed, nothing passes it");
            assertEquals(4, before.received, "the inventory before it is still served");
            assertEquals(8, beyond.received);
            shutter.close(false);
            assertTrue(face.insertItem(0, cobble(10), false).isEmpty(), "opened again, items pass at once");
            assertEquals(16, beyond.received);
        }
    }

    /**
     * An inventory is reached by one route, the least reluctant. What a filter or a closed shutter on that route stops
     * does not take another way round, though one is open.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void whatIsStoppedOnTheRouteToAnInventoryDoesNotGoAnotherWayRound(PipeBeds.Named named) {
        for (boolean byShutter : new boolean[] {true, false}) {
            PipeBed bed = named.make().get();
            // a ring: the short way east along the line, the long way round by the south
            bed.itemLine(ORIGIN, EnumFacing.EAST, 4, RATE);
            bed.itemLine(ORIGIN.south(), EnumFacing.SOUTH, 2, RATE);
            bed.itemLine(ORIGIN.south(2).east(), EnumFacing.EAST, 3, RATE);
            bed.itemPipe(ORIGIN.south().east(3), RATE);
            ItemBin bin = bed.attach(ORIGIN.east(3), EnumFacing.EAST, new ItemBin(64));
            Gate shutter = null;
            if (byShutter) shutter = bed.shutter(ORIGIN.east(1), EnumFacing.EAST);
            else
                bed.itemFilter(
                        ORIGIN.east(1), EnumFacing.EAST, FilterWay.OUT_OF_PIPE, ItemPipeExpectationsTest::isCobble);
            IItemHandler face = entry(bed);
            bed.tick();
            assertTrue(face.insertItem(0, cobble(10), false).isEmpty(), "the short way is open to these");
            if (shutter != null) shutter.close(true);
            assertEquals(10, face.insertItem(0, dirt(10), false).getCount(), "stopped on the short way, none go round");
            assertEquals(10, bin.received);
        }
    }

    /**
     * A face that is closed but has a filter fitted still offers a handler to what stands at it. An item pipe standing
     * there does not use it: items go from pipe to pipe only through faces both pipes have open.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void aPipeDoesNotDeliverIntoAnotherPipesClosedFaceThoughACoverThereOffersAHandler(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        BlockPos second = ORIGIN.east();
        bed.itemLine(ORIGIN, EnumFacing.EAST, 4, RATE);
        ItemBin bin = bed.attach(ORIGIN.east(3), EnumFacing.EAST, new ItemBin(64));
        // a cover on either side of the join: closing the second pipe's face then leaves the first one's open
        bed.itemFilter(ORIGIN, EnumFacing.EAST, FilterWay.BOTH, stack -> true);
        bed.itemFilter(second, EnumFacing.WEST, FilterWay.BOTH, stack -> true);
        IItemHandler face = entry(bed);
        bed.tick();
        assertTrue(face.insertItem(0, cobble(5), false).isEmpty(), "joined, items pass both filters");
        bed.close(second, EnumFacing.WEST);
        assertEquals(5, face.insertItem(0, cobble(5), false).getCount(), "nothing crosses into the closed face");
        // nor once every pipe has looked again at what stands at its open faces
        for (int tick = 0; tick <= 200; tick++) bed.tick();
        assertEquals(5, face.insertItem(0, cobble(5), false).getCount(), "nor ten seconds later");
        assertEquals(5, bin.received);
        IItemHandler covered = bed.face(second, EnumFacing.WEST, CapabilityItemHandler.ITEM_HANDLER_CAPABILITY);
        assertNotNull(covered, "though the covered face offers a handler");
        assertTrue(covered.insertItem(0, cobble(5), false).isEmpty(), "that takes what is put into it");
        assertEquals(10, bin.received);
    }

    /**
     * An inventory may change the network while it is taking items, here by breaking a pipe further along. No item is
     * made or lost, the inventories this side of the gap get theirs in the same insert, and the next insert does not
     * cross. With {@link PipeBed.Revision#CALLS_FOLLOW_CHANGES_MADE_DURING_THEM} a stack going to the first inventory
     * that takes it goes on only where the pipes still lead; the network as it was goes on down the routes it had when
     * the insert began, across the gap. A stack shared evenly goes, on both, to the inventories reached when the
     * insert began.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void anInventoryThatBreaksAPipeWhileTakingItemsNeitherMakesNorLosesAny(PipeBeds.Named named) {
        for (Sharing sharing : Sharing.values()) {
            PipeBed bed = named.make().get();
            boolean atOnce = bed.revisions().contains(PipeBed.Revision.CALLS_FOLLOW_CHANGES_MADE_DURING_THEM);
            bed.itemLine(ORIGIN, EnumFacing.EAST, 8, RATE);
            ItemBin near = bed.attach(ORIGIN.east(1), EnumFacing.UP, new ItemBin(2));
            ItemBin middle = bed.attach(ORIGIN.east(3), EnumFacing.UP, new ItemBin(2));
            ItemBin far = bed.attach(ORIGIN.east(7), EnumFacing.EAST, new ItemBin(64));
            near.whenTaking = () -> {
                if (bed.intact(ORIGIN.east(5))) bed.breakPipe(ORIGIN.east(5));
            };
            bed.conveyor(ORIGIN, EnumFacing.WEST, sharing);
            IItemHandler face = entry(bed);
            bed.tick();
            int back = face.insertItem(0, cobble(12), false).getCount();
            assertEquals(12, near.received + middle.received + far.received + back, "none made or lost: " + sharing);
            assertEquals(2, near.received, "the nearest takes its share: " + sharing);
            assertEquals(2, middle.received, "and the next this side of the gap, in the same insert: " + sharing);
            long acrossTheGap = switch (sharing) {
                case FIRST_THAT_TAKES -> atOnce ? 0 : 8;
                case EVENLY_EACH_TIME -> 8;
                case EVENLY_OVER_TIME -> 4;
            };
            assertEquals(acrossTheGap, far.received, "what went on beyond the pipe broken meanwhile: " + sharing);
            back += face.insertItem(0, cobble(12), false).getCount();
            assertEquals(acrossTheGap, far.received, "nothing crosses the gap on the next insert: " + sharing);
            assertEquals(24, near.received + middle.received + far.received + back, "none made or lost: " + sharing);
        }
    }

    /**
     * A pipe takes nothing in through a face that is blocked, from a pipe or from a machine. Items still leave it by
     * that face, to a pipe as to an inventory, so a blocked face makes a line one-way.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void aPipeTakesNothingInThroughABlockedFaceButItemsLeaveByIt(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.itemLine(ORIGIN, EnumFacing.EAST, 6, RATE);
        ItemBin westEnd = bed.attach(ORIGIN, EnumFacing.UP, new ItemBin(3));
        ItemBin beforeIt = bed.attach(ORIGIN.east(2), EnumFacing.UP, new ItemBin(2));
        ItemBin eastEnd = bed.attach(ORIGIN.east(5), EnumFacing.UP, new ItemBin(3));
        bed.block(ORIGIN.east(3), EnumFacing.WEST);
        IItemHandler west = entry(bed);
        bed.open(ORIGIN.east(5), EnumFacing.EAST);
        IItemHandler east = bed.face(ORIGIN.east(5), EnumFacing.EAST, CapabilityItemHandler.ITEM_HANDLER_CAPABILITY);
        bed.tick();
        // going east: the inventories this side of the blocked face take, and nothing passes it
        assertEquals(5, west.insertItem(0, cobble(10), false).getCount(), "the rest finds no way on and comes back");
        assertEquals(List.of(3L, 2L, 0L), List.of(westEnd.received, beforeIt.received, eastEnd.received));
        // going west: the same face is left by, and the line carries
        assertEquals(12, east.insertItem(0, cobble(20), false).getCount());
        assertEquals(
                List.of(6L, 4L, 3L),
                List.of(westEnd.received, beforeIt.received, eastEnd.received),
                "items come out through the blocked face to the inventories beyond");
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aBlockedFaceTakesNothingFromAMachineButStillDeliversToAnInventory(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.itemLine(ORIGIN, EnumFacing.EAST, 4, RATE);
        ItemBin bin = bed.attach(ORIGIN.east(3), EnumFacing.EAST, new ItemBin(64));
        bed.block(ORIGIN.east(3), EnumFacing.EAST);
        IItemHandler face = entry(bed);
        bed.tick();
        assertTrue(face.insertItem(0, cobble(5), false).isEmpty(), "an inventory at a blocked face is delivered to");
        assertEquals(5, bin.received);
        bed.block(ORIGIN, EnumFacing.WEST);
        assertEquals(5, face.insertItem(0, cobble(5), false).getCount(), "a blocked face takes nothing put into it");
        assertEquals(5, bin.received);
    }

    /** Paint is for telling pipes apart: pipes painted different colours carry items to one another. */
    @ParameterizedTest
    @MethodSource("beds")
    void pipesPaintedDifferentColoursStillCarryItemsToOneAnother(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.itemLine(ORIGIN, EnumFacing.EAST, 6, RATE);
        ItemBin bin = bed.attach(ORIGIN.east(5), EnumFacing.EAST, new ItemBin(64));
        IItemHandler face = entry(bed);
        bed.tick();
        bed.paint(ORIGIN.east(2), 0xFF0000);
        bed.paint(ORIGIN.east(3), 0x0000FF);
        assertTrue(face.insertItem(0, cobble(5), false).isEmpty());
        assertEquals(5, bin.received);
        for (int tick = 0; tick <= 200; tick++) bed.tick();
        assertTrue(face.insertItem(0, cobble(5), false).isEmpty(), "and ten seconds later");
        assertEquals(10, bin.received);
    }

    /**
     * In a ring an inventory can be reached two ways round. With {@link PipeBed.Revision#LEAST_COST_ROUTES} the way
     * taken is the least reluctant one, however many pipes it crosses, and the inventory is served in the order of that
     * reluctance. The network as it was takes the way with the fewest pipes and counts its reluctance, so an inventory
     * two pipes away past a restrictive pipe comes after one that the long way round would have put it before.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void inARingTheWayRoundToAnInventoryIsTheLeastReluctantOne(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        boolean leastCost = bed.revisions().contains(PipeBed.Revision.LEAST_COST_ROUTES);
        // the short way east crosses a restrictive pipe; the long way round by the south is seven ordinary pipes
        bed.itemPipe(ORIGIN, RATE);
        bed.itemPipe(ORIGIN.east(), RATE, 100);
        bed.itemPipe(ORIGIN.east(2), RATE);
        bed.itemLine(ORIGIN.south(), EnumFacing.SOUTH, 2, RATE);
        bed.itemLine(ORIGIN.south(2).east(), EnumFacing.EAST, 2, RATE);
        bed.itemPipe(ORIGIN.south().east(2), RATE);
        ItemBin onTheRing = bed.attach(ORIGIN.east(2), EnumFacing.EAST, new ItemBin(4));
        // and an inventory off the ring whose reluctance lies between the two ways round
        bed.itemPipe(ORIGIN.up(), RATE, 20);
        ItemBin offTheRing = bed.attach(ORIGIN.up(), EnumFacing.UP, new ItemBin(64));
        IItemHandler face = entry(bed);
        bed.tick();
        assertTrue(face.insertItem(0, cobble(10), false).isEmpty());
        if (leastCost) {
            assertEquals(4, onTheRing.received, "seven the long way round comes before twenty-one");
            assertEquals(6, offTheRing.received);
        } else {
            assertEquals(0, onTheRing.received, "a hundred and two the short way comes after twenty-one");
            assertEquals(10, offTheRing.received);
        }
    }

    /**
     * Two inventories as reluctant to reach as each other, one down a branch to the west and one down a branch to the
     * north, and the first that takes is served first. Whichever was built first, it is the same one every time. With
     * {@link PipeBed.Revision#LEAST_COST_ROUTES} it is the one whose pipe stands at the lesser position, here the west
     * one; the network as it was serves the one its walk meets first, here the north one.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void ofTwoInventoriesEquallyNearTheSameOneIsServedFirstEveryTime(PipeBeds.Named named) {
        for (boolean northBuiltFirst : new boolean[] {false, true}) {
            PipeBed bed = named.make().get();
            boolean leastCost = bed.revisions().contains(PipeBed.Revision.LEAST_COST_ROUTES);
            BlockPos centre = ORIGIN.add(2, 0, 2);
            bed.itemPipe(centre, RATE);
            ItemBin west = new ItemBin(64);
            ItemBin north = new ItemBin(64);
            for (boolean northNow : new boolean[] {northBuiltFirst, !northBuiltFirst}) {
                EnumFacing way = northNow ? EnumFacing.NORTH : EnumFacing.WEST;
                bed.itemLine(centre.offset(way), way, 2, RATE);
                bed.attach(centre.offset(way, 2), EnumFacing.UP, northNow ? north : west);
            }
            bed.open(centre, EnumFacing.DOWN);
            IItemHandler face = bed.face(centre, EnumFacing.DOWN, CapabilityItemHandler.ITEM_HANDLER_CAPABILITY);
            for (int tick = 0; tick < 5; tick++) {
                bed.tick();
                assertTrue(face.insertItem(0, cobble(2), false).isEmpty());
            }
            assertEquals(leastCost ? 10 : 0, west.received, "north built first: " + northBuiltFirst);
            assertEquals(leastCost ? 0 : 10, north.received, "north built first: " + northBuiltFirst);
        }
    }

    /** With a conveyor that shares evenly, every inventory gets the same of each insert, the nearest the odd ones. */
    @ParameterizedTest
    @MethodSource("beds")
    void aConveyorSharingEvenlyEachTimeGivesEveryInventoryTheSameOfEachInsert(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.itemLine(ORIGIN, EnumFacing.EAST, 8, RATE);
        ItemBin near = bed.attach(ORIGIN.east(1), EnumFacing.UP, new ItemBin(64));
        ItemBin middle = bed.attach(ORIGIN.east(4), EnumFacing.UP, new ItemBin(64));
        ItemBin far = bed.attach(ORIGIN.east(7), EnumFacing.EAST, new ItemBin(64));
        bed.conveyor(ORIGIN, EnumFacing.WEST, Sharing.EVENLY_EACH_TIME);
        IItemHandler face = entry(bed);
        bed.tick();
        assertTrue(face.insertItem(0, cobble(9), false).isEmpty());
        assertEquals(List.of(3L, 3L, 3L), List.of(near.received, middle.received, far.received));
        assertTrue(face.insertItem(0, cobble(10), false).isEmpty());
        assertEquals(
                List.of(7L, 6L, 6L),
                List.of(near.received, middle.received, far.received),
                "the one item over goes to the nearest");
        for (int i = 0; i < 3; i++)
            assertTrue(face.insertItem(0, cobble(1), false).isEmpty());
        assertEquals(
                List.of(10L, 6L, 6L),
                List.of(near.received, middle.received, far.received),
                "single items all go to the nearest: nothing is remembered between inserts");
    }

    /**
     * What an inventory does not take of its share is shared among the others in a second round, and what that round
     * leaves over is not offered again.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void whatOneInventoryRefusesOfAnEvenShareIsOfferedToTheOthersOnce(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.itemLine(ORIGIN, EnumFacing.EAST, 8, RATE);
        ItemBin near = bed.attach(ORIGIN.east(1), EnumFacing.UP, new ItemBin(1));
        ItemBin middle = bed.attach(ORIGIN.east(4), EnumFacing.UP, new ItemBin(64));
        ItemBin far = bed.attach(ORIGIN.east(7), EnumFacing.EAST, new ItemBin(64));
        bed.conveyor(ORIGIN, EnumFacing.WEST, Sharing.EVENLY_EACH_TIME);
        IItemHandler face = entry(bed);
        bed.tick();
        assertEquals(1, face.insertItem(0, cobble(12), false).getCount(), "what is left after two rounds comes back");
        assertEquals(
                List.of(1L, 5L, 5L),
                List.of(near.received, middle.received, far.received),
                "four each, then of the three the nearest refused one each to the other two");
    }

    /**
     * Sharing evenly over time remembers what each inventory has had from this entry, so single items go round the
     * inventories in turn where sharing each insert evenly gives them all to the nearest.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void aConveyorSharingEvenlyOverTimeEvensOutWhatEveryInventoryHasHad(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.itemLine(ORIGIN, EnumFacing.EAST, 8, RATE);
        ItemBin near = bed.attach(ORIGIN.east(1), EnumFacing.UP, new ItemBin(64));
        ItemBin middle = bed.attach(ORIGIN.east(4), EnumFacing.UP, new ItemBin(64));
        ItemBin far = bed.attach(ORIGIN.east(7), EnumFacing.EAST, new ItemBin(64));
        bed.conveyor(ORIGIN, EnumFacing.WEST, Sharing.EVENLY_OVER_TIME);
        IItemHandler face = entry(bed);
        bed.tick();
        for (int i = 0; i < 3; i++)
            assertTrue(face.insertItem(0, cobble(1), false).isEmpty());
        assertEquals(List.of(1L, 1L, 1L), List.of(near.received, middle.received, far.received));
        assertTrue(face.insertItem(0, cobble(4), false).isEmpty());
        assertTrue(face.insertItem(0, cobble(2), false).isEmpty());
        assertEquals(
                List.of(3L, 3L, 3L),
                List.of(near.received, middle.received, far.received),
                "an insert that does not divide is made up for by the next");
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
