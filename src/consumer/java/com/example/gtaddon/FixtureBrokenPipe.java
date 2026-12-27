package com.example.gtaddon;

import gregtech.client.renderer.pipe.PipeRenderer;

import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** A pipe whose renderer throws as it draws: placed it draws nothing of its own, held the missing model. */
public class FixtureBrokenPipe extends FixtureBeamPipe {

    @Override
    @SideOnly(Side.CLIENT)
    public PipeRenderer getPipeRenderer() {
        return FixtureBrokenPipeRenderer.INSTANCE;
    }
}
