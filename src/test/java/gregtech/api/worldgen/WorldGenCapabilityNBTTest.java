package gregtech.api.worldgen;

import gregtech.api.worldgen.generator.GTWorldGenCapability;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class WorldGenCapabilityNBTTest {

    @Test
    public void savedBottomHeightIsRestored() {
        GTWorldGenCapability original = new GTWorldGenCapability();
        original.setMaxHeight(100, 60);

        GTWorldGenCapability loaded = new GTWorldGenCapability();
        loaded.readFromNBT(original.writeToNBT());

        assertEquals(100, loaded.getMaxHeight());
        assertEquals(60, loaded.getMaxBottomHeight());
    }

    @Test
    public void missingBottomHeightDefaultsToTheMaximum() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("H", 80);
        GTWorldGenCapability loaded = new GTWorldGenCapability();
        loaded.readFromNBT(tag);
        assertEquals(80, loaded.getMaxBottomHeight());
    }
}
