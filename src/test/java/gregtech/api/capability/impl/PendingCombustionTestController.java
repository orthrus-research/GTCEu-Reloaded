package gregtech.api.capability.impl;

import gregtech.api.GTValues;
import gregtech.api.unification.material.Materials;
import gregtech.api.util.GTUtility;
import gregtech.api.util.world.DummyWorld;
import gregtech.common.metatileentities.multi.electric.generator.MetaTileEntityLargeCombustionEngine;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.items.ItemStackHandler;

class PendingCombustionTestController extends MetaTileEntityLargeCombustionEngine {

    long tick = 1;
    final FluidTank lubricant = new FluidTank(Materials.Lubricant.getFluid(100), 1000);
    final FluidTank oxygen;
    final FluidTank fuel = new FluidTank(1000);

    PendingCombustionTestController() {
        this(GTValues.EV, new FluidTank(Materials.Oxygen.getFluid(100), 1000));
    }

    PendingCombustionTestController(int tier, FluidTank oxygen) {
        super(GTUtility.gregtechId("pending_combustion_test"), tier);
        this.oxygen = oxygen;
        this.energyContainer = new EnergyContainerHandler(this, 10000, 0, 0, GTValues.V[tier], 1);
        this.outputInventory = new ItemStackHandler(1);
        this.inputFluidInventory = new FluidTankList(false, lubricant, oxygen, fuel);
        this.extendedFluidInputs = inputFluidInventory;
        IdleRecipeTestMachine.attachHolder(this);
    }

    @Override
    public World getWorld() {
        return DummyWorld.INSTANCE;
    }

    @Override
    public long getOffsetTimer() {
        return tick;
    }

    @Override
    public boolean hasMaintenanceMechanics() {
        return false;
    }

    @Override
    public boolean isStructureFormed() {
        return true;
    }

    @Override
    public void markDirty() {}
}
