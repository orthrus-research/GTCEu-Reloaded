package gregtech.common.metatileentities.multiblock;

import static gregtech.common.metatileentities.multi.electric.MetaTileEntityPowerSubstation.MAX_BATTERY_LAYERS;
import static gregtech.common.metatileentities.multi.electric.MetaTileEntityPowerSubstation.PASSIVE_DRAIN_DIVISOR;
import static gregtech.common.metatileentities.multi.electric.MetaTileEntityPowerSubstation.PASSIVE_DRAIN_MAX_PER_STORAGE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.Bootstrap;
import gregtech.api.metatileentity.multiblock.IBatteryData;
import gregtech.api.util.random.XoShiRo256PlusPlusRandom;
import gregtech.common.metatileentities.multi.electric.MetaTileEntityPowerSubstation.PowerStationEnergyBank;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

public class PowerSubstationTest {

    @BeforeAll
    public static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    public void Test_1_Slot() {
        PowerStationEnergyBank storage = createStorage(100);
        assertEquals(bigInt(100), storage.getCapacity());

        // Random fill and drain tests
        assertEquals(50L, storage.fill(50));
        assertEquals(bigInt(50), storage.getStored());
        assertEquals(50L, storage.fill(100));
        assertEquals(bigInt(100), storage.getStored());
        assertEquals(0L, storage.fill(100));
        assertEquals(bigInt(100), storage.getStored());

        assertEquals(50L, storage.drain(50));
        assertEquals(bigInt(50), storage.getStored());
        assertEquals(50L, storage.drain(100));
        assertEquals(bigInt(0), storage.getStored());
        assertEquals(0L, storage.drain(100));
        assertEquals(bigInt(0), storage.getStored());

        // Fully fill and drain
        assertEquals(100L, storage.fill(100));
        assertEquals(bigInt(100), storage.getStored());
        assertEquals(0L, storage.fill(100));
        assertEquals(bigInt(100), storage.getStored());

        assertEquals(100L, storage.drain(100));
        assertEquals(bigInt(0), storage.getStored());
        assertEquals(0L, storage.drain(100));
        assertEquals(bigInt(0), storage.getStored());

        // Try to overfill and overdrain
        assertEquals(100L, storage.fill(1000));
        assertEquals(bigInt(100), storage.getStored());

        assertEquals(100L, storage.drain(1000));
        assertEquals(bigInt(0), storage.getStored());
    }

    @Test
    public void Test_4_Slot_Equal_Sizes() {
        PowerStationEnergyBank storage = createStorage(100, 100, 100, 100);
        assertEquals(bigInt(400), storage.getCapacity());

        // No overlap of slots
        assertEquals(100L, storage.fill(100));
        assertEquals(bigInt(100), storage.getStored());
        assertEquals(100L, storage.fill(100));
        assertEquals(bigInt(200), storage.getStored());
        assertEquals(100L, storage.fill(100));
        assertEquals(bigInt(300), storage.getStored());
        assertEquals(100L, storage.fill(100));
        assertEquals(bigInt(400), storage.getStored());
        assertEquals(0L, storage.fill(100));
        assertEquals(bigInt(400), storage.getStored());

        assertEquals(100L, storage.drain(100));
        assertEquals(bigInt(300), storage.getStored());
        assertEquals(100L, storage.drain(100));
        assertEquals(bigInt(200), storage.getStored());
        assertEquals(100L, storage.drain(100));
        assertEquals(bigInt(100), storage.getStored());
        assertEquals(100L, storage.drain(100));
        assertEquals(bigInt(0), storage.getStored());
        assertEquals(0L, storage.drain(100));
        assertEquals(bigInt(0), storage.getStored());

        // Overlap slots
        assertEquals(150L, storage.fill(150));
        assertEquals(bigInt(150), storage.getStored());
        assertEquals(50L, storage.fill(50));
        assertEquals(bigInt(200), storage.getStored());
        assertEquals(200L, storage.fill(200));
        assertEquals(bigInt(400), storage.getStored());
        assertEquals(0L, storage.fill(100));
        assertEquals(bigInt(400), storage.getStored());

        assertEquals(150L, storage.drain(150));
        assertEquals(bigInt(250), storage.getStored());
        assertEquals(50L, storage.drain(50));
        assertEquals(bigInt(200), storage.getStored());
        assertEquals(200L, storage.drain(200));
        assertEquals(bigInt(0), storage.getStored());
        assertEquals(0L, storage.drain(100));
        assertEquals(bigInt(0), storage.getStored());

        // Fully fill and drain
        assertEquals(400L, storage.fill(400));
        assertEquals(bigInt(400), storage.getStored());
        assertEquals(0L, storage.fill(400));
        assertEquals(bigInt(400), storage.getStored());

        assertEquals(400L, storage.drain(400));
        assertEquals(bigInt(0), storage.getStored());
        assertEquals(0L, storage.drain(400));
        assertEquals(bigInt(0), storage.getStored());

        // Try to overfill and overdrain
        assertEquals(400L, storage.fill(1000));
        assertEquals(bigInt(400), storage.getStored());

        assertEquals(400L, storage.drain(1000));
        assertEquals(bigInt(0), storage.getStored());
    }

