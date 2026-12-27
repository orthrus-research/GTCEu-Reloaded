package gregtech.api.block.coil;

import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.api.block.IHeatingCoilBlockStats;
import net.minecraft.util.IStringSerializable;
import org.junit.jupiter.api.Test;

class HeatingCoilNameTest {

    /**
     * The tests run under development names, so they cannot see the failure itself: in the built mod a call to a coil's
     * name through the interface keeps {@code getName} unless the interface's method is the game's.
     */
    @Test
    void coilNameIsTheGamesSerializableName() {
        assertTrue(IStringSerializable.class.isAssignableFrom(IHeatingCoilBlockStats.class));
    }
}
