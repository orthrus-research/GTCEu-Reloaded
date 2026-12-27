package com.example.gtaddon;

import gregtech.api.look.PipeLookKeys;
import gregtech.api.look.PipeLookState;
import gregtech.api.unification.material.Material;
import gregtech.api.unification.material.registry.MaterialRegistry;
import gregtech.client.renderer.pipe.PipeRenderer;
import gregtech.common.pipelike.fluidpipe.BlockFluidPipe;
import gregtech.common.pipelike.fluidpipe.FluidPipeType;

import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import org.jetbrains.annotations.Nullable;

/** A fluid pipe whose item takes its colour from its stack's tag. */
public class FixtureTagPipe extends BlockFluidPipe {

    private static final int PLAIN = 0x808080;

    public FixtureTagPipe(MaterialRegistry registry) {
        super(FluidPipeType.NORMAL, registry);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public PipeRenderer getPipeRenderer() {
        return FixtureTagPipeRenderer.INSTANCE;
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected void describeItemLook(ItemStack stack, FluidPipeType type, @Nullable Material material,
                                    PipeLookState.Look look) {
        NBTTagCompound tag = stack.getTagCompound();
        look.key(PipeLookKeys.fluid(type.getName(), false))
                .colour(PipeLookState.COLOUR, tag != null && tag.hasKey("colour") ? tag.getInteger("colour") : PLAIN);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void onModelRegister() {
        ModelResourceLocation model = getPipeRenderer().getModelLocation();
        Item item = Item.getItemFromBlock(this);
        // the renderer's model draws the item, so there is no model file to load for it
        ModelLoader.registerItemVariants(item);
        ModelLoader.setCustomMeshDefinition(item, stack -> model);
    }
}
