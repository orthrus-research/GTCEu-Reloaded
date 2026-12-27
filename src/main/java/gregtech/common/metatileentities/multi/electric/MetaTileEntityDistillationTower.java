package gregtech.common.metatileentities.multi.electric;

import static gregtech.api.util.RelativeDirection.*;

import gregtech.api.capability.IDistillationTower;
import gregtech.api.capability.IMultipleTankHandler;
import gregtech.api.capability.impl.DistillationTowerLogicHandler;
import gregtech.api.capability.impl.FluidTankList;
import gregtech.api.capability.impl.MultiblockRecipeLogic;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.metatileentity.multiblock.IMultiblockAbilityPart;
import gregtech.api.metatileentity.multiblock.IMultiblockPart;
import gregtech.api.metatileentity.multiblock.MultiblockAbility;
import gregtech.api.metatileentity.multiblock.MultimeshState;
import gregtech.api.metatileentity.multiblock.MultimeshUse;
import gregtech.api.metatileentity.multiblock.RecipeMapMultiblockController;
import gregtech.api.pattern.BlockPattern;
import gregtech.api.pattern.FactoryBlockPattern;
import gregtech.api.pattern.PatternMatchContext;
import gregtech.api.pattern.TraceabilityPredicate;
import gregtech.api.recipes.Recipe;
import gregtech.api.recipes.RecipeMaps;
import gregtech.api.recipes.logic.RecipeFailureReason;
import gregtech.api.util.GTTransferUtils;
import gregtech.api.util.GTUtility;
import gregtech.api.util.RelativeDirection;
import gregtech.client.renderer.ICubeRenderer;
import gregtech.client.renderer.texture.Textures;
import gregtech.common.blocks.BlockMetalCasing.MetalCasingType;
import gregtech.common.blocks.MetaBlocks;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.MetaTileEntityAEHostablePart;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.MetaTileEntityMEPatternBufferProxy;
import gregtech.core.sound.GTSoundEvents;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidTank;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidTankProperties;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;

public class MetaTileEntityDistillationTower extends RecipeMapMultiblockController implements IDistillationTower {

    /** The tower's model. It fits the structure of {@link #createStructurePattern()} with hatch scanning. */
    public static final ResourceLocation MODEL = GTUtility.gregtechId("distillation_tower");

    /** The most layers above the controller, each with a gauge of its own. */
    private static final int MODEL_LAYERS = 12;

    private static final String FEED = "feed";

    protected DistillationTowerLogicHandler handler;

    @SuppressWarnings("unused") // backwards compatibility
    public MetaTileEntityDistillationTower(ResourceLocation metaTileEntityId) {
        this(metaTileEntityId, false);
    }

    public MetaTileEntityDistillationTower(ResourceLocation metaTileEntityId, boolean useAdvHatchLogic) {
        super(metaTileEntityId, RecipeMaps.DISTILLATION_RECIPES);
        if (useAdvHatchLogic) {
            this.recipeMapWorkable = new DistillationTowerRecipeLogic(this);
            this.handler = new DistillationTowerLogicHandler(this);
        } else this.handler = null;
    }

    /**
     * This structure meets the preview editor's contract. Subclasses inherit it; one whose structure, clones or
     * snapshots no longer meet it overrides this to return false.
     */
    @Override
    public boolean supportsPreviewEditing() {
        return true;
    }

    @Override
    public MetaTileEntity createMetaTileEntity(IGregTechTileEntity tileEntity) {
        return new MetaTileEntityDistillationTower(metaTileEntityId, this.handler != null);
    }

    /**
     * Used if MultiblockPart Abilities need to be sorted a certain way, like
     * Distillation Tower and Assembly Line. <br>
     * <br>
     * There will be <i>consequences</i> if this is changed. Make sure to set the logic handler to one with
     * a properly overriden {@link DistillationTowerLogicHandler#determineOrderedFluidOutputs()}
     */
    @Override
    protected Function<BlockPos, Integer> multiblockPartSorter() {
        return RelativeDirection.UP.getSorter(getFrontFacing(), getUpwardsFacing(), isFlipped());
    }

