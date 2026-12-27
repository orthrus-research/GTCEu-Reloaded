package gregtech.common.metatileentities.multi.multiblockpart.appeng;

import static gregtech.api.util.GTUtility.gregtechId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.storage.data.IAEFluidStack;
import appeng.fluids.util.AEFluidStack;
import gregtech.Bootstrap;
import gregtech.api.util.world.DummyWorld;
import gregtech.common.inventory.appeng.SerializableFluidList;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.slot.ExportOnlyAEFluidSlot;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.stack.WrappedFluidStack;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.stack.WrappedItemStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class MEPartRemovalTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    void anOfflineInputBusDropsItsStock() {
        MetaTileEntityMEInputBus bus = new MetaTileEntityMEInputBus(gregtechId("removal_test_bus"));
        bus.getAEItemHandler()
                .getInventory()[0]
                .setStock(WrappedItemStack.fromItemStack(new ItemStack(Items.IRON_INGOT, 70)));

        List<ItemStack> drops = new ArrayList<>();
        bus.clearMachineInventory(drops);

        assertEquals(2, drops.size());
        assertEquals(64, drops.get(0).getCount());
        assertEquals(6, drops.get(1).getCount());
        assertTrue(drops.get(0).getItem() == Items.IRON_INGOT);
        assertNull(bus.getAEItemHandler().getInventory()[0].getStock());
        // the later onRemoval flush finds nothing left to return
        assertTrue(bus.flushInventory().isEmpty());
    }

    @Test
    void aBrokenInputBusDropsItsExtraSlotButNotItsCircuit() {
        for (MetaTileEntityMEInputBus bus : List.of(
                new MetaTileEntityMEInputBus(gregtechId("removal_test_bus")),
                new MetaTileEntityMEStockingBus(gregtechId("removal_test_stocking_bus")))) {
            bus.extraSlotInventory.setStackInSlot(0, new ItemStack(Items.DIAMOND, 5));
            bus.circuitInventory.setCircuitValue(7);

            List<ItemStack> drops = new ArrayList<>();
            bus.clearMachineInventory(drops);

            assertEquals(1, drops.size());
            assertTrue(ItemStack.areItemStacksEqual(new ItemStack(Items.DIAMOND, 5), drops.get(0)));
            assertTrue(bus.extraSlotInventory.getStackInSlot(0).isEmpty());
        }
    }

    @Test
    void anOfflineInputHatchKeepsWhatTheNetworkDidNotTake() {
        MetaTileEntityMEInputHatch hatch = new MetaTileEntityMEInputHatch(gregtechId("removal_test_hatch"));
        hatch.getAEFluidHandler()
                .getInventory()[0]
                .setStock(WrappedFluidStack.fromFluidStack(new FluidStack(FluidRegistry.WATER, 500)));

        List<IAEFluidStack> left = hatch.flushInventory();

        assertEquals(1, left.size());
        assertEquals(500, left.get(0).getStackSize());
        assertNull(hatch.getAEFluidHandler().getInventory()[0].getStock());
    }

    @Test
    void aFluidSlotShowsTheDataOfItsNewStock() {
        ExportOnlyAEFluidSlot slot = new ExportOnlyAEFluidSlot();
        for (String value : List.of("first", "second")) {
            NBTTagCompound data = new NBTTagCompound();
            data.setString("Kind", value);
            slot.setStack(WrappedFluidStack.fromFluidStack(new FluidStack(FluidRegistry.WATER, 100, data)));
            assertEquals(data, slot.getFluid().tag);
        }
    }

    @Test
    void aCarriedInputHatchReturnsItsFluids() {
        MetaTileEntityMEInputHatch hatch = new MetaTileEntityMEInputHatch(gregtechId("removal_test_hatch")) {

            @Override
            public World getWorld() {
                return DummyWorld.INSTANCE;
            }
        };
        var slots = hatch.getAEFluidHandler().getInventory();
        slots[0].setStock(WrappedFluidStack.fromFluidStack(new FluidStack(FluidRegistry.WATER, 500)));
        slots[3].setStock(WrappedFluidStack.fromFluidStack(new FluidStack(FluidRegistry.LAVA, 64_000)));
        // breaking the machine flushes it, then writes the dropped item
        hatch.onRemoval();
        NBTTagCompound dropped = new NBTTagCompound();
        hatch.writeItemStackData(dropped);

        MetaTileEntityMEInputHatch placed = new MetaTileEntityMEInputHatch(gregtechId("removal_test_hatch"));
        placed.initFromItemStackData(dropped);

        assertHolds(placed, 0, FluidRegistry.WATER, 500);
        assertHolds(placed, 1, FluidRegistry.LAVA, 64_000);
    }

    @Test
    void aHatchCarriedSinceAnEarlierVersionReturnsItsFluids() {
        // written by hand as those versions wrote it: AE2's format, whose amount is a long named Cnt
        NBTTagCompound fluid = new NBTTagCompound();
        fluid.setString("FluidName", "water");
        fluid.setLong("Cnt", 1234);
        fluid.setLong("Req", 0);
        fluid.setBoolean("Craft", false);

        assertHolds(placedWith(fluid), 0, FluidRegistry.WATER, 1234);
    }

    @Test
    void aCarriedHatchAlsoReadsForgesFluidFormat() {
        NBTTagCompound fluid = new FluidStack(FluidRegistry.LAVA, 321).writeToNBT(new NBTTagCompound());

        assertHolds(placedWith(fluid), 0, FluidRegistry.LAVA, 321);
    }

    private static MetaTileEntityMEInputHatch placedWith(NBTTagCompound fluid) {
        NBTTagList fluids = new NBTTagList();
        fluids.appendTag(fluid);
        NBTTagCompound dropped = new NBTTagCompound();
        dropped.setTag("LeftoverFluids", fluids);
        MetaTileEntityMEInputHatch placed = new MetaTileEntityMEInputHatch(gregtechId("removal_test_hatch"));
        placed.initFromItemStackData(dropped);
        return placed;
    }

    private static void assertHolds(MetaTileEntityMEInputHatch hatch, int slot, Fluid fluid, int amount) {
        FluidStack held = hatch.getAEFluidHandler().getInventory()[slot].getFluid();
        assertNotNull(held);
        assertEquals(fluid, held.getFluid());
        assertEquals(amount, held.amount);
    }

    @Test
    void theOutputHatchBufferTravelsWithTheDroppedItem() {
        SerializableFluidList buffer = new SerializableFluidList();
        buffer.add(AEFluidStack.fromFluidStack(new FluidStack(FluidRegistry.LAVA, 64_000)));
        NBTTagCompound dropped = new NBTTagCompound();
        dropped.setTag(MetaTileEntityMEOutputHatch.FLUID_BUFFER_TAG, buffer.serializeNBT());

        MetaTileEntityMEOutputHatch placed = new MetaTileEntityMEOutputHatch(gregtechId("removal_test_output"));
        placed.initFromItemStackData(dropped);
        NBTTagCompound again = new NBTTagCompound();
        placed.writeItemStackData(again);

        assertEquals(
                dropped.getTag(MetaTileEntityMEOutputHatch.FLUID_BUFFER_TAG),
                again.getTag(MetaTileEntityMEOutputHatch.FLUID_BUFFER_TAG));
        NBTTagCompound empty = new NBTTagCompound();
        new MetaTileEntityMEOutputHatch(gregtechId("removal_test_output")).writeItemStackData(empty);
        assertTrue(empty.isEmpty());
    }
}
