package gregtech.client.renderer.handler;

import gregtech.api.items.toolitem.ItemGTToolbelt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.tileentity.TileEntityItemStackRenderer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;

/** Draws a toolbelt: its selected tool, then the belt itself, each as the game draws an item with its glint. */
@SideOnly(Side.CLIENT)
public class ToolbeltItemRenderer extends TileEntityItemStackRenderer {

    private final IBakedModel belt;

    /** @param belt the belt's own model */
    public ToolbeltItemRenderer(@NotNull IBakedModel belt) {
        this.belt = belt;
    }

    @Override
    public void renderByItem(@NotNull ItemStack stack) {
        if (stack.getItem() instanceof ItemGTToolbelt toolbelt) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(0.5F, 0.5F, 0.5F);

            RenderItem renderItem = Minecraft.getMinecraft().getRenderItem();

            ItemStack selected = toolbelt.getSelectedTool(stack);
            if (!selected.isEmpty()) {
                IBakedModel selectedModel = renderItem.getItemModelWithOverrides(selected, null, null);
                renderItem.renderItem(selected, selectedModel);
            }
            renderItem.renderItem(stack, belt);

            GlStateManager.popMatrix();
        }
    }
}
