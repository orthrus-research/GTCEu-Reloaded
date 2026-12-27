package gregtech.api.capability.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.Bootstrap;
import gregtech.api.recipes.Recipe;
import gregtech.api.recipes.RecipeMap;
import gregtech.api.recipes.RecipeMapBuilder;
import gregtech.api.recipes.builders.SimpleRecipeBuilder;
import gregtech.api.recipes.logic.RecipeFailureReason;
import gregtech.api.util.GTUtility;
import gregtech.api.util.world.DummyWorld;
import gregtech.common.metatileentities.multi.electric.MetaTileEntityDistillationTower;
import java.util.Collections;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.items.ItemStackHandler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class DistillationTowerOutputSpaceTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    void aFullLayerOutputIsReportedUntilThereIsRoomAgain() {
        RecipeMap<SimpleRecipeBuilder> map = new RecipeMapBuilder<>("tower_output_space", new SimpleRecipeBuilder())
                .fluidInputs(1)
                .fluidOutputs(1)
                .build();
        Recipe recipe = map.recipeBuilder()
                .fluidInputs(new FluidStack(FluidRegistry.WATER, 100))
                .fluidOutputs(new FluidStack(FluidRegistry.WATER, 100))
                .EUt(1)
                .duration(100)
                .build()
                .getResult();
        assertTrue(map.compileRecipe(recipe));
        FluidTank input = new FluidTank(new FluidStack(FluidRegistry.WATER, 1000), 1000);
        FluidTank output = new FluidTank(new FluidStack(FluidRegistry.LAVA, 1000), 1000);
        Tower tower = new Tower(map, input, output);

        tower.logic.trySearchNewRecipe();
        assertEquals(
                RecipeFailureReason.FLUID_OUTPUT_FULL,
                tower.logic.getRecipeFailure().getReason());
        assertEquals(1000, input.getFluidAmount());

        output.drain(1000, true);
        tower.logic.trySearchNewRecipe();
        assertEquals(RecipeFailureReason.NONE, tower.logic.getRecipeFailure().getReason());
        assertEquals(900, input.getFluidAmount());
    }

    private static class Tower extends MetaTileEntityDistillationTower {

        private final MultiblockRecipeLogic logic;

        Tower(RecipeMap<?> map, FluidTank input, FluidTank output) {
            super(GTUtility.gregtechId("tower_output_space"), true);
            this.inputInventory = new ItemStackHandler(0);
            this.outputInventory = new ItemStackHandler(0);
            this.extendedFluidInputs = new FluidTankList(true, input);
            this.handler = new DistillationTowerLogicHandler(this) {

                {
                    setLayerCount(1);
                    setOrderedFluidOutputs(Collections.singletonList(output));
                    setFluidTanks(new FluidTankList(true, output));
                }
            };
            this.logic = new Logic(map);
            this.recipeMapWorkable = logic;
        }

        private class Logic extends DistillationTowerRecipeLogic {

            private final RecipeMap<?> map;

            Logic(RecipeMap<?> map) {
                super(Tower.this);
                this.map = map;
            }

            @Override
            public RecipeMap<?> getRecipeMap() {
                return map;
            }

            @Override
            public long getMaxVoltage() {
                return 32;
            }

            @Override
            protected long getEnergyStored() {
                return 1000;
            }

            @Override
            protected long getEnergyCapacity() {
                return 1000;
            }
        }

        @Override
        public World getWorld() {
            return DummyWorld.INSTANCE;
        }

        @Override
        public boolean isStructureFormed() {
            return true;
        }

        @Override
        public boolean hasMaintenanceMechanics() {
            return false;
        }

        @Override
        public void markDirty() {}
    }
}