    @Test
    public void Test_4_Slot_Different_Sizes() {
        PowerStationEnergyBank storage = createStorage(100, 200, 300, 400);
        assertEquals(bigInt(1000), storage.getCapacity());

        // No overlap of slots
        assertEquals(100L, storage.fill(100));
        assertEquals(bigInt(100), storage.getStored());
        assertEquals(200L, storage.fill(200));
        assertEquals(bigInt(300), storage.getStored());
        assertEquals(300L, storage.fill(300));
        assertEquals(bigInt(600), storage.getStored());
        assertEquals(400L, storage.fill(400));
        assertEquals(bigInt(1000), storage.getStored());
        assertEquals(0L, storage.fill(100));
        assertEquals(bigInt(1000), storage.getStored());

        assertEquals(400L, storage.drain(400));
        assertEquals(bigInt(600), storage.getStored());
        assertEquals(300L, storage.drain(300));
        assertEquals(bigInt(300), storage.getStored());
        assertEquals(200L, storage.drain(200));
        assertEquals(bigInt(100), storage.getStored());
        assertEquals(100L, storage.drain(100));
        assertEquals(bigInt(0), storage.getStored());
        assertEquals(0L, storage.drain(100));
        assertEquals(bigInt(0), storage.getStored());

        // Overlap slots
        assertEquals(200L, storage.fill(200));
        assertEquals(bigInt(200), storage.getStored());
        assertEquals(100L, storage.fill(100));
        assertEquals(bigInt(300), storage.getStored());
        assertEquals(600L, storage.fill(600));
        assertEquals(bigInt(900), storage.getStored());
        assertEquals(100L, storage.fill(100));
        assertEquals(bigInt(1000), storage.getStored());
        assertEquals(0L, storage.fill(100));
        assertEquals(bigInt(1000), storage.getStored());

        assertEquals(100L, storage.drain(100));
        assertEquals(bigInt(900), storage.getStored());
        assertEquals(600L, storage.drain(600));
        assertEquals(bigInt(300), storage.getStored());
        assertEquals(100L, storage.drain(100));
        assertEquals(bigInt(200), storage.getStored());
        assertEquals(200L, storage.drain(200));
        assertEquals(bigInt(0), storage.getStored());
        assertEquals(0L, storage.drain(100));
        assertEquals(bigInt(0), storage.getStored());

        // Fully fill and drain
        assertEquals(1000L, storage.fill(1000));
        assertEquals(bigInt(1000), storage.getStored());
        assertEquals(0L, storage.fill(1000));
        assertEquals(bigInt(1000), storage.getStored());

        assertEquals(1000L, storage.drain(1000));
        assertEquals(bigInt(0), storage.getStored());
        assertEquals(0L, storage.drain(1000));
        assertEquals(bigInt(0), storage.getStored());

        // Try to overfill and overdrain
        assertEquals(1000L, storage.fill(10000));
        assertEquals(bigInt(1000), storage.getStored());

        assertEquals(1000L, storage.drain(10000));
        assertEquals(bigInt(0), storage.getStored());
    }

    @SuppressWarnings("NumericOverflow")
    @Test
    public void Test_Over_Long() {
        PowerStationEnergyBank storage = createStorage(Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE);
        assertEquals(bigInt(Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE), storage.getCapacity());

        long halfLong = Long.MAX_VALUE / 2;

        assertEquals(halfLong, storage.fill(halfLong));
        assertEquals(bigInt(halfLong), storage.getStored());
        assertEquals(Long.MAX_VALUE, storage.fill(Long.MAX_VALUE));
        assertEquals(bigInt(halfLong, Long.MAX_VALUE), storage.getStored());

        assertEquals(halfLong, storage.drain(halfLong));
        assertEquals(bigInt(Long.MAX_VALUE), storage.getStored());
        assertEquals(Long.MAX_VALUE, storage.drain(Long.MAX_VALUE));
        assertEquals(bigInt(0), storage.getStored());

        // Test overflow
        Assertions.assertThrows(IllegalArgumentException.class, () -> storage.fill(Long.MAX_VALUE + 1000));
        Assertions.assertThrows(IllegalArgumentException.class, () -> storage.drain(Long.MAX_VALUE + 1000));
    }

