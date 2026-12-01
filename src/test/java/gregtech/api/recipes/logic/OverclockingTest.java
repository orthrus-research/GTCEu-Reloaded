package gregtech.api.recipes.logic;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import static gregtech.api.GTValues.*;
import static gregtech.api.recipes.logic.OverclockingLogic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OverclockingTest {

    @Test
    void testULV() {
        final int recipeDuration = 32768;
        final int recipeTier = ULV;
        final long recipeVoltage = V[recipeTier];

        // ULV recipe, LV machine
        int machineTier = LV;

        OCResult oc = testOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        // 0 overclocks
        assertEquals(recipeVoltage, oc.eut());
        assertEquals(recipeDuration, oc.duration());

        // ULV recipe, MV machine
        machineTier = MV;

        oc = testOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        // 1 overclock
        assertEquals(recipeVoltage * 4, oc.eut());
        assertEquals(recipeDuration / 2, oc.duration());

        // ULV recipe, HV machine
        machineTier = HV;

        oc = testOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        // 2 overclocks
        assertEquals(recipeVoltage * 4 * 4, oc.eut());
        assertEquals(recipeDuration / (2 * 2), oc.duration());
    }

    @Test
    void testULV2() {
        final int recipeDuration = 32768;
        final int recipeTier = ULV;
        final long recipeVoltage = V[recipeTier] * 2;

        // ULV recipe, LV machine
        int machineTier = LV;

        OCResult oc = testOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        // 0 overclocks
        assertEquals(recipeVoltage, oc.eut());
        assertEquals(recipeDuration, oc.duration());

        // ULV recipe, MV machine
        machineTier = MV;

        oc = testOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        // 1 overclock
        assertEquals(recipeVoltage * 4, oc.eut());
        assertEquals(recipeDuration / 2, oc.duration());

        // ULV recipe, HV machine
        machineTier = HV;

        oc = testOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        // 2 overclocks
        assertEquals(recipeVoltage * 4 * 4, oc.eut());
        assertEquals(recipeDuration / (2 * 2), oc.duration());
    }

    @Test
    void testLV() {
        final int recipeDuration = 32768;
        final int recipeTier = LV;
        final long recipeVoltage = V[recipeTier];

        // LV recipe, LV machine
        int machineTier = LV;

        OCResult oc = testOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage, oc.eut());
        assertEquals(recipeDuration, oc.duration());

        // LV recipe, MV machine
        machineTier = MV;

        oc = testOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage * 4, oc.eut());
        assertEquals(recipeDuration / 2, oc.duration());

        // LV recipe, HV machine
        machineTier = HV;

        oc = testOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage * 4 * 4, oc.eut());
        assertEquals(recipeDuration / (2 * 2), oc.duration());
    }

    @Test
    void testSubTickParallel() {
        final int recipeDuration = 2;
        final int recipeTier = LV;
        final long recipeVoltage = V[recipeTier];

        // LV recipe, LV machine
        int machineTier = LV;

        OCResult oc = testSubTickParallelOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage, oc.eut());
        assertEquals(recipeDuration, oc.duration());
        assertTrue(oc.parallel() <= 1);

        // LV recipe, MV machine
        machineTier = MV;

        oc = testSubTickParallelOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage * 4, oc.eut());
        assertEquals(recipeDuration / 2, oc.duration());
        assertTrue(oc.parallel() <= 1);

        // LV recipe, HV machine
        machineTier = HV;

        oc = testSubTickParallelOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage * 4, oc.eut());
        assertEquals(1, oc.duration());
        assertEquals(2, oc.parallel());
        assertEquals(recipeVoltage * 4 * 4, oc.parallelEUt());

        // LV recipe, EV machine
        machineTier = EV;

        oc = testSubTickParallelOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage * 4, oc.eut());
        assertEquals(1, oc.duration());
        assertEquals(2 * 2, oc.parallel());
        assertEquals(recipeVoltage * 4 * 4 * 4, oc.parallelEUt());
    }

    @Test
    void testSubTickParallelPerfect() {
        final int recipeDuration = 3;
        final int recipeTier = LV;
        final long recipeVoltage = V[recipeTier];

        // LV recipe, LV machine
        int machineTier = LV;

        OCResult oc = testSubTickParallelPerfectOC(recipeDuration, recipeTier, recipeVoltage, machineTier,
                V[machineTier]);

        assertEquals(recipeVoltage, oc.eut());
        assertEquals(recipeDuration, oc.duration());
        assertTrue(oc.parallel() <= 1);

        // LV recipe, MV machine
        machineTier = MV;

        oc = testSubTickParallelPerfectOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage, oc.eut());
        assertEquals(recipeDuration, oc.duration());
        assertEquals(4, oc.parallel());
        assertEquals(recipeVoltage * 4, oc.parallelEUt());

        // LV recipe, HV machine
        machineTier = HV;

        oc = testSubTickParallelPerfectOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage, oc.eut());
        assertEquals(recipeDuration, oc.duration());
        assertEquals(4 * 4, oc.parallel());
        assertEquals(recipeVoltage * 4 * 4, oc.parallelEUt());

        // LV recipe, HV machine
        machineTier = EV;

        oc = testSubTickParallelPerfectOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage, oc.eut());
        assertEquals(recipeDuration, oc.duration());
        assertEquals(4 * 4 * 4, oc.parallel());
        assertEquals(recipeVoltage * 4 * 4 * 4, oc.parallelEUt());
    }

    @Test
    void testSubTickNonParallel() {
        final int recipeDuration = 2;
        final int recipeTier = LV;
        final long recipeVoltage = V[recipeTier];

        // LV recipe, LV machine
        int machineTier = LV;

        OCResult oc = testSubTickNonParallelOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage, oc.eut());
        assertEquals(recipeDuration, oc.duration());
        assertEquals(0, oc.parallel());

        // LV recipe, MV machine
        machineTier = MV;

        oc = testSubTickNonParallelOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage * 4, oc.eut());
        assertEquals(recipeDuration / 2, oc.duration());
        assertEquals(0, oc.parallel());

        // LV recipe, HV machine
        machineTier = HV;

        oc = testSubTickNonParallelOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage * 4 / 2, oc.eut());
        assertEquals(recipeDuration / 2, oc.duration());
        assertEquals(0, oc.parallel());

        // LV recipe, EV machine
        machineTier = EV;

        oc = testSubTickNonParallelOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage, oc.eut());
        assertEquals(recipeDuration / 2, oc.duration());
        assertEquals(0, oc.parallel());
    }

    @Test
    void testHeatingCoilsOC() {
        final int recipeDuration = 32768;
        final int recipeTier = LV;
        final long recipeVoltage = V[recipeTier];

        // LV recipe, HV machine
        final int machineTier = HV;

        // 1800K recipe, 1800K machine
        OCResult oc = testHeatingOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier], 1800,
                1800);

        // 0 EU discounts, 2 overclocks
        assertEquals(recipeVoltage * 4 * 4, oc.eut());
        assertEquals(recipeDuration / (2 * 2), oc.duration());

        // 1800K recipe, 2700K machine
        oc = testHeatingOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier], 1800, 2700);

        // 1 EU discount, 2 overclocks
        assertEquals((long) ((recipeVoltage * 0.95)) * 4 * 4, oc.eut());
        assertEquals(recipeDuration / (2 * 2), oc.duration());

        // 1800K recipe, 3600K machine
        oc = testHeatingOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier], 1800, 3600);

        // 2 EU discounts, 1 perfect overclock, 1 regular overclock
        assertEquals((long) ((recipeVoltage * Math.pow(0.95, 2))) * 4 * 4, oc.eut());
        assertEquals(recipeDuration / 2 / 4, oc.duration());
    }

    @Test
    void testHeatingCoilsSubtickOC() {
        final int recipeDuration = 4;
        final int recipeTier = LV;
        final long recipeVoltage = V[recipeTier];

        // LV recipe, HV machine
        int machineTier = HV;

        // 1800K recipe, 1800K machine
        OCResult oc = testHeatingSubtickOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier], 1800,
                1800);

        // 0 EU discounts, 2 overclocks
        assertEquals(recipeVoltage * 4 * 4, oc.eut());
        assertEquals(recipeDuration / (2 * 2), oc.duration());

        // 1800K recipe, 2700K machine
        oc = testHeatingSubtickOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier], 1800, 2700);

        // 1 EU discount, 2 overclocks
        assertEquals((long) ((recipeVoltage * 0.95)) * 4 * 4, oc.eut());
        assertEquals(recipeDuration / (2 * 2), oc.duration());

        // 1800K recipe, 3600K machine
        oc = testHeatingSubtickOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier], 1800, 3600);

        // 2 EU discounts, 1 perfect overclock, 1 regular subtick overclock
        assertEquals((long) ((recipeVoltage * Math.pow(0.95, 2))) * 4, oc.eut());
        assertEquals(1, oc.duration());
        assertEquals(2, oc.parallel());
        assertEquals((long) ((recipeVoltage * Math.pow(0.95, 2))) * 4 * 4, oc.parallelEUt());

        // 1800K recipe, 5400K machine
        oc = testHeatingSubtickOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier], 1800, 5400);

        // 4 EU discounts, 1 perfect overclock, 1 perfect subtick overclock
        assertEquals((long) ((recipeVoltage * Math.pow(0.95, 4))) * 4, oc.eut());
        assertEquals(1, oc.duration());
        assertEquals(4, oc.parallel());
        assertEquals((long) ((recipeVoltage * Math.pow(0.95, 4))) * 4 * 4, oc.parallelEUt());

        // LV recipe, EV machine
        machineTier = EV;

        // 1800K recipe, 1800K machine
        oc = testHeatingSubtickOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier], 1800,
                1800);

        // 0 EU discounts, 2 overclocks, 1 regular subtick overclock
        assertEquals(recipeVoltage * 4 * 4, oc.eut());
        assertEquals(recipeDuration / (2 * 2), oc.duration());
        assertEquals(2, oc.parallel());
        assertEquals(recipeVoltage * 4 * 4 * 4, oc.parallelEUt());

        // 1800K recipe, 2700K machine
        oc = testHeatingSubtickOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier], 1800, 2700);

        // 1 EU discount, 2 overclocks, 1 regular subtick overclock
        assertEquals((long) ((recipeVoltage * 0.95)) * 4 * 4, oc.eut());
        assertEquals(recipeDuration / (2 * 2), oc.duration());
        assertEquals(2, oc.parallel());
        assertEquals((long) ((recipeVoltage * 0.95)) * 4 * 4 * 4, oc.parallelEUt());

        // 1800K recipe, 3600K machine
        oc = testHeatingSubtickOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier], 1800, 3600);

        // 2 EU discounts, 1 perfect overclock, 2 regular subtick overclock
        assertEquals((long) ((recipeVoltage * Math.pow(0.95, 2))) * 4, oc.eut());
        assertEquals(1, oc.duration());
        assertEquals(2 * 2, oc.parallel());
        assertEquals((long) ((recipeVoltage * Math.pow(0.95, 2))) * 4 * 4 * 4, oc.parallelEUt());

        // 1800K recipe, 5400K machine
        oc = testHeatingSubtickOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier], 1800, 5400);

        // 4 EU discounts, 1 perfect overclock, 1 perfect subtick overclock, 1 regular subtick overclock
        assertEquals((long) ((recipeVoltage * Math.pow(0.95, 4))) * 4, oc.eut());
        assertEquals(1, oc.duration());
        assertEquals(4 * 2, oc.parallel());
        assertEquals((long) ((recipeVoltage * Math.pow(0.95, 4))) * 4 * 4 * 4, oc.parallelEUt());
    }

    @Test
    void testFusionReactor() {
        final int recipeDuration = 32768;
        final int recipeTier = LuV;
        final long recipeVoltage = V[recipeTier];

        // LuV recipe, LuV machine
        int machineTier = LuV;

        OCResult oc = testFusionOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage, oc.eut());
        assertEquals(recipeDuration, oc.duration());

        // LuV recipe, ZPM machine
        machineTier = ZPM;

        oc = testFusionOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage * 2, oc.eut());
        assertEquals(recipeDuration / 2, oc.duration());

        // LuV recipe, UV machine
        machineTier = UV;

        oc = testFusionOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage * (2 * 2), oc.eut());
        assertEquals(recipeDuration / (2 * 2), oc.duration());

        // LuV recipe, UHV machine
        machineTier = UHV;

        oc = testFusionOC(recipeDuration, recipeTier, recipeVoltage, machineTier, V[machineTier]);

        assertEquals(recipeVoltage * (2 * 2 * 2), oc.eut());
        assertEquals(recipeDuration / (2 * 2 * 2), oc.duration());
    }

    private static @NotNull OCResult testOC(int recipeDuration, int recipeTier, long recipeVoltage, int machineTier,
                                            long maxVoltage) {
        int ocAmount = machineTier - recipeTier;
        if (recipeTier == ULV) ocAmount--; // no ULV overclocking

        OCResult ocResult = new OCResult();

        // cannot overclock, so return the starting values
        if (ocAmount <= 0) {
            ocResult.init(recipeVoltage, recipeDuration);
            return ocResult;
        }

        OCParams ocParams = new OCParams();
        ocParams.initialize(recipeVoltage, recipeDuration, ocAmount);

        OverclockingLogic.standardOC(ocParams, ocResult, maxVoltage, STD_DURATION_FACTOR, STD_VOLTAGE_FACTOR);

        return ocResult;
    }

    private static @NotNull OCResult testSubTickParallelOC(int recipeDuration, int recipeTier, long recipeVoltage,
                                                           int machineTier,
                                                           long maxVoltage) {
        int ocAmount = machineTier - recipeTier;
        if (recipeTier == ULV) ocAmount--; // no ULV overclocking

        OCResult ocResult = new OCResult();

        // cannot overclock, so return the starting values
        if (ocAmount <= 0) {
            ocResult.init(recipeVoltage, recipeDuration);
            return ocResult;
        }

        OCParams ocParams = new OCParams();
        ocParams.initialize(recipeVoltage, recipeDuration, ocAmount);

        OverclockingLogic.subTickParallelOC(ocParams, ocResult, maxVoltage, STD_DURATION_FACTOR, STD_VOLTAGE_FACTOR);

        return ocResult;
    }

    private static @NotNull OCResult testSubTickParallelPerfectOC(int recipeDuration, int recipeTier,
                                                                  long recipeVoltage,
                                                                  int machineTier,
                                                                  long maxVoltage) {
        int ocAmount = machineTier - recipeTier;
        if (recipeTier == ULV) ocAmount--; // no ULV overclocking

        OCResult ocResult = new OCResult();

        // cannot overclock, so return the starting values
        if (ocAmount <= 0) {
            ocResult.init(recipeVoltage, recipeDuration);
            return ocResult;
        }

        OCParams ocParams = new OCParams();
        ocParams.initialize(recipeVoltage, recipeDuration, ocAmount);

        OverclockingLogic.subTickParallelOC(ocParams, ocResult, maxVoltage, PERFECT_DURATION_FACTOR,
                STD_VOLTAGE_FACTOR);

        return ocResult;
    }

    private static @NotNull OCResult testSubTickNonParallelOC(int recipeDuration, int recipeTier, long recipeVoltage,
                                                              int machineTier,
                                                              long maxVoltage) {
        int ocAmount = machineTier - recipeTier;
        if (recipeTier == ULV) ocAmount--; // no ULV overclocking

        OCResult ocResult = new OCResult();

        // cannot overclock, so return the starting values
        if (ocAmount <= 0) {
            ocResult.init(recipeVoltage, recipeDuration);
            return ocResult;
        }

        OCParams ocParams = new OCParams();
        ocParams.initialize(recipeVoltage, recipeDuration, ocAmount);

        OverclockingLogic.subTickNonParallelOC(ocParams, ocResult, maxVoltage, STD_DURATION_FACTOR, STD_VOLTAGE_FACTOR);

        return ocResult;
    }

    private static @NotNull OCResult testHeatingOC(int recipeDuration, int recipeTier, long recipeVoltage,
                                                   int machineTier, long maxVoltage, int recipeTemperature,
                                                   int machineTemperature) {
        int ocAmount = machineTier - recipeTier;
        if (recipeTier == ULV) ocAmount--; // no ULV overclocking

        OCResult ocResult = new OCResult();

        recipeVoltage = OverclockingLogic.applyCoilEUtDiscount(recipeVoltage, machineTemperature, recipeTemperature);

        // cannot overclock, so return the starting values
        if (ocAmount <= 0) {
            ocResult.init(recipeVoltage, recipeDuration);
            return ocResult;
        }

        OCParams ocParams = new OCParams();
        ocParams.initialize(recipeVoltage, recipeDuration, ocAmount);

        OverclockingLogic.heatingCoilNonSubTickOC(ocParams, ocResult, maxVoltage, machineTemperature,
                recipeTemperature);

        return ocResult;
    }

    private static @NotNull OCResult testHeatingSubtickOC(int recipeDuration, int recipeTier, long recipeVoltage,
                                                          int machineTier, long maxVoltage, int recipeTemperature,
                                                          int machineTemperature) {
        int ocAmount = machineTier - recipeTier;
        if (recipeTier == ULV) ocAmount--; // no ULV overclocking

        OCResult ocResult = new OCResult();

        recipeVoltage = OverclockingLogic.applyCoilEUtDiscount(recipeVoltage, machineTemperature, recipeTemperature);

        // cannot overclock, so return the starting values
        if (ocAmount <= 0) {
            ocResult.init(recipeVoltage, recipeDuration);
            return ocResult;
        }

        OCParams ocParams = new OCParams();
        ocParams.initialize(recipeVoltage, recipeDuration, ocAmount);

        OverclockingLogic.heatingCoilOC(ocParams, ocResult, maxVoltage, machineTemperature, recipeTemperature);

        return ocResult;
    }

    private static @NotNull OCResult testFusionOC(int recipeDuration, int recipeTier, long recipeVoltage,
                                                  int machineTier, long maxVoltage) {
        int ocAmount = machineTier - recipeTier;
        if (recipeTier == ULV) ocAmount--; // no ULV overclocking

        OCResult ocResult = new OCResult();

        // cannot overclock, so return the starting values
        if (ocAmount <= 0) {
            ocResult.init(recipeVoltage, recipeDuration);
            return ocResult;
        }

        OCParams ocParams = new OCParams();
        ocParams.initialize(recipeVoltage, recipeDuration, ocAmount);

        OverclockingLogic.subTickParallelOC(ocParams, ocResult, maxVoltage, PERFECT_HALF_DURATION_FACTOR,
                PERFECT_HALF_VOLTAGE_FACTOR);

        return ocResult;
    }
}
