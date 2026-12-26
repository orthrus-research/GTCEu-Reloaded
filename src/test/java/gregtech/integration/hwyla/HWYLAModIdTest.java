package gregtech.integration.hwyla;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gregtech.api.util.Mods;
import mcp.mobius.waila.Waila;
import net.minecraftforge.fml.common.Mod;
import org.junit.jupiter.api.Test;

class HWYLAModIdTest {

    @Test
    void theHwylaModIdIsTheOneHwylaRegisters() {
        // read from the annotation so that HWYLA's main class is not initialized
        assertEquals(Waila.class.getAnnotation(Mod.class).modid(), Mods.Names.HWYLA);
    }
}
