package gregtech.common.metatileentities.multi.multiblockpart.appeng;

import gregtech.api.capability.impl.AbstractRecipeLogic;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.recipes.RecipeMap;
import net.minecraftforge.items.IItemHandlerModifiable;

/** The production recipe search and start, on a given input inventory and with power to spare. */
final class StockedMachineLogic extends AbstractRecipeLogic {

    private final IItemHandlerModifiable inputs;

    StockedMachineLogic(MetaTileEntity machine, RecipeMap<?> map, IItemHandlerModifiable inputs) {
        super(machine, map);
        this.inputs = inputs;
    }

    void search() {
        trySearchNewRecipe();
    }

    boolean mayStart() {
        return hasNotifiedInputs();
    }

    @Override
    protected IItemHandlerModifiable getInputInventory() {
        return inputs;
    }

    @Override
    protected long getEnergyInputPerSecond() {
        return Long.MAX_VALUE;
    }

    @Override
    protected long getEnergyStored() {
        return Long.MAX_VALUE;
    }

    @Override
    protected long getEnergyCapacity() {
        return Long.MAX_VALUE;
    }

    @Override
    protected boolean drawEnergy(long recipeEUt, boolean simulate) {
        return true;
    }

    @Override
    public long getMaxVoltage() {
        return 32;
    }
}
