package gregtech.common.pipelike.expectations;

import gregtech.api.capability.GregtechCapabilities;
import gregtech.api.capability.GregtechTileCapabilities;
import gregtech.api.capability.IDataAccessHatch;
import gregtech.api.capability.IEnergyContainer;
import gregtech.api.capability.ILaserContainer;
import gregtech.api.capability.IOpticalComputationProvider;
import gregtech.api.capability.IOpticalDataAccessHatch;
import gregtech.api.recipes.Recipe;
import java.util.Collection;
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
        /** Set for a machine that is switched off and takes nothing until it is switched on again. */
        boolean off;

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
            long accepted = off ? 0 : Math.min(packetAmperes, room);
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

    /**
     * A machine that takes laser power: up to {@code amperesACall} amperes of each packet. It offers its capability
     * only while {@code offers} is set, and can be switched without any pipe being told.
     */
    static final class LaserSink extends TileEntity implements ILaserContainer {

        static final long CAPACITY = 1_000_000;

        private final long amperesACall;
        boolean offers = true;
        /** The one face it offers its capability on; every face when null. */
        EnumFacing onlyOn;

        long received;
        long packets;
        long stored;

        LaserSink(long amperesACall) {
            this.amperesACall = amperesACall;
        }

        private boolean offersOn(EnumFacing side) {
            return offers && (onlyOn == null || onlyOn == side);
        }

        @Override
        public boolean hasCapability(Capability<?> capability, EnumFacing side) {
            return offersOn(side) && capability == GregtechTileCapabilities.CAPABILITY_LASER
                    || super.hasCapability(capability, side);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> capability, EnumFacing side) {
            if (capability == GregtechTileCapabilities.CAPABILITY_LASER) return offersOn(side) ? (T) this : null;
            return super.getCapability(capability, side);
        }

        @Override
        public long acceptEnergyFromNetwork(EnumFacing side, long voltage, long amperes) {
            packets++;
            long accepted = Math.min(amperes, amperesACall);
            received += accepted * voltage;
            return accepted;
        }

        @Override
        public boolean inputsEnergy(EnumFacing side) {
            return true;
        }

        @Override
        public long changeEnergy(long difference) {
            stored += difference;
            return difference;
        }

        @Override
        public long getEnergyStored() {
            return stored;
        }

        @Override
        public long getEnergyCapacity() {
            return CAPACITY;
        }

        @Override
        public long getInputAmperage() {
            return amperesACall;
        }

        @Override
        public long getInputVoltage() {
            return 128;
        }
    }

    /**
     * A machine that gives computation: up to {@code most} units a request. It offers its capability only while
     * {@code offers} is set, and can be switched without any pipe being told.
     */
    static final class ComputeSource extends TileEntity implements IOpticalComputationProvider {

        private final int most;
        boolean offers = true;
        /** The one face it offers its capability on; every face when null. */
        EnumFacing onlyOn;

        long given;
        long requests;

        ComputeSource(int most) {
            this.most = most;
        }

        private boolean offersOn(EnumFacing side) {
            return offers && (onlyOn == null || onlyOn == side);
        }

        @Override
        public boolean hasCapability(Capability<?> capability, EnumFacing side) {
            return offersOn(side) && capability == GregtechTileCapabilities.CABABILITY_COMPUTATION_PROVIDER
                    || super.hasCapability(capability, side);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> capability, EnumFacing side) {
            if (capability == GregtechTileCapabilities.CABABILITY_COMPUTATION_PROVIDER) {
                return offersOn(side) ? (T) this : null;
            }
            return super.getCapability(capability, side);
        }

        @Override
        public int requestCWUt(int units, boolean simulate, Collection<IOpticalComputationProvider> seen) {
            seen.add(this);
            requests++;
            int granted = Math.min(units, most);
            if (!simulate) given += granted;
            return granted;
        }

        @Override
        public int getMaxCWUt(Collection<IOpticalComputationProvider> seen) {
            seen.add(this);
            return most;
        }

        @Override
        public boolean canBridge(Collection<IOpticalComputationProvider> seen) {
            seen.add(this);
            return true;
        }
    }

    /** A machine that holds research data: it knows every recipe while {@code knows} is set. */
    static final class DataBank extends TileEntity implements IOpticalDataAccessHatch {

        boolean knows = true;
        boolean transmits = true;
        long asked;

        @Override
        public boolean hasCapability(Capability<?> capability, EnumFacing side) {
            return capability == GregtechTileCapabilities.CAPABILITY_DATA_ACCESS
                    || super.hasCapability(capability, side);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> capability, EnumFacing side) {
            return capability == GregtechTileCapabilities.CAPABILITY_DATA_ACCESS
                    ? (T) this
                    : super.getCapability(capability, side);
        }

        @Override
        public boolean isRecipeAvailable(Recipe recipe, Collection<IDataAccessHatch> seen) {
            seen.add(this);
            asked++;
            return knows;
        }

        @Override
        public boolean isCreative() {
            return false;
        }

        @Override
        public boolean isTransmitter() {
            return transmits;
        }
    }
}
