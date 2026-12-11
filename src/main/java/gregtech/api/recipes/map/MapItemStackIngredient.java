package gregtech.api.recipes.map;

import gregtech.api.recipes.ingredients.GTRecipeInput;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import org.jetbrains.annotations.NotNull;

public class MapItemStackIngredient extends AbstractMapIngredient {

    protected ItemStack stack;
    protected int meta;
    protected NBTTagCompound tag;
    protected GTRecipeInput gtRecipeInput = null;

    public MapItemStackIngredient(ItemStack stack, int meta, NBTTagCompound tag) {
        this.stack = stack;
        this.meta = meta;
        this.tag = tag;
    }

    public MapItemStackIngredient(ItemStack stack, GTRecipeInput gtRecipeInput) {
        this.stack = stack;
        this.meta = stack.getMetadata();
        this.tag = stack.getTagCompound();
        this.gtRecipeInput = gtRecipeInput;
    }

    @NotNull
    public static List<AbstractMapIngredient> from(@NotNull GTRecipeInput r) {
        ObjectArrayList<AbstractMapIngredient> list = new ObjectArrayList<>();
        for (ItemStack s : r.getInputStacks()) {
            list.add(new MapItemStackIngredient(s, r));
        }
        return list;
    }

    @Override
    public boolean equals(Object o) {
        if (super.equals(o)) {
            MapItemStackIngredient other = (MapItemStackIngredient) o;
            if (this.stack.getItem() != other.stack.getItem()) {
                return false;
            }
            if (this.meta != other.meta) {
                return false;
            }
            return inputsMatch(this.gtRecipeInput, this.stack, this.tag, other.gtRecipeInput, other.stack, other.tag);
        }
        return false;
    }

    /**
     * Symmetric whichever side is asked: two recipe ingredients compare their inputs, a recipe ingredient judges a
     * looked-up stack by its input, and two looked-up stacks compare their tags.
     */
    static boolean inputsMatch(
            GTRecipeInput input,
            ItemStack stack,
            NBTTagCompound tag,
            GTRecipeInput otherInput,
            ItemStack otherStack,
            NBTTagCompound otherTag) {
        if (input != null && otherInput != null) {
            return input.equalIgnoreAmount(otherInput);
        }
        if (input != null) {
            return input.acceptsStack(otherStack);
        }
        if (otherInput != null) {
            return otherInput.acceptsStack(stack);
        }
        return Objects.equals(tag, otherTag);
    }

    @Override
    protected int hash() {
        int hash = stack.getItem().hashCode() * 31;
        hash += 31 * this.meta;
        hash += 31 * (this.tag != null ? this.tag.hashCode() : 0);
        return hash;
    }

    @Override
    public String toString() {
        return "MapItemStackIngredient{" + "item=" + stack.getItem().getRegistryName() + "} {meta=" + meta + "} {tag="
                + tag + "}";
    }
}
