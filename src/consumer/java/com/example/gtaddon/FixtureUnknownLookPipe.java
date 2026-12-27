package com.example.gtaddon;

import gregtech.api.look.LookKey;
import gregtech.api.look.PipeLookState;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.common.pipelike.optical.BlockOpticalPipe;
import gregtech.common.pipelike.optical.OpticalPipeProperties;
import gregtech.common.pipelike.optical.OpticalPipeType;

import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import org.jetbrains.annotations.NotNull;

/** A pipe whose placed look names a key that no pipe look has. */
public class FixtureUnknownLookPipe extends BlockOpticalPipe {

    public FixtureUnknownLookPipe() {
        super(OpticalPipeType.NORMAL);
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected void describeLook(@NotNull IPipeTile<OpticalPipeType, OpticalPipeProperties> tile,
                                PipeLookState.@NotNull Look look) {
        look.key(new LookKey(FixtureAddon.MODID + ":no_such_look"));
    }
}
