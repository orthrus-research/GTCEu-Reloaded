package gregtech.common.pipelike.expectations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.Bootstrap;
import gregtech.api.capability.GregtechTileCapabilities;
import gregtech.api.capability.IDataAccessHatch;
import gregtech.api.capability.ILaserContainer;
import gregtech.api.capability.IOpticalComputationProvider;
import gregtech.api.recipes.Recipe;
import gregtech.api.recipes.RecipeMaps;
import gregtech.common.pipelike.expectations.PipeProbes.ComputeSource;
import gregtech.common.pipelike.expectations.PipeProbes.DataBank;
import gregtech.common.pipelike.expectations.PipeProbes.LaserSink;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * What a machine of another mod can rely on when it stands at the end of a line of laser or optical pipes. Such a
 * line holds nothing: what a machine asks of the pipe face before it is answered, during the call, by the machine at
 * the other end of the line, and the line glows for a while afterwards.
 */
class BeamPipeExpectationsTest {

    private static final BlockPos ORIGIN = new BlockPos(0, 64, 0);

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    static List<PipeBeds.Named> beds() {
        return PipeBeds.all();
    }

    /** What the two kinds of line differ in, so that what they share is written once. */
    enum Family {
        LASER {
            @Override
            void pipe(PipeBed bed, BlockPos pos) {
                bed.laserPipe(pos);
            }

            @Override
            TileEntity machine() {
                return new LaserSink(1);
            }

            @Override
            boolean ask(PipeBed bed, BlockPos pipe, EnumFacing side) {
                ILaserContainer face = bed.face(pipe, side, GregtechTileCapabilities.CAPABILITY_LASER);
                return face != null && face.acceptEnergyFromNetwork(side, 32, 1) > 0;
            }

            @Override
            long answered(TileEntity machine) {
                return ((LaserSink) machine).packets;
            }

            @Override
            void offers(TileEntity machine, boolean offers) {
                ((LaserSink) machine).offers = offers;
            }

            @Override
            void offersOnlyOn(TileEntity machine, EnumFacing face) {
                ((LaserSink) machine).onlyOn = face;
            }
        },
        OPTICAL {
            @Override
            void pipe(PipeBed bed, BlockPos pos) {
                bed.opticalPipe(pos);
            }

            @Override
            TileEntity machine() {
                return new ComputeSource(8);
            }

            @Override
            boolean ask(PipeBed bed, BlockPos pipe, EnumFacing side) {
                IOpticalComputationProvider face =
                        bed.face(pipe, side, GregtechTileCapabilities.CABABILITY_COMPUTATION_PROVIDER);
                return face != null && face.requestCWUt(1, false, new ArrayList<>()) > 0;
            }

            @Override
            long answered(TileEntity machine) {
                return ((ComputeSource) machine).requests;
            }

            @Override
            void offers(TileEntity machine, boolean offers) {
                ((ComputeSource) machine).offers = offers;
            }

            @Override
            void offersOnlyOn(TileEntity machine, EnumFacing face) {
                ((ComputeSource) machine).onlyOn = face;
            }
        };

        abstract void pipe(PipeBed bed, BlockPos pos);

        /** A machine that answers what is asked of this kind of line. */
        abstract TileEntity machine();

        /**
         * Asks the pipe's face, or the pipe without naming a face when {@code side} is null, what a machine asks of
         * this kind of line; true if a machine answered with more than nothing.
         */
        abstract boolean ask(PipeBed bed, BlockPos pipe, EnumFacing side);

        /** How often the machine was asked. */
        abstract long answered(TileEntity machine);

        abstract void offers(TileEntity machine, boolean offers);

        /** Makes the machine offer what it offers on one of its faces only. */
        abstract void offersOnlyOn(TileEntity machine, EnumFacing face);

        void line(PipeBed bed, BlockPos from, EnumFacing direction, int count) {
            for (int i = 0; i < count; i++) pipe(bed, from.offset(direction, i));
        }
    }

    static Stream<Arguments> bedsAndFamilies() {
        return beds().stream().flatMap(bed -> Stream.of(Family.values()).map(family -> Arguments.of(bed, family)));
    }

    private static boolean allLit(PipeBed bed, BlockPos from, EnumFacing direction, int count) {
        boolean all = true;
        boolean any = false;
        for (int i = 0; i < count; i++) {
            boolean lit = bed.lit(from.offset(direction, i));
            all &= lit;
            any |= lit;
        }
        assertEquals(all, any, "a line is lit or dark as a whole");
        return all;
    }

    @ParameterizedTest
    @MethodSource("bedsAndFamilies")
    void whatIsAskedOfOneEndIsAnsweredByTheMachineAtTheOtherDuringTheCall(PipeBeds.Named named, Family family) {
        for (int length : new int[] {1, 2, 5, 40}) {
            PipeBed bed = named.make().get();
            family.line(bed, ORIGIN, EnumFacing.EAST, length);
            BlockPos last = ORIGIN.east(length - 1);
            TileEntity west = bed.attach(ORIGIN, EnumFacing.WEST, family.machine());
            TileEntity east = bed.attach(last, EnumFacing.EAST, family.machine());
            assertTrue(family.ask(bed, ORIGIN, EnumFacing.WEST), "asked at the west end, length " + length);
            assertEquals(1, family.answered(east), "the machine at the east end answers");
            assertEquals(0, family.answered(west), "and not the one that stands where the question came in");
            assertTrue(family.ask(bed, last, EnumFacing.EAST), "asked at the east end, length " + length);
            assertEquals(1, family.answered(west), "the machine at the west end answers");
            assertEquals(1, family.answered(east));
        }
    }

