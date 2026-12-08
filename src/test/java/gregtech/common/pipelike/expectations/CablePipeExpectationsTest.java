package gregtech.common.pipelike.expectations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.Bootstrap;
import gregtech.api.capability.GregtechCapabilities;
import gregtech.api.capability.IEnergyContainer;
import gregtech.common.pipelike.expectations.PipeProbes.EnergyLoad;
import java.util.List;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * What a machine of another mod can rely on when cables stand between it and a generator. A cable holds no energy: a
 * packet offered at a cable's face is taken by machines on the net during that call, and the call answers with the
 * amperes taken.
 */
class CablePipeExpectationsTest {

    private static final BlockPos ORIGIN = new BlockPos(0, 64, 0);
    private static final long VOLTAGE = 32;
    private static final int AMPERAGE = 16;
    private static final int LOSS = 1;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    static List<PipeBeds.Named> beds() {
        return PipeBeds.all();
    }

    /** The face a generator standing west of the line's first cable emits into. */
    private static IEnergyContainer entry(PipeBed bed) {
        bed.open(ORIGIN, EnumFacing.WEST);
        IEnergyContainer face = bed.face(ORIGIN, EnumFacing.WEST, GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER);
        assertNotNull(face, "an open cable face offers an energy container");
        return face;
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aPacketArrivesLessTheLossOfEveryCableItCrossed(PipeBeds.Named named) {
        for (int length : new int[] {1, 4, 20}) {
            PipeBed bed = named.make().get();
            bed.cableLine(ORIGIN, EnumFacing.EAST, length, VOLTAGE, AMPERAGE, LOSS);
            EnergyLoad load = bed.attach(ORIGIN.east(length - 1), EnumFacing.EAST, new EnergyLoad(VOLTAGE, 1));
            IEnergyContainer face = entry(bed);
            bed.tick();
            assertEquals(1, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 1), "one ampere is taken");
            assertEquals(1, load.packets);
            assertEquals(VOLTAGE - (long) LOSS * length, load.lowestVoltage, "voltage after " + length + " cables");
        }
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aMachineBeyondTheLossGetsNothing(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        int length = (int) VOLTAGE; // loss eats the whole voltage
        bed.cableLine(ORIGIN, EnumFacing.EAST, length, VOLTAGE, AMPERAGE, LOSS);
        EnergyLoad load = bed.attach(ORIGIN.east(length - 1), EnumFacing.EAST, new EnergyLoad(VOLTAGE, 1));
        IEnergyContainer face = entry(bed);
        bed.tick();
        assertEquals(0, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 1));
        assertEquals(0, load.packets);
    }

