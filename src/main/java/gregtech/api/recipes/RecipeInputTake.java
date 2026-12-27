package gregtech.api.recipes;

import gregtech.api.capability.IMultipleTankHandler;
import gregtech.api.capability.IMultipleTankHandler.ITankEntry;
import gregtech.api.capability.IStockedFluidTank;
import gregtech.api.capability.IStockedItemHandler;
import gregtech.api.util.GTLog;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.fluids.IFluidTank;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.NotNull;

/**
 * The inputs taken for one start of a recipe. Each take reports whether the full amount really came out; after a
 * shortage {@link #giveBack()} returns everything taken so far, the short take included.
 */
public final class RecipeInputTake {

    private final List<Runnable> returns = new ArrayList<>();

    /** Whether the slot shows a copy of stock kept elsewhere, which may be gone. */
    public static boolean isStocked(@NotNull IItemHandlerModifiable handler, int slot) {
        return handler instanceof IStockedItemHandler stocked && stocked.isStocked(slot);
    }

    /** Whether the tank shows a copy of stock kept elsewhere, which may be gone. */
    public static boolean isStocked(@NotNull IFluidTank tank) {
        return innermost(tank) instanceof IStockedFluidTank stocked && stocked.isStocked();
    }

    /** @return whether the slot gave the full amount */
    public boolean takeItem(@NotNull IItemHandlerModifiable handler, int slot, int amount) {
        int missing = amount;
        while (missing > 0) {
            // an ordinary slot can give at most one full stack at a time
            ItemStack taken = handler.extractItem(slot, missing, false);
            if (taken.isEmpty()) return false;
            returns.add(() -> returnItem(handler, slot, taken));
            missing -= taken.getCount();
        }
        return true;
    }

    /** @return whether the tank gave the full amount */
    public boolean takeFluid(@NotNull IFluidTank tank, int amount) {
        if (amount <= 0) return true;
        FluidStack taken = tank.drain(amount, true);
        if (taken == null || taken.amount <= 0) return false;
        returns.add(() -> returnFluid(tank, taken));
        return taken.amount >= amount;
    }

    /** @return whether the tanks holding the fluid gave its full amount together */
    public boolean takeFluid(@NotNull IMultipleTankHandler tanks, @NotNull FluidStack fluid) {
        int missing = fluid.amount;
        for (int i = 0; i < tanks.getTanks() && missing > 0; i++) {
            IFluidTank tank = tanks.getTankAt(i);
            if (!fluid.isFluidEqual(tank.getFluid())) continue;
            FluidStack taken = tank.drain(missing, true);
            if (taken == null || taken.amount <= 0) continue;
            returns.add(() -> returnFluid(tank, taken));
            missing -= taken.amount;
        }
        return missing <= 0;
    }

    /** Returns everything taken so far to where it came from. */
    public void giveBack() {
        for (int i = returns.size() - 1; i >= 0; i--) {
            returns.get(i).run();
        }
        returns.clear();
    }

    private static void returnItem(IItemHandlerModifiable handler, int slot, ItemStack stack) {
        if (handler instanceof IStockedItemHandler stocked && stocked.returnStock(slot, stack)) return;

        // set, not inserted: a slot need not accept by insertion what it held
        ItemStack held = handler.getStackInSlot(slot);
        int count = held.getCount() + stack.getCount();
        if (held.isEmpty() || ItemHandlerHelper.canItemStacksStack(held, stack)) {
            handler.setStackInSlot(slot, ItemHandlerHelper.copyStackWithSize(stack, count));
        }
        if (handler.getStackInSlot(slot).getCount() != count) {
            GTLog.logger.error(
                    "Slot {} of {} did not take back {} of a recipe that did not start", slot, handler, stack);
        }
    }

    private static void returnFluid(IFluidTank tank, FluidStack fluid) {
        IFluidTank inner = innermost(tank);
        if (inner instanceof IStockedFluidTank stocked) {
            stocked.returnStock(fluid);
            return;
        }

        // past the filter: a tank need not accept by filling what it held
        int filled = inner instanceof FluidTank plain
                ? plain.fillInternal(fluid.copy(), true)
                : inner.fill(fluid.copy(), true);
        if (filled < fluid.amount) {
            GTLog.logger.error(
                    "{} did not take back {} mB of {} of a recipe that did not start",
                    tank,
                    fluid.amount - filled,
                    fluid.getUnlocalizedName());
        }
    }

    private static IFluidTank innermost(IFluidTank tank) {
        IFluidTank inner = tank;
        while (inner instanceof ITankEntry entry) {
            inner = entry.getDelegate();
        }
        return inner;
    }
}