    @ParameterizedTest
    @MethodSource("bedsAndFamilies")
    void withNoMachineAtTheOtherEndNothingAnswers(PipeBeds.Named named, Family family) {
        PipeBed bed = named.make().get();
        family.line(bed, ORIGIN, EnumFacing.EAST, 4);
        TileEntity west = bed.attach(ORIGIN, EnumFacing.WEST, family.machine());
        bed.open(ORIGIN.east(3), EnumFacing.EAST); // open to nothing
        bed.tick();
        assertFalse(family.ask(bed, ORIGIN, EnumFacing.WEST));
        assertEquals(0, family.answered(west), "the machine behind the face asked is not asked its own question");
        assertFalse(allLit(bed, ORIGIN, EnumFacing.EAST, 4), "and a line that answers nothing stays dark");
    }

    /** A machine is asked on the face it turns to the line, and is no end of the line if it offers nothing there. */
    @ParameterizedTest
    @MethodSource("bedsAndFamilies")
    void aMachineIsAskedOnTheFaceItTurnsToTheLine(PipeBeds.Named named, Family family) {
        for (EnumFacing offeredOn : new EnumFacing[] {EnumFacing.WEST, EnumFacing.EAST, EnumFacing.UP}) {
            PipeBed bed = named.make().get();
            family.line(bed, ORIGIN, EnumFacing.EAST, 3);
            bed.open(ORIGIN, EnumFacing.WEST);
            TileEntity machine = family.machine();
            family.offersOnlyOn(machine, offeredOn);
            bed.attach(ORIGIN.east(2), EnumFacing.EAST, machine);
            bed.tick();
            assertEquals(
                    offeredOn == EnumFacing.WEST,
                    family.ask(bed, ORIGIN, EnumFacing.WEST),
                    "a machine east of the line that offers on its " + offeredOn + " face");
        }
    }

    @ParameterizedTest
    @MethodSource("bedsAndFamilies")
    void aLineAnswersWhicheverWayItRuns(PipeBeds.Named named, Family family) {
        for (EnumFacing direction : EnumFacing.VALUES) {
            PipeBed bed = named.make().get();
            family.line(bed, ORIGIN, direction, 6);
            BlockPos last = ORIGIN.offset(direction, 5);
            TileEntity near = bed.attach(ORIGIN, direction.getOpposite(), family.machine());
            TileEntity far = bed.attach(last, direction, family.machine());
            assertTrue(family.ask(bed, ORIGIN, direction.getOpposite()), "a line running " + direction);
            assertEquals(1, family.answered(far));
            assertTrue(family.ask(bed, last, direction), "and asked from its other end");
            assertEquals(1, family.answered(near));
        }
    }

    @ParameterizedTest
    @MethodSource("beds")
    void anOpticalLineTurnsCorners(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        // east, then south, then up, then east again
        bed.opticalLine(ORIGIN, EnumFacing.EAST, 4);
        bed.opticalLine(ORIGIN.east(3).south(), EnumFacing.SOUTH, 3);
        bed.opticalLine(ORIGIN.east(3).south(3).up(), EnumFacing.UP, 2);
        bed.opticalLine(ORIGIN.east(4).south(3).up(2), EnumFacing.EAST, 5);
        BlockPos last = ORIGIN.east(8).south(3).up(2);
        ComputeSource first = bed.attach(ORIGIN, EnumFacing.WEST, new ComputeSource(8));
        ComputeSource second = bed.attach(last, EnumFacing.EAST, new ComputeSource(8));
        assertTrue(Family.OPTICAL.ask(bed, ORIGIN, EnumFacing.WEST));
        assertEquals(1, second.requests);
        assertTrue(Family.OPTICAL.ask(bed, last, EnumFacing.EAST));
        assertEquals(1, first.requests);
        assertTrue(bed.lit(ORIGIN.east(3).south(2)), "the whole line glows, round every corner");
        assertTrue(bed.lit(ORIGIN.east(3).south(3).up()));
        assertTrue(bed.lit(last));
    }

    /** A laser pipe joins only along one axis, so two pieces of line that meet at a corner are two lines. */
    @ParameterizedTest
    @MethodSource("beds")
    void aLaserLineRunsStraight(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.laserLine(ORIGIN, EnumFacing.EAST, 3);
        bed.laserLine(ORIGIN.east(2).south(), EnumFacing.SOUTH, 3);
        LaserSink first = bed.attach(ORIGIN, EnumFacing.WEST, new LaserSink(1));
        LaserSink second = bed.attach(ORIGIN.east(2).south(3), EnumFacing.SOUTH, new LaserSink(1));
        assertFalse(Family.LASER.ask(bed, ORIGIN, EnumFacing.WEST));
        assertFalse(Family.LASER.ask(bed, ORIGIN.east(2).south(3), EnumFacing.SOUTH));
        assertEquals(0, first.packets + second.packets);

        bed.open(ORIGIN.east(1), EnumFacing.UP);
        bed.open(ORIGIN, EnumFacing.NORTH);
        assertNull(
                bed.face(ORIGIN.east(1), EnumFacing.UP, GregtechTileCapabilities.CAPABILITY_LASER),
                "a pipe of a line opens no face off the line's axis");
        assertNull(bed.face(ORIGIN, EnumFacing.NORTH, GregtechTileCapabilities.CAPABILITY_LASER), "nor does its end");
        bed.laserPipe(ORIGIN.east(1).north());
        assertNull(
                bed.face(ORIGIN.east(1).north(), EnumFacing.SOUTH, GregtechTileCapabilities.CAPABILITY_LASER),
                "and a pipe placed beside the line does not join it");
    }

