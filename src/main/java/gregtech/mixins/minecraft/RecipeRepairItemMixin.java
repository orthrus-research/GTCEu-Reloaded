package gregtech.mixins.minecraft;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import gregtech.api.items.toolitem.IGTTool;
import gregtech.api.items.toolitem.ItemGTToolbelt;
import gregtech.api.items.toolitem.ToolHelper;
import java.util.List;
import java.util.Set;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.RecipeRepairItem;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.NonNullList;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.event.ForgeEventFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RecipeRepairItem.class)
public class RecipeRepairItemMixin {

    @WrapOperation(
            method = "matches",
            at =
                    @At(
                            value = "INVOKE",
                            ordinal = 0,
                            target = "Lnet/minecraft/item/ItemStack;getItem()Lnet/minecraft/item/Item;"))
    public Item gregtechCEu$checkFirst(ItemStack instance, Operation<Item> original) {
        Item item = original.call(instance);
        return item instanceof IGTTool ? null : item; // null bypasses the vanilla item check
    }

    @WrapOperation(
            method = "matches",
            at =
                    @At(
                            value = "INVOKE",
                            ordinal = 1,
                            target = "Lnet/minecraft/item/ItemStack;getItem()Lnet/minecraft/item/Item;"))
    public Item gregtechCEu$checkSecond(ItemStack instance, Operation<Item> original) {
        Item item = original.call(instance);
        return item instanceof IGTTool ? null : item; // null bypasses the vanilla item check
    }

    @ModifyReturnValue(method = "matches", at = @At(value = "RETURN", ordinal = 1))
    public boolean gregtechCEu$matches(boolean b, @Local List<ItemStack> list) {
        if (!b) return false; // list size is not two

        ItemStack stack1 = list.get(0);
        ItemStack stack2 = list.get(1);

        if (!(stack1.getItem() instanceof IGTTool)) return b;
        if (!(stack2.getItem() instanceof IGTTool)
                || stack1.getItem() instanceof ItemGTToolbelt
                || stack2.getItem() instanceof ItemGTToolbelt) return false;

        // items must be the same at this point
        IGTTool first = (IGTTool) stack1.getItem();
        IGTTool second = (IGTTool) stack2.getItem();

        // must be same material
        if (first.getToolMaterial(stack1) != second.getToolMaterial(stack2)) return false;

        // must not be electric
        if (first.isElectric() || second.isElectric()) return false;

        // must share at least one tool class
        Set<String> firstClasses = first.getToolClasses(stack1);
        Set<String> secondClasses = second.getToolClasses(stack2);
        if (!firstClasses.isEmpty() && !secondClasses.isEmpty()) {
            for (String toolClass : first.getToolClasses(stack1)) {
                if (second.getToolClasses(stack2).contains(toolClass)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Inject(
            method = "getCraftingResult(Lnet/minecraft/inventory/InventoryCrafting;)Lnet/minecraft/item/ItemStack;",
            at = @At("HEAD"),
            cancellable = true)
    public void gregtechCEu$getCraftingResultFirst(InventoryCrafting inv, CallbackInfoReturnable<ItemStack> cir) {
        for (int slot = 0; slot < inv.getSizeInventory(); slot++) {
            if (inv.getStackInSlot(slot).getItem() instanceof IGTTool tool && tool.isElectric()) {
                cir.setReturnValue(ItemStack.EMPTY);
                return;
            }
        }
    }

    @ModifyReturnValue(method = "getCraftingResult", at = @At(value = "RETURN", ordinal = 1))
    public ItemStack gregtechCEu$getCraftingResultSecond(
            ItemStack originalResult,
            InventoryCrafting inv,
            @Local(ordinal = 3) int itemDamage,
            @Local(ordinal = 0) ItemStack itemstack2,
            @Local(ordinal = 1) ItemStack itemstack3) {
        if (itemstack2.getItem() instanceof IGTTool first && itemstack3.getItem() instanceof IGTTool) {
            // do not allow repairing tools if both are full durability
            if (itemstack2.getItemDamage() == 0 && itemstack3.getItemDamage() == 0) {
                return ItemStack.EMPTY;
            } else {
                ItemStack output = first.get(first.getToolMaterial(itemstack2));
                NBTTagCompound outputTag = ToolHelper.getToolTag(output);
                outputTag.setInteger(ToolHelper.DURABILITY_KEY, itemDamage);
                return output;
            }
        }

        return originalResult;
    }

    @WrapOperation(
            method = "getRemainingItems",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/util/NonNullList;set(ILjava/lang/Object;)Ljava/lang/Object;"))
    public Object gregtechCEU$getRemainingItemsWrap(
            NonNullList<Object> instance,
            int index,
            Object newValue,
            Operation<Object> original,
            @Local(ordinal = 0) ItemStack itemStack) {
        if (itemStack.getItem() instanceof IGTTool) {
            // automated crafting has no player, and the event's listeners expect one
            EntityPlayer player = ForgeHooks.getCraftingPlayer();
            if (player != null) {
                ForgeEventFactory.onPlayerDestroyItem(player, itemStack, null);
            }
            return instance.get(index);
        } else {
            return original.call(instance, index, newValue);
        }
    }
}
