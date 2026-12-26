package gregtech.api.mui.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.Bootstrap;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What a fluid dropped from a recipe viewer onto a real tank's slot may lock that tank to. */
class FluidLockFromViewerTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    void tankHoldingAnotherFluidIsNotLocked() {
        assertNull(GTFluidSyncHandler.lockFromViewer(
                new FluidStack(FluidRegistry.LAVA, 1000), new FluidStack(FluidRegistry.WATER, 500_000)));
    }

    @Test
    void tankHoldingTheFluidIsLockedToWhatItHolds() {
        FluidStack held = new FluidStack(FluidRegistry.WATER, 500_000, new NBTTagCompound());
        FluidStack lock = GTFluidSyncHandler.lockFromViewer(new FluidStack(FluidRegistry.WATER, 64_000), held);
        assertTrue(held.isFluidEqual(lock));
        assertEquals(1, lock.amount);
        assertEquals(500_000, held.amount);
    }

    @Test
    void emptyTankTakesOnlyTheDroppedFluid() {
        NBTTagCompound clientData = new NBTTagCompound();
        clientData.setString("anything", "the client sent");
        FluidStack lock = GTFluidSyncHandler.lockFromViewer(
                new FluidStack(FluidRegistry.LAVA, Integer.MAX_VALUE, clientData), null);
        assertEquals(FluidRegistry.LAVA, lock.getFluid());
        assertEquals(1, lock.amount);
        assertNull(lock.tag);
    }
}
