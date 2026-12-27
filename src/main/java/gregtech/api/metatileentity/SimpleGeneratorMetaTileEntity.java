package gregtech.api.metatileentity;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Matrix4;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.DoubleSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.SlotGroupWidget;
import gregtech.api.GTValues;
import gregtech.api.capability.IActiveOutputSide;
import gregtech.api.capability.impl.EnergyContainerHandler;
import gregtech.api.capability.impl.FluidTankList;
import gregtech.api.capability.impl.FuelRecipeLogic;
import gregtech.api.capability.impl.RecipeLogicEnergy;
import gregtech.api.look.LookKey;
import gregtech.api.look.Looks;
import gregtech.api.look.MachineLook;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.mui.GTGuis;
import gregtech.api.recipes.RecipeMap;
import gregtech.api.recipes.ui.RecipeMapLayout;
import gregtech.client.renderer.texture.Textures;
import gregtech.client.utils.PipelineUtil;
import java.util.List;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import net.minecraftforge.items.CapabilityItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class SimpleGeneratorMetaTileEntity extends WorkableTieredMetaTileEntity implements IActiveOutputSide {

    public SimpleGeneratorMetaTileEntity(
            ResourceLocation metaTileEntityId,
            RecipeMap<?> recipeMap,
            LookKey look,
            int tier,
            Function<Integer, Integer> tankScalingFunction) {
        this(metaTileEntityId, recipeMap, look, tier, tankScalingFunction, false);
    }

    public SimpleGeneratorMetaTileEntity(
            ResourceLocation metaTileEntityId,
            RecipeMap<?> recipeMap,
            LookKey look,
            int tier,
            Function<Integer, Integer> tankScalingFunction,
            boolean handlesRecipeOutputs) {
        super(metaTileEntityId, recipeMap, look, tier, tankScalingFunction, handlesRecipeOutputs);
    }

    @Override
    public MetaTileEntity createMetaTileEntity(IGregTechTileEntity tileEntity) {
        return new SimpleGeneratorMetaTileEntity(
                metaTileEntityId,
                workable.getRecipeMap(),
                look,
                getTier(),
                getTankScalingFunction(),
                handlesRecipeOutputs);
    }

    @Override
    protected RecipeLogicEnergy createWorkable(RecipeMap<?> recipeMap) {
        return new FuelRecipeLogic(this, recipeMap, () -> energyContainer);
    }

    @Override
    protected FluidTankList createExportFluidHandler() {
        if (handlesRecipeOutputs) return super.createExportFluidHandler();
        return new FluidTankList(false);
    }

    @Override
    protected void reinitializeEnergyContainer() {
        super.reinitializeEnergyContainer();
        ((EnergyContainerHandler) this.energyContainer).setSideOutputCondition(side -> side == getFrontFacing());
    }

    @Override
    public boolean hasFrontFacing() {
        return true;
    }

    @Override
    public <T> T getCapability(Capability<T> capability, EnumFacing side) {
        if (capability == CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY) {
            if (fluidInventory.getTankProperties().length > 0) {
                return CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY.cast(fluidInventory);
            }
            return null;
        } else if (capability == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY) {
            if (itemInventory.getSlots() > 0) {
                return CapabilityItemHandler.ITEM_HANDLER_CAPABILITY.cast(itemInventory);
            }
            return null;
        }
        return super.getCapability(capability, side);
    }

    @Override
    protected @NotNull RecipeMapLayout createRecipeLayout(@NotNull DoubleSupplier progress) {
        if (handlesRecipeOutputs) return super.createRecipeLayout(progress);
        return workable.getRecipeMap()
                .getRecipeMapUI()
                .createLayout(progress, importItems.getSlots(), 0, importFluids.getTanks(), 0, getRecipeLayoutOffset());
    }

    @Override
    public boolean usesMui2() {
        return true;
    }

    /** The screen: the recipe map's input slots and tanks, its progress bar and the player's inventory. */
    @Override
    public ModularPanel buildUI(PosGuiData guiData, PanelSyncManager syncManager, UISettings settings) {
        DoubleSyncValue progress = new DoubleSyncValue(workable::getProgressPercent);
        syncManager.syncValue("recipe_progress", progress);
        RecipeMapLayout layout = createRecipeLayout(progress::getDoubleValue);

        ModularPanel panel = GTGuis.createPanel(this, layout.getWidth(), layout.getHeight())
                .child(IKey.lang(getMetaFullName()).asWidget().pos(6, 6));
        layout.addWidgets(panel, importItems, exportItems, importFluids, exportFluids);
        return panel.child(SlotGroupWidget.playerInventory(false).pos(7, 84 + getRecipeLayoutOffset()));
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void describeLook(MachineLook.Builder look) {
        super.describeLook(look);
        describeOverlays(look);
        look.colour(1, GTValues.VC[getTier()]).add(Looks.ENERGY_OUT, getFrontFacing(), false, false, 1);
    }

    /**
     * Describes what {@link #renderOverlays} draws. A subclass that overrides that method overrides this one and
     * {@link #describeLook} with it, or its drawing is captured instead.
     */
    @SideOnly(Side.CLIENT)
    protected void describeOverlays(MachineLook.Builder look) {
        look.add(this.look, getFrontFacing(), workable.isActive(), workable.isWorkingEnabled());
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void renderMetaTileEntity(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {
        super.renderMetaTileEntity(renderState, translation, pipeline);
        renderOverlays(renderState, translation, pipeline);
        Textures.ENERGY_OUT.renderSided(
                getFrontFacing(), renderState, translation, PipelineUtil.color(pipeline, GTValues.VC[getTier()]));
    }

    @SideOnly(Side.CLIENT)
    protected void renderOverlays(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {
        renderer()
                .renderOrientedState(
                        renderState,
                        translation,
                        pipeline,
                        getFrontFacing(),
                        workable.isActive(),
                        workable.isWorkingEnabled());
    }

    @Override
    public void addInformation(
            ItemStack stack, @Nullable World player, @NotNull List<String> tooltip, boolean advanced) {
        String key = this.metaTileEntityId.getPath().split("\\.")[0];
        String mainKey = String.format("gregtech.machine.%s.tooltip", key);
        if (I18n.hasKey(mainKey)) {
            tooltip.add(1, I18n.format(mainKey));
        }
        tooltip.add(I18n.format(
                "gregtech.universal.tooltip.voltage_out", energyContainer.getOutputVoltage(), GTValues.VNF[getTier()]));
        tooltip.add(
                I18n.format("gregtech.universal.tooltip.energy_storage_capacity", energyContainer.getEnergyCapacity()));
        if (recipeMap.getMaxFluidInputs() > 0 || recipeMap.getMaxFluidOutputs() > 0)
            tooltip.add(I18n.format(
                    "gregtech.universal.tooltip.fluid_storage_capacity",
                    this.getTankScalingFunction().apply(getTier())));
    }

    @Override
    public void addToolUsages(ItemStack stack, @Nullable World world, List<String> tooltip, boolean advanced) {
        tooltip.add(I18n.format("gregtech.tool_action.screwdriver.access_covers"));
        tooltip.add(I18n.format("gregtech.tool_action.wrench.set_facing"));
        tooltip.add(I18n.format("gregtech.tool_action.soft_mallet.reset"));
        super.addToolUsages(stack, world, tooltip, advanced);
    }

    @Override
    public boolean isAutoOutputItems() {
        return false;
    }

    @Override
    public boolean isAutoOutputFluids() {
        return false;
    }

    @Override
    public boolean isAllowInputFromOutputSideItems() {
        return false;
    }

    @Override
    public boolean isAllowInputFromOutputSideFluids() {
        return false;
    }

    @Override
    protected long getMaxInputOutputAmperage() {
        return 1L;
    }

    @Override
    protected boolean isEnergyEmitter() {
        return true;
    }

    @Override
    public boolean canVoidRecipeItemOutputs() {
        return !handlesRecipeOutputs;
    }

    @Override
    public boolean canVoidRecipeFluidOutputs() {
        return !handlesRecipeOutputs;
    }
}
