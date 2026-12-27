package com.example.gtaddon;

import gregtech.api.unification.material.registry.MaterialRegistry;
import gregtech.common.pipelike.fluidpipe.BlockFluidPipe;
import gregtech.common.pipelike.fluidpipe.FluidPipeType;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumBlockRenderType;

import org.jetbrains.annotations.NotNull;

/**
 * A pipe drawn from its own blockstate file through the game's own state mapper: it sets no mapper, and overrides
 * {@code getRenderType}, as it had to while the pipe blocks were drawn by their renderers.
 */
public class FixtureOwnModelPipe extends BlockFluidPipe {

    public FixtureOwnModelPipe(MaterialRegistry registry) {
        super(FluidPipeType.NORMAL, registry);
    }

    @NotNull
    @Override
    @SuppressWarnings("deprecation")
    public EnumBlockRenderType getRenderType(@NotNull IBlockState state) {
        return EnumBlockRenderType.MODEL;
    }
}
