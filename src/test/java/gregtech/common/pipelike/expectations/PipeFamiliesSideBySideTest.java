package gregtech.common.pipelike.expectations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.gtaddon.pipes.BlockRoutedFluidPipe;
import com.example.gtaddon.pipes.RoutedFluidPipeType;
import com.example.gtaddon.pipes.TileRoutedFluidPipe;
import gregtech.api.pipenet.block.ItemBlockPipe;
import gregtech.api.pipenet.engine.PipeNode;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.api.pipenet.tile.TileEntityPipeBase;
import gregtech.api.unification.material.Material;
import gregtech.api.unification.material.Materials;
import gregtech.api.unification.material.properties.FluidPipeProperties;
import gregtech.common.pipelike.expectations.PipeProbes.FluidFeed;
import gregtech.common.pipelike.expectations.PipeProbes.FluidTap;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Pipes of two families side by side. Which of them open their faces to each other, and that a family another mod
 * brings, built on nothing but what an addon can reach, finds its routes through its own graph and is to a tanked
 * fluid pipe what a tank is. The family here holds no fluid: what is offered to one of its pipes goes straight to
 * the nearest tank its network reaches.
 */
class PipeFamiliesSideBySideTest {

    private static final BlockPos ORIGIN = new BlockPos(0, 64, 0);
    /** What a routed pipe of each material lets through in a tick, on average over its window of twenty. */
    private static final int COPPER_RATING = 10;

    private static final int TIN_RATING = 4;
    private static final int WINDOW = 20;

    private static BlockRoutedFluidPipe routedBlock;

    private CurrentPipeBed bed;

    @BeforeEach
    void makeBed() {
        bed = new CurrentPipeBed();
        if (routedBlock == null) {
            BlockRoutedFluidPipe made =
                    new BlockRoutedFluidPipe(RoutedFluidPipeType.NORMAL, Materials.Copper.getRegistry());
            made.setRegistryName("gregtech", "pipe_bed_routed_fluid");
            made.addPipeMaterial(
                    Materials.Copper, new FluidPipeProperties(2000, COPPER_RATING, true, true, true, true));
            // tin is the lesser pipe: it passes less, and lava is too hot for it
            made.addPipeMaterial(Materials.Tin, new FluidPipeProperties(1000, TIN_RATING, true, true, true, true));
            routedBlock = made;
        }
    }

    private static BlockPos at(int east) {
        return ORIGIN.east(east);
    }

    /** Stands a routed pipe with every face shut. */
    private TileRoutedFluidPipe stand(BlockPos pos, Material material) {
        return stand(pos, material, new TileRoutedFluidPipe());
    }

    private TileRoutedFluidPipe stand(BlockPos pos, Material material, TileRoutedFluidPipe pipe) {
        bed.stand(pos, pipe, routedBlock.getDefaultState());
        pipe.setPipeData(routedBlock, RoutedFluidPipeType.NORMAL, material);
        return pipe;
    }

    /** Places a routed pipe as a player does who clicks the face {@code clicked} of the block beside it. */
    private TileRoutedFluidPipe place(BlockPos pos, Material material, EnumFacing clicked) {
        TileRoutedFluidPipe pipe = stand(pos, material);
        ItemBlockPipe.openFacesOfPlacedPipe(pipe, clicked);
        return pipe;
    }

    /** A line of routed pipes eastwards from the origin, each placed against the one before. */
    private TileRoutedFluidPipe[] routedLine(Material... materials) {
        TileRoutedFluidPipe[] line = new TileRoutedFluidPipe[materials.length];
        for (int i = 0; i < line.length; i++) line[i] = place(at(i), materials[i], EnumFacing.EAST);
        return line;
    }

    private static Material[] copper(int count) {
        Material[] materials = new Material[count];
        java.util.Arrays.fill(materials, Materials.Copper);
        return materials;
    }

