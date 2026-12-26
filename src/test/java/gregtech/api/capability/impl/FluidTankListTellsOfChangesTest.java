package gregtech.api.capability.impl;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * A plain tank tells nobody that it was filled or drained, so a machine that keeps one is not marked for saving when
 * its contents change. The list a machine keeps its tanks in tells the machine instead.
 */
class FluidTankListTellsOfChangesTest {

    private int told;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    private static FluidStack water(int amount) {
        return new FluidStack(FluidRegistry.WATER, amount);
    }

    @Test
    void aRealFillOrDrainIsToldAndATrialOrAnEmptyOneIsNot() {
        FluidTankList list = new FluidTankList(false, new FluidTank(1000));
        list.tellOfChanges(() -> told++);

        assertEquals(400, list.fill(water(400), false));
        assertEquals(0, told, "a trial changes nothing");

        assertEquals(400, list.fill(water(400), true));
        assertEquals(1, told);

        assertNotNull(list.drain(100, false));
        assertEquals(1, told);

        assertNotNull(list.drain(100, true));
        assertEquals(2, told);

        assertNotNull(list.drain(water(50), true));
        assertEquals(3, told);

        assertNull(list.drain(new FluidStack(FluidRegistry.LAVA, 50), true));
        assertEquals(3, told, "nothing was taken");

        assertEquals(750, list.fill(water(900), true));
        assertEquals(4, told);
        assertEquals(0, list.fill(water(10), true));
        assertEquals(4, told, "a full tank took nothing");
    }

    @Test
    void aTankReachedThroughAnotherListStillTellsTheListItBelongsTo() {
        FluidTankList own = new FluidTankList(false, new FluidTank(1000));
        own.tellOfChanges(() -> told++);
        FluidTankList combined = new FluidTankList(true, own, new FluidTank(1000));

        assertEquals(300, combined.getTankAt(0).fill(water(300), true));
        assertEquals(1, told, "the tank is the machine's, whoever fills it");

        assertEquals(300, combined.getTankAt(1).fill(water(300), true));
        assertEquals(1, told, "a tank of the other list is not the machine's");
    }
}
