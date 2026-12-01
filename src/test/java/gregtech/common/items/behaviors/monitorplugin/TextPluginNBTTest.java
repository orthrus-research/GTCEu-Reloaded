package gregtech.common.items.behaviors.monitorplugin;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class TextPluginNBTTest {

    @Test
    public void Test_Short_Colour_Array_Keeps_One_Colour_Per_Line() {
        TextPluginBehavior plugin = (TextPluginBehavior) new TextPluginBehavior().createPlugin();
        NBTTagCompound data = new NBTTagCompound();
        data.setIntArray("color", new int[] { 0xFF112233, 0xFF445566 });
        plugin.readFromNBT(data);

        assertEquals(plugin.texts.length, plugin.colors.length);
        assertEquals(0xFF445566, plugin.colors[1]);
        assertEquals(0xFFFFFFFF, plugin.colors[15]);
    }

    @Test
    public void Test_Long_Colour_Array_Is_Truncated() {
        TextPluginBehavior plugin = (TextPluginBehavior) new TextPluginBehavior().createPlugin();
        NBTTagCompound data = new NBTTagCompound();
        data.setIntArray("color", new int[20]);
        plugin.readFromNBT(data);

        assertEquals(plugin.texts.length, plugin.colors.length);
    }
}
