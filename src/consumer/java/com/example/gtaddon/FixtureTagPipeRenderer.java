package com.example.gtaddon;

import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.pipenet.block.IPipeType;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.api.unification.material.Material;
import gregtech.client.renderer.pipe.PipeRenderer;
import gregtech.client.renderer.texture.Textures;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import codechicken.lib.render.pipeline.ColourMultiplier;
import codechicken.lib.vec.uv.IconTransformation;
import org.jetbrains.annotations.Nullable;

/** The renderer of {@link FixtureTagPipe} placed in the world: an addon's own pipe drawing, in one grey. */
@SideOnly(Side.CLIENT)
public final class FixtureTagPipeRenderer extends PipeRenderer {

    public static final FixtureTagPipeRenderer INSTANCE = new FixtureTagPipeRenderer();
    private FixtureTagPipeRenderer() {
        super("gtaddon_tag_pipe", new ResourceLocation(FixtureAddon.MODID, "tag_pipe"));
    }

    @Override
    public void registerIcons(TextureMap map) {}

    @Override
    public void buildRenderer(PipeRenderContext context, BlockPipe<?, ?> pipe, @Nullable IPipeTile<?, ?> tile,
                              IPipeType<?> type, @Nullable Material material) {
        ColourMultiplier multiplier = new ColourMultiplier(0x808080FF);
        context.addOpenFaceRender(false, new IconTransformation(Textures.PIPE_SIDE), multiplier)
                .addSideRender(false, new IconTransformation(Textures.PIPE_SIDE), multiplier);
    }

    @Override
    public TextureAtlasSprite getParticleTexture(IPipeType<?> type, @Nullable Material material) {
        return Textures.PIPE_SIDE;
    }
}
