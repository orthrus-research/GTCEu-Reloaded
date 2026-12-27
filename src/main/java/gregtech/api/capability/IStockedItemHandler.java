package gregtech.api.capability;

import net.minecraft.item.ItemStack;
import org.jetbrains.annotations.NotNull;

/**
 * An item handler whose slots can show a copy of stock kept elsewhere, such as in an ME network, or can refuse to be
 * set. What a stocked slot shows can be out of date, so extracting may give less. Recipes take from stocked slots
 * first, start only when they got everything they need, and otherwise hand back what they took.
 */
public interface IStockedItemHandler {

    /** Whether the slot shows a copy of stock kept elsewhere. This does not change with what the slot shows. */
    boolean isStocked(int slot);

    /**
     * Takes back what was extracted from the slot for a recipe that then could not start. A handler that returns true
     * must keep all of it, also when the place it came from no longer accepts it.
     *
     * @return false when the slot is an ordinary one, which takes its items back by being set
     */
    boolean returnStock(int slot, @NotNull ItemStack stack);
}
