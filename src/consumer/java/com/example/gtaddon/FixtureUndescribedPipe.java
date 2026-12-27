package com.example.gtaddon;

import gregtech.api.unification.material.registry.MaterialRegistry;
import gregtech.client.renderer.pipe.PipeRenderer;
import gregtech.common.pipelike.fluidpipe.BlockFluidPipe;
import gregtech.common.pipelike.fluidpipe.FluidPipeType;

import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.item.Item;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * A fluid pipe with its own renderer that describes neither its item nor its placed look: both are drawn by its
 * renderer, not as the fluid pipe it extends.
 */
public class FixtureUndescribedPipe extends BlockFluidPipe {

    public FixtureUndescribedPipe(MaterialRegistry registry) {
        super(FluidPipeType.NORMAL, registry);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public PipeRenderer getPipeRenderer() {
        return FixtureGlowPipeRenderer.INSTANCE;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void onModelRegister() {
        ModelResourceLocation model = getPipeRenderer().getModelLocation();
        Item item = Item.getItemFromBlock(this);
        ModelLoader.registerItemVariants(item);
        ModelLoader.setCustomMeshDefinition(item, stack -> model);
    }
}
