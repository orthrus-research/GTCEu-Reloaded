package gregtech.common.metatileentities.multi.multiblockpart.appeng;

import static gregtech.api.util.GTUtility.gregtechId;
import static org.junit.jupiter.api.Assertions.*;

import appeng.api.storage.data.IAEFluidStack;
import gregtech.GameStateExtension;
import gregtech.api.capability.impl.BoilerRecipeLogic;
import gregtech.api.capability.impl.FluidTankList;
import gregtech.api.capability.impl.miner.MultiblockMinerLogic;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.recipes.RecipeMaps;
import gregtech.api.unification.material.Materials;
import gregtech.api.util.world.DummyWorld;
import gregtech.common.metatileentities.multi.BoilerType;
import gregtech.common.metatileentities.multi.MetaTileEntityLargeBoiler;
import gregtech.common.metatileentities.multi.electric.MetaTileEntityLargeMiner;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.stack.WrappedFluidStack;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.stack.WrappedItemStack;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.items.IItemHandlerModifiable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Machines that burn fuel or drain a fluid without a recipe take real stock too. */
@ExtendWith(GameStateExtension.class)
class MEStockedFuelTest {

    private final StockingTestBus bus = new StockingTestBus();
    private final StockingTestHatch hatch = new StockingTestHatch();

    @Test
    void aBoilerBurnsOnlyTheItemItTook() throws Exception {
        bus.storage.contents.add(WrappedItemStack.fromItemStack(new ItemStack(Items.COAL, 2)));
        bus.slots()[0].setConfig(WrappedItemStack.fromItemStack(new ItemStack(Items.COAL, 1)));
        bus.syncME();
        Boiler boiler = new Boiler();

        bus.storage.extractionLimit = 0;
        assertFalse(boiler.starts());
        assertEquals(2, bus.storage.contents.get(0).getStackSize());

        bus.storage.extractionLimit = Long.MAX_VALUE;
        bus.syncME();
        assertTrue(boiler.starts());
        assertEquals(1, bus.storage.contents.get(0).getStackSize());
    }

    @Test
    void aBoilerBurnsOnlyTheFluidItTook() throws Exception {
        RecipeMaps.COMBUSTION_GENERATOR_FUELS
                .recipeBuilder()
                .fluidInputs(Materials.Naphtha.getFluid(1))
                .duration(10)
                .EUt(32)
                .buildAndRegister();
        stockFluid(Materials.Naphtha.getFluid(5000));
        hatch.storage.acceptsInjections = true;
        Boiler boiler = new Boiler();

        // the simulated amount still suffices, and the real one no longer does
        hatch.storage.realExtractionLimit = 7;
        assertFalse(boiler.starts());
        assertEquals(5000, storedFluid());

        hatch.storage.realExtractionLimit = Long.MAX_VALUE;
        hatch.syncME();
        assertTrue(boiler.starts());
        assertEquals(4900, storedFluid());
    }

    @Test
    void aMinerRunsOnlyOnTheDrillingFluidItGets() throws Exception {
        stockFluid(Materials.DrillingFluid.getFluid(5000));
        hatch.storage.acceptsInjections = true;
        Miner miner = new Miner();
        assertTrue(miner.drainFluid(true));

        hatch.storage.extractionLimit = 3;
        assertFalse(miner.drainFluid(true));
        assertFalse(miner.drainFluid(false));
        assertEquals(5000, storedFluid());

        hatch.storage.extractionLimit = Long.MAX_VALUE;
        hatch.syncME();
        assertTrue(miner.drainFluid(false));
        assertEquals(4990, storedFluid());
    }

    @Test
    void aMinerStopsWhenItsRealDrainFallsShort() throws Exception {
        stockFluid(Materials.DrillingFluid.getFluid(5000));
        hatch.storage.acceptsInjections = true;
        Miner miner = new Miner();
        MinedLogic logic = new MinedLogic(miner);

        hatch.storage.realExtractionLimit = 3;
        assertTrue(miner.drainFluid(true), "the simulated amount still suffices");
        logic.performMining();
        assertFalse(logic.isActive());
        assertFalse(logic.mined);
        assertEquals(0, miner.energyDrains);
        assertEquals(5000, storedFluid());

        hatch.storage.realExtractionLimit = Long.MAX_VALUE;
        hatch.syncME();
        logic.performMining();
        assertTrue(logic.isActive());
        assertTrue(logic.mined);
        assertEquals(1, miner.energyDrains);
        assertEquals(4990, storedFluid());

        hatch.storage.realExtractionLimit = 3;
        logic.performMining();
        assertFalse(logic.isActive());
        assertEquals(1, miner.energyDrains);
    }

    private long storedFluid() {
        return hatch.storage.contents.stream()
                .mapToLong(IAEFluidStack::getStackSize)
                .sum();
    }

    private void stockFluid(FluidStack fluid) {
        hatch.storage.contents.add(WrappedFluidStack.fromFluidStack(fluid));
        hatch.slots()[0].setConfig(WrappedFluidStack.fromFluidStack(new FluidStack(fluid, 1)));
        hatch.syncME();
        assertEquals(fluid.amount, hatch.slots()[0].getFluidAmount());
    }

    private final class Boiler extends MetaTileEntityLargeBoiler {

        private Boiler() {
            super(gregtechId("stocked_fuel_boiler"), BoilerType.BRONZE);
            MetaTileEntityHolder holder = new MetaTileEntityHolder();
            holder.setMetaTileEntity(this);
            holder.setWorld(DummyWorld.INSTANCE);
        }

        private boolean starts() throws Exception {
            Method search = BoilerRecipeLogic.class.getDeclaredMethod("trySearchNewRecipe");
            search.setAccessible(true);
            search.invoke(this.recipeLogic);
            return this.recipeLogic.getProgress() > 0;
        }

        @Override
        public IItemHandlerModifiable getImportItems() {
            return (IItemHandlerModifiable) bus.itemAbility();
        }

        @Override
        public FluidTankList getImportFluids() {
            return new FluidTankList(false, hatch.slots()[0]);
        }

        @Override
        public boolean hasMaintenanceMechanics() {
            return false;
        }
    }

    /** Always finds a place to mine. */
    private static final class MinedLogic extends MultiblockMinerLogic {

        private boolean mined;

        private MinedLogic(Miner miner) {
            super(miner, 0, 1, 1, null);
        }

        @Override
        protected boolean checkCanMine() {
            return true;
        }

        @Override
        public void checkBlocksToMine() {
            this.mined = true;
        }
    }

    private final class Miner extends MetaTileEntityLargeMiner {

        private int energyDrains;

        private Miner() throws Exception {
            super(gregtechId("stocked_fuel_miner"), 5, 16, 3, 4, Materials.Steel, 10);
            this.inputFluidInventory = new FluidTankList(false, hatch.slots()[0]);
            // set when the structure forms
            Field logic = MetaTileEntityLargeMiner.class.getDeclaredField("minerLogic");
            logic.setAccessible(true);
            ((MultiblockMinerLogic) logic.get(this)).setOverclockAmount(1);
        }

        @Override
        public World getWorld() {
            return DummyWorld.INSTANCE;
        }

        @Override
        public boolean drainEnergy(boolean simulate) {
            if (!simulate) this.energyDrains++;
            return true;
        }
    }
}
