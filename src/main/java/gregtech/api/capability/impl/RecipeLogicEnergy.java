package gregtech.api.capability.impl;

import static gregtech.api.recipes.logic.OverclockingLogic.subTickNonParallelOC;

import gregtech.api.capability.IEnergyContainer;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.recipes.RecipeMap;
import gregtech.api.recipes.logic.OCParams;
import gregtech.api.recipes.logic.OCResult;
import gregtech.api.recipes.properties.RecipePropertyStorage;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;

public class RecipeLogicEnergy extends AbstractRecipeLogic {

    protected final Supplier<IEnergyContainer> energyContainer;

    public RecipeLogicEnergy(
            MetaTileEntity tileEntity, RecipeMap<?> recipeMap, Supplier<IEnergyContainer> energyContainer) {
        super(tileEntity, recipeMap);
        this.energyContainer = energyContainer;
        setMaximumOverclockVoltage(getMaxVoltage());
    }

    /** Accepts the idle scheduling contract; subclasses inherit it unless they do other work while idle. */
    @Override
    protected boolean supportsIdleRecipeScheduling() {
        return true;
    }

    @Override
    protected IEnergyContainer getEnergyContainer() {
        return energyContainer.get();
    }

    @Override
    protected void runOverclockingLogic(
            @NotNull OCParams ocParams,
            @NotNull OCResult ocResult,
            @NotNull RecipePropertyStorage propertyStorage,
            long maxVoltage) {
        subTickNonParallelOC(
                ocParams, ocResult, maxVoltage, getOverclockingDurationFactor(), getOverclockingVoltageFactor());
    }
}
