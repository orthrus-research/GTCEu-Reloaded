package gregtech.common.metatileentities.multiblock.hpca;

import gregtech.Bootstrap;
import gregtech.common.metatileentities.multi.electric.MetaTileEntityHPCA.HPCAGridHandler;
import gregtech.common.metatileentities.multiblock.hpca.helper.HPCAHelper;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class HPCATest {

    @BeforeAll
    public static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    public void Test_Edge_No_Computation() {
        HPCAGridHandler handler = HPCAHelper.gridBuilder(g -> g
                .numCooler(4)
                .coolerBuilder(c -> c
                        .EUt(32, 128) // different upkeep and max EU/t values
                        .coolingAmount(4)));

        final int maxCWUt = handler.getMaxCWUt();
        final long upkeepEUt = handler.getUpkeepEUt();
        final long maxEUt = handler.getMaxEUt();
        final int maxCoolingDemand = handler.getMaxCoolantDemand();
        final int maxCoolingAmount = handler.getMaxCoolingAmount();
        int allocated;
        double temperatureChange;

        assertEquals(0, maxCWUt);
        assertEquals(32L * 4L, upkeepEUt);
        assertEquals(128L * 4L, maxEUt);
        assertEquals(0, maxCoolingDemand);
        assertEquals(4 * 4, maxCoolingAmount);

        // Test an allocation request
        allocated = handler.allocateCWUt(2, true);
        assertEquals(0, allocated);
        assertEquals(0, handler.getAllocatedCWUt());
        allocated = handler.allocateCWUt(2, false);
        assertEquals(0, allocated);
        assertEquals(0, handler.getAllocatedCWUt());
        assertEquals(upkeepEUt, handler.getCurrentEUt()); // NOT max EU/t, as that would need allocated CWU/t
        temperatureChange = handler.calculateTemperatureChange(null, false);
        assertEquals((double) -maxCoolingAmount, temperatureChange);
    }

    @Test
    public void Test_Edge_Equal_Upkeep_Max_EUt() {
        HPCAGridHandler handler = HPCAHelper.gridBuilder(g -> g
                .numComputation(4)
                .computationBuilder(c -> c
                        .EUt(32, 32) // upkeepEUt and maxEUt are the same
                        .CWUt(4)
                        .coolingPerTick(2))
                .numCooler(4)
                .coolerBuilder(c -> c
                        .EUt(32, 32) // upkeepEUt and maxEUt are the same
                        .coolingAmount(2)));

        final int maxCWUt = handler.getMaxCWUt();
        final long upkeepEUt = handler.getUpkeepEUt();
        final long maxEUt = handler.getMaxEUt();
        final int maxCoolingDemand = handler.getMaxCoolingDemand();
        final int maxCoolingAmount = handler.getMaxCoolingAmount();
        int allocated, requested;
        double temperatureChange;

        final long FIXED_EUT = 32 * 8;
        assertEquals(4 * 4, maxCWUt);
        assertEquals(FIXED_EUT, upkeepEUt);
        assertEquals(FIXED_EUT, maxEUt);
        assertEquals(2 * 4, maxCoolingDemand);
        assertEquals(2 * 4, maxCoolingAmount);

        // a fixed seed, so a failure reproduces
        Random r = new Random(0x48504341L);
        for (int i = 0; i < 100; i++) {
            requested = Math.max(1, r.nextInt(maxCWUt + 1));
            allocated = handler.allocateCWUt(requested, true);
            assertEquals(requested, allocated);
            assertEquals(0, handler.getAllocatedCWUt());
            allocated = handler.allocateCWUt(requested, false);
            assertEquals(requested, allocated);
            assertEquals(allocated, handler.getAllocatedCWUt());
            assertEquals(FIXED_EUT, handler.getCurrentEUt());
            temperatureChange = handler.calculateTemperatureChange(null, false);
            double ratio = 1.0 * allocated / maxCWUt;
            assertEquals(maxCoolingDemand * ratio - maxCoolingAmount, temperatureChange, 1.0D);
            handler.tick();
        }
    }

    // stress test
    @Test
    public void Test_Random() {
        Consumer<Random> testRunner = r -> {
            HPCAGridHandler handler = HPCAHelper.gridBuilder(g -> g
                    .numComputation(() -> r.nextInt(30))
                    .computationBuilder(c -> c
                            .EUt(() -> r.nextInt(128))
                            .CWUt(() -> r.nextInt(128))
                            .coolingPerTick(() -> r.nextInt(128)))
                    .numCooler(() -> r.nextInt(30))
                    .coolerBuilder(c -> c
                            .EUt(() -> r.nextInt(128))
                            .coolingAmount(() -> r.nextInt(128))));

            final long maxEUt = handler.getMaxEUt();
            final long upkeepEUt = handler.getUpkeepEUt();
            final int maxCWUt = handler.getMaxCWUt();
            final int maxCoolingDemand = handler.getMaxCoolingDemand();
            final int maxCoolingAmount = handler.getMaxCoolingAmount();
            int allocated, requested;
            long currentEUt;
            double temperatureChange;

            // exit, we unit test these edge cases elsewhere
            if (maxCWUt == 0) return;
            if (maxEUt <= upkeepEUt) return;

            // Test an exact max CWUt allocation
            allocated = handler.allocateCWUt(maxCWUt, true);
            assertEquals(maxCWUt, allocated);
            assertEquals(0, handler.getAllocatedCWUt());
            allocated = handler.allocateCWUt(maxCWUt, false);
            assertEquals(maxCWUt, allocated);
            assertEquals(maxCWUt, handler.getAllocatedCWUt());
            assertEquals(maxEUt, handler.getCurrentEUt());
            temperatureChange = handler.calculateTemperatureChange(null, false);
            assertEquals((double) (maxCoolingDemand - maxCoolingAmount), temperatureChange);
            handler.tick();

            // Test an over-max CWUt allocation
            allocated = handler.allocateCWUt(maxCWUt + 100, true);
            assertEquals(maxCWUt, allocated);
            assertEquals(0, handler.getAllocatedCWUt());
            allocated = handler.allocateCWUt(maxCWUt + 100, false);
            assertEquals(maxCWUt, allocated);
            assertEquals(maxCWUt, handler.getAllocatedCWUt());
            assertEquals(maxEUt, handler.getCurrentEUt());
            temperatureChange = handler.calculateTemperatureChange(null, false);
            assertEquals((double) (maxCoolingDemand - maxCoolingAmount), temperatureChange);
            handler.tick();

            // Test a bunch of random CWUt allocations
            for (int i = 0; i < 100; i++) {
                requested = r.nextInt(maxCWUt);
                allocated = handler.allocateCWUt(requested, true);
                assertEquals(requested, allocated);
                assertEquals(0, handler.getAllocatedCWUt());
                allocated = handler.allocateCWUt(requested, false);
                assertEquals(requested, allocated);
                assertEquals(requested, handler.getAllocatedCWUt());
                currentEUt = handler.getCurrentEUt();
                assertTrue(currentEUt > 0 && currentEUt < maxEUt);
                temperatureChange = handler.calculateTemperatureChange(null, false);
                final double ratio = 1.0 * allocated / maxCWUt;
                assertEquals(maxCoolingDemand * ratio - maxCoolingAmount, temperatureChange, 1.0D);
                handler.tick();
            }
        };
        // seeds drawn from a fixed seed, so a failure reproduces; the failing seed is in the message
        Random seeds = new Random(0x48504341L);
        for (int i = 0; i < 10000; i++) {
            long seed = seeds.nextLong();
            try {
                testRunner.accept(new Random(seed));
            } catch (AssertionError failure) {
                throw new AssertionError("HPCA grid with seed " + seed + " failed", failure);
            }
        }
    }
}