    /**
     * Where cables form a mesh there are many routes to a machine, and the loss is that of the route the network
     * settles on. A machine can rely on losing no less than the shortest route costs. The network as it was does not
     * take the shortest route: it follows one winding route through the mesh, so a machine three cables from its
     * generator can lose seventeen volts, and one far enough across a mesh gets nothing; the figures in the table are
     * its. With {@link PipeBed.Revision#LEAST_COST_ROUTES} the route taken is the one that loses least, so the loss
     * is the shortest route's and the far machine is reached.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void acrossAMeshAPacketLosesWhatTheRouteTakenCostsNotTheShortest(PipeBeds.Named named) {
        boolean leastCost = named.make().get().revisions().contains(PipeBed.Revision.LEAST_COST_ROUTES);
        long voltage = 512;
        int side = 8;
        // generator x, z; machine x, z; volts lost on the winding route
        int[][] cases = {{1, 0, 3, 0, 17}, {1, 1, 3, 1, 5}, {0, 0, 7, 0, 42}, {0, 0, 7, 7, 47}, {7, 7, 6, 7, 2}};
        for (int[] c : cases) {
            PipeBed bed = named.make().get();
            for (int z = 0; z < side; z++) {
                for (int x = 0; x < side; x++) bed.cable(ORIGIN.add(x, 0, z), voltage, AMPERAGE, LOSS);
            }
            BlockPos generator = ORIGIN.add(c[0], 0, c[1]);
            EnergyLoad load = bed.attach(ORIGIN.add(c[2], 0, c[3]), EnumFacing.UP, new EnergyLoad(voltage, 1));
            bed.open(generator, EnumFacing.UP);
            IEnergyContainer face =
                    bed.face(generator, EnumFacing.UP, GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER);
            assertNotNull(face);
            bed.tick();
            String route = "from " + c[0] + "," + c[1] + " to " + c[2] + "," + c[3];
            assertEquals(1, face.acceptEnergyFromNetwork(EnumFacing.UP, voltage, 1), route);
            long lost = voltage - load.lowestVoltage;
            int shortest = (Math.abs(c[0] - c[2]) + Math.abs(c[1] - c[3]) + 1) * LOSS;
            assertTrue(lost >= shortest, route + " lost " + lost + ", less than the shortest route's " + shortest);
            assertEquals(
                    leastCost ? shortest : c[4],
                    lost,
                    "volts lost " + route + " (the shortest route costs " + shortest + ")");
        }

        // a larger mesh: 32 cables along one side would cost 32 volts of 512, and the route taken costs them all
        PipeBed bed = named.make().get();
        for (int z = 0; z < 32; z++) {
            for (int x = 0; x < 32; x++) bed.cable(ORIGIN.add(x, 0, z), voltage, AMPERAGE, LOSS);
        }
        EnergyLoad far = bed.attach(ORIGIN.add(31, 0, 0), EnumFacing.UP, new EnergyLoad(voltage, 1));
        bed.open(ORIGIN, EnumFacing.UP);
        IEnergyContainer face = bed.face(ORIGIN, EnumFacing.UP, GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER);
        assertNotNull(face);
        bed.tick();
        if (leastCost) {
            assertEquals(1, face.acceptEnergyFromNetwork(EnumFacing.UP, voltage, 1), "the far machine is reached");
            assertEquals(voltage - 32, far.lowestVoltage, "along the side, losing a volt a cable");
        } else {
            assertEquals(0, face.acceptEnergyFromNetwork(EnumFacing.UP, voltage, 1), "nothing is taken");
            assertEquals(0, far.packets, "the machine along the side of a 32 by 32 mesh gets nothing");
        }
    }

    @ParameterizedTest
    @MethodSource("beds")
    void theAnswerIsTheAmperesMachinesTookNearestFirst(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.cableLine(ORIGIN, EnumFacing.EAST, 10, VOLTAGE, AMPERAGE, LOSS);
        EnergyLoad near = bed.attach(ORIGIN.east(1), EnumFacing.UP, new EnergyLoad(VOLTAGE, 2));
        EnergyLoad middle = bed.attach(ORIGIN.east(5), EnumFacing.UP, new EnergyLoad(VOLTAGE, 2));
        EnergyLoad far = bed.attach(ORIGIN.east(9), EnumFacing.EAST, new EnergyLoad(VOLTAGE, 2));
        IEnergyContainer face = entry(bed);
        bed.tick();
        assertEquals(3, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 3), "three amperes offered and taken");
        assertEquals(2, near.packets, "the nearest machine takes all it accepts");
        assertEquals(1, middle.packets, "the next one takes the rest");
        assertEquals(0, far.packets);
        assertEquals(3, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 8), "only what is still accepted");
        assertEquals(2, far.packets);
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aMachineTakesItsAmperesOncePerTick(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.cableLine(ORIGIN, EnumFacing.EAST, 3, VOLTAGE, AMPERAGE, LOSS);
        EnergyLoad load = bed.attach(ORIGIN.east(2), EnumFacing.EAST, new EnergyLoad(VOLTAGE, 2));
        IEnergyContainer face = entry(bed);
        long taken = 0;
        for (int tick = 0; tick < 100; tick++) {
            bed.tick();
            taken += face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 8);
        }
        assertEquals(200, taken, "two amperes a tick for a hundred ticks");
        assertEquals(200 * (VOLTAGE - 3 * LOSS), load.received, "energy received is amperes times the voltage left");
    }

    @ParameterizedTest
    @MethodSource("beds")
    void energyDoesNotReturnToTheMachineItCameFrom(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.cableLine(ORIGIN, EnumFacing.EAST, 3, VOLTAGE, AMPERAGE, LOSS);
        EnergyLoad origin = bed.attach(ORIGIN, EnumFacing.WEST, new EnergyLoad(VOLTAGE, 8)); // the emitter
        IEnergyContainer face = bed.face(ORIGIN, EnumFacing.WEST, GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER);
        bed.tick();
        assertEquals(0, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 4), "with no other machine, none taken");
        assertEquals(0, origin.packets, "and none sent back to the machine behind the entry face");
        EnergyLoad far = bed.attach(ORIGIN.east(2), EnumFacing.EAST, new EnergyLoad(VOLTAGE, 1));
        for (int tick = 0; tick <= 200; tick++) bed.tick();
        assertEquals(1, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 4), "only the other machine takes");
        assertEquals(1, far.packets);
        assertEquals(0, origin.packets, "though the machine behind the entry face is nearer and has room");
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aBrokenLineStopsDeliveringAtOnce(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.cableLine(ORIGIN, EnumFacing.EAST, 8, VOLTAGE, AMPERAGE, LOSS);
        EnergyLoad load = bed.attach(ORIGIN.east(7), EnumFacing.EAST, new EnergyLoad(VOLTAGE, 8));
        IEnergyContainer face = entry(bed);
        bed.tick();
        assertEquals(1, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 1));
        bed.breakPipe(ORIGIN.east(4));
        assertEquals(0, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 1), "nothing crosses the gap");
        assertEquals(1, load.packets);
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aPacketAboveTheCablesVoltageArrivesAtTheCablesVoltageAndHeatsIt(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.cableLine(ORIGIN, EnumFacing.EAST, 3, VOLTAGE, AMPERAGE, LOSS);
        EnergyLoad load = bed.attach(ORIGIN.east(2), EnumFacing.EAST, new EnergyLoad(VOLTAGE * 4, 1));
        IEnergyContainer face = entry(bed);
        bed.tick();
        assertEquals(1, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE * 4, 1), "the ampere is still taken");
        assertEquals(VOLTAGE, load.lowestVoltage, "at the cable's voltage, the excess lost");
        bed.tick();
        for (int i = 0; i < 3; i++) assertTrue(bed.cableHeat(ORIGIN.east(i)) > 0, "every cable crossed is hot");
    }

    /** Heat builds at a fixed step, and past 1500 degrees insulation goes by chance each tick, so the tick is a range. */
    @ParameterizedTest
    @MethodSource("beds")
    void aCableKeptAboveItsVoltageDoesNotLast(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.cableLine(ORIGIN, EnumFacing.EAST, 3, VOLTAGE, AMPERAGE, LOSS);
        bed.attach(ORIGIN.east(2), EnumFacing.EAST, new EnergyLoad(VOLTAGE * 4, 1));
        IEnergyContainer face = entry(bed);
        int ticks = ticksUntilOneIsLost(bed, face, VOLTAGE * 4, 1);
        assertTrue(ticks >= 20 && ticks <= 100, "a cable lasts seconds, not ticks and not minutes: " + ticks);
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aBareWireKeptAboveItsVoltageBurnsAndCarriesNothingMore(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.wireLine(ORIGIN, EnumFacing.EAST, 3, VOLTAGE, AMPERAGE, 2 * LOSS);
        EnergyLoad load = bed.attach(ORIGIN.east(2), EnumFacing.EAST, new EnergyLoad(VOLTAGE * 4, 1));
        IEnergyContainer face = entry(bed);
        int ticks = ticksUntilOneIsLost(bed, face, VOLTAGE * 4, 1);
        assertEquals(77, ticks, "the tick the wire burns");
        long before = load.packets;
        for (int i = 0; i < 20; i++) {
            bed.tick();
            // a generator may still hold the face of a wire that is gone
            assertEquals(0, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE * 4, 1), "nothing is taken");
        }
        assertEquals(before, load.packets, "and nothing arrives");
    }

