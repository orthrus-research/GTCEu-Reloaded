package com.example.gtaddon;

import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.pipenet.block.IPipeType;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.api.unification.material.Material;
import gregtech.client.renderer.pipe.PipeRenderer;
import gregtech.client.renderer.texture.Textures;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import codechicken.lib.render.pipeline.ColourMultiplier;
import codechicken.lib.vec.uv.IconTransformation;
import org.jetbrains.annotations.Nullable;

/** The renderer of {@link FixtureTimePipe} placed in the world, brightening with the clock as its item does. */
@SideOnly(Side.CLIENT)
public final class FixtureTimePipeRenderer extends PipeRenderer {

    public static final FixtureTimePipeRenderer INSTANCE = new FixtureTimePipeRenderer();

    private FixtureTimePipeRenderer() {
        super("gtaddon_time_pipe", new ResourceLocation(FixtureAddon.MODID, "time_pipe"));
    }

    @Override
    public void registerIcons(TextureMap map) {}

    @Override
    public void buildRenderer(PipeRenderContext context, BlockPipe<?, ?> pipe, @Nullable IPipeTile<?, ?> tile,
                              IPipeType<?> type, @Nullable Material material) {
        float time = FixtureClock.ticks % 20 + Minecraft.getMinecraft().getRenderPartialTicks();
        int level = 0x20 + (int) (time * 10);
        ColourMultiplier colour = new ColourMultiplier(level << 24 | level << 16 | level << 8 | 0xFF);
        context.addOpenFaceRender(false, new IconTransformation(Textures.PIPE_SIDE), colour)
                .addSideRender(false, new IconTransformation(Textures.PIPE_SIDE), colour);
    }

    @Override
    public TextureAtlasSprite getParticleTexture(IPipeType<?> type, @Nullable Material material) {
        return Textures.PIPE_SIDE;
    }
}
