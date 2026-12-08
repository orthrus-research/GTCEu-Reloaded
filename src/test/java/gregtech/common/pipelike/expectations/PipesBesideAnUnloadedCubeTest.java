package gregtech.common.pipelike.expectations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.api.capability.GregtechCapabilities;
import gregtech.api.capability.IEnergyContainer;
import gregtech.api.metatileentity.LoadedBorders;
import gregtech.api.pipenet.tile.TileEntityPipeBase;
import gregtech.common.pipelike.expectations.PipeProbes.EnergyLoad;
import gregtech.common.pipelike.expectations.PipeProbes.FluidFeed;
import gregtech.common.pipelike.expectations.PipeProbes.FluidTap;
import gregtech.common.pipelike.expectations.PipeProbes.ItemBin;
import java.util.List;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Pipes beside a part of the world that unloads and loads again while they stay loaded. A cubic world loads and
 * unloads in cubes of sixteen blocks a side, so the part beside a pipe may be above or below it as well as at its
 * side. The tiles that load are other objects than those that unloaded, nothing was invalidated in between, and no
 * block beside the cube was told: the tiles around it hear of the cube itself.
 */
class PipesBesideAnUnloadedCubeTest {

    private static final int LENGTH = 6;
    /** The first pipe of the half that unloads; the pipe before it stays loaded. */
    private static final int BORDER = 3;

    private static final long VOLTAGE = 32;

    private CurrentPipeBed bed;
    private FluidFeed feed;
    private FluidTap tap;
    private BlockPos origin;
    private EnumFacing direction;

    /**
     * Where a line of {@code before} pipes that runs this way starts for the next block along it to be the first of
     * another cube, the border between the two at this coordinate: a cube's blocks run from a multiple of sixteen
     * to fifteen past it.
     */
    private static BlockPos startFor(EnumFacing direction, int border, int before) {
        boolean rising = direction.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE;
        int last = rising ? border - 1 : border;
        int start = last - (before - 1) * direction.getAxisDirection().getOffset();
        return switch (direction.getAxis()) {
            case X -> new BlockPos(start, 69, 5);
            case Y -> new BlockPos(5, start, 5);
            case Z -> new BlockPos(5, 69, start);
        };
    }

    @BeforeEach
    void line() {
        line(EnumFacing.EAST, 16);
    }

    /** A line of fluid pipes with a feed before it and a tap after it, half of it in each of two cubes. */
    private void line(EnumFacing direction, int border) {
        this.direction = direction;
        this.origin = startFor(direction, border, BORDER);
        bed = new CurrentPipeBed();
        bed.fluidLine(origin, direction, LENGTH, 1);
        feed = bed.attach(origin, direction.getOpposite(), new FluidFeed(direction, FluidRegistry.WATER, 50, false));
        tap = bed.attach(at(LENGTH - 1), direction, new FluidTap(Integer.MAX_VALUE, null));
    }

    private BlockPos at(int along) {
        return origin.offset(direction, along);
    }

