package com.example.gtaddon;

import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.pipenet.block.IPipeType;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.api.unification.material.Material;
import gregtech.client.renderer.pipe.PipeRenderer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import org.jetbrains.annotations.Nullable;

/** A renderer that throws as it draws. */
@SideOnly(Side.CLIENT)
public final class FixtureBrokenPipeRenderer extends PipeRenderer {

    public static final FixtureBrokenPipeRenderer INSTANCE = new FixtureBrokenPipeRenderer();

    private FixtureBrokenPipeRenderer() {
        super("gtaddon_broken_pipe", new ResourceLocation(FixtureAddon.MODID, "broken_pipe"));
    }

    @Override
    public void registerIcons(TextureMap map) {}

    @Override
    public void buildRenderer(PipeRenderContext context, BlockPipe<?, ?> pipe, @Nullable IPipeTile<?, ?> tile,
                              IPipeType<?> type, @Nullable Material material) {
        throw new IllegalStateException("fixture pipe drawing fails");
    }

    @Override
    public TextureAtlasSprite getParticleTexture(IPipeType<?> type, @Nullable Material material) {
        return Minecraft.getMinecraft().getTextureMapBlocks().getMissingSprite();
    }
}
