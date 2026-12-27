package gregtech.api.metatileentity.multiblock;

import static gregtech.api.capability.GregtechDataCodes.IS_WORKING;
import static gregtech.api.capability.GregtechDataCodes.STORE_TAPED;

import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import gregtech.api.GTValues;
import gregtech.api.capability.*;
import gregtech.api.config.GTConfig;
import gregtech.api.metatileentity.multiblock.ui.MultiblockUIBuilder;
import gregtech.api.metatileentity.multiblock.ui.MultiblockUIFactory;
import gregtech.api.pattern.PatternMatchContext;
import gregtech.api.pattern.TraceabilityPredicate;
import gregtech.api.util.GTUtility;
import java.util.*;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fluids.IFluidTank;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public abstract class MultiblockWithDisplayBase extends MultiblockControllerBase implements IMaintenance {

    private static final String NBT_VOIDING_MODE = "VoidingMode";
    private static final String NBT_VOIDING_ITEMS = "VoidingItems";
    private static final String NBT_VOIDING_FLUIDS = "VoidingFluids";
    private MultiblockUIFactory uiFactory;

    private boolean voidingItems = false;
    private boolean voidingFluids = false;
    private VoidingMode voidingMode;
    private boolean fluidInfSink = false;
    private boolean itemInfSink = false;

    // Held since it is frequently accessed
    private IMaintenanceHatch maintenanceHatch;

    private int timeActive;

    /**
     * This value stores whether each of the 5 maintenance problems have been fixed.
     * A value of 0 means the problem is not fixed, else it is fixed
     * Value positions correspond to the following from left to right: 0=Wrench, 1=Screwdriver, 2=Soft Mallet, 3=Hard
     * Hammer, 4=Wire Cutter, 5=Crowbar
     */
    protected byte maintenance_problems;
    // Used for tracking if this is the initial state of the machine, for maintenance hatches which automatically fix
    // initial issues.
    private boolean initialMaintenanceDone;

    // Used for data preservation with Maintenance Hatch
    private boolean storedTaped = false;

    protected List<BlockPos> variantActiveBlocks;
    protected boolean lastActive;

    /** What this controller lights on this side, or null. */
    private @Nullable LitBlocks.Hold litBlocks;

    /** Set on the server when the machine was sent whole, which says neither that it works nor which blocks it lights. */
    private boolean sentWhole;

    public MultiblockWithDisplayBase(ResourceLocation metaTileEntityId) {
        super(metaTileEntityId);
        this.maintenance_problems = 0b000000;
        this.voidingMode = VoidingMode.VOID_NONE;
    }

    /**
     * Sets the maintenance problem corresponding to index to fixed
     *
     * @param index of the maintenance problem
     */
    @Override
    public void setMaintenanceFixed(int index) {
        this.maintenance_problems |= 1 << index;
    }

    /**
     * Used to cause a single random maintenance problem
     */
    @Override
    public void causeMaintenanceProblems() {
        // six problem bits, 0 to 5, as setMaintenanceFixed and the hatches use
        this.maintenance_problems &= ~(1 << GTValues.RNG.nextInt(6));
        this.getWorld()
                .playSound(
                        null,
                        this.getPos().getX(),
                        this.getPos().getY(),
                        this.getPos().getZ(),
                        this.getBreakdownSound(),
                        SoundCategory.BLOCKS,
                        1.f,
                        1.f);
    }

    /**
     * @return the byte value representing the maintenance problems
     */
    @Override
    public byte getMaintenanceProblems() {
        return GTConfig.get().enableMaintenance() && hasMaintenanceMechanics() ? maintenance_problems : 0b111111;
    }

    /**
     * @return the amount of maintenance problems the multiblock has
     */
    @Override
    public int getNumMaintenanceProblems() {
        return GTConfig.get().enableMaintenance() && hasMaintenanceMechanics()
                ? 6 - Integer.bitCount(maintenance_problems)
                : 0;
    }

    /**
     * @return whether the multiblock has any maintenance problems
     */
    @Override
    public boolean hasMaintenanceProblems() {
        return GTConfig.get().enableMaintenance() && hasMaintenanceMechanics() && this.maintenance_problems < 63;
    }

    /**
     * @return whether this multiblock has maintenance mechanics
     */
    @Override
    public boolean hasMaintenanceMechanics() {
        return true;
    }

    public boolean hasMufflerMechanics() {
        return false;
    }

    /**
     * Used to calculate whether a maintenance problem should happen based on machine time active
     */
    public void calculateMaintenance() {
        if (!GTConfig.get().enableMaintenance() || !hasMaintenanceMechanics() || maintenanceHatch == null) return;

        if (maintenanceHatch.isFullAuto()) {
            return;
        }

        if (++timeActive >= 1000 / maintenanceHatch.getTimeMultiplier()) {
            timeActive = 0;
            if (GTValues.RNG.nextInt(6000) == 0) {
                causeMaintenanceProblems();
                maintenanceHatch.setTaped(false);
            }
        }
    }

    /**
     * Configurable Maintenance modifier applied to external effects, like recipe durations.
     * Ranges from 0.9 to 1.1. Lower is a "better" effect than normal, higher is a "worse" effect than normal.
     */
    public double getMaintenanceDurationMultiplier() {
        if (!GTConfig.get().enableMaintenance() || !hasMaintenanceMechanics() || maintenanceHatch == null) {
            return 1.0;
        }
        return maintenanceHatch.getDurationMultiplier();
    }

    @Override
    public boolean isStructureObstructed() {
        return hasMufflerMechanics() && !isMufflerFaceFree();
    }

    @Override
    protected void formStructure(PatternMatchContext context) {
        super.formStructure(context);
        if (this.hasMaintenanceMechanics() && GTConfig.get().enableMaintenance()) { // nothing extra if no
            // maintenance
            if (getAbilities(MultiblockAbility.MAINTENANCE_HATCH).isEmpty()) return;
            maintenanceHatch = getAbilities(MultiblockAbility.MAINTENANCE_HATCH).get(0);
            if (maintenanceHatch.startWithoutProblems() && !initialMaintenanceDone) {
                this.maintenance_problems = (byte) 0b111111;
                this.timeActive = 0;
                this.initialMaintenanceDone = true;
            }
            readMaintenanceData(maintenanceHatch);
            if (storedTaped) {
                maintenanceHatch.setTaped(true);
                storeTaped(false);
            }
        }
        this.variantActiveBlocks = context.getOrDefault("VABlock", new LinkedList<>());
        replaceVariantBlocksActive(false);
    }

    @Override
    public void update() {
        super.update();
        if (!getWorld().isRemote) {
            boolean state = isActive();
            if (lastActive != state) {
                this.setLastActive(state);
                this.markDirty();
                this.replaceVariantBlocksActive(lastActive);
            } else if (state && sentWhole) {
                // a client that has just been sent the machine takes it for idle. This follows the machine, as a
                // tile's updates go to a client after the part of the world it stands in
                this.setLastActive(true);
                this.replaceVariantBlocksActive(true);
            }
            this.sentWhole = false;
            if (state) {
                calculateMaintenance();
            }
        }
    }

    /** @return on a client, whether it was last told the machine works */
    @ApiStatus.Internal
    public boolean isShownActive() {
        return lastActive;
    }

    public void setLastActive(boolean lastActive) {
        this.lastActive = lastActive;
        this.writeCustomData(IS_WORKING, buf -> buf.writeBoolean(lastActive));
    }

    /**
     * Stores the taped state of the maintenance hatch
     *
     * @param isTaped is whether the maintenance hatch is taped or not
     */
    @Override
    public void storeTaped(boolean isTaped) {
        this.storedTaped = isTaped;
        writeCustomData(STORE_TAPED, buf -> buf.writeBoolean(isTaped));
    }

    /**
     * reads maintenance data from a maintenance hatch
     *
     * @param hatch is the hatch to read the data from
     */
    private void readMaintenanceData(IMaintenanceHatch hatch) {
        if (hatch.hasMaintenanceData()) {
            Tuple<Byte, Integer> data = hatch.readMaintenanceData();
            this.maintenance_problems = data.getFirst();
            this.timeActive = data.getSecond();
        }
    }

    /**
     * @return whether the muffler hatch's front face is free
     */
    public boolean isMufflerFaceFree() {
        if (!isStructureFormed()) {
            return false;
        }
        if (!hasMufflerMechanics()) {
            return false;
        }

        var mufflers = getAbilities(MultiblockAbility.MUFFLER_HATCH);
        if (mufflers.isEmpty()) {
            return false;
        }
        return mufflers.get(0).isFrontFaceFree();
    }

    @SideOnly(Side.CLIENT)
    public @NotNull EnumParticleTypes getMufflerParticle() {
        return EnumParticleTypes.SMOKE_LARGE;
    }

    /**
     * @return whether the current multiblock is active or not
     */
    public boolean isActive() {
        return isStructureFormed();
    }

    @Override
    public void invalidateStructure() {
        if (hasMaintenanceMechanics() && GTConfig.get().enableMaintenance()) { // nothing extra if no maintenance
            if (!getAbilities(MultiblockAbility.MAINTENANCE_HATCH).isEmpty())
                getAbilities(MultiblockAbility.MAINTENANCE_HATCH)
                        .get(0)
                        .storeMaintenanceData(maintenance_problems, timeActive);
        }
        this.lastActive = false;
        this.replaceVariantBlocksActive(false);
        this.fluidInfSink = false;
        this.itemInfSink = false;
        this.maintenanceHatch = null;
        super.invalidateStructure();
    }

    protected void replaceVariantBlocksActive(boolean isActive) {
        if (variantActiveBlocks != null && !variantActiveBlocks.isEmpty()) {
            int id = getWorld().provider.getDimension();
            showVariantBlocksActive(variantActiveBlocks, isActive);

            writeCustomData(GregtechDataCodes.VARIANT_RENDER_UPDATE, buf -> {
                buf.writeInt(id);
                buf.writeBoolean(isActive);
                buf.writeInt(variantActiveBlocks.size());
                for (BlockPos blockPos : variantActiveBlocks) {
                    buf.writeBlockPos(blockPos);
                }
            });
        }
    }

    private void showVariantBlocksActive(List<BlockPos> blocks, boolean isActive) {
        if (isActive) {
            litBlocks = LitBlocks.light(getWorld(), getPos(), blocks);
        } else {
            LitBlocks.darken(getWorld(), getPos(), blocks);
            litBlocks = null;
        }
    }

    private void releaseLitBlocks() {
        if (litBlocks == null) return;
        LitBlocks.release(getWorld(), getPos(), litBlocks);
        litBlocks = null;
    }

    /**
     * A client drops the tile of a machine that is broken, by whomever, before anything the server says to that tile
     * can reach it, so each side puts out the blocks itself.
     */
    @Override
    public void invalidate() {
        super.invalidate();
        releaseLitBlocks();
    }

    /** Out of a client's sight the machine may stop or go without the client being told; it is told again on return. */
    @Override
    public void onUnload() {
        super.onUnload();
        releaseLitBlocks();
    }

    public TraceabilityPredicate autoAbilities() {
        return autoAbilities(true, true);
    }

    public TraceabilityPredicate autoAbilities(boolean checkMaintenance, boolean checkMuffler) {
        TraceabilityPredicate predicate = new TraceabilityPredicate();
        if (checkMaintenance && hasMaintenanceMechanics()) {
            predicate = predicate.or(maintenancePredicate());
        }
        if (checkMuffler && hasMufflerMechanics()) {
            predicate = predicate.or(abilities(MultiblockAbility.MUFFLER_HATCH)
                    .setMinGlobalLimited(1)
                    .setMaxGlobalLimited(1));
        }
        return predicate;
    }

    protected TraceabilityPredicate maintenancePredicate() {
        if (hasMaintenanceMechanics()) {
            return abilities(MultiblockAbility.MAINTENANCE_HATCH)
                    .setMinGlobalLimited(GTConfig.get().enableMaintenance() ? 1 : 0)
                    .setMaxGlobalLimited(1);
        }
        return new TraceabilityPredicate();
    }

    public boolean shouldShowVoidingModeButton() {
        return true;
    }

    public final int getVoidingMode() {
        return voidingMode.ordinal();
    }

    public final void setVoidingMode(int mode) {
        // the mode can come from a client through the UI sync
        if (mode < 0 || mode >= VoidingMode.VALUES.length) return;
        this.voidingMode = VoidingMode.VALUES[mode];

        this.voidingFluids = mode >= 2;

        this.voidingItems = mode == 1 || mode == 3;

        // After changing the voiding mode, reset the notified buses in case a recipe can run now that voiding mode has
        // been changed
        for (IFluidTank tank : this.getAbilities(MultiblockAbility.IMPORT_FLUIDS)) {
            this.getNotifiedFluidInputList().add((IFluidHandler) tank);
        }
        this.getNotifiedItemInputList().addAll(this.getAbilities(MultiblockAbility.IMPORT_ITEMS));

        markDirty();
    }

    public @NotNull String getVoidingModeTooltip(int mode) {
        return VoidingMode.VALUES[mode].getName();
    }

    @Override
    public boolean usesMui2() {
        return true;
    }

    protected void configureDisplayText(MultiblockUIBuilder builder) {}

    protected void configureErrorText(MultiblockUIBuilder builder) {
        builder.structureFormed(isStructureFormed());
        if (hasMufflerMechanics()) builder.addMufflerObstructedLine(!isMufflerFaceFree());
        if (hasMaintenanceMechanics()) builder.addMaintenanceProblemLines(getMaintenanceProblems(), false);
    }

    protected void configureWarningText(MultiblockUIBuilder builder) {
        if (hasMaintenanceMechanics()) builder.addMaintenanceProblemLines(getMaintenanceProblems(), true);
    }

    protected MultiblockUIFactory createUIFactory() {
        return new MultiblockUIFactory(this)
                .configureDisplayText(this::configureDisplayText)
                .configureWarningText(this::configureWarningText)
                .configureErrorText(this::configureErrorText);
    }

    @Override
    public final ModularPanel buildUI(PosGuiData guiData, PanelSyncManager panelSyncManager, UISettings settings) {
        if (uiFactory == null) uiFactory = createUIFactory();
        return this.uiFactory.buildUI(guiData, panelSyncManager);
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound data) {
        super.writeToNBT(data);
        data.setByte("Maintenance", maintenance_problems);
        data.setBoolean("InitialMaintenance", initialMaintenanceDone);
        data.setInteger("ActiveTimer", timeActive);
        data.setBoolean(NBT_VOIDING_ITEMS, voidingItems);
        data.setBoolean(NBT_VOIDING_FLUIDS, voidingFluids);
        data.setInteger(NBT_VOIDING_MODE, voidingMode.ordinal());
        return data;
    }

    @Override
    public void readFromNBT(NBTTagCompound data) {
        super.readFromNBT(data);
        maintenance_problems = data.getByte("Maintenance");
        initialMaintenanceDone = data.getBoolean("InitialMaintenance");
        timeActive = data.getInteger("ActiveTimer");
        if (data.hasKey(NBT_VOIDING_ITEMS)) {
            voidingItems = data.getBoolean(NBT_VOIDING_ITEMS);
        }

        if (data.hasKey(NBT_VOIDING_FLUIDS)) {
            voidingFluids = data.getBoolean(NBT_VOIDING_FLUIDS);
        }

        if (data.hasKey(NBT_VOIDING_MODE)) {
            voidingMode = GTUtility.enumByOrdinal(
                    VoidingMode.VALUES, data.getInteger(NBT_VOIDING_MODE), VoidingMode.VOID_NONE);
        }
    }

    @Override
    public void writeInitialSyncData(PacketBuffer buf) {
        super.writeInitialSyncData(buf);
        buf.writeByte(maintenance_problems);
        buf.writeInt(timeActive);
        buf.writeBoolean(voidingFluids);
        buf.writeBoolean(voidingItems);
        buf.writeInt(voidingMode.ordinal());
        this.sentWhole = true;
    }

    @Override
    public void receiveInitialSyncData(PacketBuffer buf) {
        super.receiveInitialSyncData(buf);
        maintenance_problems = buf.readByte();
        timeActive = buf.readInt();
        voidingFluids = buf.readBoolean();
        voidingItems = buf.readBoolean();
        voidingMode = GTUtility.enumByOrdinal(VoidingMode.VALUES, buf.readInt(), VoidingMode.VOID_NONE);
        // the machine that stood here before this one was sent lights nothing any more
        LitBlocks.darken(getWorld(), getPos(), Collections.emptyList());
    }

    @Override
    public void receiveCustomData(int dataId, PacketBuffer buf) {
        super.receiveCustomData(dataId, buf);
        if (dataId == STORE_TAPED) {
            storedTaped = buf.readBoolean();
        }
        if (dataId == GregtechDataCodes.VARIANT_RENDER_UPDATE) {
            int id = buf.readInt();
            boolean isActive = buf.readBoolean();
            int size = buf.readInt();
            List<BlockPos> blocks = new ArrayList<>();
            for (int i = 0; i < size; i++) {
                blocks.add(buf.readBlockPos());
            }
            if (getWorld().provider.getDimension() == id) {
                showVariantBlocksActive(blocks, isActive);
            }
        }
        if (dataId == IS_WORKING) {
            lastActive = buf.readBoolean();
        }
    }

    @Override
    public <T> T getCapability(Capability<T> capability, EnumFacing side) {
        T capabilityResult = super.getCapability(capability, side);
        if (capabilityResult != null) return capabilityResult;
        if (capability == GregtechTileCapabilities.CAPABILITY_MAINTENANCE) {
            if (this.hasMaintenanceMechanics() && GTConfig.get().enableMaintenance()) {
                return GregtechTileCapabilities.CAPABILITY_MAINTENANCE.cast(this);
            }
        }
        return null;
    }

    @Override
    public boolean canVoidRecipeFluidOutputs() {
        return voidingFluids || fluidInfSink;
    }

    @Override
    public boolean canVoidRecipeItemOutputs() {
        return voidingItems || itemInfSink;
    }

    public void enableFluidInfSink() {
        this.fluidInfSink = true;
    }

    public void enableItemInfSink() {
        this.itemInfSink = true;
    }
}
