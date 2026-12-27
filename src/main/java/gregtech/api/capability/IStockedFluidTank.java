package gregtech.api.capability;

import net.minecraftforge.fluids.FluidStack;
import org.jetbrains.annotations.NotNull;

/** The fluid counterpart of {@link IStockedItemHandler}: a tank that shows a copy of stock or cannot be filled. */
public interface IStockedFluidTank {

    /** Whether the tank shows a copy of stock kept elsewhere. This does not change with what the tank shows. */
    boolean isStocked();

    /**
     * Takes back what was drained for a recipe that then could not start. The tank must keep all of it, also when the
     * place it came from no longer accepts it.
     */
    void returnStock(@NotNull FluidStack fluid);
}