    /**
     * Whether this multi can be rotated or face upwards. <br>
     * <br>
     * There will be <i>consequences</i> if this returns true. Make sure to set the logic handler to one with
     * a properly overriden {@link DistillationTowerLogicHandler#determineOrderedFluidOutputs()}
     */
    @Override
    public boolean allowsExtendedFacing() {
        return false;
    }

    /**
     * Only this class itself names the model: a subclass may have another structure or casing, which the model would
     * not fit. A subclass that keeps the structure and the hatch scanning overrides this to return {@link #MODEL}.
     */
    @Override
    public ResourceLocation getMultimesh() {
        return handler != null && getClass() == MetaTileEntityDistillationTower.class ? MODEL : null;
    }

    @Override
    public @NotNull Map<String, Float> getMultimeshValues() {
        Map<String, Float> values = new LinkedHashMap<>();
        forEachTank((name, hatch) -> {
            float level = 0;
            if (hatch != null) {
                for (IFluidTankProperties tank : hatch.getTankProperties()) {
                    FluidStack held = tank.getContents();
                    if (held != null && tank.getCapacity() > 0) level += (float) held.amount / tank.getCapacity();
                }
            }
            values.put(name, Math.max(0, Math.min(1, level)));
        });
        return values;
    }

    @Override
    public @NotNull Map<String, FluidStack> getMultimeshFluids() {
        Map<String, FluidStack> fluids = new LinkedHashMap<>();
        forEachTank((name, hatch) -> {
            FluidStack first = null;
            if (hatch != null) {
                for (IFluidTankProperties tank : hatch.getTankProperties()) {
                    FluidStack held = tank.getContents();
                    if (held != null && held.amount > 0) {
                        first = held;
                        break;
                    }
                }
            }
            fluids.put(name, first);
        });
        return fluids;
    }

    /**
     * Gives every gauge of the model with the hatch it shows: the fluid input hatch, then the output of each layer
     * above the controller, lowest first. The hatch is {@code null} where there is none, and for an ME hatch, which
     * holds nothing of its own to show. An ME part in the controller's layer hides the feed gauge only where it feeds
     * the tower fluid.
     */
    private void forEachTank(BiConsumer<String, IFluidHandler> gauge) {
        boolean feedShown = true;
        Set<Integer> hiddenLayers = new HashSet<>();
        for (IMultiblockPart part : getMultiblockParts()) {
            if (!(part instanceof MetaTileEntityAEHostablePart<?>)
                    && !(part instanceof MetaTileEntityMEPatternBufferProxy)) {
                continue;
            }
            int layer = ((MetaTileEntity) part).getPos().getY() - getPos().getY();
            if (layer != 0) {
                hiddenLayers.add(layer);
            } else if (part instanceof IMultiblockAbilityPart<?> ability
                    && ability.getAbilities().contains(MultiblockAbility.IMPORT_FLUIDS)) {
                feedShown = false;
            }
        }

        List<IFluidTank> feed = getAbilities(MultiblockAbility.IMPORT_FLUIDS);
        gauge.accept(FEED, feedShown && !feed.isEmpty() ? new FluidTankList(true, feed) : null);

        List<IFluidHandler> outputs = handler == null ? null : handler.getOrderedFluidOutputs();
        for (int layer = 1; layer <= MODEL_LAYERS; layer++) {
            boolean shown = outputs != null && layer <= outputs.size() && !hiddenLayers.contains(layer);
            gauge.accept("out_" + layer, shown ? outputs.get(layer - 1) : null);
        }
    }

    /** A little steam leaves the dome while the tower works. */
    @Override
    public void tickMultimeshPoint(@NotNull String name, @NotNull Vec3d place, @NotNull Vec3d direction) {
        if (getMultimeshShown().state() != MultimeshState.ACTIVE
                || getMultimeshShown().suspended()) return;
        if (getWorld().rand.nextInt(4) != 0) return;
        getWorld()
                .spawnParticle(
                        EnumParticleTypes.CLOUD,
                        place.x,
                        place.y,
                        place.z,
                        direction.x * 0.02,
                        direction.y * 0.02,
                        direction.z * 0.02);
    }