    /** Offers fluid to a pipe as whatever stands at {@code face} would, or from nowhere for a null face. */
    private static int offer(TileEntityPipeBase<?, ?> pipe, EnumFacing face, Fluid fluid, int amount, boolean really) {
        IFluidHandler handler = pipe.getCapabilityInternal(CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY, face);
        assertNotNull(handler, "a fluid handler at " + face);
        return handler.fill(new FluidStack(fluid, amount), really);
    }

    private static boolean endsAt(TileEntityPipeBase<?, ?> pipe, EnumFacing face) {
        PipeNode node = pipe.graphNode();
        return node != null && (node.endpoints() & (1 << face.getIndex())) != 0;
    }

    private void run(int ticks) {
        for (int i = 0; i < ticks; i++) bed.tick();
    }

    @Test
    void pipesThatCarryDifferentThingsStayShutToEachOther() {
        bed.cable(at(0), 32, 1, 0);
        bed.fluidPipe(at(1), 1);
        bed.itemPipe(at(2), 1f);
        stand(at(3), Materials.Copper);
        bed.cable(at(4), 32, 1, 0);
        for (int west = 0; west < 4; west++) {
            TileEntityPipeBase<?, ?> one = bed.pipeAt(at(west));
            TileEntityPipeBase<?, ?> other = bed.pipeAt(at(west + 1));
            String pair =
                    one.getClass().getSimpleName() + " and " + other.getClass().getSimpleName();
            assertFalse(IPipeTile.sameFamily(one, other), pair);
            // a wrench on either face, and a pipe placed against either
            one.setConnection(EnumFacing.EAST, true, false);
            other.setConnection(EnumFacing.WEST, true, false);
            ItemBlockPipe.openFacesOfPlacedPipe(one, EnumFacing.WEST);
            ItemBlockPipe.openFacesOfPlacedPipe(other, EnumFacing.EAST);
            assertFalse(one.isConnected(EnumFacing.EAST), pair);
            assertFalse(other.isConnected(EnumFacing.WEST), pair);
        }
    }

    @Test
    void bothPipesAreAskedBeforeEitherOpens() {
        bed.fluidPipe(at(1), 1);
        TileRoutedFluidPipe choosy = stand(at(0), Materials.Copper, new TileRoutedFluidPipe() {

            @Override
            public boolean joinsOtherFamily(EnumFacing side, IPipeTile<?, ?> other) {
                return false;
            }
        });
        TileEntityPipeBase<?, ?> tanked = bed.pipeAt(at(1));
        choosy.setConnection(EnumFacing.EAST, true, false);
        tanked.setConnection(EnumFacing.WEST, true, false);
        ItemBlockPipe.openFacesOfPlacedPipe(tanked, EnumFacing.EAST);
        assertFalse(choosy.isConnected(EnumFacing.EAST));
        assertFalse(tanked.isConnected(EnumFacing.WEST));
    }

    @Test
    void aRoutedPipePlacedAgainstATankedPipeFillsItAtOnce() {
        bed.fluidPipe(at(1), 1);
        TileRoutedFluidPipe routed = place(at(0), Materials.Copper, EnumFacing.WEST);
        assertTrue(routed.isConnected(EnumFacing.EAST));
        assertTrue(bed.pipeAt(at(1)).isConnected(EnumFacing.WEST));
        assertTrue(endsAt(routed, EnumFacing.EAST), "the tanked pipe is where a route ends");
        assertEquals(7, offer(routed, null, FluidRegistry.WATER, 7, true));
        assertEquals(7, bed.fluidHeld());
    }

    @Test
    void aTankedPipePlacedAgainstARoutedPipeIsFilledAtOnce() {
        TileRoutedFluidPipe routed = place(at(0), Materials.Copper, EnumFacing.UP);
        bed.fluidPipe(at(1), 1);
        ItemBlockPipe.openFacesOfPlacedPipe(bed.pipeAt(at(1)), EnumFacing.EAST);
        assertTrue(routed.isConnected(EnumFacing.EAST));
        assertTrue(bed.pipeAt(at(1)).isConnected(EnumFacing.WEST));
        assertTrue(endsAt(routed, EnumFacing.EAST), "the tanked pipe is where a route ends");
        assertEquals(7, offer(routed, null, FluidRegistry.WATER, 7, true));
        assertEquals(7, bed.fluidHeld());
    }

