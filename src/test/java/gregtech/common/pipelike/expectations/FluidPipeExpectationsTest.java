package gregtech.common.pipelike.expectations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.Bootstrap;
import gregtech.common.pipelike.expectations.PipeProbes.FluidFeed;
import gregtech.common.pipelike.expectations.PipeProbes.FluidTap;
import java.util.List;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * What a tank or machine of another mod can rely on when it stands at the end of fluid pipes. Each expectation is read
 * from outside the pipes: what a feeder pushed in, what a tap received, and the fluid handler on a pipe's face.
 */
class FluidPipeExpectationsTest {

    private static final BlockPos ORIGIN = new BlockPos(0, 64, 0);
    private static final int WARM_UP = 1000;
    private static final int MEASURED = 2000;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    static List<PipeBeds.Named> beds() {
        return PipeBeds.all();
    }

    /** A straight line of pipes fed from the west end and tapped at the east end. */
    private record Line(PipeBed bed, FluidFeed feed, FluidTap tap, int rating) {}

    private static Line line(PipeBeds.Named named, int length, int feedPerTick, int tapPerTick, boolean acceptsBack) {
        PipeBed bed = named.make().get();
        bed.fluidLine(ORIGIN, EnumFacing.EAST, length, 1);
        FluidFeed feed = bed.attach(
                ORIGIN, EnumFacing.WEST, new FluidFeed(EnumFacing.EAST, FluidRegistry.WATER, feedPerTick, acceptsBack));
        FluidTap tap = bed.attach(ORIGIN.east(length - 1), EnumFacing.EAST, new FluidTap(tapPerTick, null));
        return new Line(bed, feed, tap, bed.fluidRating(ORIGIN));
    }