    @Override
    protected void formStructure(PatternMatchContext context) {
        super.formStructure(context);
        if (this.handler == null || this.structurePattern == null) return;
        handler.determineLayerCount(this.structurePattern);
        handler.determineOrderedFluidOutputs();
    }

    @Override
    public void invalidateStructure() {
        super.invalidateStructure();
        if (this.handler != null) handler.invalidate();
    }

    @Override
    protected @NotNull BlockPattern createStructurePattern() {
        TraceabilityPredicate casings = states(getCasingState());
        // one predicate for all its places, as a layer's limit of one output counts by predicate
        TraceabilityPredicate hatches = states(getCasingState())
                .or(abilities(MultiblockAbility.EXPORT_FLUIDS).setMaxLayerLimited(1, 1))
                .or(autoAbilities(true, false));
        return FactoryBlockPattern.start(RIGHT, FRONT, UP)
                .aisle("YSY", "YYY", "YYY")
                .aisle("CXC", "X#X", "CXC")
                .setRepeatable(1, 11)
                .aisle("CXC", "XCX", "CXC")
                .where('S', selfPredicate())
                // the model covers its corners and roof, so only a tower without one takes hatches there
                .where('C', MultimeshUse.onThisSide() ? casings : hatches)
                .where(
                        'Y',
                        states(getCasingState())
                                .or(abilities(MultiblockAbility.EXPORT_ITEMS).setMaxGlobalLimited(1))
                                .or(abilities(MultiblockAbility.INPUT_ENERGY)
                                        .setMinGlobalLimited(1)
                                        .setMaxGlobalLimited(3))
                                .or(abilities(MultiblockAbility.IMPORT_FLUIDS).setExactLimit(1)))
                .where('X', hatches)
                .where('#', air())
                .build();
    }

    @Override
    public boolean allowSameFluidFillForOutputs() {
        return false;
    }

    @SideOnly(Side.CLIENT)
    @Override
    public ICubeRenderer getBaseTexture(IMultiblockPart sourcePart) {
        return Textures.CLEAN_STAINLESS_STEEL_CASING;
    }

    protected IBlockState getCasingState() {
        return MetaBlocks.METAL_CASING.getState(MetalCasingType.STAINLESS_CLEAN);
    }

    @Override
    public SoundEvent getBreakdownSound() {
        return GTSoundEvents.BREAKDOWN_ELECTRICAL;
    }

    @SideOnly(Side.CLIENT)
    @NotNull
    @Override
    protected ICubeRenderer getFrontOverlay() {
        return Textures.DISTILLATION_TOWER_OVERLAY;
    }

    @Override
    public int getFluidOutputLimit() {
        if (this.handler != null) return this.handler.getLayerCount();
        else return super.getFluidOutputLimit();
    }

    protected class DistillationTowerRecipeLogic extends MultiblockRecipeLogic {

        public DistillationTowerRecipeLogic(MetaTileEntityDistillationTower tileEntity) {
            super(tileEntity);
        }

        @Override
        protected void outputRecipeOutputs() {
            GTTransferUtils.addItemsToItemHandler(getOutputInventory(), false, itemOutputs);
            handler.applyFluidToOutputs(fluidOutputs, true);
        }

        @Override
        protected boolean canFitRecipeFluidOutputs() {
            return handler.applyFluidToOutputs(fluidOutputs, false);
        }

        @Override
        protected boolean checkOutputSpaceFluids(@NotNull Recipe recipe, @NotNull IMultipleTankHandler exportFluids) {
            // We have already trimmed fluid outputs at this time
            if (!metaTileEntity.canVoidRecipeFluidOutputs()
                    && !handler.applyFluidToOutputs(recipe.getAllFluidOutputs(), false)) {
                this.isOutputsFull = true;
                recordRecipeFailure(RecipeFailureReason.FLUID_OUTPUT_FULL);
                return false;
            }
            return true;
        }

        @Override
        protected IMultipleTankHandler getOutputTank() {
            return handler.getFluidTanks();
        }
    }
}
