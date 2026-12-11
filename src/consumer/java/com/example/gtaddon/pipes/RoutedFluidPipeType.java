package com.example.gtaddon.pipes;

import gregtech.api.pipenet.block.material.IMaterialPipeType;
import gregtech.api.unification.material.properties.FluidPipeProperties;
import gregtech.api.unification.ore.OrePrefix;

import org.jetbrains.annotations.NotNull;

/**
 * The pipe type of a family of fluid pipes that hold nothing: fluid offered to one is handed straight to a tank its
 * network reaches. A family is told from every other by its pipe type enum, and has a graph of its own for it.
 */
public enum RoutedFluidPipeType implements IMaterialPipeType<FluidPipeProperties> {
    NORMAL;

    @NotNull
    @Override
    public String getName() {
        return "routed_normal";
    }

    @Override
    public float getThickness() {
        return 0.5f;
    }

    @Override
    public OrePrefix getOrePrefix() {
        return OrePrefix.pipeNormalFluid;
    }

    @Override
    public FluidPipeProperties modifyProperties(FluidPipeProperties baseProperties) {
        return baseProperties;
    }

    @Override
    public boolean isPaintable() {
        return true;
    }
}
