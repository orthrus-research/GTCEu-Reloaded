package com.example.gtaddon;

import gregtech.api.pipenet.block.BlockPipe;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;

import org.apache.logging.log4j.LogManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Told {@code gtfixturepipes} in chat, logs what the game draws each fixture pipe block with, the colour its handler
 * gives, the textures of each undescribed fluid pipe placed near, and every quad of each placed optical fixture pipe.
 */
@Mod.EventBusSubscriber(modid = FixtureAddon.MODID, value = Side.CLIENT)
public final class FixturePipeProbe {

    static final int PAINT = 0x123456;
    private static final EnumFacing[] SIDES = {
        null, EnumFacing.DOWN, EnumFacing.UP, EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.WEST, EnumFacing.EAST
    };

    private FixturePipeProbe() {}

    @SubscribeEvent
    public static void onChat(ClientChatReceivedEvent event) {
        if (!event.getMessage().getUnformattedText().contains("gtfixturepipes")) return;
        StringBuilder line = new StringBuilder("fixture pipes:");
        for (Block pipe : new Block[] {
            FixtureDrawing.mappedPipe,
            FixtureDrawing.bakedPipe,
            FixtureDrawing.jsonPipe,
            FixtureDrawing.paintedPipe,
            FixtureDrawing.undescribedPipe,
            FixtureDrawing.tagPipe,
            FixtureDrawing.beamPipe
        }) {
            IBlockState state = pipe.getDefaultState();
            int tint = Minecraft.getMinecraft().getBlockColors().colorMultiplier(state, null, null, 0);
            line.append(' ').append(pipe.getRegistryName().getPath()).append('=').append(drawnBy(state))
                    .append(tint == -1 ? "#none" : String.format(Locale.ROOT, "#%06x", tint));
        }
        for (TileEntity tile : Minecraft.getMinecraft().world.loadedTileEntityList) {
            IBlockState state = Minecraft.getMinecraft().world.getBlockState(tile.getPos());
            if (state.getBlock() != FixtureDrawing.undescribedPipe) continue;
            BlockPipe<?, ?> pipe = (BlockPipe<?, ?>) state.getBlock();
            IBlockState extended = pipe.getExtendedState(state, tile.getWorld(), tile.getPos());
            Set<String> textures = new TreeSet<>();
            for (BakedQuad quad : model(state).getQuads(extended, null, 0)) {
                textures.add(textureOf(quad));
            }
            line.append("; placed=").append(String.join(",", textures));
        }
        for (Block pipe : new Block[] {
            FixtureDrawing.beamPipe, FixtureDrawing.brokenPipe, FixtureDrawing.unknownLookPipe
        }) {
            for (TileEntity tile : Minecraft.getMinecraft().world.loadedTileEntityList) {
                IBlockState state = Minecraft.getMinecraft().world.getBlockState(tile.getPos());
                if (state.getBlock() != pipe) continue;
                IBlockState extended = ((BlockPipe<?, ?>) pipe).getExtendedState(state, tile.getWorld(), tile.getPos());
                // twice, so that what is logged once is asked for again
                drawn(model(state), extended);
                line.append("; ").append(pipe.getRegistryName().getPath()).append('=')
                        .append(drawn(model(state), extended));
            }
        }
        LogManager.getLogger(FixtureAddon.MODID).info(line.toString());
    }

    /**
     * Every quad the model gives over all layers and sides: how many, how many of them differ, and how many are of each
     * texture.
     */
    private static String drawn(IBakedModel model, IBlockState state) {
        BlockRenderLayer was = MinecraftForgeClient.getRenderLayer();
        List<String> vertices = new ArrayList<>();
        Map<String, Integer> textures = new TreeMap<>();
        try {
            for (BlockRenderLayer layer : BlockRenderLayer.values()) {
                ForgeHooksClient.setRenderLayer(layer);
                for (EnumFacing side : SIDES) {
                    for (BakedQuad quad : model.getQuads(state, side, 0)) {
                        vertices.add(Arrays.toString(quad.getVertexData()));
                        textures.merge(textureOf(quad), 1, Integer::sum);
                    }
                }
            }
        } finally {
            ForgeHooksClient.setRenderLayer(was);
        }
        return vertices.size() + "/" + new HashSet<>(vertices).size() + textures;
    }

    /** A captured quad names no texture of the atlas, so it is found by where the quad's coordinates lie. */
    private static String textureOf(BakedQuad quad) {
        int stride = quad.getFormat().getIntegerSize();
        int uv = quad.getFormat().getUvOffsetById(0) / 4;
        float u = 0, v = 0;
        for (int i = 0; i < 4; i++) {
            u += Float.intBitsToFloat(quad.getVertexData()[i * stride + uv]) / 4;
            v += Float.intBitsToFloat(quad.getVertexData()[i * stride + uv + 1]) / 4;
        }
        for (String name : new String[] {"blocks/glow_pipe", "blocks/glow_pipe_emissive"}) {
            TextureAtlasSprite sprite = Minecraft.getMinecraft().getTextureMapBlocks()
                    .getAtlasSprite(FixtureAddon.MODID + ':' + name);
            if (u >= sprite.getMinU() && u <= sprite.getMaxU() && v >= sprite.getMinV() && v <= sprite.getMaxV()) {
                return sprite.getIconName();
            }
        }
        return "other";
    }

    private static IBakedModel model(IBlockState state) {
        return Minecraft.getMinecraft().getBlockRendererDispatcher().getModelForState(state);
    }

    private static String drawnBy(IBlockState state) {
        IBakedModel model = model(state);
        if (model == Minecraft.getMinecraft().getBlockRendererDispatcher().getBlockModelShapes().getModelManager()
                .getMissingModel()) {
            return "missing";
        }
        return model.getClass().getName().equals("gregtech.client.renderer.look.PipeModel") ? "pipe" : "own";
    }
}
