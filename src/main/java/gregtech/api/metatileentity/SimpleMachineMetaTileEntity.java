package gregtech.api.metatileentity;

import static gregtech.api.capability.GregtechDataCodes.*;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Matrix4;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.UITexture;
import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.BooleanSyncValue;
import com.cleanroommc.modularui.value.sync.DoubleSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.SlotGroupWidget;
import com.cleanroommc.modularui.widgets.ToggleButton;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import gregtech.api.GTValues;
import gregtech.api.block.hit.BlockHit;
import gregtech.api.capability.GregtechTileCapabilities;
import gregtech.api.capability.IActiveOutputSide;
import gregtech.api.capability.IGhostSlotConfigurable;
import gregtech.api.capability.impl.EnergyContainerHandler;
import gregtech.api.capability.impl.FluidHandlerProxy;
import gregtech.api.capability.impl.FluidTankList;
import gregtech.api.capability.impl.GhostCircuitItemStackHandler;
import gregtech.api.capability.impl.ItemHandlerList;
import gregtech.api.capability.impl.ItemHandlerProxy;
import gregtech.api.configuration.ConfigurationAdapter;
import gregtech.api.configuration.ConfigurationData;
import gregtech.api.configuration.ScalarConfigurationAdapter;
import gregtech.api.cover.Cover;
import gregtech.api.items.itemhandlers.GTItemStackHandler;
import gregtech.api.items.toolitem.ToolAction;
import gregtech.api.items.toolitem.ToolActionHints;
import gregtech.api.look.LookKey;
import gregtech.api.look.Looks;
import gregtech.api.look.MachineLook;
import gregtech.api.look.MachineMeshes;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.mui.GTGuiTextures;
import gregtech.api.mui.GTGuis;
import gregtech.api.mui.widget.GhostCircuitSlotWidget;
import gregtech.api.mui.widget.RecipeFailureWidget;
import gregtech.api.recipes.RecipeMap;
import gregtech.api.recipes.ui.RecipeMapLayout;
import gregtech.api.util.GTTransferUtils;
import gregtech.api.util.GTUtility;
import gregtech.client.particle.IMachineParticleEffect;
import gregtech.client.renderer.texture.Textures;
import gregtech.client.utils.RenderUtil;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.Constants;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class SimpleMachineMetaTileEntity extends WorkableTieredMetaTileEntity
        implements IActiveOutputSide, IGhostSlotConfigurable {

    private final boolean hasFrontFacing;

    /** The mesh the machine is drawn from in place of its hull and front overlay, or {@code null} for none. */
    @Nullable
    private String mesh;

    protected final GTItemStackHandler chargerInventory;

    @Nullable
    protected GhostCircuitItemStackHandler circuitInventory;

    private EnumFacing outputFacingItems;
    private EnumFacing outputFacingFluids;

    private boolean autoOutputItems;
    private boolean autoOutputFluids;
    private boolean allowInputFromOutputSideItems = false;
    private boolean allowInputFromOutputSideFluids = false;

    private final AutoOutputCache itemAutoOutputCache = new AutoOutputCache();
    private final AutoOutputCache fluidAutoOutputCache = new AutoOutputCache();

    protected IItemHandler outputItemInventory;
    protected IFluidHandler outputFluidInventory;

    private IItemHandlerModifiable actualImportItems;

    @Nullable // particle run every tick when the machine is active
    protected final IMachineParticleEffect tickingParticle;

    @Nullable // particle run in randomDisplayTick() when the machine is active
    protected final IMachineParticleEffect randomParticle;

    public SimpleMachineMetaTileEntity(
            ResourceLocation metaTileEntityId, RecipeMap<?> recipeMap, LookKey look, int tier, boolean hasFrontFacing) {
        this(metaTileEntityId, recipeMap, look, tier, hasFrontFacing, GTUtility.defaultTankSizeFunction);
    }

    public SimpleMachineMetaTileEntity(
            ResourceLocation metaTileEntityId,
            RecipeMap<?> recipeMap,
            LookKey look,
            int tier,
            boolean hasFrontFacing,
            Function<Integer, Integer> tankScalingFunction) {
        this(metaTileEntityId, recipeMap, look, tier, hasFrontFacing, tankScalingFunction, null, null);
    }

    public SimpleMachineMetaTileEntity(
            ResourceLocation metaTileEntityId,
            RecipeMap<?> recipeMap,
            LookKey look,
            int tier,
            boolean hasFrontFacing,
            Function<Integer, Integer> tankScalingFunction,
            @Nullable IMachineParticleEffect tickingParticle,
            @Nullable IMachineParticleEffect randomParticle) {
        super(metaTileEntityId, recipeMap, look, tier, tankScalingFunction);
        this.hasFrontFacing = hasFrontFacing;
        this.chargerInventory = new GTItemStackHandler(this, 1);
        this.tickingParticle = tickingParticle;
        this.randomParticle = randomParticle;
    }

    @Override
    public MetaTileEntity createMetaTileEntity(IGregTechTileEntity tileEntity) {
        return withSameMesh(new SimpleMachineMetaTileEntity(
                metaTileEntityId,
                workable.getRecipeMap(),
                look,
                getTier(),
                hasFrontFacing,
                getTankScalingFunction(),
                tickingParticle,
                randomParticle));
    }

    /**
     * Draws this machine from the mesh {@code assets/gregtech/meshes/<name>.json}, while that file is good; the
     * machine keeps its cube look otherwise.
     */
    public void setMesh(@NotNull String name) {
        this.mesh = name;
    }

    /** @return {@code machine}, drawn from the mesh this one is drawn from */
    protected final <T extends SimpleMachineMetaTileEntity> T withSameMesh(T machine) {
        ((SimpleMachineMetaTileEntity) machine).mesh = mesh;
        return machine;
    }

    @Override
    protected void initializeInventory() {
        super.initializeInventory();
        this.outputItemInventory = new ItemHandlerProxy(new GTItemStackHandler(this, 0), exportItems);
        this.outputFluidInventory = new FluidHandlerProxy(new FluidTankList(false), exportFluids);
        if (this.hasGhostCircuitInventory()) {
            this.circuitInventory = new GhostCircuitItemStackHandler(this);
            this.circuitInventory.addNotifiableMetaTileEntity(this);
        }

        this.actualImportItems = null;
    }

    @Override
    public IItemHandlerModifiable getImportItems() {
        if (this.actualImportItems == null) {
            this.actualImportItems = this.circuitInventory == null
                    ? super.getImportItems()
                    : new ItemHandlerList(Arrays.asList(super.getImportItems(), this.circuitInventory));
        }
        return this.actualImportItems;
    }

    @Override
    public boolean hasFrontFacing() {
        return hasFrontFacing;
    }

    /**
     * Copies this machine's settings with the configuration card. Subclasses inherit it; one with settings of its own,
     * or that gives these settings another meaning, overrides this to return its own adapter or null.
     */
    @Override
    public @Nullable ConfigurationAdapter getConfigurationAdapter() {
        return createSimpleConfigurationAdapter();
    }

    /** Creates the simple-machine settings adapter, which an override of getConfigurationAdapter() may return. */
    protected final ConfigurationAdapter createSimpleConfigurationAdapter() {
        return new ScalarConfigurationAdapter("gregtech:simple_machine/1") {

            @Override
            public NBTTagCompound capture() {
                NBTTagCompound data = new NBTTagCompound();
                data.setBoolean("HasFront", hasFrontFacing());
                data.setInteger("Front", getFrontFacing().getIndex());
                data.setInteger("ItemOutput", getOutputFacingItems().getIndex());
                data.setInteger("FluidOutput", getOutputFacingFluids().getIndex());
                data.setBoolean("AutoItems", isAutoOutputItems());
                data.setBoolean("AutoFluids", isAutoOutputFluids());
                data.setBoolean("InputItems", isAllowInputFromOutputSideItems());
                data.setBoolean("InputFluids", isAllowInputFromOutputSideFluids());
                data.setBoolean("Muffled", isMuffled());
                data.setInteger("Circuit", circuitInventory.getCircuitValue());
                return data;
            }

            @Override
            protected void validate(NBTTagCompound data) {
                ConfigurationData.keys(
                        data,
                        "HasFront",
                        "Front",
                        "ItemOutput",
                        "FluidOutput",
                        "AutoItems",
                        "AutoFluids",
                        "InputItems",
                        "InputFluids",
                        "Muffled",
                        "Circuit");
                ConfigurationData.require(ConfigurationData.bool(data, "HasFront") == hasFrontFacing());
                EnumFacing front = ConfigurationData.facing(data, "Front");
                EnumFacing items = ConfigurationData.facing(data, "ItemOutput");
                EnumFacing fluids = ConfigurationData.facing(data, "FluidOutput");
                ConfigurationData.require(front.getAxis().isHorizontal());
                ConfigurationData.require(!hasFrontFacing() || (front != items && front != fluids));
                for (String key : new String[] {"AutoItems", "AutoFluids", "InputItems", "InputFluids", "Muffled"}) {
                    ConfigurationData.bool(data, key);
                }
                ConfigurationData.require(circuitInventory != null);
                ConfigurationData.integer(data, "Circuit", GhostCircuitItemStackHandler.NO_CONFIG, 32);
            }

            @Override
            protected void apply(NBTTagCompound data) {
                ConfigurationData.require(getWorld() != null && !getWorld().isRemote);
                setConfigurationOutputFacings(
                        ConfigurationData.facing(data, "ItemOutput"), ConfigurationData.facing(data, "FluidOutput"));
                EnumFacing front = ConfigurationData.facing(data, "Front");
                if (front != getFrontFacing()) setFrontFacing(front);
                setAutoOutputItems(data.getBoolean("AutoItems"));
                setAutoOutputFluids(data.getBoolean("AutoFluids"));
                setAllowInputFromOutputSideItems(data.getBoolean("InputItems"));
                setAllowInputFromOutputSideFluids(data.getBoolean("InputFluids"));
                setGhostCircuitConfig(data.getInteger("Circuit"));
                if (data.getBoolean("Muffled") != isMuffled()) toggleMuffled();
                markDirty();
            }
        };
    }

    // Assign both fields before notifications or serialization, including on a newly attached machine.
    private void setConfigurationOutputFacings(EnumFacing items, EnumFacing fluids) {
        this.outputFacingItems = items;
        this.outputFacingFluids = fluids;
        notifyBlockUpdate();
        writeCustomData(UPDATE_OUTPUT_FACING, buf -> {
            buf.writeByte(items.getIndex());
            buf.writeByte(fluids.getIndex());
        });
        markDirty();
    }

    /**
     * Describes what this class's tool click handlers do. Subclasses inherit the hints; one that changes how a tool
     * click is handled overrides this.
     */
    @Override
    public @Nullable ToolAction getToolActionHint(Set<String> toolClasses, boolean sneaking, EnumFacing side) {
        return ToolActionHints.forSimpleMachine(this, toolClasses, sneaking, side);
    }

    @Override
    public boolean onWrenchClick(EntityPlayer playerIn, EnumHand hand, EnumFacing facing, BlockHit hitResult) {
        if (!playerIn.isSneaking()) {
            // TODO Separate into two output getters
            if (getOutputFacing() == facing) return false;
            if (hasFrontFacing() && facing == getFrontFacing()) return false;
            if (!getWorld().isRemote) {
                // TODO Separate into two output setters
                setOutputFacing(facing);
            }
            return true;
        }
        return super.onWrenchClick(playerIn, hand, facing, hitResult);
    }

    @Override
    public void addCover(@NotNull EnumFacing side, @NotNull Cover cover) {
        super.addCover(side, cover);
        if (cover.canInteractWithOutputSide()) {
            if (getOutputFacingItems() == side) {
                setAllowInputFromOutputSideItems(true);
            }
            if (getOutputFacingFluids() == side) {
                setAllowInputFromOutputSideFluids(true);
            }
        }
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void describeLook(MachineLook.Builder look) {
        if (mesh == null || !addMesh(look, mesh)) {
            super.describeLook(look);
        }
        if (outputFacingFluids != null && getExportFluids().getTanks() > 0) {
            look.addLifted(Looks.PIPE_OUT_OVERLAY, outputFacingFluids, false, false, -1, outputFacingFluids, 2);
        }
        if (outputFacingItems != null && getExportItems().getSlots() > 0) {
            look.addLifted(Looks.PIPE_OUT_OVERLAY, outputFacingItems, false, false, -1, outputFacingItems, 2);
        }
        if (isAutoOutputItems() && outputFacingItems != null) {
            look.addLifted(Looks.ITEM_OUTPUT_OVERLAY, outputFacingItems, false, false, -1, outputFacingItems, 2);
        }
        if (isAutoOutputFluids() && outputFacingFluids != null) {
            look.addLifted(Looks.FLUID_OUTPUT_OVERLAY, outputFacingFluids, false, false, -1, outputFacingFluids, 2);
        }
    }

    /**
     * Adds the mesh for the machine's state, plated where a cover or an output sits on an opening, a cable or pipe
     * connects to it, or the block beside it hides it.
     */
    @SideOnly(Side.CLIENT)
    private boolean addMesh(MachineLook.Builder look, String name) {
        EnumFacing front = getFrontFacing();
        return MachineMeshes.add(
                look,
                name,
                front,
                workable.isActive(),
                workable.isWorkingEnabled(),
                isPlated(look, front),
                isPlated(look, EnumFacing.UP));
    }

    /** Whether an opening on a side is taken or cannot be seen. */
    @SideOnly(Side.CLIENT)
    private boolean isPlated(MachineLook.Builder look, EnumFacing side) {
        return isSideTaken(side) || look.isPipeConnected(side) || look.isSideHidden(side);
    }

    /** Whether a cover or an output overlay is drawn on a side. */
    @SideOnly(Side.CLIENT)
    private boolean isSideTaken(EnumFacing side) {
        if (getCoverAtSide(side) != null) return true;
        return side == outputFacingItems && (getExportItems().getSlots() > 0 || isAutoOutputItems())
                || side == outputFacingFluids && (getExportFluids().getTanks() > 0 || isAutoOutputFluids());
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void renderMetaTileEntity(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {
        super.renderMetaTileEntity(renderState, translation, pipeline);
        if (outputFacingFluids != null && getExportFluids().getTanks() > 0) {
            Textures.PIPE_OUT_OVERLAY.renderSided(
                    outputFacingFluids,
                    renderState,
                    RenderUtil.adjustTrans(translation, outputFacingFluids, 2),
                    pipeline);
        }
        if (outputFacingItems != null && getExportItems().getSlots() > 0) {
            Textures.PIPE_OUT_OVERLAY.renderSided(
                    outputFacingItems,
                    renderState,
                    RenderUtil.adjustTrans(translation, outputFacingItems, 2),
                    pipeline);
        }
        if (isAutoOutputItems() && outputFacingItems != null) {
            Textures.ITEM_OUTPUT_OVERLAY.renderSided(
                    outputFacingItems,
                    renderState,
                    RenderUtil.adjustTrans(translation, outputFacingItems, 2),
                    pipeline);
        }
        if (isAutoOutputFluids() && outputFacingFluids != null) {
            Textures.FLUID_OUTPUT_OVERLAY.renderSided(
                    outputFacingFluids,
                    renderState,
                    RenderUtil.adjustTrans(translation, outputFacingFluids, 2),
                    pipeline);
        }
    }

    /**
     * This machine's recipe logic wakes through its notifiable inputs and its wake hook. Subclasses inherit this; one
     * whose recipes depend on anything else, such as its surroundings, overrides this to return false.
     */
    @Override
    public boolean supportsIdleRecipeScheduling() {
        return true;
    }

    @Override
    protected boolean shouldUpdate(MTETrait trait) {
        return super.shouldUpdate(trait) && (trait != workable || workable.shouldUpdateRecipeLogic());
    }

    @Override
    public void onLoad() {
        super.onLoad();
        workable.requestRecipeLogicWakeup();
        requestAutoOutputWakeup();
    }

    /**
     * Whether auto-output skips probes while nothing can move. It requires notifiable export handlers and the ordinary
     * uncovered output capability and transfer semantics, and it bypasses {@link #pushItemsIntoNearbyHandlers} and
     * {@link #pushFluidsIntoNearbyHandlers}. Subclasses inherit it; one that overrides those push methods or uses
     * export handlers that do not notify overrides this to return false.
     */
    protected boolean supportsAutoOutputScheduling() {
        return true;
    }

    /** Coalesces wakes for the next ordinary five-tick output slot, without resolving capabilities or transferring. */
    protected final void requestAutoOutputWakeup() {
        // Inventory construction can notify through a virtual method before these fields are initialized.
        if (itemAutoOutputCache != null) itemAutoOutputCache.requestWakeup();
        if (fluidAutoOutputCache != null) fluidAutoOutputCache.requestWakeup();
    }

    @Override
    public void addNotifiedOutput(Object output) {
        super.addNotifiedOutput(output);
        if (output instanceof IItemHandlerModifiable && itemAutoOutputCache != null)
            itemAutoOutputCache.requestWakeup();
        if (output instanceof IFluidHandler && fluidAutoOutputCache != null) fluidAutoOutputCache.requestWakeup();
    }

    @Override
    public void onNeighborChanged() {
        super.onNeighborChanged();
        requestAutoOutputWakeup();
    }

    @Override
    protected void onCoverPlacementUpdate() {
        super.onCoverPlacementUpdate();
        requestAutoOutputWakeup();
    }

    private void autoOutputItems() {
        EnumFacing side = getOutputFacingItems();
        if (!supportsAutoOutputScheduling() || getCoverAtSide(side) != null) {
            pushItemsIntoNearbyHandlers(side);
            return;
        }
        if (itemAutoOutputCache.consumeWakeup()) {
            boolean empty = true;
            for (int slot = 0; slot < getExportItems().getSlots(); slot++) {
                if (!getExportItems().getStackInSlot(slot).isEmpty()) {
                    empty = false;
                    break;
                }
            }
            itemAutoOutputCache.refreshContents(empty);
        }
        long tick = getOffsetTimer();
        if (itemAutoOutputCache.shouldAttempt(tick)) {
            itemAutoOutputCache.recordAttempt(
                    transferToNearbyAndCheckAvailability(
                            CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, GTTransferUtils::moveInventoryItems, side),
                    tick);
        }
    }

    private void autoOutputFluids() {
        EnumFacing side = getOutputFacingFluids();
        if (!supportsAutoOutputScheduling() || getCoverAtSide(side) != null) {
            pushFluidsIntoNearbyHandlers(side);
            return;
        }
        if (fluidAutoOutputCache.consumeWakeup()) {
            boolean empty = true;
            for (int tank = 0; tank < getExportFluids().getTanks(); tank++) {
                if (getExportFluids().getTankAt(tank).getFluidAmount() > 0) {
                    empty = false;
                    break;
                }
            }
            fluidAutoOutputCache.refreshContents(empty);
        }
        long tick = getOffsetTimer();
        if (fluidAutoOutputCache.shouldAttempt(tick)) {
            fluidAutoOutputCache.recordAttempt(
                    transferToNearbyAndCheckAvailability(
                            CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY, GTTransferUtils::transferFluids, side),
                    tick);
        }
    }

    @Override
    public void update() {
        super.update();
        if (!getWorld().isRemote) {
            ((EnergyContainerHandler) this.energyContainer).dischargeOrRechargeEnergyContainers(chargerInventory, 0);

            if (getOffsetTimer() % 5 == 0) {
                if (isAutoOutputFluids()) {
                    autoOutputFluids();
                }
                if (isAutoOutputItems()) {
                    autoOutputItems();
                }
            }
        } else if (this.tickingParticle != null && isActive()) {
            tickingParticle.runEffect(this);
        }
    }

    @SideOnly(Side.CLIENT)
    @Override
    public void randomDisplayTick() {
        if (this.randomParticle != null && isActive()) {
            randomParticle.runEffect(this);
        }
    }

    @Override
    public boolean onScrewdriverClick(EntityPlayer playerIn, EnumHand hand, EnumFacing facing, BlockHit hitResult) {
        if (!getWorld().isRemote) {
            if (isAllowInputFromOutputSideItems()) {
                setAllowInputFromOutputSideItems(false);
                setAllowInputFromOutputSideFluids(false);
                playerIn.sendStatusMessage(
                        new TextComponentTranslation("gregtech.machine.basic.input_from_output_side.disallow"), true);
            } else {
                setAllowInputFromOutputSideItems(true);
                setAllowInputFromOutputSideFluids(true);
                playerIn.sendStatusMessage(
                        new TextComponentTranslation("gregtech.machine.basic.input_from_output_side.allow"), true);
            }
        }
        return true;
    }

    @Override
    public <T> T getCapability(Capability<T> capability, EnumFacing side) {
        if (capability == CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY) {
            IFluidHandler fluidHandler = (side == getOutputFacingFluids() && !isAllowInputFromOutputSideFluids())
                    ? outputFluidInventory
                    : fluidInventory;
            if (fluidHandler.getTankProperties().length > 0) {
                return CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY.cast(fluidHandler);
            }
            return null;
        } else if (capability == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY) {
            IItemHandler itemHandler = (side == getOutputFacingItems() && !isAllowInputFromOutputSideItems())
                    ? outputItemInventory
                    : itemInventory;
            if (itemHandler.getSlots() > 0) {
                return CapabilityItemHandler.ITEM_HANDLER_CAPABILITY.cast(itemHandler);
            }
            return null;
        } else if (capability == GregtechTileCapabilities.CAPABILITY_ACTIVE_OUTPUT_SIDE) {
            if (side == getOutputFacingItems() || side == getOutputFacingFluids()) {
                return GregtechTileCapabilities.CAPABILITY_ACTIVE_OUTPUT_SIDE.cast(this);
            }
            return null;
        }
        return super.getCapability(capability, side);
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound data) {
        super.writeToNBT(data);
        data.setTag("ChargerInventory", chargerInventory.serializeNBT());
        if (this.circuitInventory != null) {
            this.circuitInventory.write(data);
        }
        data.setInteger("OutputFacing", getOutputFacingItems().getIndex());
        data.setInteger("OutputFacingF", getOutputFacingFluids().getIndex());
        data.setBoolean("AutoOutputItems", autoOutputItems);
        data.setBoolean("AutoOutputFluids", autoOutputFluids);
        data.setBoolean("AllowInputFromOutputSide", allowInputFromOutputSideItems);
        data.setBoolean("AllowInputFromOutputSideF", allowInputFromOutputSideFluids);
        return data;
    }

    @Override
    public void readFromNBT(NBTTagCompound data) {
        super.readFromNBT(data);
        requestAutoOutputWakeup();
        this.chargerInventory.deserializeNBT(data.getCompoundTag("ChargerInventory"));
        if (this.circuitInventory != null) {
            if (data.hasKey("CircuitInventory", Constants.NBT.TAG_COMPOUND)) {
                // legacy save support - move items in circuit inventory to importItems inventory, if possible
                ItemStackHandler legacyCircuitInventory = new ItemStackHandler();
                legacyCircuitInventory.deserializeNBT(data.getCompoundTag("CircuitInventory"));
                for (int i = 0; i < legacyCircuitInventory.getSlots(); i++) {
                    ItemStack stack = legacyCircuitInventory.getStackInSlot(i);
                    if (stack.isEmpty()) continue;
                    stack = GTTransferUtils.insertItem(this.importItems, stack, false);
                    // If there's no space left in importItems, just set it as ghost circuit and void the item
                    this.circuitInventory.setCircuitValueFromStack(stack);
                }
            } else {
                this.circuitInventory.read(data);
            }
        }
        this.outputFacingItems = EnumFacing.VALUES[data.getInteger("OutputFacing")];
        this.outputFacingFluids = EnumFacing.VALUES[data.getInteger("OutputFacingF")];
        this.autoOutputItems = data.getBoolean("AutoOutputItems");
        this.autoOutputFluids = data.getBoolean("AutoOutputFluids");
        this.allowInputFromOutputSideItems = data.getBoolean("AllowInputFromOutputSide");
        this.allowInputFromOutputSideFluids = data.getBoolean("AllowInputFromOutputSideF");
    }

    @Override
    public void writeInitialSyncData(PacketBuffer buf) {
        super.writeInitialSyncData(buf);
        buf.writeByte(getOutputFacingItems().getIndex());
        buf.writeByte(getOutputFacingFluids().getIndex());
        buf.writeBoolean(autoOutputItems);
        buf.writeBoolean(autoOutputFluids);
    }

    @Override
    public void receiveInitialSyncData(PacketBuffer buf) {
        super.receiveInitialSyncData(buf);
        this.outputFacingItems = EnumFacing.VALUES[buf.readByte()];
        this.outputFacingFluids = EnumFacing.VALUES[buf.readByte()];
        this.autoOutputItems = buf.readBoolean();
        this.autoOutputFluids = buf.readBoolean();
    }

    @Override
    public void receiveCustomData(int dataId, PacketBuffer buf) {
        super.receiveCustomData(dataId, buf);
        if (dataId == UPDATE_OUTPUT_FACING) {
            this.outputFacingItems = EnumFacing.VALUES[buf.readByte()];
            this.outputFacingFluids = EnumFacing.VALUES[buf.readByte()];
            scheduleRenderUpdate();
        } else if (dataId == UPDATE_AUTO_OUTPUT_ITEMS) {
            this.autoOutputItems = buf.readBoolean();
            scheduleRenderUpdate();
        } else if (dataId == UPDATE_AUTO_OUTPUT_FLUIDS) {
            this.autoOutputFluids = buf.readBoolean();
            scheduleRenderUpdate();
        }
    }

    @Override
    public boolean isValidFrontFacing(EnumFacing facing) {
        // use direct outputFacing field instead of getter method because otherwise
        // it will just return SOUTH for null output facing
        return super.isValidFrontFacing(facing) && facing != outputFacingItems && facing != outputFacingFluids;
    }

    @Deprecated
    public void setOutputFacing(EnumFacing outputFacing) {
        this.outputFacingItems = outputFacing;
        this.outputFacingFluids = outputFacing;
        requestAutoOutputWakeup();
        if (!getWorld().isRemote) {
            notifyBlockUpdate();
            writeCustomData(UPDATE_OUTPUT_FACING, buf -> {
                buf.writeByte(outputFacingItems.getIndex());
                buf.writeByte(outputFacingFluids.getIndex());
            });
            markDirty();
        }
    }

    public void setOutputFacingItems(EnumFacing outputFacing) {
        this.outputFacingItems = outputFacing;
        itemAutoOutputCache.requestWakeup();
        if (!getWorld().isRemote) {
            notifyBlockUpdate();
            writeCustomData(UPDATE_OUTPUT_FACING, buf -> {
                buf.writeByte(outputFacingItems.getIndex());
                buf.writeByte(outputFacingFluids.getIndex());
            });
            markDirty();
        }
    }

    public void setOutputFacingFluids(EnumFacing outputFacing) {
        this.outputFacingFluids = outputFacing;
        fluidAutoOutputCache.requestWakeup();
        if (!getWorld().isRemote) {
            notifyBlockUpdate();
            writeCustomData(UPDATE_OUTPUT_FACING, buf -> {
                buf.writeByte(outputFacingItems.getIndex());
                buf.writeByte(outputFacingFluids.getIndex());
            });
            markDirty();
        }
    }

    public void setAutoOutputItems(boolean autoOutputItems) {
        this.autoOutputItems = autoOutputItems;
        itemAutoOutputCache.requestWakeup();
        if (!getWorld().isRemote) {
            writeCustomData(UPDATE_AUTO_OUTPUT_ITEMS, buf -> buf.writeBoolean(autoOutputItems));
            markDirty();
        }
    }

    public void setAutoOutputFluids(boolean autoOutputFluids) {
        this.autoOutputFluids = autoOutputFluids;
        fluidAutoOutputCache.requestWakeup();
        if (!getWorld().isRemote) {
            writeCustomData(UPDATE_AUTO_OUTPUT_FLUIDS, buf -> buf.writeBoolean(autoOutputFluids));
            markDirty();
        }
    }

    public void setAllowInputFromOutputSideItems(boolean allowInputFromOutputSide) {
        this.allowInputFromOutputSideItems = allowInputFromOutputSide;
        itemAutoOutputCache.requestWakeup();
        if (!getWorld().isRemote) {
            markDirty();
        }
    }

    public void setAllowInputFromOutputSideFluids(boolean allowInputFromOutputSide) {
        this.allowInputFromOutputSideFluids = allowInputFromOutputSide;
        fluidAutoOutputCache.requestWakeup();
        if (!getWorld().isRemote) {
            markDirty();
        }
    }

    @Override
    public void setGhostCircuitConfig(int config) {
        if (this.circuitInventory == null || this.circuitInventory.getCircuitValue() == config) {
            return;
        }
        this.circuitInventory.setCircuitValue(config);
        if (!getWorld().isRemote) {
            markDirty();
        }
    }

    @Override
    public void setFrontFacing(EnumFacing frontFacing) {
        super.setFrontFacing(frontFacing);
        requestAutoOutputWakeup();
        if (this.outputFacingItems == null || this.outputFacingFluids == null) {
            // set initial output facing as opposite to front
            setOutputFacing(frontFacing.getOpposite());
        }
    }

    @Deprecated
    public EnumFacing getOutputFacing() {
        return getOutputFacingItems();
    }

    public EnumFacing getOutputFacingItems() {
        return outputFacingItems == null ? EnumFacing.SOUTH : outputFacingItems;
    }

    public EnumFacing getOutputFacingFluids() {
        return outputFacingFluids == null ? EnumFacing.SOUTH : outputFacingFluids;
    }

    public boolean isAutoOutputItems() {
        return autoOutputItems;
    }

    public boolean isAutoOutputFluids() {
        return autoOutputFluids;
    }

    public boolean isAllowInputFromOutputSideItems() {
        return allowInputFromOutputSideItems;
    }

    public boolean isAllowInputFromOutputSideFluids() {
        return allowInputFromOutputSideFluids;
    }

    @Override
    public void clearMachineInventory(@NotNull List<@NotNull ItemStack> itemBuffer) {
        super.clearMachineInventory(itemBuffer);
        clearInventory(itemBuffer, chargerInventory);
    }

    @Override
    public boolean usesMui2() {
        return true;
    }

    /**
     * The screen: the recipe map's slots, tanks and progress bar, the charger slot, the recipe failure indicator, the
     * auto-output buttons, the programmed circuit slot with the logo, and the player's inventory.
     */
    @Override
    public ModularPanel buildUI(PosGuiData guiData, PanelSyncManager syncManager, UISettings settings) {
        DoubleSyncValue progress = new DoubleSyncValue(workable::getProgressPercent);
        syncManager.syncValue("recipe_progress", progress);
        RecipeMapLayout layout = createRecipeLayout(progress::getDoubleValue);
        int yOffset = getRecipeLayoutOffset();

        ModularPanel panel = GTGuis.createPanel(this, layout.getWidth(), layout.getHeight())
                .child(IKey.lang(getMetaFullName()).asWidget().pos(5, 5));
        layout.addWidgets(panel, importItems, exportItems, importFluids, exportFluids);
        panel.child(new ItemSlot()
                        .slot(chargerInventory, 0)
                        .background(GTGuiTextures.SLOT, GTGuiTextures.CHARGER_OVERLAY)
                        .addTooltipLine(IKey.lang(
                                "gregtech.gui.charger_slot.tooltip", GTValues.VNF[getTier()], GTValues.VNF[getTier()]))
                        .pos(79, 62 + yOffset))
                .child(RecipeFailureWidget.create(
                                syncManager, workable::getRecipeFailure, GTGuiTextures.INDICATOR_NO_ENERGY)
                        .pos(79, 42 + yOffset))
                .child(SlotGroupWidget.playerInventory(false).pos(7, 84 + yOffset));

        int buttonX = 7;
        if (exportItems.getSlots() > 0) {
            panel.child(createAutoOutputButton(
                            new BooleanSyncValue(this::isAutoOutputItems, this::setAutoOutputItems),
                            GTGuiTextures.BUTTON_ITEM_OUTPUT,
                            "gregtech.gui.item_auto_output.tooltip")
                    .pos(buttonX, 62 + yOffset));
            buttonX += 18;
        }
        if (exportFluids.getTanks() > 0) {
            panel.child(createAutoOutputButton(
                            new BooleanSyncValue(this::isAutoOutputFluids, this::setAutoOutputFluids),
                            GTGuiTextures.BUTTON_FLUID_OUTPUT,
                            "gregtech.gui.fluid_auto_output.tooltip")
                    .pos(buttonX, 62 + yOffset));
        }

        if (exportItems.getSlots() + exportFluids.getTanks() <= 9 && this.circuitInventory != null) {
            panel.child(new GhostCircuitSlotWidget()
                            .slot(circuitInventory, 0)
                            .background(GTGuiTextures.SLOT, getCircuitSlotOverlay())
                            .pos(124, 62 + yOffset))
                    .child(getLogo().asWidget().pos(152, 63 + yOffset).size(17));
        }
        return panel;
    }

    /**
     * @param value      the setting the button shows and toggles
     * @param overlay    the icon drawn on the button
     * @param tooltipKey the tooltip's lang key, followed by {@code .enabled} or {@code .disabled}
     */
    private static @NotNull ToggleButton createAutoOutputButton(
            @NotNull BooleanSyncValue value, @NotNull UITexture overlay, @NotNull String tooltipKey) {
        return new ToggleButton()
                .size(18)
                .value(value)
                .overlay(overlay)
                .addTooltip(true, IKey.lang(tooltipKey + ".enabled"))
                .addTooltip(false, IKey.lang(tooltipKey + ".disabled"));
    }

    /** @return the logo drawn in the lower right corner of the screen */
    protected @NotNull UITexture getLogo() {
        return GTGuiTextures.getLogo(getUITheme());
    }

    @Override
    public boolean hasGhostCircuitInventory() {
        return true;
    }

    // Method provided to override
    protected @NotNull UITexture getCircuitSlotOverlay() {
        return GTGuiTextures.INT_CIRCUIT_OVERLAY;
    }

    @Override
    public void addInformation(ItemStack stack, @Nullable World player, List<String> tooltip, boolean advanced) {
        super.addInformation(stack, player, tooltip, advanced);
        String key = this.metaTileEntityId.getPath().split("\\.")[0];
        String mainKey = String.format("gregtech.machine.%s.tooltip", key);
        if (I18n.hasKey(mainKey)) {
            tooltip.add(1, mainKey);
        }
    }

    @Override
    public boolean needsSneakToRotate() {
        return true;
    }

    @Override
    public void addToolUsages(ItemStack stack, @Nullable World world, List<String> tooltip, boolean advanced) {
        tooltip.add(I18n.format("gregtech.tool_action.screwdriver.auto_output_covers"));
        tooltip.add(I18n.format("gregtech.tool_action.wrench.set_facing"));
        tooltip.add(I18n.format("gregtech.tool_action.soft_mallet.reset"));
        super.addToolUsages(stack, world, tooltip, advanced);
    }
}