    private CurrentPipeBed.Reload unloadTheFarHalf() {
        return bed.unload(at(BORDER));
    }

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) bed.tick();
    }

    private String where() {
        return "running " + direction + " from " + origin;
    }

    /** Runs a check on a line each of the six ways across a border, and across the one where coordinates turn negative. */
    private void eachWayAcrossABorder(Runnable check) {
        for (EnumFacing way : EnumFacing.VALUES) {
            for (int border : new int[] {16, 0, -32}) {
                line(way, border);
                check.run();
            }
        }
    }

    @Test
    void aPipeLooksAtThePipeThatLoadedBesideItAndNotAtTheOneThatUnloaded() {
        for (boolean toldFirst : new boolean[] {false, true}) {
            eachWayAcrossABorder(() -> {
                run(100);
                TileEntityPipeBase<?, ?> stays = bed.pipeAt(at(BORDER - 1));
                TileEntityPipeBase<?, ?> before = bed.pipeAt(at(BORDER));
                assertSame(before, stays.getNeighbor(direction), where());

                CurrentPipeBed.Reload load = unloadTheFarHalf();
                assertNull(stays.getNeighbor(direction), "nothing stands there while it is unloaded, " + where());
                if (toldFirst) load.toldFirst();
                load.run();
                assertNotSame(before, bed.pipeAt(at(BORDER)), where());
                assertSame(bed.pipeAt(at(BORDER)), stays.getNeighbor(direction), where());
            });
        }
    }

    @Test
    void aPipeThatDidNotLookWhileItsNeighbourWasUnloadedLooksAtTheOneThatLoaded() {
        eachWayAcrossABorder(() -> {
            run(100);
            TileEntityPipeBase<?, ?> stays = bed.pipeAt(at(BORDER - 1));
            TileEntityPipeBase<?, ?> before = bed.pipeAt(at(BORDER));
            assertSame(before, stays.getNeighbor(direction), where());

            unloadTheFarHalf().run();
            assertNotSame(before, bed.pipeAt(at(BORDER)), where());
            assertSame(bed.pipeAt(at(BORDER)), stays.getNeighbor(direction), where());
        });
    }

    @Test
    void aPipeAsksTheWorldNothingForANeighbourItHasFound() {
        eachWayAcrossABorder(() -> {
            run(100);
            TileEntityPipeBase<?, ?> stays = bed.pipeAt(at(BORDER - 1));
            TileEntityPipeBase<?, ?> beside = bed.pipeAt(at(BORDER));
            assertSame(beside, stays.getNeighbor(direction), where());
            long queries = bed.worldQueries();
            for (int i = 0; i < 5; i++) assertSame(beside, stays.getNeighbor(direction), where());
            assertEquals(
                    queries, bed.worldQueries(), "a neighbour across a border costs no more to find again, " + where());
        });
    }

    @Test
    void aPipeKeepsThePipeOfACubeTheGameKeptOnceThatCubeIsBack() {
        run(100);
        TileEntityPipeBase<?, ?> stays = bed.pipeAt(at(BORDER - 1));
        TileEntityPipeBase<?, ?> kept = bed.pipeAt(at(BORDER));
        assertSame(kept, stays.getNeighbor(direction));

        CurrentPipeBed.Reload back = unloadTheFarHalf().kept();
        assertNull(stays.getNeighbor(direction), "nothing stands there while it is unloaded");
        back.run();
        assertSame(kept, stays.getNeighbor(direction));
        long queries = bed.worldQueries();
        for (int i = 0; i < 5; i++) assertSame(kept, stays.getNeighbor(direction));
        assertEquals(
                queries, bed.worldQueries(), "it holds on to the pipe it found and does not ask the world each time");

        long before = tap.received;
        run(400);
        assertTrue(tap.received > before + 1000, "fluid arrives again");
        assertEquals(feed.pushed, tap.received + bed.fluidHeld(), "none is lost");
    }

    @Test
    void fluidCrossesTheBorderAgainAndNoneIsLostWhenTheFarSideLoads() {
        for (EnumFacing way : new EnumFacing[] {EnumFacing.EAST, EnumFacing.UP, EnumFacing.DOWN}) {
            for (int ticksUnloaded : new int[] {0, 1, 100}) {
                line(way, 16);
                run(200);
                assertTrue(tap.received > 0);

                Runnable load = unloadTheFarHalf();
                run(ticksUnloaded);
                long whileUnloaded = tap.received;
                load.run();
                run(400);

                String when = "after " + ticksUnloaded + " ticks unloaded, " + where();
                assertTrue(tap.received > whileUnloaded + 1000, "fluid arrives again " + when);
                assertEquals(feed.pushed, tap.received + bed.fluidHeld(), "none is lost " + when);
            }
        }
    }

    /** A line that ends at a border, with whatever it hands to alone in the cube beyond. */
    private BlockPos lineUpToABorder(EnumFacing way, Runnable pipes) {
        direction = way;
        origin = startFor(way, 16, LENGTH);
        bed = new CurrentPipeBed();
        pipes.run();
        return at(LENGTH);
    }

    @Test
    void aFluidPipeHandsToTheTileThatLoadedBeyondTheBorderAndNotToTheOneThatUnloaded() {
        for (EnumFacing way : EnumFacing.VALUES) {
            BlockPos beyond = lineUpToABorder(way, () -> bed.fluidLine(origin, direction, LENGTH, 1));
            feed = bed.attach(origin, way.getOpposite(), new FluidFeed(way, FluidRegistry.WATER, 50, false));
            FluidTap old = bed.attach(at(LENGTH - 1), way, new FluidTap(Integer.MAX_VALUE, null));
            run(200);
            assertTrue(old.received > 0, where());
            TileEntityPipeBase<?, ?> last = bed.pipeAt(at(LENGTH - 1));
            assertSame(old, last.getNeighbor(way), where());

            CurrentPipeBed.Reload load = bed.unload(beyond);
            long whenUnloaded = old.received;
            assertNull(last.getNeighbor(way), "nothing stands there while it is unloaded, " + where());
            run(100);
            assertEquals(whenUnloaded, old.received, "a tile that unloaded is handed nothing, " + where());
            assertEquals(feed.pushed, old.received + bed.fluidHeld(), "what it would have got waits in the pipes");

            FluidTap loaded = new FluidTap(Integer.MAX_VALUE, null);
            load.replacing(beyond, loaded).run();
            assertSame(loaded, last.getNeighbor(way), where());
            run(200);
            assertTrue(loaded.received > 1000, "the tile that loaded is handed fluid, " + where());
            assertEquals(whenUnloaded, old.received, "and the one that unloaded still nothing, " + where());
            assertEquals(feed.pushed, old.received + loaded.received + bed.fluidHeld(), "none is lost, " + where());
        }
    }

    @Test
    void aCableEndsNoRouteAtAMachineThatUnloadedAndEndsOneAtOnceAtTheMachineThatLoaded() {
        for (EnumFacing way : EnumFacing.VALUES) {
            BlockPos beyond = lineUpToABorder(way, () -> bed.cableLine(origin, direction, LENGTH, VOLTAGE, 4, 0));
            EnergyLoad old = bed.attach(at(LENGTH - 1), way, new EnergyLoad(VOLTAGE, 1));
            bed.open(origin, way.getOpposite());
            IEnergyContainer face =
                    bed.face(origin, way.getOpposite(), GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER);
            bed.tick();
            assertEquals(1, face.acceptEnergyFromNetwork(way.getOpposite(), VOLTAGE, 1), where());
            assertEquals(1, old.packets, where());

            TileEntityPipeBase<?, ?> last = bed.pipeAt(at(LENGTH - 1));
            assertEquals(1 << way.getIndex(), last.graphNode().endpoints(), where());
            CurrentPipeBed.Reload load = bed.unload(beyond);
            assertEquals(0, last.graphNode().endpoints(), "no route ends there from the moment it unloads, " + where());
            assertEquals(0, face.acceptEnergyFromNetwork(way.getOpposite(), VOLTAGE, 1), "in the tick it unloads");
            run(5);
            assertEquals(0, face.acceptEnergyFromNetwork(way.getOpposite(), VOLTAGE, 1), "and after, " + where());
            assertEquals(1, old.packets, "a machine that unloaded is sent nothing, " + where());

            EnergyLoad loaded = new EnergyLoad(VOLTAGE, 1);
            load.replacing(beyond, loaded).run();
            assertEquals(1 << way.getIndex(), last.graphNode().endpoints(), "one ends there again, " + where());
            assertEquals(1, face.acceptEnergyFromNetwork(way.getOpposite(), VOLTAGE, 1), "in the tick it loads");
            assertEquals(1, loaded.packets, "the machine that loaded is sent the packet, " + where());
            assertEquals(1, old.packets, where());
        }
    }

    @Test
    void anItemPipeEndsNoRouteAtAnInventoryThatUnloadedAndEndsOneAtOnceAtTheInventoryThatLoaded() {
        for (EnumFacing way : EnumFacing.VALUES) {
            BlockPos beyond = lineUpToABorder(way, () -> bed.itemLine(origin, direction, LENGTH, 4));
            ItemBin old = bed.attach(at(LENGTH - 1), way, new ItemBin(64));
            bed.open(origin, way.getOpposite());
            IItemHandler face = bed.face(origin, way.getOpposite(), CapabilityItemHandler.ITEM_HANDLER_CAPABILITY);
            bed.tick();
            assertTrue(
                    face.insertItem(0, new ItemStack(Blocks.COBBLESTONE, 10), false)
                            .isEmpty(),
                    where());
            assertEquals(10, old.received, where());

            CurrentPipeBed.Reload load = bed.unload(beyond);
            ItemStack back = face.insertItem(0, new ItemStack(Blocks.COBBLESTONE, 10), false);
            assertEquals(10, back.getCount(), "every item comes back in the tick it unloads, " + where());
            run(5);
            back = face.insertItem(0, new ItemStack(Blocks.COBBLESTONE, 10), false);
            assertEquals(10, back.getCount(), "and after, " + where());
            assertEquals(10, old.received, "an inventory that unloaded is handed nothing, " + where());

            ItemBin loaded = new ItemBin(64);
            load.replacing(beyond, loaded).run();
            assertTrue(
                    face.insertItem(0, new ItemStack(Blocks.COBBLESTONE, 10), false)
                            .isEmpty(),
                    where());
            assertEquals(10, loaded.received, "the inventory that loaded is handed the items, " + where());
            assertEquals(10, old.received, where());
        }
    }

    @Test
    void aColumnThatLoadsOrUnloadsIsToldToTheTilesAtItsSidesAndNotToThoseAboveOrBelow() {
        for (EnumFacing way : EnumFacing.VALUES) {
            line(way, 16);
            run(20);
            TileEntityPipeBase<?, ?> stays = bed.pipeAt(at(BORDER - 1));
            BlockPos beside = at(BORDER);
            assertSame(bed.pipeAt(beside), stays.getNeighbor(way));
            long queries = bed.worldQueries();
            List<TileEntity> tiles = List.of(stays);
            LoadedBorders.columnChanged(
                    (x, z) -> x == stays.getPos().getX() >> 4
                                    && z == stays.getPos().getZ() >> 4
                            ? tiles
                            : null,
                    beside.getX() >> 4,
                    beside.getZ() >> 4,
                    false);
            assertSame(bed.pipeAt(beside), stays.getNeighbor(way));
            boolean askedAgain = bed.worldQueries() > queries;
            assertEquals(way.getAxis().isHorizontal(), askedAgain, "what a pipe kept is let go at a side face, " + way);
        }
    }

    @Test
    void aFaceLooksOutOfItsCubeOnTheCubesLastBlockThatWay() {
        for (int at : new int[] {-32, -17, -16, -1, 0, 15, 16, 31}) {
            boolean low = (at & 15) == 0;
            boolean high = (at & 15) == 15;
            assertEquals(low, LoadedBorders.looksOut(new BlockPos(at, 5, 5), EnumFacing.WEST), "west at " + at);
            assertEquals(high, LoadedBorders.looksOut(new BlockPos(at, 5, 5), EnumFacing.EAST), "east at " + at);
            assertEquals(low, LoadedBorders.looksOut(new BlockPos(5, at, 5), EnumFacing.DOWN), "down at " + at);
            assertEquals(high, LoadedBorders.looksOut(new BlockPos(5, at, 5), EnumFacing.UP), "up at " + at);
            assertEquals(low, LoadedBorders.looksOut(new BlockPos(5, 5, at), EnumFacing.NORTH), "north at " + at);
            assertEquals(high, LoadedBorders.looksOut(new BlockPos(5, 5, at), EnumFacing.SOUTH), "south at " + at);
            assertFalse(LoadedBorders.looksOut(new BlockPos(5, 5, at), EnumFacing.UP), "up from the middle");
        }
    }
}