    @ParameterizedTest
    @MethodSource("beds")
    void amperesAboveTheRatingStillArriveAndBurnABareWire(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.wireLine(ORIGIN, EnumFacing.EAST, 3, VOLTAGE, 1, 2 * LOSS);
        EnergyLoad load = bed.attach(ORIGIN.east(2), EnumFacing.EAST, new EnergyLoad(VOLTAGE, 4));
        IEnergyContainer face = entry(bed);
        bed.tick();
        assertEquals(4, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 4), "a wire does not cap amperes");
        assertEquals(4, load.packets);
        bed.tick();
        for (int i = 0; i < 3; i++) assertTrue(bed.cableHeat(ORIGIN.east(i)) > 0, "every wire crossed is hot");
        int ticks = 2 + ticksUntilOneIsLost(bed, face, VOLTAGE, 4);
        assertEquals(25, ticks, "the tick the wire burns");
    }

    /** Offers the packet every tick until one of the three conductors no longer stands as placed. */
    private static int ticksUntilOneIsLost(PipeBed bed, IEnergyContainer face, long voltage, long amperes) {
        int ticks = 0;
        while (bed.intact(ORIGIN) && bed.intact(ORIGIN.east(1)) && bed.intact(ORIGIN.east(2)) && ticks < 1000) {
            bed.tick();
            ticks++;
            face.acceptEnergyFromNetwork(EnumFacing.WEST, voltage, amperes);
        }
        return ticks;
    }

    @ParameterizedTest
    @MethodSource("beds")
    void aCableWithinItsRatingStaysCold(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.cableLine(ORIGIN, EnumFacing.EAST, 3, VOLTAGE, 4, LOSS);
        bed.attach(ORIGIN.east(2), EnumFacing.EAST, new EnergyLoad(VOLTAGE, 4));
        IEnergyContainer face = entry(bed);
        for (int tick = 0; tick < 200; tick++) {
            bed.tick();
            assertEquals(4, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 4));
        }
        for (int i = 0; i < 3; i++) assertEquals(0, bed.cableHeat(ORIGIN.east(i)), "no heat at the rating");
    }

    /**
     * A line fed from both ends: every tick two packets of one ampere cross it eastwards from 32 volts and one crosses
     * it westwards from 24. Each cable counts the amperes that crossed it and, for each packet, the voltage that packet
     * still had there, so along the line the amperes read the same and the volts differ from cable to cable.
     */
    private static final class TwoWayLine {

        static final int LENGTH = 10;
        static final long EAST_VOLTAGE = 32;
        static final long WEST_VOLTAGE = 24;

        final PipeBed bed;
        final IEnergyContainer west;
        final IEnergyContainer east;

        TwoWayLine(PipeBed bed) {
            this.bed = bed;
            bed.cableLine(ORIGIN, EnumFacing.EAST, LENGTH, EAST_VOLTAGE, AMPERAGE, LOSS);
            // the machine at the west end refuses what the west generator offers, and so is fed only from the east
            bed.attach(ORIGIN, EnumFacing.UP, new EnergyLoad(16, 1));
            bed.attach(ORIGIN.east(LENGTH - 1), EnumFacing.UP, new EnergyLoad(EAST_VOLTAGE, 2));
            west = entry(bed);
            bed.open(ORIGIN.east(LENGTH - 1), EnumFacing.EAST);
            east = bed.face(ORIGIN.east(LENGTH - 1), EnumFacing.EAST, GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER);
            assertNotNull(east);
        }

        void tickAndCarry() {
            bed.tick();
            carry();
        }

        void carry() {
            assertEquals(1, west.acceptEnergyFromNetwork(EnumFacing.WEST, EAST_VOLTAGE, 1));
            assertEquals(1, west.acceptEnergyFromNetwork(EnumFacing.WEST, EAST_VOLTAGE, 1));
            assertEquals(1, east.acceptEnergyFromNetwork(EnumFacing.EAST, WEST_VOLTAGE, 1));
        }

        /** The volts the cable {@code i} cables east of the first counts in a tick: both ways' packets, as they are there. */
        static long voltsPerTick(int i) {
            return 2 * eastwardsAt(i) + westwardsAt(i);
        }

        static long eastwardsAt(int i) {
            return EAST_VOLTAGE - (long) LOSS * (i + 1);
        }

        static long westwardsAt(int i) {
            return WEST_VOLTAGE - (long) LOSS * (LENGTH - i);
        }

        void assertReadings(double ticksOfFlow, boolean flowedThisTick, String when) {
            for (int i = 0; i < LENGTH; i++) {
                PipeBed.CableReading reading = bed.cableReading(ORIGIN.east(i));
                String cable = "cable " + i + " " + when;
                assertEquals(3 * ticksOfFlow / 20, reading.amperes(), 1e-9, "amperes at " + cable);
                assertEquals(voltsPerTick(i) * ticksOfFlow / 20, reading.volts(), 1e-9, "volts at " + cable);
                assertEquals(
                        flowedThisTick ? Math.max(eastwardsAt(i), westwardsAt(i)) : 0,
                        reading.peak(),
                        "peak voltage at " + cable);
            }
        }
    }

    @ParameterizedTest
    @MethodSource("beds")
    void everyCableReadsTheAmperesThatCrossedItAndTheVoltageTheyHadThere(PipeBeds.Named named) {
        TwoWayLine line = new TwoWayLine(named.make().get());
        for (int tick = 1; tick <= 5; tick++) line.tickAndCarry();
        line.assertReadings(5, true, "after five ticks");
        for (int tick = 6; tick <= 30; tick++) line.tickAndCarry();
        line.assertReadings(20, true, "in steady flow");
        line.bed.tick();
        line.assertReadings(19, false, "a tick after the flow stopped");
    }

    /** A cable's readings are its own: joining, cutting or loading another part of the network does not disturb them. */
    @ParameterizedTest
    @MethodSource("beds")
    void whatACableReadsIsNotDisturbedByChangesElsewhereOnTheNetwork(PipeBeds.Named named) {
        TwoWayLine line = new TwoWayLine(named.make().get());
        PipeBed bed = line.bed;
        BlockPos spur = ORIGIN.east(4).north();
        for (int tick = 1; tick <= 30; tick++) line.tickAndCarry();
        bed.cableLine(spur, EnumFacing.NORTH, 3, TwoWayLine.EAST_VOLTAGE, AMPERAGE, LOSS);
        line.assertReadings(20, true, "after a spur was joined to the line");
        line.tickAndCarry();
        bed.breakPipe(spur.north());
        line.assertReadings(20, true, "after the spur was cut");
        line.tickAndCarry();
        bed.attach(ORIGIN.east(6), EnumFacing.UP, new EnergyLoad(1, 1));
        line.assertReadings(20, true, "after a machine was put on the line");
        line.tickAndCarry();
        bed.breakPipe(spur);
        line.assertReadings(20, true, "after the spur was taken away");
        for (int tick = 0; tick < 5; tick++) line.tickAndCarry();
        line.assertReadings(20, true, "five ticks on");
    }

    /**
     * A burst of four amperes in one tick, and then nothing. Read every tick, a cable shows a fifth of an ampere for a
     * second and then none. The cables as they were keep the burst in a ring of twenty ticks that only moves on when
     * the cable is read or crossed, and that clears the wrong ticks when it moves on by more than one: a cable looked
     * at once ten ticks after the burst still shows it twenty-five ticks after. With
     * {@link PipeBed.Revision#READINGS_ARE_TRUE_AVERAGES} a reading does not depend on when the cable was last
     * looked at.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void aBurstIsReadForASecondOnACableThatIsWatched(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        boolean trueAverages = bed.revisions().contains(PipeBed.Revision.READINGS_ARE_TRUE_AVERAGES);
        bed.cableLine(ORIGIN, EnumFacing.EAST, 6, VOLTAGE, AMPERAGE, LOSS);
        bed.attach(ORIGIN.east(5), EnumFacing.EAST, new EnergyLoad(VOLTAGE, 4));
        IEnergyContainer face = entry(bed);
        BlockPos watched = ORIGIN.east(1);
        BlockPos seldomRead = ORIGIN.east(3);
        for (int tick = 0; tick < 30; tick++) bed.tick();
        assertEquals(4, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 4));
        for (int after = 0; after < 25; after++) {
            assertEquals(after < 20 ? 0.2 : 0, bed.cableReading(watched).amperes(), 1e-9, after + " ticks after");
            if (after == 10) assertEquals(0.2, bed.cableReading(seldomRead).amperes(), 1e-9, "ten ticks after");
            bed.tick();
        }
        assertEquals(0, bed.cableReading(watched).amperes(), 1e-9, "the watched cable, 25 ticks after");
        assertEquals(
                trueAverages ? 0 : 0.2,
                bed.cableReading(seldomRead).amperes(),
                1e-9,
                "the cable read once in between, 25 ticks after");
    }

    /**
     * Every packet that takes the amperes a cable carried this tick past its rating heats it, by forty degrees for
     * each ampere the tick's total then stands over: two amperes over in one packet is eighty degrees, the same two
     * amperes over in two packets is forty and then eighty.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void eachPacketPastTheRatingHeatsByWhatTheTicksTotalIsThenOver(PipeBeds.Named named) {
        for (boolean inOnePacket : new boolean[] {true, false}) {
            PipeBed bed = named.make().get();
            bed.cableLine(ORIGIN, EnumFacing.EAST, 5, VOLTAGE, 2, LOSS);
            bed.attach(ORIGIN.east(4), EnumFacing.EAST, new EnergyLoad(VOLTAGE, 4));
            IEnergyContainer face = entry(bed);
            bed.tick();
            if (inOnePacket) {
                assertEquals(4, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 4));
            } else {
                for (int i = 0; i < 4; i++) assertEquals(1, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 1));
            }
            bed.tick();
            for (int i = 0; i < 5; i++) {
                assertEquals(
                        inOnePacket ? 80 : 120,
                        bed.cableHeat(ORIGIN.east(i)),
                        "heat of cable " + i + (inOnePacket ? " after one packet" : " after four packets"));
            }
        }
    }

    /** The amperes a cable carried this tick still count against its rating after the network changes elsewhere. */
    @ParameterizedTest
    @MethodSource("beds")
    void amperesOfTheTickStillCountAfterTheNetworkChangesElsewhere(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.cableLine(ORIGIN, EnumFacing.EAST, 5, VOLTAGE, 2, LOSS);
        BlockPos spur = ORIGIN.east(2).north();
        bed.cableLine(spur, EnumFacing.NORTH, 3, VOLTAGE, 2, LOSS);
        bed.attach(ORIGIN.east(4), EnumFacing.EAST, new EnergyLoad(VOLTAGE, 4));
        IEnergyContainer face = entry(bed);
        bed.tick();
        assertEquals(2, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 2), "at the rating");
        bed.breakPipe(spur.north());
        assertEquals(1, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 1), "one ampere over");
        bed.breakPipe(spur);
        assertEquals(1, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 1), "two amperes over");
        bed.tick();
        for (int i = 0; i < 5; i++) assertEquals(120, bed.cableHeat(ORIGIN.east(i)), "heat of cable " + i);
        assertEquals(0, bed.cableHeat(spur.north(2)), "the cut-off spur carried nothing");
    }

    /**
     * A packet above a cable's voltage heats it for that, and its amperes count against the rating like any other's:
     * with two amperes allowed, one such ampere and then two ordinary ones make the last of them one over.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void amperesOfAPacketAboveTheVoltageCountAgainstTheRatingToo(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.cableLine(ORIGIN, EnumFacing.EAST, 5, VOLTAGE, 2, LOSS);
        bed.attach(ORIGIN.east(4), EnumFacing.EAST, new EnergyLoad(VOLTAGE, 3));
        IEnergyContainer face = entry(bed);
        bed.tick();
        assertEquals(1, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE * 4, 1), "above the voltage");
        assertEquals(1, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 1), "the second ampere");
        bed.tick();
        for (int i = 0; i < 5; i++) assertEquals(36, bed.cableHeat(ORIGIN.east(i)), "for the voltage, cable " + i);

        PipeBed over = named.make().get();
        over.cableLine(ORIGIN, EnumFacing.EAST, 5, VOLTAGE, 2, LOSS);
        over.attach(ORIGIN.east(4), EnumFacing.EAST, new EnergyLoad(VOLTAGE, 3));
        face = entry(over);
        over.tick();
        assertEquals(1, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE * 4, 1), "above the voltage");
        assertEquals(1, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 1), "the second ampere");
        assertEquals(1, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 1), "the third, one over");
        over.tick();
        for (int i = 0; i < 5; i++) assertEquals(76, over.cableHeat(ORIGIN.east(i)), "and for the ampere, cable " + i);
    }

    /**
     * A machine may change the network while it takes its share of a packet, here by breaking a cable further along.
     * With {@link PipeBed.Revision#CALLS_FOLLOW_CHANGES_MADE_DURING_THEM} the rest of the packet goes only where the
     * cables still lead; the network as it was goes on down the routes it had when the call began, and so feeds the
     * machine beyond the gap once more. Either way the next packet does not cross.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void aMachineThatBreaksACableWhileTakingPowerCutsOffWhatLiesBeyond(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        boolean atOnce = bed.revisions().contains(PipeBed.Revision.CALLS_FOLLOW_CHANGES_MADE_DURING_THEM);
        bed.cableLine(ORIGIN, EnumFacing.EAST, 8, VOLTAGE, AMPERAGE, LOSS);
        EnergyLoad near = bed.attach(ORIGIN.east(1), EnumFacing.UP, new EnergyLoad(VOLTAGE, 1));
        EnergyLoad middle = bed.attach(ORIGIN.east(3), EnumFacing.UP, new EnergyLoad(VOLTAGE, 1));
        EnergyLoad far = bed.attach(ORIGIN.east(7), EnumFacing.EAST, new EnergyLoad(VOLTAGE, 1));
        near.whenTaking = () -> {
            if (bed.intact(ORIGIN.east(5))) bed.breakPipe(ORIGIN.east(5));
        };
        IEnergyContainer face = entry(bed);
        bed.tick();
        assertEquals(atOnce ? 2 : 3, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 3));
        assertEquals(1, near.packets);
        assertEquals(1, middle.packets, "the machine this side of the gap is fed in the same call");
        assertEquals(atOnce ? 0 : 1, far.packets);
        bed.tick();
        assertEquals(2, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 3), "the next packet stops at the gap");
        assertEquals(atOnce ? 0 : 1, far.packets);
    }

    /** Paint is for telling cables apart: cables painted different colours carry power to one another. */
    @ParameterizedTest
    @MethodSource("beds")
    void cablesPaintedDifferentColoursStillCarryPowerToOneAnother(PipeBeds.Named named) {
        PipeBed bed = named.make().get();
        bed.cableLine(ORIGIN, EnumFacing.EAST, 6, VOLTAGE, AMPERAGE, LOSS);
        EnergyLoad load = bed.attach(ORIGIN.east(5), EnumFacing.EAST, new EnergyLoad(VOLTAGE, 1));
        IEnergyContainer face = entry(bed);
        bed.tick();
        bed.paint(ORIGIN.east(2), 0xFF0000);
        bed.paint(ORIGIN.east(3), 0x0000FF);
        assertEquals(1, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 1));
        assertEquals(1, load.packets);
        for (int tick = 0; tick <= 200; tick++) bed.tick();
        assertEquals(1, face.acceptEnergyFromNetwork(EnumFacing.WEST, VOLTAGE, 1), "and ten seconds later");
        assertEquals(2, load.packets);
    }

    /**
     * Two machines as near a generator as each other, one down a branch to the west and one down a branch to the
     * north, and power for one. Whichever was built first, the same machine is served every tick. With
     * {@link PipeBed.Revision#LEAST_COST_ROUTES} it is the one whose cable stands at the lesser position, here the
     * west one; the network as it was serves the one its walk meets first, here the north one.
     */
    @ParameterizedTest
    @MethodSource("beds")
    void ofTwoMachinesEquallyNearTheSameOneIsServedEveryTime(PipeBeds.Named named) {
        for (boolean northBuiltFirst : new boolean[] {false, true}) {
            PipeBed bed = named.make().get();
            boolean leastCost = bed.revisions().contains(PipeBed.Revision.LEAST_COST_ROUTES);
            BlockPos centre = ORIGIN.add(2, 0, 2);
            bed.cable(centre, VOLTAGE, AMPERAGE, LOSS);
            EnergyLoad west = new EnergyLoad(VOLTAGE, 1);
            EnergyLoad north = new EnergyLoad(VOLTAGE, 1);
            for (boolean northNow : new boolean[] {northBuiltFirst, !northBuiltFirst}) {
                EnumFacing way = northNow ? EnumFacing.NORTH : EnumFacing.WEST;
                bed.cableLine(centre.offset(way), way, 2, VOLTAGE, AMPERAGE, LOSS);
                bed.attach(centre.offset(way, 2), EnumFacing.UP, northNow ? north : west);
            }
            bed.open(centre, EnumFacing.DOWN);
            IEnergyContainer face = bed.face(centre, EnumFacing.DOWN, GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER);
            assertNotNull(face);
            for (int tick = 0; tick < 5; tick++) {
                bed.tick();
                assertEquals(1, face.acceptEnergyFromNetwork(EnumFacing.DOWN, VOLTAGE, 1));
            }
            String built = northBuiltFirst ? "with the north branch built first" : "with the west branch built first";
            assertEquals(leastCost ? 5 : 0, west.packets, "the west machine, " + built);
            assertEquals(leastCost ? 0 : 5, north.packets, "the north machine, " + built);
        }
    }
}
