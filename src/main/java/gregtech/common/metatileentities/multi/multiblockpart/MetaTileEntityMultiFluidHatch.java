package gregtech.common.metatileentities.multi.multiblockpart;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Matrix4;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.network.NetworkUtils;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.cleanroommc.modularui.widgets.layout.Grid;
import gregtech.api.capability.GregtechDataCodes;
import gregtech.api.capability.GregtechTileCapabilities;
import gregtech.api.capability.IControllable;
import gregtech.api.capability.IFilter;
import gregtech.api.capability.impl.FilteredNotifiableFluidTank;
import gregtech.api.capability.impl.FluidTankList;
import gregtech.api.capability.impl.NotifiableFluidTank;
import gregtech.api.look.Looks;
import gregtech.api.look.MachineLook;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.metatileentity.multiblock.AbilityInstances;
import gregtech.api.metatileentity.multiblock.IMultiblockAbilityPart;
import gregtech.api.metatileentity.multiblock.MultiblockAbility;
import gregtech.api.mui.GTGuis;
import gregtech.client.renderer.texture.Textures;
import gregtech.client.renderer.texture.cube.SimpleOverlayRenderer;
import gregtech.common.covers.filter.FluidFilterContainer;
import gregtech.common.mui.widget.GTFluidSlot;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.fluids.IFluidTank;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class MetaTileEntityMultiFluidHatch extends MetaTileEntityMultiblockNotifiablePart
        implements IMultiblockAbilityPart<IFluidTank>, IControllable {

    private static final int BASE_TANK_SIZE = 8000;

    private final int numSlots;
    private final int tankSize;

    // only holding this for convenience
    private final FluidTankList fluidTankList;
    private boolean workingEnabled;

    @Nullable
    private FluidFilterContainer outputFilter;

    private final IFilter<FluidStack> outputPredicate = new IFilter<>() {

        @Override
        public boolean test(@NotNull FluidStack stack) {
            return outputFilter == null || outputFilter.test(stack);
        }

        @Override
        public int getPriority() {
            return outputFilter != null && outputFilter.isBlacklistFilter()
                    ? IFilter.blacklistLikePriority()
                    : IFilter.whitelistLikePriority();
        }
    };

    public MetaTileEntityMultiFluidHatch(
            ResourceLocation metaTileEntityId, int tier, int numSlots, boolean isExportHatch) {
        super(metaTileEntityId, tier, isExportHatch);
        this.workingEnabled = true;
        this.numSlots = numSlots;
        // Quadruple: 1/4th the capacity of a fluid hatch of this tier
        // Nonuple: 1/8th the capacity of a fluid hatch of this tier
        this.tankSize = BASE_TANK_SIZE * (1 << tier) / (numSlots == 4 ? 4 : 8);
        if (isExportHatch && supportsOutputFilter()) {
            this.outputFilter = new FluidFilterContainer(this::onOutputFilterChanged);
        }
        FluidTank[] fluidsHandlers = new FluidTank[numSlots];
        for (int i = 0; i < fluidsHandlers.length; i++) {
            fluidsHandlers[i] = outputFilter == null
                    ? new NotifiableFluidTank(tankSize, this, isExportHatch)
                    : new FilteredNotifiableFluidTank(
                            tankSize, this, () -> outputFilter.hasFilter() ? outputPredicate : null);
        }
        this.fluidTankList = new FluidTankList(false, fluidsHandlers);
        initializeInventory();
    }

    /**
     * Whether an output hatch has an output filter. Subclasses inherit it; one with its own tanks or screen that does
     * not integrate the filter overrides this to return false. It is read in the constructor, before the subclass's
     * own fields are set, so an override returns a constant.
     */
    protected boolean supportsOutputFilter() {
        return true;
    }

    @Nullable
    public FluidFilterContainer getOutputFilter() {
        return outputFilter;
    }

    private void onOutputFilterChanged() {
        markDirty();
        if (fluidTankList != null) {
            for (var entry : fluidTankList) {
                if (entry.getDelegate() instanceof FilteredNotifiableFluidTank tank) tank.notifyFilterChanged();
            }
        }
    }

    @Override
    public MetaTileEntity createMetaTileEntity(IGregTechTileEntity metaTileEntityHolder) {
        return new MetaTileEntityMultiFluidHatch(metaTileEntityId, this.getTier(), numSlots, this.isExportHatch);
    }

    @Override
    protected void initializeInventory() {
        if (this.fluidTankList == null) return;
        super.initializeInventory();
    }

    @Override
    public void update() {
        super.update();
        if (!getWorld().isRemote) {
            if (workingEnabled) {
                if (isExportHatch) {
                    pushFluidsIntoNearbyHandlers(getFrontFacing());
                } else {
                    pullFluidsFromNearbyHandlers(getFrontFacing());
                }
            }
        }
    }

    @Override
    public void setWorkingEnabled(boolean workingEnabled) {
        this.workingEnabled = workingEnabled;
        World world = getWorld();
        if (world != null && !world.isRemote) {
            writeCustomData(GregtechDataCodes.WORKING_ENABLED, buf -> buf.writeBoolean(workingEnabled));
        }
    }

    @Override
    public boolean isWorkingEnabled() {
        return workingEnabled;
    }

    @Override
    public <T> T getCapability(Capability<T> capability, EnumFacing side) {
        if (capability == GregtechTileCapabilities.CAPABILITY_CONTROLLABLE) {
            return GregtechTileCapabilities.CAPABILITY_CONTROLLABLE.cast(this);
        }
        return super.getCapability(capability, side);
    }

    @Override
    public void writeInitialSyncData(PacketBuffer buf) {
        super.writeInitialSyncData(buf);
        buf.writeBoolean(workingEnabled);
        for (var tank : fluidTankList.getFluidTanks()) {
            NetworkUtils.writeFluidStack(buf, tank.getFluid());
        }
        if (outputFilter != null) outputFilter.writeInitialSyncData(buf);
    }

    @Override
    public void receiveInitialSyncData(PacketBuffer buf) {
        super.receiveInitialSyncData(buf);
        this.workingEnabled = buf.readBoolean();
        for (var tank : fluidTankList.getFluidTanks()) {
            var fluid = NetworkUtils.readFluidStack(buf);
            if (outputFilter != null && tank.getDelegate() instanceof FluidTank realTank) realTank.setFluid(fluid);
            else tank.fill(fluid, true);
        }
        if (outputFilter != null) outputFilter.readInitialSyncData(buf);
    }

    @Override
    public void receiveCustomData(int dataId, PacketBuffer buf) {
        super.receiveCustomData(dataId, buf);
        if (dataId == GregtechDataCodes.WORKING_ENABLED) {
            this.workingEnabled = buf.readBoolean();
        }
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound data) {
        super.writeToNBT(data);
        data.setBoolean("workingEnabled", workingEnabled);
        if (outputFilter != null) data.setTag("OutputFilter", outputFilter.serializeNBT());
        return data;
    }

    @Override
    public void readFromNBT(NBTTagCompound data) {
        super.readFromNBT(data);
        if (outputFilter != null && data.hasKey("OutputFilter")) {
            outputFilter.deserializeNBT(data.getCompoundTag("OutputFilter"));
        }
        if (data.hasKey("workingEnabled")) {
            this.workingEnabled = data.getBoolean("workingEnabled");
        }
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void describeLook(MachineLook.Builder look) {
        super.describeLook(look);
        if (shouldRenderOverlay()) {
            look.add(numSlots == 4 ? Looks.PIPE_4X_OVERLAY : Looks.PIPE_9X_OVERLAY, getFrontFacing(), false, false);
        }
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void renderMetaTileEntity(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {
        super.renderMetaTileEntity(renderState, translation, pipeline);
        if (shouldRenderOverlay()) {
            SimpleOverlayRenderer renderer = numSlots == 4 ? Textures.PIPE_4X_OVERLAY : Textures.PIPE_9X_OVERLAY;
            renderer.renderSided(getFrontFacing(), renderState, translation, pipeline);
        }
    }

    @Override
    public void addInformation(ItemStack stack, @Nullable World player, List<String> tooltip, boolean advanced) {
        tooltip.add(I18n.format(
                isExportHatch
                        ? "gregtech.machine.fluid_hatch.export.tooltip"
                        : "gregtech.machine.fluid_hatch.import.tooltip"));
        tooltip.add(I18n.format("gregtech.universal.tooltip.fluid_storage_capacity_mult", numSlots, tankSize));
        if (outputFilter != null) tooltip.add(I18n.format("gregtech.machine.output_filter.tooltip"));
        tooltip.add(I18n.format("gregtech.universal.enabled"));
    }

    @Override
    public void addToolUsages(ItemStack stack, @Nullable World world, List<String> tooltip, boolean advanced) {
        tooltip.add(I18n.format("gregtech.tool_action.screwdriver.access_covers"));
        tooltip.add(I18n.format("gregtech.tool_action.wrench.set_facing"));
        super.addToolUsages(stack, world, tooltip, advanced);
    }

    @Override
    protected FluidTankList createImportFluidHandler() {
        return isExportHatch ? new FluidTankList(false) : fluidTankList;
    }

    @Override
    protected FluidTankList createExportFluidHandler() {
        return isExportHatch ? fluidTankList : new FluidTankList(false);
    }

    @Override
    public MultiblockAbility<IFluidTank> getAbility() {
        return isExportHatch ? MultiblockAbility.EXPORT_FLUIDS : MultiblockAbility.IMPORT_FLUIDS;
    }

    @Override
    public void registerAbilities(@NotNull AbilityInstances abilityInstances) {
        abilityInstances.addAll(fluidTankList.getFluidTanks());
    }

    @Override
    public boolean usesMui2() {
        return true;
    }

    @Override
    public void clearMachineInventory(@NotNull List<@NotNull ItemStack> itemBuffer) {
        super.clearMachineInventory(itemBuffer);
        if (outputFilter != null) clearInventory(itemBuffer, outputFilter);
    }

    @Override
    public ModularPanel buildUI(PosGuiData guiData, PanelSyncManager guiSyncManager, UISettings settings) {
        int rowSize = (int) Math.sqrt(numSlots);

        List<GTFluidSlot> fluidSlots = new ArrayList<>();
        for (int i = 0; i < numSlots; i++) {
            fluidSlots.add(new GTFluidSlot());
        }

        ModularPanel panel = GTGuis.createPanel(this, 176, 18 + 18 * rowSize + 94 + (outputFilter == null ? 0 : 20))
                .child(IKey.lang(getMetaFullName()).asWidget().pos(5, 5))
                .child(new Grid()
                        .margin(0)
                        .leftRel(0.5f)
                        .top(17)
                        .mapTo(
                                rowSize,
                                fluidSlots,
                                (i, slot) -> slot.syncHandler(GTFluidSlot.sync(fluidTankList.getTankAt(i))
                                        .accessibility(true, !isExportHatch)))
                        .coverChildren())
                .bindPlayerInventory();
        if (outputFilter != null) {
            panel.child(Flow.column()
                    .pos(7, 20 + rowSize * 18)
                    .width(162)
                    .coverChildrenHeight()
                    .child(outputFilter.initUI(guiData, guiSyncManager)));
        }
        return panel;
    }
}
