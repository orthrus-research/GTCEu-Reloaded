package com.example.gtaddon.multimesh;

import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.metatileentity.multiblock.IMultiblockPart;
import gregtech.api.metatileentity.multiblock.MultiblockWithDisplayBase;
import gregtech.api.pattern.BlockPattern;
import gregtech.api.pattern.FactoryBlockPattern;
import gregtech.api.pattern.PatternMatchContext;
import gregtech.api.util.RelativeDirection;
import gregtech.client.renderer.ICubeRenderer;
import gregtech.client.renderer.texture.Textures;
import gregtech.common.blocks.BlockGlassCasing;
import gregtech.common.blocks.BlockMetalCasing;
import gregtech.common.blocks.MetaBlocks;

import net.minecraft.util.ResourceLocation;

/**
 * A drum of casings drawn from the sample model {@code example:drum}: a three by three front, pairs of bays with a
 * glass floor and an empty inside, and a back. The model's count is the number of pairs, so an odd run of bays does
 * not form. A formed one counts as working.
 */
public class FixtureDrumMachine extends MultiblockWithDisplayBase {

    public static final ResourceLocation MODEL = new ResourceLocation("example", "drum");
    /** The largest count of the model. */
    public static final int LONGEST = 6;

    public FixtureDrumMachine(ResourceLocation id) {
        super(id);
    }

    @Override
    public MetaTileEntity createMetaTileEntity(IGregTechTileEntity tileEntity) {
        return new FixtureDrumMachine(metaTileEntityId);
    }

    @Override
    protected BlockPattern createStructurePattern() {
        // an aisle is one cell of the model's x: its strings go up, its characters go back
        return FactoryBlockPattern.start(RelativeDirection.FRONT, RelativeDirection.UP, RelativeDirection.LEFT)
                .aisle("SHX", "XXX", "XXX")
                .aisle("GGG", "###", "###").setRepeatable(0, 2 * LONGEST)
                .aisle("HXX", "XXX", "XXX")
                .where('S', selfPredicate())
                .where('X', states(MetaBlocks.METAL_CASING.getState(BlockMetalCasing.MetalCasingType.STEEL_SOLID)))
                .where('H', states(MetaBlocks.METAL_CASING.getState(BlockMetalCasing.MetalCasingType.BRONZE_BRICKS)))
                .where('G', states(MetaBlocks.TRANSPARENT_CASING.getState(BlockGlassCasing.CasingType.TEMPERED_GLASS)))
                .where('#', air())
                .build();
    }

    @Override
    protected boolean mayBeFormed(PatternMatchContext context) {
        return super.getMultimeshCount() % 2 == 0;
    }

    @Override
    public int getMultimeshCount() {
        return super.getMultimeshCount() / 2;
    }

    @Override
    public ResourceLocation getMultimesh() {
        return MODEL;
    }

    @Override
    protected void updateFormedValid() {}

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