    private static void run(PipeBed bed, int ticks) {
        for (int i = 0; i < ticks; i++) bed.tick();
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aFedLineDeliversItsRatingAtEveryLength(PipeBeds.Named bed) {
        for (int length : new int[] {1, 2, 5, 20, 40}) {
            Line line = line(bed, length, 100_000, Integer.MAX_VALUE, false);
            run(line.bed, WARM_UP);
            long before = line.tap.received;
            run(line.bed, MEASURED);
            double perTick = (line.tap.received - before) / (double) MEASURED;
            assertEquals(line.rating, perTick, line.rating * 0.005, "delivery of a line of " + length);
        }
    }

    @ParameterizedTest
    @MethodSource("beds")
    void noFluidIsMadeOrLost(PipeBeds.Named bed) {
        for (int length : new int[] {1, 7, 30}) {
            for (boolean acceptsBack : new boolean[] {false, true}) {
                Line line = line(bed, length, 250, 35, acceptsBack);
                for (int tick = 0; tick < 1500; tick++) {
                    line.bed.tick();
                    assertEquals(
                            line.feed.pushed - line.feed.takenBack,
                            line.tap.received + line.bed.fluidHeld(),
                            "fluid in equals fluid out plus fluid held, at tick " + tick + " of a line of " + length);
                }
            }
        }
    }

    /**
     * A tap in the middle of a line fed from both ends, each feed offering half the rating so the tap's pipe is asked
     * for exactly its rating. Fed from one end the same line delivers all of it. Where two flows meet, what today's
     * pipes deliver differs from one line to the next and from one stretch of time to the next: over a hundred seconds,
     * three thousand such lines delivered between 0.56 and all of what was offered, one in a hundred under 0.6. So a
     * range is pinned: never more than was offered, and no less than two fifths.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void aTapFedFromBothSidesGetsMostOfWhatIsOfferedNotAlwaysAll(PipeBeds.Named named) {
        int length = 65;
        PipeBed bed = named.make().get();
        bed.fluidLine(ORIGIN, EnumFacing.EAST, length, 1);
        int offered = bed.fluidRating(ORIGIN) / 2;
        bed.attach(ORIGIN, EnumFacing.WEST, new FluidFeed(EnumFacing.EAST, FluidRegistry.WATER, offered, false));
        bed.attach(
                ORIGIN.east(length - 1),
                EnumFacing.EAST,
                new FluidFeed(EnumFacing.WEST, FluidRegistry.WATER, offered, false));
        FluidTap tap = bed.attach(ORIGIN.east(length / 2), EnumFacing.SOUTH, new FluidTap(Integer.MAX_VALUE, null));
        run(bed, 4000);
        long before = tap.received;
        run(bed, MEASURED);
        double perTick = (tap.received - before) / (double) MEASURED;
        assertTrue(perTick <= 2 * offered * 1.01, "the tap got " + perTick + " a tick of " + 2 * offered + " offered");
        assertTrue(perTick >= 2 * offered * 0.4, "the tap got " + perTick + " a tick of " + 2 * offered + " offered");
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aLineThatCannotEmptyStopsTakingFluid(PipeBeds.Named bed) {
        Line line = line(bed, 10, 100_000, 0, false);
        run(line.bed, 3000);
        long pushed = line.feed.pushed;
        long held = line.bed.fluidHeld();
        run(line.bed, 1000);
        assertEquals(0, line.tap.received, "a tap that takes nothing receives nothing");
        assertEquals(pushed, line.feed.pushed, "a full line takes no more fluid");
        assertEquals(held, line.bed.fluidHeld(), "a full line keeps what it holds");
        assertTrue(held > 0, "the line filled");
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aClosedFaceNeitherGivesNorTakes(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.fluidLine(ORIGIN, EnumFacing.EAST, 3, 1);
        bed.attach(ORIGIN, EnumFacing.WEST, new FluidFeed(EnumFacing.EAST, FluidRegistry.WATER, 100_000, false));
        FluidTap beside = new FluidTap(Integer.MAX_VALUE, null);
        bed.endpoint(ORIGIN.east().up(), beside); // stands against the middle pipe, whose top face stays closed
        run(bed, 500);
        assertEquals(0, beside.received, "nothing leaves through a face that was never opened");
        IFluidHandler closed = bed.face(ORIGIN.east(), EnumFacing.UP, CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY);
        long held = bed.fluidHeld();
        if (closed != null) closed.fill(new FluidStack(FluidRegistry.LAVA, 1000), true);
        assertEquals(held, bed.fluidHeld(), "nothing enters a full line through a closed face");
    }

    @ParameterizedTest
    @MethodSource("beds")
    void askingWhatAFaceWouldTakeChangesNothing(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.fluidLine(ORIGIN, EnumFacing.EAST, 4, 1);
        bed.open(ORIGIN, EnumFacing.WEST);
        IFluidHandler face = bed.face(ORIGIN, EnumFacing.WEST, CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY);
        int offered = face.fill(new FluidStack(FluidRegistry.WATER, 100_000), false);
        for (int i = 0; i < 50; i++) {
            assertEquals(offered, face.fill(new FluidStack(FluidRegistry.WATER, 100_000), false));
        }
        assertEquals(0, bed.fluidHeld(), "a simulated fill puts nothing into the pipe");
        assertEquals(offered, face.fill(new FluidStack(FluidRegistry.WATER, 100_000), true), "the real fill takes it");
        assertEquals(offered, bed.fluidHeld());
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aSingleChannelHoldsOneFluidAtATime(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.fluidPipe(ORIGIN, 1);
        bed.open(ORIGIN, EnumFacing.WEST);
        IFluidHandler face = bed.face(ORIGIN, EnumFacing.WEST, CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY);
        assertTrue(face.fill(new FluidStack(FluidRegistry.WATER, 10), true) > 0);
        assertEquals(0, face.fill(new FluidStack(FluidRegistry.LAVA, 10), true), "a second fluid is refused");
    }

    @ParameterizedTest
    @MethodSource("beds")
    void eachChannelCarriesItsFluidAtTheFullRating(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        int length = 8;
        bed.fluidLine(ORIGIN, EnumFacing.EAST, length, 4);
        bed.attach(ORIGIN, EnumFacing.WEST, new FluidFeed(EnumFacing.EAST, FluidRegistry.WATER, 100_000, false));
        bed.attach(ORIGIN, EnumFacing.DOWN, new FluidFeed(EnumFacing.UP, FluidRegistry.LAVA, 100_000, false));
        BlockPos end = ORIGIN.east(length - 1);
        FluidTap water = bed.attach(end, EnumFacing.EAST, new FluidTap(Integer.MAX_VALUE, FluidRegistry.WATER));
        FluidTap lava = bed.attach(end, EnumFacing.UP, new FluidTap(Integer.MAX_VALUE, FluidRegistry.LAVA));
        int rating = bed.fluidRating(ORIGIN);
        run(bed, WARM_UP);
        long waterBefore = water.received;
        long lavaBefore = lava.received;
        run(bed, MEASURED);
        assertEquals(rating, (water.received - waterBefore) / (double) MEASURED, rating * 0.005, "water");
        assertEquals(rating, (lava.received - lavaBefore) / (double) MEASURED, rating * 0.005, "lava");
        assertEquals(1, water.byFluid.size(), "a tap gets only the fluid it takes");
        assertEquals(1, lava.byFluid.size(), "a tap gets only the fluid it takes");
    }
}
