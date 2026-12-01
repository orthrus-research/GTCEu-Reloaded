package gregtech.common.metatileentities.electric;

import gregtech.Bootstrap;
import gregtech.api.GTValues;
import gregtech.api.util.GTUtility;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class WorldAcceleratorControlTest {

    @BeforeAll
    public static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    public void setWorkingEnabledControlsTheMachine() {
        var accelerator = new MetaTileEntityWorldAccelerator(GTUtility.gregtechId("test_world_accelerator"),
                GTValues.LV);
        assertTrue(accelerator.isWorkingEnabled());

        accelerator.setWorkingEnabled(false);
        assertFalse(accelerator.isWorkingEnabled());

        accelerator.setWorkingEnabled(true);
        assertTrue(accelerator.isWorkingEnabled());
    }

    @Test
    public void togglingLikeTheSoftMalletChangesTheState() {
        var accelerator = new MetaTileEntityWorldAccelerator(GTUtility.gregtechId("test_world_accelerator_toggle"),
                GTValues.LV);

        accelerator.setWorkingEnabled(!accelerator.isWorkingEnabled());
        assertFalse(accelerator.isWorkingEnabled());

        accelerator.setWorkingEnabled(!accelerator.isWorkingEnabled());
        assertTrue(accelerator.isWorkingEnabled());
    }
}