    @Test
    public void Test_Rebuild_Storage() {
        PowerStationEnergyBank storage = createStorage(100, 500, 4000);
        assertEquals(bigInt(4600), storage.getCapacity());

        // Set up the storage with some amount of energy
        assertEquals(3000L, storage.fill(3000));
        assertEquals(bigInt(3000), storage.getStored());

        // Rebuild with more storage than needed
        rebuildStorage(storage, 1000, 4000, 4000);
        assertEquals(bigInt(9000), storage.getCapacity());
        assertEquals(bigInt(3000), storage.getStored());

        // Reset
        storage = createStorage(100, 500, 4000);
        assertEquals(bigInt(4600), storage.getCapacity());

        // Set up storage with energy again
        assertEquals(3000L, storage.fill(3000));
        assertEquals(bigInt(3000), storage.getStored());

        // Rebuild with less storage than needed
        rebuildStorage(storage, 100, 100, 400, 500);
        assertEquals(bigInt(1100), storage.getCapacity());
        assertEquals(bigInt(1100), storage.getStored());
    }

    @Test
    public void Test_Optimized_Big_Integer_Summarize() {
        Consumer<XoShiRo256PlusPlusRandom> testRunner = r -> {
            BigInteger summation = BigInteger.ZERO;
            long[] storageValues = new long[9 * MAX_BATTERY_LAYERS];
            for (int i = 0; i < storageValues.length; i++) {
                long randomLong = Math.abs(r.nextLong());
                storageValues[i] = randomLong;
                summation = summation.add(BigInteger.valueOf(randomLong));
            }

            PowerStationEnergyBank storage = createStorage(storageValues);
            assertEquals(summation, storage.getCapacity());
        };

        for (int i = 0; i < 100; i++) {
            testRunner.accept(new XoShiRo256PlusPlusRandom());
        }
    }

    @Test
    public void Test_Passive_Drain_Calculation() {
        // 100kEU/t per storage block "too large" (like max long)
        PowerStationEnergyBank storage = createStorage(Long.MAX_VALUE, Long.MAX_VALUE);
        assertEquals(2 * PASSIVE_DRAIN_MAX_PER_STORAGE, storage.getPassiveDrainPerTick());

        Consumer<XoShiRo256PlusPlusRandom> testRunner = r -> {
            int numTruncated = 0;
            BigInteger nonTruncated = BigInteger.ZERO;

            long[] storageValues = new long[9 * MAX_BATTERY_LAYERS];
            for (int i = 0; i < storageValues.length; i++) {
                long randomLong = r.nextLong(PASSIVE_DRAIN_MAX_PER_STORAGE * PASSIVE_DRAIN_DIVISOR * 2);
                storageValues[i] = randomLong;
                if (randomLong / PASSIVE_DRAIN_DIVISOR >= PASSIVE_DRAIN_MAX_PER_STORAGE) {
                    numTruncated++;
                } else {
                    nonTruncated = nonTruncated.add(BigInteger.valueOf(randomLong));
                }
            }

            PowerStationEnergyBank testStorage = createStorage(storageValues);
            assertEquals(
                    nonTruncated
                            .divide(BigInteger.valueOf(PASSIVE_DRAIN_DIVISOR))
                            .add(BigInteger.valueOf(numTruncated * PASSIVE_DRAIN_MAX_PER_STORAGE))
                            .longValue(),
                    testStorage.getPassiveDrainPerTick());
        };

        for (int i = 0; i < 100; i++) {
            testRunner.accept(new XoShiRo256PlusPlusRandom());
        }
    }

