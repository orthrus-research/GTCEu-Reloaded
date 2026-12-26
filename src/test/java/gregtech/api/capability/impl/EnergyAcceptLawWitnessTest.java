package gregtech.api.capability.impl;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.BootstrapExtension;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.util.GTUtility;
import gregtech.api.util.world.DummyWorld;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Witness for the law {@code ech_accepted} of the project's formal laws: runs
 * {@link EnergyContainerHandler#acceptEnergyFromNetwork} against the vectors its model emits
 * ({@code vectors/energy_accept.csv} there, copied byte for byte to {@code gregtech/laws/energy_accept.csv}).
 *
 * <p>Each row is one call with {@code side == null} and {@code voltage <= inputVoltage} (the over-voltage branch is
 * outside the model). Rows with a non-zero shift reach longs near {@link Long#MAX_VALUE}: the model computed the small
 * values, and the shift laws say adding the shift to the named columns keeps the outputs equal.
 */
@ExtendWith(BootstrapExtension.class)
public class EnergyAcceptLawWitnessTest {

    private static final String VECTORS = "/gregtech/laws/energy_accept.csv";
    private static final int EXPECTED_ROWS = 27;

    record Vector(
            String name,
            long capacity,
            long stored,
            long limit,
            long used,
            long inputVoltage,
            long voltage,
            long offer,
            long accepted,
            long storedAfter,
            long usedAfter) {

        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Vector> vectors() throws IOException {
        return load().stream();
    }

    static List<Vector> load() throws IOException {
        List<Vector> rows = new ArrayList<>();
        try (InputStream in = EnergyAcceptLawWitnessTest.class.getResourceAsStream(VECTORS)) {
            assertNotNull(in, VECTORS);
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String header = reader.readLine();
            assertEquals(
                    "name,k_store,k_limit,k_offer,capacity,stored,limit,used,input_voltage,voltage,offer,"
                            + "accepted,stored_after,used_after,offer_shift_ok",
                    header);
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) continue;
                String[] f = line.split(",", -1);
                assertEquals(15, f.length, line);
                long kStore = Long.parseLong(f[1]);
                long kLimit = Long.parseLong(f[2]);
                long kOffer = Long.parseLong(f[3]);
                if (kOffer != 0) assertTrue(Boolean.parseBoolean(f[14]), "offer shift outside its law: " + line);
                rows.add(new Vector(
                        f[0],
                        Math.addExact(kStore, Long.parseLong(f[4])),
                        Math.addExact(kStore, Long.parseLong(f[5])),
                        Math.addExact(kLimit, Long.parseLong(f[6])),
                        Math.addExact(kLimit, Long.parseLong(f[7])),
                        Long.parseLong(f[8]),
                        Long.parseLong(f[9]),
                        Math.addExact(kOffer, Long.parseLong(f[10])),
                        Long.parseLong(f[11]),
                        Math.addExact(kStore, Long.parseLong(f[12])),
                        Math.addExact(kLimit, Long.parseLong(f[13]))));
            }
        }
        return rows;
    }

    @Test
    public void everyVectorIsRead() throws IOException {
        List<Vector> rows = load();
        assertEquals(EXPECTED_ROWS, rows.size());
        assertTrue(rows.stream().anyMatch(v -> v.capacity() == Long.MAX_VALUE));
        assertTrue(rows.stream().anyMatch(v -> v.limit() == Long.MAX_VALUE));
        assertTrue(rows.stream().anyMatch(v -> v.offer() == Long.MAX_VALUE));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("vectors")
    public void javaMatchesTheModel(Vector v) {
        assertTrue(v.voltage() <= v.inputVoltage(), "the over-voltage branch is outside the model");
        WitnessMachine machine = new WitnessMachine();
        EnergyContainerHandler container =
                new EnergyContainerHandler(machine, v.capacity(), v.inputVoltage(), v.limit(), 0L, 0L);
        container.energyStored = v.stored();
        container.amps = v.used();

        long accepted = container.acceptEnergyFromNetwork(null, v.voltage(), v.offer());

        assertEquals(v.accepted(), accepted, "accepted amperes");
        assertEquals(v.storedAfter(), container.getEnergyStored(), "stored energy after");
        assertEquals(v.usedAfter(), container.amps, "amperes used this tick after");
        assertFalse(machine.exploded, "explosion");
    }

    private static class WitnessMachine extends MetaTileEntity {

        private boolean exploded;

        private WitnessMachine() {
            super(GTUtility.gregtechId("energy_accept_law_witness"));
        }

        @Override
        public MetaTileEntity createMetaTileEntity(IGregTechTileEntity tileEntity) {
            return new WitnessMachine();
        }

        @Override
        public World getWorld() {
            return DummyWorld.INSTANCE;
        }

        @Override
        public void markDirty() {}

        @Override
        public void doExplosion(float explosionPower) {
            this.exploded = true;
        }
    }
}
