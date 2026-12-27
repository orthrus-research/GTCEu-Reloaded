package com.example.gtaddon;

import gregtech.api.metatileentity.IFastRenderMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.client.renderer.texture.Textures;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Matrix4;

/** A machine with a still body and a plate that rises and falls with the clock and the partial tick. */
public class FixtureAnimatedMachine extends MetaTileEntity implements IFastRenderMetaTileEntity {

    public FixtureAnimatedMachine(ResourceLocation id) {
        super(id);
    }

    @Override
    public MetaTileEntity createMetaTileEntity(IGregTechTileEntity tileEntity) {
        return new FixtureAnimatedMachine(metaTileEntityId);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void renderMetaTileEntity(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {
        Textures.VOLTAGE_CASINGS[1].render(renderState, translation, pipeline);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void renderMetaTileEntityFast(CCRenderState renderState, Matrix4 translation, float partialTicks) {
        double height = ((FixtureClock.ticks % 20) + partialTicks) / 40.0;
        Matrix4 raised = translation.copy().translate(0, height, 0);
        Textures.ENERGY_OUT.renderSided(EnumFacing.UP, renderState, raised, new IVertexOperation[0]);
    }

    @Override
    public AxisAlignedBB getRenderBoundingBox() {
        return new AxisAlignedBB(getPos()).expand(0, 1, 0);
    }
}
