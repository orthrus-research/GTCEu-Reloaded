package com.example.gtaddon;

import gregtech.api.look.Looks;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.SimpleGeneratorMetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.recipes.RecipeMaps;
import gregtech.api.util.GTUtility;
import gregtech.client.renderer.texture.Textures;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Matrix4;

/** A simple generator whose only change to the drawing is in a helper of the parent's drawing. */
public class FixtureHelperGenerator extends SimpleGeneratorMetaTileEntity {

    public FixtureHelperGenerator(ResourceLocation id) {
        super(id, RecipeMaps.COMBUSTION_GENERATOR_FUELS, Looks.COMBUSTION_GENERATOR_OVERLAY, 1,
                GTUtility.defaultTankSizeFunction);
    }

    @Override
    public MetaTileEntity createMetaTileEntity(IGregTechTileEntity tileEntity) {
        return new FixtureHelperGenerator(metaTileEntityId);
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected void renderOverlays(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {
        super.renderOverlays(renderState, translation, pipeline);
        Textures.ENERGY_OUT.renderSided(EnumFacing.UP, renderState, translation, pipeline);
    }
}
