package gregtech.api.metatileentity;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Matrix4;
import gregtech.api.GTValues;
import gregtech.api.capability.impl.AbstractRecipeLogic;
import gregtech.api.capability.impl.EnergyContainerHandler;
import gregtech.api.capability.impl.FluidTankList;
import gregtech.api.capability.impl.NotifiableFluidTank;
import gregtech.api.capability.impl.NotifiableItemStackHandler;
import gregtech.api.capability.impl.RecipeLogicEnergy;
import gregtech.api.items.itemhandlers.GTItemStackHandler;
import gregtech.api.look.LookKey;
import gregtech.api.look.MachineLook;
import gregtech.api.metatileentity.multiblock.ICleanroomProvider;
import gregtech.api.metatileentity.multiblock.ICleanroomReceiver;
import gregtech.api.recipes.RecipeMap;
import gregtech.api.recipes.ui.RecipeMapLayout;
import gregtech.api.util.TextFormattingUtil;
import gregtech.client.renderer.ICubeRenderer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.Style;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import net.minecraftforge.items.IItemHandlerModifiable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public abstract class WorkableTieredMetaTileEntity extends TieredMetaTileEntity
        implements IDataInfoProvider, ICleanroomReceiver {

    private static final int FONT_HEIGHT = 9; // Minecraft's FontRenderer FONT_HEIGHT value

    protected final AbstractRecipeLogic workable;
    protected final RecipeMap<?> recipeMap;
    protected final LookKey look;

    private final Function<Integer, Integer> tankScalingFunction;

    public final boolean handlesRecipeOutputs;

    @Nullable
    private ICleanroomProvider cleanroom;

    public WorkableTieredMetaTileEntity(
            ResourceLocation metaTileEntityId,
            RecipeMap<?> recipeMap,
            LookKey look,
            int tier,
            Function<Integer, Integer> tankScalingFunction) {
        this(metaTileEntityId, recipeMap, look, tier, tankScalingFunction, true);
    }

    public WorkableTieredMetaTileEntity(
            ResourceLocation metaTileEntityId,
            RecipeMap<?> recipeMap,
            LookKey look,
            int tier,
            Function<Integer, Integer> tankScalingFunction,
            boolean handlesRecipeOutputs) {
        super(metaTileEntityId, tier);
        this.look = look;
        this.handlesRecipeOutputs = handlesRecipeOutputs;
        this.workable = createWorkable(recipeMap);
        this.recipeMap = recipeMap;
        this.tankScalingFunction = tankScalingFunction;
        initializeInventory();
        reinitializeEnergyContainer();
    }

    protected AbstractRecipeLogic createWorkable(RecipeMap<?> recipeMap) {
        return new RecipeLogicEnergy(this, recipeMap, () -> energyContainer);
    }

    @Override
    protected void reinitializeEnergyContainer() {
        long tierVoltage = GTValues.V[getTier()];
        if (isEnergyEmitter()) {
            this.energyContainer = EnergyContainerHandler.emitterContainer(
                    this, tierVoltage * 64L, tierVoltage, getMaxInputOutputAmperage());
        } else
            this.energyContainer = new EnergyContainerHandler(this, tierVoltage * 64L, tierVoltage, 2, 0L, 0L) {

                @Override
                public long getInputAmperage() {
                    if (getEnergyCapacity() / 2 > getEnergyStored() && workable.isActive()) {
                        return 2;
                    }
                    return 1;
                }
            };
    }

    @Override
    protected long getMaxInputOutputAmperage() {
        return 2L;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void describeLook(MachineLook.Builder look) {
        super.describeLook(look);
        look.add(this.look, getFrontFacing(), workable.isActive(), workable.isWorkingEnabled());
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void renderMetaTileEntity(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {
        super.renderMetaTileEntity(renderState, translation, pipeline);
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
    protected IItemHandlerModifiable createImportItemHandler() {
        if (workable == null) return new GTItemStackHandler(this, 0);
        return new NotifiableItemStackHandler(this, workable.getRecipeMap().getMaxInputs(), this, false);
    }

    @Override
    protected IItemHandlerModifiable createExportItemHandler() {
        if (workable == null) return new GTItemStackHandler(this, 0);
        return new NotifiableItemStackHandler(this, workable.getRecipeMap().getMaxOutputs(), this, true);
    }

    @Override
    protected FluidTankList createImportFluidHandler() {
        if (workable == null) return new FluidTankList(false);
        NotifiableFluidTank[] fluidImports =
                new NotifiableFluidTank[workable.getRecipeMap().getMaxFluidInputs()];
        for (int i = 0; i < fluidImports.length; i++) {
            NotifiableFluidTank filteredFluidHandler =
                    new NotifiableFluidTank(this.tankScalingFunction.apply(this.getTier()), this, false);
            fluidImports[i] = filteredFluidHandler;
        }
        return new FluidTankList(false, fluidImports);
    }

    @Override
    protected FluidTankList createExportFluidHandler() {
        if (workable == null) return new FluidTankList(false);
        FluidTank[] fluidExports = new FluidTank[workable.getRecipeMap().getMaxFluidOutputs()];
        for (int i = 0; i < fluidExports.length; i++) {
            fluidExports[i] = new NotifiableFluidTank(this.tankScalingFunction.apply(this.getTier()), this, true);
        }
        return new FluidTankList(false, fluidExports);
    }

    @Override
    public void addInformation(ItemStack stack, @Nullable World player, List<String> tooltip, boolean advanced) {
        super.addInformation(stack, player, tooltip, advanced);
        tooltip.add(I18n.format(
                "gregtech.universal.tooltip.voltage_in", energyContainer.getInputVoltage(), GTValues.VNF[getTier()]));
        tooltip.add(
                I18n.format("gregtech.universal.tooltip.energy_storage_capacity", energyContainer.getEnergyCapacity()));
        if (workable.getRecipeMap().getMaxFluidInputs() != 0)
            tooltip.add(I18n.format(
                    "gregtech.universal.tooltip.fluid_storage_capacity", this.tankScalingFunction.apply(getTier())));
    }

    /**
     * Lay out this machine's screen as its recipe map does: its slots and tanks, the map's progress bar and its image.
     *
     * @param progress the progress the bar shows, from 0 to 1
     * @return the layout
     */
    protected @NotNull RecipeMapLayout createRecipeLayout(@NotNull DoubleSupplier progress) {
        return workable.getRecipeMap()
                .getRecipeMapUI()
                .createLayout(
                        progress,
                        importItems.getSlots(),
                        exportItems.getSlots(),
                        importFluids.getTanks(),
                        exportFluids.getTanks(),
                        getRecipeLayoutOffset());
    }

    /**
     * @return how far this machine's screen is moved down: a line of text when its recipe map takes or gives six or
     *         more of a kind, which a recipe viewer lists properties in
     */
    protected int getRecipeLayoutOffset() {
        RecipeMap<?> map = workable.getRecipeMap();
        return map.getMaxInputs() >= 6
                        || map.getMaxFluidInputs() >= 6
                        || map.getMaxOutputs() >= 6
                        || map.getMaxFluidOutputs() >= 6
                ? FONT_HEIGHT
                : 0;
    }

    public Function<Integer, Integer> getTankScalingFunction() {
        return tankScalingFunction;
    }

    public boolean isActive() {
        return workable.isActive() && workable.isWorkingEnabled();
    }

    @Override
    public SoundEvent getSound() {
        return workable.getRecipeMap().getSound();
    }

    @NotNull
    @Override
    public List<ITextComponent> getDataInfo() {
        List<ITextComponent> list = new ArrayList<>();

        if (workable != null) {
            list.add(new TextComponentTranslation(
                    "behavior.tricorder.workable_progress",
                    new TextComponentTranslation(TextFormattingUtil.formatNumbers(workable.getProgress() / 20))
                            .setStyle(new Style().setColor(TextFormatting.GREEN)),
                    new TextComponentTranslation(TextFormattingUtil.formatNumbers(workable.getMaxProgress() / 20))
                            .setStyle(new Style().setColor(TextFormatting.YELLOW))));

            if (energyContainer != null) {
                list.add(new TextComponentTranslation(
                        "behavior.tricorder.workable_stored_energy",
                        new TextComponentTranslation(
                                        TextFormattingUtil.formatNumbers(energyContainer.getEnergyStored()))
                                .setStyle(new Style().setColor(TextFormatting.GREEN)),
                        new TextComponentTranslation(
                                        TextFormattingUtil.formatNumbers(energyContainer.getEnergyCapacity()))
                                .setStyle(new Style().setColor(TextFormatting.YELLOW))));
            }
            // multi amp recipes: change 0 ? 0 : 1 to 0 ? 0 : amperage
            if (workable.consumesEnergy()) {
                list.add(new TextComponentTranslation(
                        "behavior.tricorder.workable_consumption",
                        new TextComponentTranslation(TextFormattingUtil.formatNumbers(workable.getInfoProviderEUt()))
                                .setStyle(new Style().setColor(TextFormatting.RED)),
                        new TextComponentTranslation(
                                        TextFormattingUtil.formatNumbers(workable.getInfoProviderEUt() == 0 ? 0 : 1))
                                .setStyle(new Style().setColor(TextFormatting.RED))));
            } else {
                list.add(new TextComponentTranslation(
                        "behavior.tricorder.workable_production",
                        new TextComponentTranslation(TextFormattingUtil.formatNumbers(workable.getInfoProviderEUt()))
                                .setStyle(new Style().setColor(TextFormatting.RED)),
                        new TextComponentTranslation(
                                        TextFormattingUtil.formatNumbers(workable.getInfoProviderEUt() == 0 ? 0 : 1))
                                .setStyle(new Style().setColor(TextFormatting.RED))));
            }
        }

        return list;
    }

    @Nullable
    @Override
    public ICleanroomProvider getCleanroom() {
        return this.cleanroom;
    }

    @Override
    public void setCleanroom(@NotNull ICleanroomProvider provider) {
        this.cleanroom = provider;
    }

    @Override
    public void unsetCleanroom() {
        this.cleanroom = null;
    }

    /** The cube renderer the client binds this machine's look to. */
    @SideOnly(Side.CLIENT)
    protected ICubeRenderer renderer() {
        return ICubeRenderer.of(look);
    }
}