    @Test
    void aFaceShutOrOpenedFromEitherSideTakesEffectOnBothAtOnce() {
        bed.fluidPipe(at(1), 1);
        TileRoutedFluidPipe routed = place(at(0), Materials.Copper, EnumFacing.WEST);
        TileEntityPipeBase<?, ?> tanked = bed.pipeAt(at(1));
        for (boolean routedShuts : new boolean[] {true, false}) {
            for (boolean routedOpens : new boolean[] {true, false}) {
                String how = (routedShuts ? "routed" : "tanked") + " shuts, " + (routedOpens ? "routed" : "tanked")
                        + " opens";
                if (routedShuts) routed.setConnection(EnumFacing.EAST, false, false);
                else tanked.setConnection(EnumFacing.WEST, false, false);
                assertFalse(routed.isConnected(EnumFacing.EAST), how);
                assertFalse(tanked.isConnected(EnumFacing.WEST), how);
                assertFalse(endsAt(routed, EnumFacing.EAST), how);
                assertEquals(0, offer(routed, null, FluidRegistry.WATER, 3, true), how);

                if (routedOpens) routed.setConnection(EnumFacing.EAST, true, false);
                else tanked.setConnection(EnumFacing.WEST, true, false);
                assertTrue(routed.isConnected(EnumFacing.EAST), how);
                assertTrue(tanked.isConnected(EnumFacing.WEST), how);
                assertTrue(endsAt(routed, EnumFacing.EAST), how);
                assertEquals(3, offer(routed, null, FluidRegistry.WATER, 3, true), how);
            }
        }
        assertEquals(12, bed.fluidHeld());
    }

    @Test
    void aCoveredFaceThatStaysOpenBesideAShutOneEndsNoRoute() {
        bed.fluidPipe(at(1), 1);
        TileRoutedFluidPipe routed = place(at(0), Materials.Copper, EnumFacing.WEST);
        TileEntityPipeBase<?, ?> tanked = bed.pipeAt(at(1));
        bed.shutter(at(0), EnumFacing.EAST);
        assertEquals(3, offer(routed, null, FluidRegistry.WATER, 3, true));

        // a face with a cover is not shut along with the face it looks at
        tanked.setConnection(EnumFacing.WEST, false, false);
        assertTrue(routed.isConnected(EnumFacing.EAST));
        assertFalse(endsAt(routed, EnumFacing.EAST));
        assertEquals(0, offer(routed, null, FluidRegistry.WATER, 3, true));

        tanked.setConnection(EnumFacing.WEST, true, false);
        assertTrue(endsAt(routed, EnumFacing.EAST));
        assertEquals(3, offer(routed, null, FluidRegistry.WATER, 3, true));
    }

    @Test
    void fluidGoesFromRoutedPipesThroughTankedPipesToATank() {
        bed.fluidLine(at(5), EnumFacing.EAST, 3, 1);
        // westwards from the tanked pipes, each placed against the pipe before
        for (int east = 4; east >= 0; east--) place(at(east), Materials.Copper, EnumFacing.WEST);
        FluidTap tap = bed.attach(at(7), EnumFacing.EAST, new FluidTap(Integer.MAX_VALUE, null));
        FluidFeed feed =
                bed.attach(at(0), EnumFacing.WEST, new FluidFeed(EnumFacing.EAST, FluidRegistry.WATER, 50, false));
        // ticks 1 to 399 are twenty of the routed pipes' windows, and the feed fills each
        run(20 * WINDOW - 1);
        assertEquals(20L * WINDOW * COPPER_RATING, feed.pushed);
        assertTrue(tap.received > 0, "fluid comes out of the tanked pipes");
        assertEquals(feed.pushed, tap.received + bed.fluidHeld(), "what went in is in a tank or in a tanked pipe");
    }

