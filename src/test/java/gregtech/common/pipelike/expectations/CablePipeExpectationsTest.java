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
}
