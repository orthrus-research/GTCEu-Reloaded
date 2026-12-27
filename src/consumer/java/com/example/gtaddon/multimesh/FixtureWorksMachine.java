package com.example.gtaddon.multimesh;

import gregtech.api.capability.impl.MultiblockRecipeLogic;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.metatileentity.multiblock.IMultiblockPart;
import gregtech.api.metatileentity.multiblock.RecipeMapMultiblockController;
import gregtech.api.pattern.BlockPattern;
import gregtech.api.pattern.FactoryBlockPattern;
import gregtech.api.recipes.Recipe;
import gregtech.api.recipes.RecipeMaps;
import gregtech.api.util.RelativeDirection;
import gregtech.client.renderer.ICubeRenderer;
import gregtech.client.renderer.texture.Textures;
import gregtech.common.blocks.BlockMetalCasing;
import gregtech.common.blocks.MetaBlocks;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.Map;

/**
 * A three by three by three macerator drawn from {@code example:works}: a bar that follows the recipe, a level that
 * follows a value, a lamp for each state, and marks on the roof for what stands in the middle of it. That block is a
 * steel casing, bronze bricks, or an aluminium casing for nothing fitted. It stands upright, facing sideways.
 */
public class FixtureWorksMachine extends RecipeMapMultiblockController {

    public static final ResourceLocation MODEL = new ResourceLocation("example", "works");
    /** The ticks every recipe takes. */
    public static final int DURATION = 400;

    private float fill;

    public FixtureWorksMachine(ResourceLocation id) {
        super(id, RecipeMaps.MACERATOR_RECIPES);
        this.recipeMapWorkable = new MultiblockRecipeLogic(this) {

            @Override
            protected void setupRecipe(@NotNull Recipe recipe) {
                super.setupRecipe(recipe);
                setMaxProgress(DURATION);
            }
        };
    }

    @Override
    public MetaTileEntity createMetaTileEntity(IGregTechTileEntity tileEntity) {
        return new FixtureWorksMachine(metaTileEntityId);
    }

    @Override
    protected BlockPattern createStructurePattern() {
        IBlockState steel = MetaBlocks.METAL_CASING.getState(BlockMetalCasing.MetalCasingType.STEEL_SOLID);
        // an aisle is one cell of the model's x: its strings go up, its characters go back
        return FactoryBlockPattern.start(RelativeDirection.FRONT, RelativeDirection.UP, RelativeDirection.LEFT)
                .aisle("SXP", "XXX", "XXX")
                .aisle("PXX", "XXX", "XCX")
                .aisle("PXX", "XXX", "XXX")
                .where('S', selfPredicate())
                .where('X', states(steel))
                .where('P', states(steel).or(autoAbilities()))
                .where('C', states(
                        steel,
                        MetaBlocks.METAL_CASING.getState(BlockMetalCasing.MetalCasingType.BRONZE_BRICKS),
                        MetaBlocks.METAL_CASING.getState(BlockMetalCasing.MetalCasingType.ALUMINIUM_FROSTPROOF)))
                .build();
    }

    /** @return where the block stands that {@link #getMultimeshFitted()} reads */
    public BlockPos core() {
        EnumFacing front = getFrontFacing();
        return getPos().offset(front.rotateY()).offset(front.getOpposite()).up(2);
    }

    @Override
    public @NotNull Map<String, String> getMultimeshFitted() {
        IBlockState state = getWorld().getBlockState(core());
        if (state.getBlock() != MetaBlocks.METAL_CASING) return Collections.emptyMap();
        BlockMetalCasing.MetalCasingType casing = MetaBlocks.METAL_CASING.getState(state);
        if (casing == BlockMetalCasing.MetalCasingType.STEEL_SOLID) return Collections.singletonMap("core", "steel");
        if (casing != BlockMetalCasing.MetalCasingType.BRONZE_BRICKS) return Collections.emptyMap();
        return Collections.singletonMap("core", "bronze");
    }

    /** Sets the level beside the machine, from 0 to 1. */
    public void setFill(float fill) {
        this.fill = fill;
    }

    @Override
    public @NotNull Map<String, Float> getMultimeshValues() {
        return Collections.singletonMap("fill", fill);
    }

    @Override
    public ResourceLocation getMultimesh() {
        return MODEL;
    }

    @Override
    public boolean allowsExtendedFacing() {
        return false;
    }

    @Override
    public boolean allowsFlip() {
        return false;
    }

    @Override
    public boolean hasMaintenanceMechanics() {
        return false;
    }

    @Override
    public boolean hasMufflerMechanics() {
        return false;
    }

    @Override
    public ICubeRenderer getBaseTexture(IMultiblockPart sourcePart) {
        return Textures.SOLID_STEEL_CASING;
    }
}