    /**
     * A pipe placed where lines already open towards it joins every one of them, as placing a block does, so a laser
     * pipe can come to stand at a corner or a fork after all. Power still goes only straight on from the face it
     * entered by; the glow spreads over everything that is joined.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void aLaserPipeJoinedRoundACornerStillCarriesOnlyStraightOn(PipeBeds.Named named) {
        BlockPos corner = ORIGIN.east(2);
        PipeBed bed = named.make().get();
        bed.laserLine(ORIGIN, EnumFacing.EAST, 2);
        bed.open(ORIGIN.east(1), EnumFacing.EAST);
        bed.laserLine(corner.north(2), EnumFacing.SOUTH, 2);
        bed.open(corner.north(), EnumFacing.SOUTH);
        LaserSink west = bed.attach(ORIGIN, EnumFacing.WEST, new LaserSink(1));
        LaserSink north = bed.attach(corner.north(2), EnumFacing.NORTH, new LaserSink(1));
        bed.laserPipe(corner);
        assertNotNull(bed.face(corner, EnumFacing.WEST, GregtechTileCapabilities.CAPABILITY_LASER));
        assertNotNull(bed.face(corner, EnumFacing.NORTH, GregtechTileCapabilities.CAPABILITY_LASER), "a corner");
        bed.tick();
        assertFalse(Family.LASER.ask(bed, ORIGIN, EnumFacing.WEST), "nothing goes round it");
        assertFalse(Family.LASER.ask(bed, corner.north(2), EnumFacing.NORTH));
        assertEquals(0, west.packets + north.packets);
        assertFalse(bed.lit(corner));

        // the same with a longer line going on eastwards from the corner
        bed = named.make().get();
        bed.laserLine(ORIGIN, EnumFacing.EAST, 2);
        bed.open(ORIGIN.east(1), EnumFacing.EAST);
        bed.laserLine(corner.north(2), EnumFacing.SOUTH, 2);
        bed.open(corner.north(), EnumFacing.SOUTH);
        bed.laserLine(corner.east(), EnumFacing.EAST, 4);
        bed.open(corner.east(), EnumFacing.WEST);
        west = bed.attach(ORIGIN, EnumFacing.WEST, new LaserSink(1));
        north = bed.attach(corner.north(2), EnumFacing.NORTH, new LaserSink(1));
        LaserSink east = bed.attach(corner.east(4), EnumFacing.EAST, new LaserSink(1));
        bed.laserPipe(corner);
        bed.tick();
        assertTrue(Family.LASER.ask(bed, ORIGIN, EnumFacing.WEST));
        assertEquals(1, east.packets, "straight on to the east end");
        assertEquals(0, north.packets, "though the north end is nearer");
        assertTrue(Family.LASER.ask(bed, corner.east(4), EnumFacing.EAST));
        assertEquals(1, west.packets);
        assertFalse(Family.LASER.ask(bed, corner.north(2), EnumFacing.NORTH), "and from the side arm nowhere");
        assertEquals(0, north.packets);
        assertTrue(bed.lit(corner.north(2)) && bed.lit(corner.north()), "the side arm glows with the rest");
        assertTrue(allLit(bed, ORIGIN, EnumFacing.EAST, 7));

        // a machine at the side face of the corner pipe itself, where the pipe it was joined to has been broken
        bed = named.make().get();
        bed.laserLine(ORIGIN, EnumFacing.EAST, 2);
        bed.open(ORIGIN.east(1), EnumFacing.EAST);
        bed.laserPipe(corner.north());
        bed.open(corner.north(), EnumFacing.SOUTH);
        west = bed.attach(ORIGIN, EnumFacing.WEST, new LaserSink(1));
        bed.laserPipe(corner);
        bed.breakPipe(corner.north());
        LaserSink side = new LaserSink(1);
        bed.endpoint(corner.north(), side);
        bed.tick();
        assertNotNull(bed.face(corner, EnumFacing.NORTH, GregtechTileCapabilities.CAPABILITY_LASER));
        assertFalse(Family.LASER.ask(bed, ORIGIN, EnumFacing.WEST), "in line, but at a face off the axis");
        assertFalse(Family.LASER.ask(bed, corner, EnumFacing.NORTH));
        assertEquals(0, west.packets + side.packets);

        // two corners, so that the far machine stands at an east face again, but not straight on
        BlockPos second = corner.north(2);
        bed = named.make().get();
        bed.laserLine(ORIGIN, EnumFacing.EAST, 2);
        bed.open(ORIGIN.east(1), EnumFacing.EAST);
        bed.laserPipe(corner.north());
        bed.open(corner.north(), EnumFacing.SOUTH);
        bed.open(corner.north(), EnumFacing.NORTH);
        bed.laserLine(second.east(), EnumFacing.EAST, 2);
        bed.open(second.east(), EnumFacing.WEST);
        west = bed.attach(ORIGIN, EnumFacing.WEST, new LaserSink(1));
        east = bed.attach(second.east(2), EnumFacing.EAST, new LaserSink(1));
        bed.laserPipe(corner);
        bed.laserPipe(second);
        bed.tick();
        assertNotNull(bed.face(second, EnumFacing.SOUTH, GregtechTileCapabilities.CAPABILITY_LASER));
        assertNotNull(bed.face(second, EnumFacing.EAST, GregtechTileCapabilities.CAPABILITY_LASER));
        assertFalse(Family.LASER.ask(bed, ORIGIN, EnumFacing.WEST), "an east face, reached round two corners");
        assertFalse(Family.LASER.ask(bed, second.east(2), EnumFacing.EAST));
        assertEquals(0, west.packets + east.packets);
    }

    /**
     * An optical pipe placed where three lines open towards it joins all three. What is asked of one end is answered
     * by the nearer of the other two, and where they are equally far by the one behind the earlier face of the fork.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void anOpticalPipeJoinedToThreeLinesAnswersWithTheNearerEnd(PipeBeds.Named named) {
        for (int upArm : new int[] {2, 3, 4}) {
            PipeBed bed = named.make().get();
            bed.opticalLine(ORIGIN.east(), EnumFacing.EAST, 2);
            bed.open(ORIGIN.east(), EnumFacing.WEST);
            bed.opticalLine(ORIGIN.up(), EnumFacing.UP, upArm);
            bed.open(ORIGIN.up(), EnumFacing.DOWN);
            bed.opticalLine(ORIGIN.west(), EnumFacing.WEST, 3);
            bed.open(ORIGIN.west(), EnumFacing.EAST);
            ComputeSource up = bed.attach(ORIGIN.up(upArm), EnumFacing.UP, new ComputeSource(8));
            ComputeSource west = bed.attach(ORIGIN.west(3), EnumFacing.WEST, new ComputeSource(8));
            bed.attach(ORIGIN.east(2), EnumFacing.EAST, new ComputeSource(8));
            bed.opticalPipe(ORIGIN);
            bed.tick();
            assertTrue(Family.OPTICAL.ask(bed, ORIGIN.east(2), EnumFacing.EAST));
            // up comes before west in the order of faces
            assertEquals(upArm <= 3 ? 1 : 0, up.requests, "an arm of " + upArm + " upwards, one of 3 westwards");
            assertEquals(upArm <= 3 ? 0 : 1, west.requests);
            assertTrue(bed.lit(ORIGIN.up(upArm)) && bed.lit(ORIGIN.west(3)), "every arm glows");
        }
    }

    @ParameterizedTest
    @MethodSource("beds")
    void anOpticalPipeJoinsNoMoreThanTwoNeighbours(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.opticalLine(ORIGIN, EnumFacing.EAST, 3);
        bed.open(ORIGIN.east(1), EnumFacing.UP);
        assertNull(
                bed.face(ORIGIN.east(1), EnumFacing.UP, GregtechTileCapabilities.CABABILITY_COMPUTATION_PROVIDER),
                "a pipe joined to two opens no third face");
        bed.open(ORIGIN, EnumFacing.UP);
        assertNotNull(
                bed.face(ORIGIN, EnumFacing.UP, GregtechTileCapabilities.CABABILITY_COMPUTATION_PROVIDER),
                "the end of a line has one face left to open, at any angle");
        bed.open(ORIGIN, EnumFacing.WEST);
        assertNull(bed.face(ORIGIN, EnumFacing.WEST, GregtechTileCapabilities.CABABILITY_COMPUTATION_PROVIDER));
        bed.opticalPipe(ORIGIN.east(1).north());
        assertNull(
                bed.face(
                        ORIGIN.east(1).north(),
                        EnumFacing.SOUTH,
                        GregtechTileCapabilities.CABABILITY_COMPUTATION_PROVIDER),
                "and a pipe placed beside the line does not join it");
    }

    /**
     * A pipe may be asked without a face being named. An optical pipe then answers with the machine nearest along its
     * line, the one at its own faces included; a laser pipe answers nothing.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void aPipeAskedWithoutNamingAFace(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.opticalLine(ORIGIN, EnumFacing.EAST, 4);
        ComputeSource west = bed.attach(ORIGIN, EnumFacing.WEST, new ComputeSource(8));
        ComputeSource east = bed.attach(ORIGIN.east(3), EnumFacing.EAST, new ComputeSource(8));
        assertTrue(Family.OPTICAL.ask(bed, ORIGIN, null));
        assertEquals(1, west.requests, "the machine at the pipe's own face is the nearest");
        assertTrue(Family.OPTICAL.ask(bed, ORIGIN.east(1), null));
        assertEquals(2, west.requests);
        assertTrue(Family.OPTICAL.ask(bed, ORIGIN.east(2), null));
        assertTrue(Family.OPTICAL.ask(bed, ORIGIN.east(3), null));
        assertEquals(2, east.requests);

        bed = named.make().get();
        bed.opticalPipe(ORIGIN);
        ComputeSource above = bed.attach(ORIGIN, EnumFacing.UP, new ComputeSource(8));
        ComputeSource beside = bed.attach(ORIGIN, EnumFacing.WEST, new ComputeSource(8));
        assertTrue(Family.OPTICAL.ask(bed, ORIGIN, null));
        assertEquals(1, above.requests, "of two machines at one pipe, the one at the earlier face");
        assertEquals(0, beside.requests);

        bed = named.make().get();
        bed.laserLine(ORIGIN, EnumFacing.EAST, 4);
        LaserSink first = bed.attach(ORIGIN, EnumFacing.WEST, new LaserSink(1));
        LaserSink second = bed.attach(ORIGIN.east(3), EnumFacing.EAST, new LaserSink(1));
        ILaserContainer unsided = bed.face(ORIGIN.east(1), null, GregtechTileCapabilities.CAPABILITY_LASER);
        assertNotNull(unsided);
        for (int pipe = 0; pipe < 4; pipe++) assertFalse(Family.LASER.ask(bed, ORIGIN.east(pipe), null));
        assertEquals(0, unsided.getEnergyCapacity());
        assertEquals(0, first.packets + second.packets);
        assertFalse(bed.lit(ORIGIN));
    }

    /**
     * A face that is joined to another pipe can be asked too, though no machine stands there to ask. The nearer end of
     * the line answers then, whichever way the face points.
     */
    @ParameterizedTest
    @MethodSource("bedsAndFamilies")
    void aFaceJoinedToAnotherPipeAnswersWithTheNearerEnd(PipeBeds.Named named, Family family) {
        PipeBed bed = named.make().get();
        family.line(bed, ORIGIN, EnumFacing.EAST, 5);
        TileEntity west = bed.attach(ORIGIN, EnumFacing.WEST, family.machine());
        TileEntity east = bed.attach(ORIGIN.east(4), EnumFacing.EAST, family.machine());
        assertTrue(family.ask(bed, ORIGIN.east(1), EnumFacing.EAST));
        assertEquals(1, family.answered(west), "two pipes from the west end, four from the east");
        assertTrue(family.ask(bed, ORIGIN.east(3), EnumFacing.WEST));
        assertEquals(1, family.answered(east));
        assertTrue(family.ask(bed, ORIGIN.east(3), EnumFacing.EAST));
        assertEquals(2, family.answered(east));
    }

