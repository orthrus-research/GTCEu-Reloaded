package com.example.gtaddon;

import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.client.renderer.texture.Textures;

import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Matrix4;

/** A machine whose drawing fails after it has drawn its casing. */
public class FixtureThrowingMachine extends MetaTileEntity {

    public FixtureThrowingMachine(ResourceLocation id) {
        super(id);
    }

    @Override
    public MetaTileEntity createMetaTileEntity(IGregTechTileEntity tileEntity) {
        return new FixtureThrowingMachine(metaTileEntityId);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void renderMetaTileEntity(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {
        FixtureClock.thrown++;
        Textures.VOLTAGE_CASINGS[1].render(renderState, translation, pipeline);
        throw new IllegalStateException("fixture drawing fails");
    }
}
