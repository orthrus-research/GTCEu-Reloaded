package gregtech.common.pipelike.expectations;

import gregtech.api.capability.GregtechCapabilities;
import gregtech.api.capability.IEnergyContainer;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fluids.capability.FluidTankProperties;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidTankProperties;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;

/**
 * Stand-ins for the tiles of other mods that pipes carry between. Each one offers a plain Forge or GregTech capability
 * and counts what passed through it, so an expectation reads what a neighbour saw and never what a pipe holds.
 */
final class PipeProbes {

    private PipeProbes() {}

    /** A consumer of fluid: takes up to {@code perTick} litres a tick of {@code only} (any fluid when null). */
    static final class FluidTap extends TileEntity implements IFluidHandler, PipeBed.Ticked {

        private final int perTick;
        private final Fluid only;
        private int room;
        private long tick;
        long received;
        long firstArrival = -1;
        final Map<String, Long> byFluid = new LinkedHashMap<>();

        FluidTap(int perTick, Fluid only) {
            this.perTick = perTick;
            this.only = only;
            this.room = perTick;
        }

        @Override
        public void newTick(long tick) {
            this.tick = tick;
            this.room = perTick;
        }

        @Override
        public boolean hasCapability(Capability<?> capability, EnumFacing side) {
            return capability == CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY
                    || super.hasCapability(capability, side);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> capability, EnumFacing side) {
            return capability == CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY
                    ? (T) this
                    : super.getCapability(capability, side);
        }

        @Override
        public IFluidTankProperties[] getTankProperties() {
            return new IFluidTankProperties[] {new FluidTankProperties(null, Integer.MAX_VALUE)};
        }

        @Override
        public int fill(FluidStack resource, boolean doFill) {
            if (resource == null || resource.amount <= 0) return 0;
            if (only != null && resource.getFluid() != only) return 0;
            int accepted = Math.min(resource.amount, room);
            if (doFill && accepted > 0) {
                room -= accepted;
                received += accepted;
                byFluid.merge(resource.getFluid().getName(), (long) accepted, Long::sum);
                if (firstArrival < 0) firstArrival = tick;
            }
            return accepted;
        }

        @Override
        public FluidStack drain(FluidStack resource, boolean doDrain) {
            return null;
        }

        @Override
        public FluidStack drain(int maxDrain, boolean doDrain) {
            return null;
        }
    }

    /**
     * A producer of fluid: each tick it offers {@code perTick} litres to the pipe face it stands against, as a machine
     * with automatic output does. It takes fluid back only when {@code acceptsBack} is set.
     */
    static final class FluidFeed extends TileEntity implements IFluidHandler, PipeBed.Ticked {

        private final EnumFacing toPipe;
        private final Fluid fluid;
        private final int perTick;
        private final boolean acceptsBack;
        long pushed;
        long takenBack;

        FluidFeed(EnumFacing toPipe, Fluid fluid, int perTick, boolean acceptsBack) {
            this.toPipe = toPipe;
            this.fluid = fluid;
            this.perTick = perTick;
            this.acceptsBack = acceptsBack;
        }

        @Override
        public void newTick(long tick) {
            TileEntity pipe = world.getTileEntity(pos.offset(toPipe));
            if (pipe == null) return;
            IFluidHandler face =
                    pipe.getCapability(CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY, toPipe.getOpposite());
            if (face != null) pushed += face.fill(new FluidStack(fluid, perTick), true);
        }

        @Override
        public boolean hasCapability(Capability<?> capability, EnumFacing side) {
            return capability == CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY
                    || super.hasCapability(capability, side);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> capability, EnumFacing side) {
            return capability == CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY
                    ? (T) this
                    : super.getCapability(capability, side);
        }

        @Override
        public IFluidTankProperties[] getTankProperties() {
            return new IFluidTankProperties[] {new FluidTankProperties(null, 0)};
        }

        @Override
        public int fill(FluidStack resource, boolean doFill) {
            if (!acceptsBack || resource == null) return 0;
            if (doFill) takenBack += resource.amount;
            return resource.amount;
        }

        @Override
        public FluidStack drain(FluidStack resource, boolean doDrain) {
            return null;
        }

        @Override
        public FluidStack drain(int maxDrain, boolean doDrain) {
            return null;
        }
    }

    /** A chest-like consumer of items: one slot that takes up to {@code perInsert} items of every stack offered. */
    static final class ItemBin extends TileEntity implements IItemHandler {

        private final int perInsert;
        long received;
        long inserts;
        /** Run each time items are really put in, before they are counted: for an inventory that acts on taking. */
        Runnable whenTaking = () -> {};

        ItemBin(int perInsert) {
            this.perInsert = perInsert;
        }

        @Override
        public boolean hasCapability(Capability<?> capability, EnumFacing side) {
            return capability == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY || super.hasCapability(capability, side);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> capability, EnumFacing side) {
            return capability == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY
                    ? (T) this
                    : super.getCapability(capability, side);
        }

        @Override
        public int getSlots() {
            return 1;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return ItemStack.EMPTY;
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (stack.isEmpty()) return ItemStack.EMPTY;
            int accepted = Math.min(perInsert, stack.getCount());
            if (!simulate) {
                whenTaking.run();
                received += accepted;
                inserts++;
            }
            if (accepted == stack.getCount()) return ItemStack.EMPTY;
            ItemStack rest = stack.copy();
            rest.shrink(accepted);
            return rest;
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 64;
        }
    }

    /**
     * A consumer of energy: takes up to {@code amperes} packets a tick at up to {@code voltage}. A packet above its
     * voltage is counted as an overvoltage and refused.
     */
    static final class EnergyLoad extends TileEntity implements IEnergyContainer, PipeBed.Ticked {

        private final long voltage;
        private final long amperes;
        private long room;
        long received;
        long packets;
        long lowestVoltage = Long.MAX_VALUE;
        long overvoltages;
        /** Run each time amperes are taken, before they are counted: for a machine that acts on taking. */
        Runnable whenTaking = () -> {};

        EnergyLoad(long voltage, long amperes) {
            this.voltage = voltage;
            this.amperes = amperes;
            this.room = amperes;
        }

        @Override
        public void newTick(long tick) {
            this.room = amperes;
        }

        @Override
        public boolean hasCapability(Capability<?> capability, EnumFacing side) {
            return capability == GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER
                    || super.hasCapability(capability, side);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> capability, EnumFacing side) {
            return capability == GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER
                    ? (T) this
                    : super.getCapability(capability, side);
        }

        @Override
        public long acceptEnergyFromNetwork(EnumFacing side, long packetVoltage, long packetAmperes) {
            if (packetVoltage > voltage) {
                overvoltages++;
                return 0;
            }
            long accepted = Math.min(packetAmperes, room);
            if (accepted <= 0) return 0;
            whenTaking.run();
            room -= accepted;
            packets += accepted;
            received += accepted * packetVoltage;
            lowestVoltage = Math.min(lowestVoltage, packetVoltage);
            return accepted;
        }

        @Override
        public boolean inputsEnergy(EnumFacing side) {
            return true;
        }

        @Override
        public long changeEnergy(long difference) {
            return 0;
        }

        @Override
        public long getEnergyStored() {
            return 0;
        }

        @Override
        public long getEnergyCapacity() {
            return Long.MAX_VALUE;
        }

        @Override
        public long getInputAmperage() {
            return amperes;
        }

        @Override
        public long getInputVoltage() {
            return voltage;
        }
    }
}
