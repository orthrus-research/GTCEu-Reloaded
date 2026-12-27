package gregtech.api.capability.impl;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import gregtech.GameStateExtension;
import gregtech.api.GTValues;
import gregtech.api.fluids.store.FluidStorageKeys;
import gregtech.api.metatileentity.multiblock.MultiblockControllerBase;
import gregtech.api.recipes.RecipeMaps;
import gregtech.api.unification.material.Materials;
import gregtech.common.metatileentities.multi.electric.generator.MetaTileEntityLargeCombustionEngine;
import java.lang.reflect.Field;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** A large combustion engine is boosted, and lubricated, only by what it really took. */
@ExtendWith(GameStateExtension.class)
class CombustionEngineShortageTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    void aShortDoseIsGivenBackAndEndsTheBoost() throws Exception {
        PendingCombustionTestController engine =
                new PendingCombustionTestController(GTValues.EV, new FluidTank(Materials.Oxygen.getFluid(5), 1000));
        MultiblockRecipeLogic logic = boosted(engine, 151); // 101 before the boost

        logic.updateWorkable();

        assertEquals(5, engine.oxygen.getFluidAmount());
        assertFalse(isBoosted(logic));
        assertEquals(101, logic.recipeEUt);
        assertEquals(101, engine.getEnergyContainer().getEnergyStored(), "the first tick is not boosted either");
        assertEquals(2, logic.getProgress(), "the recipe itself goes on");
    }

    @Test
    void theExtremeEngineLosesItsDoubledOutput() throws Exception {
        FluidStack oxygen = Materials.Oxygen.getFluid(FluidStorageKeys.LIQUID, 79);
        PendingCombustionTestController engine =
                new PendingCombustionTestController(GTValues.IV, new FluidTank(oxygen, 1000));
        MultiblockRecipeLogic logic = boosted(engine, 202);

        logic.updateWorkable();

        assertEquals(79, engine.oxygen.getFluidAmount());
        assertFalse(isBoosted(logic));
        assertEquals(101, engine.getEnergyContainer().getEnergyStored());
    }

    @Test
    void aTankThatShowsMoreThanItGivesDoesNotBoost() throws Exception {
        FluidTank oxygen = new FluidTank(Materials.Oxygen.getFluid(100), 1000) {

            @Override
            public FluidStack drain(int amount, boolean doDrain) {
                return super.drain(doDrain ? Math.min(amount, 7) : amount, doDrain);
            }
        };
        PendingCombustionTestController engine = new PendingCombustionTestController(GTValues.EV, oxygen);
        MultiblockRecipeLogic logic = boosted(engine, 150);

        logic.updateWorkable();

        assertEquals(100, oxygen.getFluidAmount());
        assertFalse(isBoosted(logic));
        assertEquals(100, engine.getEnergyContainer().getEnergyStored());
    }

    @Test
    void oneDoseBoostsForTwentyTicks() throws Exception {
        PendingCombustionTestController engine =
                new PendingCombustionTestController(GTValues.EV, new FluidTank(Materials.Oxygen.getFluid(45), 1000));
        MultiblockRecipeLogic logic = boosted(engine, 3);

        for (int tick = 0; tick < 20; tick++) logic.updateWorkable();
        assertEquals(25, engine.oxygen.getFluidAmount());
        for (int tick = 0; tick < 20; tick++) logic.updateWorkable();
        assertEquals(5, engine.oxygen.getFluidAmount());
        assertTrue(isBoosted(logic));
        assertEquals(40 * 3, engine.getEnergyContainer().getEnergyStored());

        logic.updateWorkable();
        assertEquals(5, engine.oxygen.getFluidAmount());
        assertFalse(isBoosted(logic));
        assertEquals(40 * 3 + 2, engine.getEnergyContainer().getEnergyStored());
    }

    @Test
    void aSavedBoostIsStillPaidFor() throws Exception {
        PendingCombustionTestController engine =
                new PendingCombustionTestController(GTValues.EV, new FluidTank(Materials.Oxygen.getFluid(20), 1000));
        MultiblockRecipeLogic logic = boosted(engine, 3);
        for (int tick = 0; tick < 5; tick++) logic.updateWorkable();
        NBTTagCompound saved = logic.serializeNBT();

        PendingCombustionTestController loaded = new PendingCombustionTestController(GTValues.EV, new FluidTank(1000));
        MultiblockRecipeLogic again = loaded.getRecipeMapWorkable();
        again.deserializeNBT(saved);
        for (int tick = 0; tick < 15; tick++) again.updateWorkable();
        assertEquals(15 * 3, loaded.getEnergyContainer().getEnergyStored(), "the rest of the dose taken before");
        again.updateWorkable();
        assertFalse(isBoosted(again));
        assertEquals(15 * 3 + 2, loaded.getEnergyContainer().getEnergyStored());
    }

    @Test
    void aDynamoThatDoesNotAllowTheBoostEndsItAfterTheRunningRecipe() throws Exception {
        RecipeMaps.COMBUSTION_GENERATOR_FUELS
                .recipeBuilder()
                .fluidInputs(Materials.Naphtha.getFluid(1))
                .duration(10)
                .EUt(32)
                .buildAndRegister();
        PendingCombustionTestController engine = new PendingCombustionTestController();
        engine.fuel.setFluid(Materials.Naphtha.getFluid(1000));
        Field allowed = MetaTileEntityLargeCombustionEngine.class.getDeclaredField("boostAllowed");
        allowed.setAccessible(true);
        allowed.setBoolean(engine, true);
        MultiblockRecipeLogic logic = boosted(engine, 3);
        logic.maxProgressTime = 5;

        // set aside, then formed again around a weaker dynamo
        Field suspending = MultiblockControllerBase.class.getDeclaredField("structureSuspending");
        suspending.setAccessible(true);
        suspending.setBoolean(engine, true);
        logic.invalidate();
        suspending.setBoolean(engine, false);
        allowed.setBoolean(engine, false);

        for (int tick = 0; tick < 5; tick++) logic.updateWorkable();

        assertEquals(5 * 3, engine.getEnergyContainer().getEnergyStored(), "the running recipe ends boosted");
        assertEquals(80, engine.oxygen.getFluidAmount());
        assertEquals(1, logic.getProgress(), "the next recipe has started");
        assertFalse(isBoosted(logic));
        assertEquals(GTValues.V[GTValues.EV], logic.getMaxVoltage());

        logic.updateWorkable();
        assertEquals(80, engine.oxygen.getFluidAmount());
    }

    @Test
    void anEngineWithoutTheLubricantDueStops() throws Exception {
        PendingCombustionTestController engine = new PendingCombustionTestController();
        engine.lubricant.setFluid(null);
        MultiblockRecipeLogic logic = boosted(engine, 3);

        logic.updateWorkable();

        assertEquals(0, logic.getProgress());
        assertEquals(0, engine.getEnergyContainer().getEnergyStored());
        assertEquals(100, engine.oxygen.getFluidAmount());
    }

    private static MultiblockRecipeLogic boosted(PendingCombustionTestController engine, long eut) throws Exception {
        MultiblockRecipeLogic logic = engine.getRecipeMapWorkable();
        boostField(logic).setBoolean(logic, true);
        logic.progressTime = 1;
        logic.maxProgressTime = 1000;
        logic.recipeEUt = eut;
        logic.setActive(true);
        return logic;
    }

    private static boolean isBoosted(MultiblockRecipeLogic logic) throws Exception {
        return boostField(logic).getBoolean(logic);
    }

    private static Field boostField(MultiblockRecipeLogic logic) throws Exception {
        Field boost = logic.getClass().getDeclaredField("isOxygenBoosted");
        boost.setAccessible(true);
        return boost;
    }
}
