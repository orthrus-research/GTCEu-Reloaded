package com.example.gtaddon;

import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.pipenet.block.IPipeType;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.api.unification.material.Material;
import gregtech.client.renderer.cclop.LightMapOperation;
import gregtech.client.renderer.pipe.PipeRenderer;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.TextureStitchEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.uv.IconTransformation;
import org.jetbrains.annotations.Nullable;

/** A renderer with textures of its own, one of them emissive, on pipes that describe no look. */
@SideOnly(Side.CLIENT)
public final class FixtureGlowPipeRenderer extends PipeRenderer {

    public static final FixtureGlowPipeRenderer INSTANCE = new FixtureGlowPipeRenderer();

    private TextureAtlasSprite body, glow;

    private FixtureGlowPipeRenderer() {
        super("gtaddon_glow_pipe", new ResourceLocation(FixtureAddon.MODID, "glow_pipe"));
    }

    @Override
    public void registerIcons(TextureMap map) {
        body = map.registerSprite(new ResourceLocation(FixtureAddon.MODID, "blocks/glow_pipe"));
        glow = map.registerSprite(new ResourceLocation(FixtureAddon.MODID, "blocks/glow_pipe_emissive"));
    }

    @SubscribeEvent
    public void stitch(TextureStitchEvent.Pre event) {
        registerIcons(event.getMap());
    }

    @Override
    public void buildRenderer(PipeRenderContext context, BlockPipe<?, ?> pipe, @Nullable IPipeTile<?, ?> tile,
                              IPipeType<?> type, @Nullable Material material) {
        context.addOpenFaceRender(false, new IconTransformation(body))
                .addSideRender(false, new IconTransformation(body));
    }

    @Override
    protected boolean canRenderInEmissiveLayer() {
        return true;
    }

    @Override
    protected void renderEmissiveLayer(CCRenderState renderState, PipeRenderContext context) {
        IVertexOperation[] operations = {new IconTransformation(glow), new LightMapOperation(240, 240)};
        for (EnumFacing side : EnumFacing.VALUES) {
            renderFace(renderState, operations, side, BlockPipe.getSideBox(null, context.getPipeThickness()));
        }
    }

    @Override
    public TextureAtlasSprite getParticleTexture(IPipeType<?> type, @Nullable Material material) {
        return body;
    }
}
