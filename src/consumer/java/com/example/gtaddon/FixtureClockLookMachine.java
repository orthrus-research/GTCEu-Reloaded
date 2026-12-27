package com.example.gtaddon;

import gregtech.api.look.MachineLook;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.client.renderer.ICubeRenderer;
import gregtech.client.renderer.texture.Textures;

import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Matrix4;

/** A machine that describes its look, and whose casing changes every second of the clock. */
public class FixtureClockLookMachine extends MetaTileEntity {

    public FixtureClockLookMachine(ResourceLocation id) {
        super(id);
    }

    @Override
    public MetaTileEntity createMetaTileEntity(IGregTechTileEntity tileEntity) {
        return new FixtureClockLookMachine(metaTileEntityId);
    }

    @SideOnly(Side.CLIENT)
    private static ICubeRenderer casing() {
        return Textures.VOLTAGE_CASINGS[FixtureClock.ticks / 20 % 2 == 0 ? 1 : 3];
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void renderMetaTileEntity(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {
        casing().render(renderState, translation, pipeline);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void describeLook(MachineLook.Builder look) {
        look.addWhole(casing().key(), -1);
    }
}