    @Test
    void fluidGoesFromTankedPipesThroughRoutedPipesToATank() {
        bed.fluidLine(at(0), EnumFacing.EAST, 3, 1);
        for (int east = 3; east <= 7; east++) place(at(east), Materials.Copper, EnumFacing.EAST);
        FluidTap tap = bed.attach(at(7), EnumFacing.EAST, new FluidTap(Integer.MAX_VALUE, null));
        FluidFeed feed =
                bed.attach(at(0), EnumFacing.WEST, new FluidFeed(EnumFacing.EAST, FluidRegistry.WATER, 50, false));
        run(20 * WINDOW - 1);
        assertTrue(tap.received > 10L * WINDOW * COPPER_RATING, "the routed pipes pass what the tanked ones push");
        assertTrue(tap.received <= 20L * WINDOW * COPPER_RATING, "and no more than they are rated for");
        assertEquals(feed.pushed, tap.received + bed.fluidHeld(), "what went in is in a tank or in a tanked pipe");
    }

    @Test
    void theNearestTankIsFilledFirstAndTheNextTakesTheRest() {
        routedLine(copper(3));
        FluidTap near = bed.attach(at(0), EnumFacing.UP, new FluidTap(4, null));
        FluidTap far = bed.attach(at(2), EnumFacing.EAST, new FluidTap(Integer.MAX_VALUE, null));
        bed.attach(at(0), EnumFacing.WEST, new FluidFeed(EnumFacing.EAST, FluidRegistry.WATER, COPPER_RATING, false));
        run(1);
        assertEquals(4, near.received);
        assertEquals(COPPER_RATING - 4, far.received);
        run(WINDOW - 2);
        assertEquals(4L * (WINDOW - 1), near.received);
        assertEquals((COPPER_RATING - 4L) * (WINDOW - 1), far.received);
    }

    @Test
    void aRouteLetsThroughWhatItsLeastPipeIsRatedForInEachWindow() {
        for (boolean lesserPipe : new boolean[] {false, true}) {
            makeBed();
            routedLine(Materials.Copper, lesserPipe ? Materials.Tin : Materials.Copper, Materials.Copper);
            FluidTap tap = bed.attach(at(2), EnumFacing.EAST, new FluidTap(Integer.MAX_VALUE, null));
            bed.attach(at(0), EnumFacing.WEST, new FluidFeed(EnumFacing.EAST, FluidRegistry.WATER, 100_000, false));
            long perWindow = (long) WINDOW * (lesserPipe ? TIN_RATING : COPPER_RATING);
            run(1);
            assertEquals(perWindow, tap.received, "all of a window's fluid may come in one tick");
            run(WINDOW - 2);
            assertEquals(perWindow, tap.received, "and then no more until the window ends");
            run(1);
            assertEquals(2 * perWindow, tap.received);
            run(5 * WINDOW);
            assertEquals(7 * perWindow, tap.received);
        }
    }

    @Test
    void aRouteWithAPipeThatCannotHoldAFluidIsPassedOver() {
        TileRoutedFluidPipe[] line = routedLine(Materials.Copper, Materials.Tin, Materials.Copper);
        FluidTap beyondTin = bed.attach(at(2), EnumFacing.EAST, new FluidTap(Integer.MAX_VALUE, null));
        assertEquals(0, offer(line[0], null, FluidRegistry.LAVA, 30, true), "lava is too hot for tin");
        assertEquals(30, offer(line[0], null, FluidRegistry.WATER, 30, true));
        assertEquals(30, beyondTin.received);

        FluidTap beforeTin = bed.attach(at(0), EnumFacing.UP, new FluidTap(Integer.MAX_VALUE, null));
        assertEquals(30, offer(line[0], null, FluidRegistry.LAVA, 30, true));
        assertEquals(30, beforeTin.received, "the way that is all copper takes the lava");
        assertEquals(30, beyondTin.received);
    }

