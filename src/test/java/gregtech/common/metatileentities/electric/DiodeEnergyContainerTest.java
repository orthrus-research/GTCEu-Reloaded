package gregtech.common.metatileentities.electric;

import gregtech.Bootstrap;
import gregtech.api.GTValues;
import gregtech.api.util.GTUtility;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class DiodeEnergyContainerTest {

    @BeforeAll
    public static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    public void newDiodeHasCapacityForItsMaximumAmperage() {
        var diode = new MetaTileEntityDiode(GTUtility.gregtechId("test_diode"), GTValues.LV, 16);
        assertEquals(GTValues.V[GTValues.LV] * 16, diode.energyContainer.getEnergyCapacity());
        assertEquals(1L, diode.energyContainer.getInputAmperage());
    }

    @Test
    public void placedCopyHasTheSameCapacity() {
        var diode = new MetaTileEntityDiode(GTUtility.gregtechId("test_diode_copy"), GTValues.MV, 4);
        var copy = (MetaTileEntityDiode) diode.createMetaTileEntity(null);
        assertEquals(GTValues.V[GTValues.MV] * 4, copy.energyContainer.getEnergyCapacity());
    }
}