    /**
     * Where both ends are equally far, the end answers that is reached by leaving the pipe asked through the earlier
     * of its faces: for an optical pipe in the order down, up, north, south, west, east; for a laser pipe west before
     * east, up before down, north before south.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void ofTwoEndsEquallyFarTheOneBehindTheEarlierFaceAnswers(PipeBeds.Named named) {
        EnumFacing[][] opticalOrder = {
            {EnumFacing.DOWN, EnumFacing.UP},
            {EnumFacing.NORTH, EnumFacing.SOUTH},
            {EnumFacing.WEST, EnumFacing.EAST},
            {EnumFacing.UP, EnumFacing.WEST},
            {EnumFacing.DOWN, EnumFacing.EAST},
            {EnumFacing.UP, EnumFacing.NORTH},
            {EnumFacing.SOUTH, EnumFacing.WEST},
            {EnumFacing.NORTH, EnumFacing.EAST}
        };
        for (EnumFacing[] arms : opticalOrder) {
            PipeBed bed = named.make().get();
            bed.opticalPipe(ORIGIN);
            bed.opticalLine(ORIGIN.offset(arms[0]), arms[0], 2);
            bed.opticalLine(ORIGIN.offset(arms[1]), arms[1], 2);
            ComputeSource earlier = bed.attach(ORIGIN.offset(arms[0], 2), arms[0], new ComputeSource(8));
            ComputeSource later = bed.attach(ORIGIN.offset(arms[1], 2), arms[1], new ComputeSource(8));
            assertTrue(Family.OPTICAL.ask(bed, ORIGIN, null));
            assertEquals(1, earlier.requests, "optical, arms " + arms[0] + " and " + arms[1]);
            assertEquals(0, later.requests);
        }
        // arms that turn, so that the face a machine stands at is not the face its arm leaves the pipe through; a
        // pipe of the earlier arm is asked first, which must not change which arm that is
        PipeBed bent = named.make().get();
        bent.opticalPipe(ORIGIN);
        bent.opticalLine(ORIGIN.up(), EnumFacing.UP, 2);
        bent.opticalLine(ORIGIN.up(2).east(), EnumFacing.EAST, 2);
        bent.opticalLine(ORIGIN.west(), EnumFacing.WEST, 2);
        bent.opticalLine(ORIGIN.west(2).down(), EnumFacing.DOWN, 2);
        ComputeSource upper = bent.attach(ORIGIN.up(2).east(2), EnumFacing.EAST, new ComputeSource(8));
        ComputeSource lower = bent.attach(ORIGIN.west(2).down(2), EnumFacing.DOWN, new ComputeSource(8));
        assertTrue(Family.OPTICAL.ask(bent, ORIGIN.up(2), null));
        assertEquals(1, upper.requests, "the nearer end, from a pipe of the upper arm");
        assertTrue(Family.OPTICAL.ask(bent, ORIGIN, null));
        assertEquals(2, upper.requests, "the arm that leaves upwards, though its machine stands at an east face");
        assertEquals(0, lower.requests, "and not the arm that leaves westwards to a machine at a down face");

        EnumFacing[][] laserOrder = {
            {EnumFacing.WEST, EnumFacing.EAST},
            {EnumFacing.UP, EnumFacing.DOWN},
            {EnumFacing.NORTH, EnumFacing.SOUTH}
        };
        for (EnumFacing[] arms : laserOrder) {
            for (EnumFacing asked : arms) {
                PipeBed bed = named.make().get();
                bed.laserLine(ORIGIN.offset(arms[0], 2), arms[1], 5);
                LaserSink earlier = bed.attach(ORIGIN.offset(arms[0], 2), arms[0], new LaserSink(1));
                LaserSink later = bed.attach(ORIGIN.offset(arms[1], 2), arms[1], new LaserSink(1));
                assertTrue(Family.LASER.ask(bed, ORIGIN, asked));
                assertEquals(1, earlier.packets, "laser, asked on its " + asked + " face");
                assertEquals(0, later.packets);
            }
        }
    }

    /** How many ticks pass until the line's first pipe is dark, {@code limit} at most. */
    private static int ticksUntilDark(PipeBed bed, int limit) {
        int ticks = 0;
        while (bed.lit(ORIGIN) && ticks < limit) {
            bed.tick();
            ticks++;
        }
        return ticks;
    }