    @Test
    void aShutterBetweenTwoPipesShutsTheWayAtOnceAndOpensItAtOnce() {
        TileRoutedFluidPipe[] line = routedLine(copper(3));
        FluidTap tap = bed.attach(at(2), EnumFacing.EAST, new FluidTap(Integer.MAX_VALUE, null));
        assertEquals(5, offer(line[0], null, FluidRegistry.WATER, 5, true));
        for (EnumFacing face : new EnumFacing[] {EnumFacing.WEST, EnumFacing.EAST}) {
            makeBed();
            line = routedLine(copper(3));
            tap = bed.attach(at(2), EnumFacing.EAST, new FluidTap(Integer.MAX_VALUE, null));
            // on the face fluid comes into the middle pipe by, and on the face it leaves by
            PipeBed.Gate gate = bed.shutter(at(1), face);
            assertEquals(5, offer(line[0], null, FluidRegistry.WATER, 5, true), "an open shutter on " + face);
            gate.close(true);
            assertEquals(0, offer(line[0], null, FluidRegistry.WATER, 5, false), "a shut shutter on " + face);
            assertEquals(0, offer(line[0], null, FluidRegistry.WATER, 5, true), "a shut shutter on " + face);
            gate.close(false);
            assertEquals(5, offer(line[0], null, FluidRegistry.WATER, 5, true), "a shutter opened on " + face);
            assertEquals(10, tap.received);
        }
    }

    @Test
    void aShutterOnTheFaceARouteEndsAtShutsThatRoute() {
        TileRoutedFluidPipe[] line = routedLine(copper(3));
        FluidTap tap = bed.attach(at(2), EnumFacing.EAST, new FluidTap(Integer.MAX_VALUE, null));
        PipeBed.Gate gate = bed.shutter(at(2), EnumFacing.EAST);
        assertEquals(5, offer(line[0], null, FluidRegistry.WATER, 5, true));
        gate.close(true);
        assertEquals(0, offer(line[0], null, FluidRegistry.WATER, 5, true));
        assertEquals(5, tap.received);
    }

    @Test
    void nothingGoesBackOutOfTheFaceItCameInBy() {
        TileRoutedFluidPipe[] line = routedLine(copper(3));
        FluidFeed feed =
                bed.attach(at(0), EnumFacing.WEST, new FluidFeed(EnumFacing.EAST, FluidRegistry.WATER, 50, true));
        run(5);
        assertEquals(0, feed.pushed);
        assertEquals(0, feed.takenBack);
        // the same tank is a place like any other for fluid that comes in elsewhere
        assertEquals(5, offer(line[2], null, FluidRegistry.WATER, 5, true));
        assertEquals(5, feed.takenBack);
    }

    @Test
    void pipesOfOneMaterialStandInOneRunAndAPipeOfAnotherPartsThem() {
        TileRoutedFluidPipe[] line = routedLine(copper(10));
        bed.attach(at(9), EnumFacing.EAST, new FluidTap(Integer.MAX_VALUE, null));
        assertEquals(5, offer(line[0], null, FluidRegistry.WATER, 5, true));
        // the ends are junctions, having a face open to something that is no pipe; the eight between are one run
        assertNull(line[0].graphNode().run());
        assertNull(line[9].graphNode().run());
        for (int i = 1; i <= 8; i++) {
            assertNotNull(line[i].graphNode().run(), "pipe " + i);
            assertEquals(8, line[i].graphNode().run().length(), "pipe " + i);
        }

        makeBed();
        Material[] materials = copper(10);
        materials[5] = Materials.Tin;
        line = routedLine(materials);
        bed.attach(at(9), EnumFacing.EAST, new FluidTap(Integer.MAX_VALUE, null));
        assertEquals(5, offer(line[0], null, FluidRegistry.WATER, 5, true));
        // the tin pipe and the copper pipe on either side of it are junctions
        for (int i : new int[] {0, 4, 5, 6, 9}) assertNull(line[i].graphNode().run(), "pipe " + i);
        for (int i = 1; i <= 3; i++) assertEquals(3, line[i].graphNode().run().length(), "pipe " + i);
        for (int i = 7; i <= 8; i++) assertEquals(2, line[i].graphNode().run().length(), "pipe " + i);
    }
}
