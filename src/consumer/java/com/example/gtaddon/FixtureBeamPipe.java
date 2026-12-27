package com.example.gtaddon;

import gregtech.client.renderer.pipe.PipeRenderer;
import gregtech.common.pipelike.optical.BlockOpticalPipe;
import gregtech.common.pipelike.optical.OpticalPipeType;

import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.item.Item;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * A pipe made of no material, extending the optical pipe with a renderer of its own, that describes neither its item nor
 * its placed look: both are drawn by that renderer, not as the optical pipe.
 */
public class FixtureBeamPipe extends BlockOpticalPipe {

    public FixtureBeamPipe() {
        super(OpticalPipeType.NORMAL);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public PipeRenderer getPipeRenderer() {
        return FixtureGlowPipeRenderer.INSTANCE;
    }

    /** Its item's model, at the place of its renderer's, as this mod's optical pipe registers its own. */
    @SideOnly(Side.CLIENT)
    public void onModelRegister() {
        ModelResourceLocation model = getPipeRenderer().getModelLocation();
        Item item = Item.getItemFromBlock(this);
        ModelLoader.registerItemVariants(item);
        ModelLoader.setCustomMeshDefinition(item, stack -> model);
    }
}