    @Test
    public void Test_Fill_Drain_Randomized() {
        Consumer<XoShiRo256PlusPlusRandom> testRunner = r -> {
            BigInteger capacity = BigInteger.ZERO;
            long[] storageValues = new long[9 * MAX_BATTERY_LAYERS];
            for (int i = 0; i < storageValues.length; i++) {
                long randomLong = Math.abs(r.nextLong());
                storageValues[i] = randomLong;
                capacity = capacity.add(BigInteger.valueOf(randomLong));
            }

            PowerStationEnergyBank storage = createStorage(storageValues);

            // test capacity
            assertEquals(capacity, storage.getCapacity());

            BigInteger current =
                    BigInteger.valueOf(Long.MAX_VALUE).multiply(BigInteger.valueOf(9 * MAX_BATTERY_LAYERS / 4));
            for (int i = 0; i < 9 * MAX_BATTERY_LAYERS / 4; i++) {
                storage.fill(Long.MAX_VALUE);
            }

            assertEquals(current, storage.getStored());

            for (int i = 0; i < 100; i++) {
                long randLong = Math.abs(r.nextLong());
                BigInteger randBig = BigInteger.valueOf(randLong);
                if (r.nextBoolean()) {
                    assertEquals(randLong, storage.fill(randLong));
                    current = current.add(randBig);
                    assertEquals(current, storage.getStored());
                } else {
                    assertEquals(randLong, storage.drain(randLong));
                    current = current.subtract(randBig);
                    assertEquals(current, storage.getStored());
                }
            }

            while (!current.equals(capacity)) {
                long randLong = Math.abs(r.nextLong());
                BigInteger randBig = BigInteger.valueOf(randLong);
                if (current.add(randBig).compareTo(capacity) >= 0) {
                    assertEquals(capacity.subtract(current).longValue(), storage.fill(randLong));
                    current = capacity;
                } else {
                    assertEquals(randLong, storage.fill(randLong));
                    current = current.add(randBig);
                }
                assertEquals(current, storage.getStored());
            }

            while (current.signum() > 0) {
                long randLong = Math.abs(r.nextLong());
                BigInteger randBig = BigInteger.valueOf(randLong);
                if (current.compareTo(randBig) <= 0) {
                    assertEquals(current.longValue(), storage.drain(randLong));
                    current = BigInteger.ZERO;
                } else {
                    assertEquals(randLong, storage.drain(randLong));
                    current = current.subtract(randBig);
                }
                assertEquals(current, storage.getStored());
            }
        };

        for (int i = 0; i < 100; i++) {
            testRunner.accept(new XoShiRo256PlusPlusRandom());
        }
    }

    private static BigInteger bigInt(long value, long... additional) {
        BigInteger retVal = BigInteger.valueOf(value);
        if (additional != null) {
            for (long l : additional) {
                retVal = retVal.add(BigInteger.valueOf(l));
            }
        }
        return retVal;
    }

    @Test
    public void Test_Has_Energy() {
        PowerStationEnergyBank storage = createStorage(1_000_000L);
        assertFalse(storage.hasEnergy());

        storage.fill(1);
        assertTrue(storage.hasEnergy());

        storage.fill(599_999L);
        assertTrue(storage.hasEnergy());

        storage.drain(600_000L);
        assertFalse(storage.hasEnergy());
    }

    @Test
    public void Test_Fill_Fraction() {
        assertEquals(0.0, PowerStationEnergyBank.fillFraction(BigInteger.ZERO, BigInteger.valueOf(100)));
        assertEquals(0.6, PowerStationEnergyBank.fillFraction(BigInteger.valueOf(60), BigInteger.valueOf(100)));
        assertEquals(1.0, PowerStationEnergyBank.fillFraction(BigInteger.valueOf(100), BigInteger.valueOf(100)));
        assertEquals(0.0, PowerStationEnergyBank.fillFraction(BigInteger.valueOf(5), BigInteger.ZERO));

        BigInteger huge = BigInteger.valueOf(Long.MAX_VALUE).multiply(BigInteger.valueOf(400));
        assertEquals(0.25, PowerStationEnergyBank.fillFraction(huge.divide(BigInteger.valueOf(4)), huge));
    }

    private static PowerStationEnergyBank createStorage(long... storageValues) {
        List<IBatteryData> batteries = new ArrayList<>();
        for (long value : storageValues) {
            batteries.add(new TestBattery(value));
        }
        return new PowerStationEnergyBank(batteries);
    }

    private static void rebuildStorage(PowerStationEnergyBank storage, long... storageValues) {
        List<IBatteryData> batteries = new ArrayList<>();
        for (long value : storageValues) {
            batteries.add(new TestBattery(value));
        }
        storage.rebuild(batteries);
    }

    private static class TestBattery implements IBatteryData {

        private final long capacity;

        private TestBattery(long capacity) {
            this.capacity = capacity;
        }

        @Override
        public long getCapacity() {
            return capacity;
        }

        // not used in this test
        @Override
        public int getTier() {
            return 0;
        }

        // not used in this test
        @NotNull
        @Override
        public String getBatteryName() {
            return "";
        }
    }
}