    @ParameterizedTest
    @MethodSource("bedsAndFamilies")
    void anAnswerLightsTheWholeLineForFiveSeconds(PipeBeds.Named named, Family family) {
        PipeBed bed = named.make().get();
        family.line(bed, ORIGIN, EnumFacing.EAST, 12);
        bed.attach(ORIGIN, EnumFacing.WEST, family.machine());
        bed.attach(ORIGIN.east(11), EnumFacing.EAST, family.machine());
        bed.tick();
        assertFalse(allLit(bed, ORIGIN, EnumFacing.EAST, 12), "dark until asked");
        assertTrue(family.ask(bed, ORIGIN, EnumFacing.WEST));
        assertTrue(allLit(bed, ORIGIN, EnumFacing.EAST, 12), "lit during the call that was answered");
        for (int tick = 0; tick < 99; tick++) bed.tick();
        assertTrue(allLit(bed, ORIGIN, EnumFacing.EAST, 12), "still lit 99 ticks later");
        bed.tick();
        assertFalse(allLit(bed, ORIGIN, EnumFacing.EAST, 12), "dark after 100");
    }

    /**
     * A line that is asked again while it glows is lit anew at most once a second: what is asked less than twenty
     * ticks after the line was last lit does not make it glow any longer, from whichever end it is asked.
     */
    @ParameterizedTest
    @MethodSource("bedsAndFamilies")
    void aLineAskedAgainIsLitAnewAtMostOnceASecond(PipeBeds.Named named, Family family) {
        int[][] askedForAndDarkAfter = {{5, 100}, {19, 100}, {20, 120}, {21, 120}, {39, 120}, {40, 140}, {41, 140}};
        for (int[] row : askedForAndDarkAfter) {
            PipeBed bed = named.make().get();
            family.line(bed, ORIGIN, EnumFacing.EAST, 3);
            bed.attach(ORIGIN, EnumFacing.WEST, family.machine());
            bed.attach(ORIGIN.east(2), EnumFacing.EAST, family.machine());
            bed.tick();
            assertTrue(family.ask(bed, ORIGIN, EnumFacing.WEST));
            for (int tick = 0; tick < row[0]; tick++) {
                bed.tick();
                assertTrue(family.ask(bed, ORIGIN, EnumFacing.WEST));
            }
            assertEquals(
                    row[1],
                    row[0] + ticksUntilDark(bed, 500),
                    "asked every tick for " + row[0] + " ticks after the first");
        }

        PipeBed bed = named.make().get();
        family.line(bed, ORIGIN, EnumFacing.EAST, 3);
        bed.attach(ORIGIN, EnumFacing.WEST, family.machine());
        bed.attach(ORIGIN.east(2), EnumFacing.EAST, family.machine());
        bed.tick();
        assertTrue(family.ask(bed, ORIGIN, EnumFacing.WEST));
        for (int tick = 0; tick < 10; tick++) bed.tick();
        assertTrue(family.ask(bed, ORIGIN.east(2), EnumFacing.EAST));
        assertTrue(family.ask(bed, ORIGIN.east(1), EnumFacing.EAST));
        assertEquals(100, 10 + ticksUntilDark(bed, 500), "asked at its other end and in its middle ten ticks later");
    }

    /**
     * A laser line glows whenever power is offered to a machine at its far end, taken or not. Reading what the
     * machine holds does not light it.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void whatLightsALaserLine(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.laserLine(ORIGIN, EnumFacing.EAST, 3);
        LaserSink full = bed.attach(ORIGIN.east(2), EnumFacing.EAST, new LaserSink(0));
        bed.open(ORIGIN, EnumFacing.WEST);
        bed.tick();
        ILaserContainer face = bed.face(ORIGIN, EnumFacing.WEST, GregtechTileCapabilities.CAPABILITY_LASER);
        assertEquals(LaserSink.CAPACITY, face.getEnergyCapacity(), "what the machine at the far end holds is read");
        assertEquals(0, face.getEnergyStored());
        assertTrue(face.inputsEnergy(EnumFacing.WEST));
        assertFalse(face.outputsEnergy(EnumFacing.WEST));
        assertFalse(allLit(bed, ORIGIN, EnumFacing.EAST, 3), "reading lights nothing");

        assertEquals(0, face.acceptEnergyFromNetwork(EnumFacing.WEST, 32, 4), "the machine takes nothing");
        assertEquals(1, full.packets);
        assertTrue(allLit(bed, ORIGIN, EnumFacing.EAST, 3), "and the line glows all the same");
        assertEquals(100, ticksUntilDark(bed, 500));

        assertEquals(77, face.changeEnergy(77), "energy given outright reaches the machine");
        assertEquals(77, full.stored);
        assertEquals(77, face.getEnergyStored());
        assertTrue(allLit(bed, ORIGIN, EnumFacing.EAST, 3));
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aLaserLinePassesOnWhatItIsOfferedAndSaysWhatWasTaken(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.laserLine(ORIGIN, EnumFacing.EAST, 30);
        LaserSink sink = bed.attach(ORIGIN.east(29), EnumFacing.EAST, new LaserSink(3));
        bed.open(ORIGIN, EnumFacing.WEST);
        ILaserContainer face = bed.face(ORIGIN, EnumFacing.WEST, GregtechTileCapabilities.CAPABILITY_LASER);
        assertEquals(3, face.acceptEnergyFromNetwork(EnumFacing.WEST, 8192, 5), "three of five amperes are taken");
        assertEquals(3 * 8192, sink.received, "at the voltage offered: a laser line loses nothing over its length");
        assertEquals(0, face.getInputAmperage(), "the pipe's face itself says it takes no amperes");
        assertEquals(0, face.getInputVoltage());
    }

    /**
     * An optical line glows when computation was granted through it, also when it was only asked whether it would be,
     * and when a recipe was found through it. Asking what could be had lights nothing, nor does an answer of none.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void whatLightsAnOpticalLine(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.opticalLine(ORIGIN, EnumFacing.EAST, 3);
        ComputeSource source = bed.attach(ORIGIN.east(2), EnumFacing.EAST, new ComputeSource(8));
        bed.open(ORIGIN, EnumFacing.WEST);
        bed.tick();
        IOpticalComputationProvider face =
                bed.face(ORIGIN, EnumFacing.WEST, GregtechTileCapabilities.CABABILITY_COMPUTATION_PROVIDER);
        assertEquals(8, face.getMaxCWUt(new ArrayList<>()), "what the machine at the far end could give is read");
        assertTrue(face.canBridge(new ArrayList<>()));
        assertEquals(0, face.requestCWUt(0, false, new ArrayList<>()), "asked for nothing, it gives nothing");
        assertEquals(1, source.requests);
        assertFalse(allLit(bed, ORIGIN, EnumFacing.EAST, 3), "none of which lights the line");

        assertEquals(8, face.requestCWUt(20, true, new ArrayList<>()), "asked what it would give of twenty");
        assertEquals(0, source.given);
        assertTrue(allLit(bed, ORIGIN, EnumFacing.EAST, 3), "the line glows though nothing was given yet");
        assertEquals(100, ticksUntilDark(bed, 500));

        assertEquals(8, face.requestCWUt(20, false, new ArrayList<>()));
        assertEquals(8, source.given);
        assertTrue(allLit(bed, ORIGIN, EnumFacing.EAST, 3));
    }

    private static Recipe someRecipe() {
        return RecipeMaps.ASSEMBLER_RECIPES
                .recipeBuilder()
                .inputs(new ItemStack(Items.IRON_INGOT))
                .outputs(new ItemStack(Items.APPLE))
                .EUt(1)
                .duration(8)
                .build()
                .getResult();
    }

    /** Research data is asked for through an optical line as computation is, of a machine that passes data on. */
    @ParameterizedTest
    @MethodSource("beds")
    void aRecipeIsLookedUpInTheDataBankAtTheOtherEnd(PipeBeds.Named named) {
        Recipe recipe = someRecipe();
        PipeBed bed = named.make().get();
        bed.opticalLine(ORIGIN, EnumFacing.EAST, 6);
        DataBank bank = bed.attach(ORIGIN.east(5), EnumFacing.EAST, new DataBank());
        DataBank asker = bed.attach(ORIGIN, EnumFacing.WEST, new DataBank());
        bed.tick();
        IDataAccessHatch face = bed.face(ORIGIN, EnumFacing.WEST, GregtechTileCapabilities.CAPABILITY_DATA_ACCESS);
        assertNotNull(face);
        assertFalse(face.isCreative());

        bank.knows = false;
        assertFalse(face.isRecipeAvailable(recipe, new ArrayList<>()));
        assertEquals(1, bank.asked);
        assertFalse(allLit(bed, ORIGIN, EnumFacing.EAST, 6), "a recipe that is not found lights nothing");

        bank.knows = true;
        assertTrue(face.isRecipeAvailable(recipe, new ArrayList<>()));
        assertEquals(2, bank.asked);
        assertEquals(0, asker.asked);
        assertTrue(allLit(bed, ORIGIN, EnumFacing.EAST, 6));

        List<IDataAccessHatch> seen = new ArrayList<>(List.of(bank));
        assertFalse(face.isRecipeAvailable(recipe, seen), "a bank that was asked already is not asked again");
        bank.transmits = false;
        assertFalse(face.isRecipeAvailable(recipe, new ArrayList<>()), "nor one that passes no data on");
        assertEquals(2, bank.asked);

        IOpticalComputationProvider computation =
                bed.face(ORIGIN, EnumFacing.WEST, GregtechTileCapabilities.CABABILITY_COMPUTATION_PROVIDER);
        assertEquals(0, computation.requestCWUt(4, false, new ArrayList<>()), "a data bank gives no computation");
        assertEquals(0, computation.getMaxCWUt(new ArrayList<>()));
        assertTrue(computation.canBridge(new ArrayList<>()), "and where nothing computes, nothing objects");
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aComputingMachineThatWasAskedAlreadyIsNotAskedAgain(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.opticalLine(ORIGIN, EnumFacing.EAST, 3);
        ComputeSource source = bed.attach(ORIGIN.east(2), EnumFacing.EAST, new ComputeSource(8));
        bed.open(ORIGIN, EnumFacing.WEST);
        IOpticalComputationProvider face =
                bed.face(ORIGIN, EnumFacing.WEST, GregtechTileCapabilities.CABABILITY_COMPUTATION_PROVIDER);
        List<IOpticalComputationProvider> seen = new ArrayList<>(List.of(source));
        assertEquals(0, face.requestCWUt(4, false, seen));
        assertEquals(0, face.getMaxCWUt(seen));
        assertTrue(face.canBridge(seen));
        assertEquals(0, source.requests);
        assertFalse(bed.lit(ORIGIN));
    }

    @ParameterizedTest
    @MethodSource("bedsAndFamilies")
    void aBrokenLineStopsAnsweringAtOnceAndAnswersAgainWhenMended(PipeBeds.Named named, Family family) {
        PipeBed bed = named.make().get();
        family.line(bed, ORIGIN, EnumFacing.EAST, 7);
        bed.attach(ORIGIN, EnumFacing.WEST, family.machine());
        TileEntity far = bed.attach(ORIGIN.east(6), EnumFacing.EAST, family.machine());
        bed.tick();
        assertTrue(family.ask(bed, ORIGIN, EnumFacing.WEST));
        bed.breakPipe(ORIGIN.east(3));
        assertFalse(family.ask(bed, ORIGIN, EnumFacing.WEST), "nothing crosses the gap, in the same tick");
        assertFalse(family.ask(bed, ORIGIN.east(6), EnumFacing.EAST));
        assertEquals(1, family.answered(far));
        assertTrue(bed.lit(ORIGIN) && bed.lit(ORIGIN.east(6)), "what glowed goes on glowing for its time");
        assertEquals(100, ticksUntilDark(bed, 500));
        assertFalse(bed.lit(ORIGIN.east(6)));

        family.pipe(bed, ORIGIN.east(3));
        assertTrue(family.ask(bed, ORIGIN, EnumFacing.WEST), "mended, the line answers again at once");
        assertEquals(2, family.answered(far));
        assertTrue(allLit(bed, ORIGIN, EnumFacing.EAST, 7), "and glows over its whole length, the new pipe included");
    }

    @ParameterizedTest
    @MethodSource("bedsAndFamilies")
    void aMachinePlacedLaterIsFoundWithinTenSeconds(PipeBeds.Named named, Family family) {
        PipeBed bed = named.make().get();
        family.line(bed, ORIGIN, EnumFacing.EAST, 6);
        bed.attach(ORIGIN, EnumFacing.WEST, family.machine());
        bed.open(ORIGIN.east(5), EnumFacing.EAST); // an open face with nothing behind it yet
        bed.tick();
        assertFalse(family.ask(bed, ORIGIN, EnumFacing.WEST), "nothing there yet");
        TileEntity late = family.machine();
        bed.endpoint(ORIGIN.east(6), late); // placed without touching any pipe
        boolean answered = false;
        for (int tick = 0; tick <= 200 && !answered; tick++) {
            bed.tick();
            answered = family.ask(bed, ORIGIN, EnumFacing.WEST);
        }
        assertTrue(answered, "the new machine answers within 200 ticks");
        assertEquals(1, family.answered(late));
    }

    /**
     * A machine may start and stop offering what a line carries without any pipe being told. One that starts is found
     * within ten seconds; one that stops is not asked from that moment, and is asked again as soon as it offers again.
     */
    @ParameterizedTest
    @MethodSource("bedsAndFamilies")
    void aMachineThatStartsAndStopsOffering(PipeBeds.Named named, Family family) {
        PipeBed bed = named.make().get();
        family.line(bed, ORIGIN, EnumFacing.EAST, 6);
        bed.attach(ORIGIN, EnumFacing.WEST, family.machine());
        TileEntity machine = family.machine();
        family.offers(machine, false);
        bed.attach(ORIGIN.east(5), EnumFacing.EAST, machine);
        bed.tick();
        assertFalse(family.ask(bed, ORIGIN, EnumFacing.WEST), "it offers nothing yet");
        family.offers(machine, true);
        boolean answered = false;
        for (int tick = 0; tick <= 200 && !answered; tick++) {
            bed.tick();
            answered = family.ask(bed, ORIGIN, EnumFacing.WEST);
        }
        assertTrue(answered, "it answers within 200 ticks of offering");

        family.offers(machine, false);
        assertFalse(family.ask(bed, ORIGIN, EnumFacing.WEST), "and not once it has stopped");
        assertEquals(1, family.answered(machine));
        family.offers(machine, true);
        assertTrue(family.ask(bed, ORIGIN, EnumFacing.WEST), "and again when it offers again");
    }

    /**
     * Paint does not stop a line from answering, but it decides how far the glow goes: from the end asked, as far as
     * the pipes are of one colour or unpainted.
     */
    @ParameterizedTest
    @MethodSource("bedsAndFamilies")
    void aLineGlowsAsFarAsItsPaintIsOfOneColour(PipeBeds.Named named, Family family) {
        PipeBed bed = named.make().get();
        family.line(bed, ORIGIN, EnumFacing.EAST, 6);
        bed.attach(ORIGIN, EnumFacing.WEST, family.machine());
        bed.attach(ORIGIN.east(5), EnumFacing.EAST, family.machine());
        for (int pipe = 0; pipe < 3; pipe++) bed.paint(ORIGIN.east(pipe), 0xFF0000);
        for (int pipe = 3; pipe < 6; pipe++) bed.paint(ORIGIN.east(pipe), 0x0000FF);
        bed.tick();
        assertTrue(family.ask(bed, ORIGIN, EnumFacing.WEST), "a line painted two colours answers");
        for (int pipe = 0; pipe < 6; pipe++) {
            assertEquals(pipe < 3, bed.lit(ORIGIN.east(pipe)), "only the half asked glows, pipe " + pipe);
        }
        assertTrue(family.ask(bed, ORIGIN.east(5), EnumFacing.EAST));
        for (int pipe = 0; pipe < 6; pipe++) assertTrue(bed.lit(ORIGIN.east(pipe)), "each half for its own end");

        bed = named.make().get();
        family.line(bed, ORIGIN, EnumFacing.EAST, 6);
        bed.attach(ORIGIN, EnumFacing.WEST, family.machine());
        bed.attach(ORIGIN.east(5), EnumFacing.EAST, family.machine());
        bed.paint(ORIGIN.east(1), 0xFF0000);
        bed.paint(ORIGIN.east(4), 0x0000FF);
        bed.tick();
        assertTrue(family.ask(bed, ORIGIN, EnumFacing.WEST));
        assertTrue(allLit(bed, ORIGIN, EnumFacing.EAST, 6), "unpainted pipes carry the glow between any colours");
    }
}
