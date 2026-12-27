package gregtech.client.renderer.pipe;

import static org.junit.jupiter.api.Assertions.assertEquals;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.vec.uv.IconTransformation;
import gregtech.Bootstrap;
import gregtech.api.look.PipeLookKeys;
import gregtech.api.look.PipeLookState;
import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.pipenet.block.IPipeType;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.api.unification.material.Material;
import gregtech.client.renderer.texture.Textures;
import gregtech.common.pipelike.optical.BlockOpticalPipe;
import gregtech.common.pipelike.optical.OpticalPipeType;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What the pipe model captures of a pipe's renderer in each layer. */
class PipeRendererCaptureTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        // made with the class on a client, and the test's side is none
        if (Textures.RENDER_STATE == null) Textures.RENDER_STATE = new ThreadLocal<>();
    }

    private final Glow renderer = new Glow();

    @Test
    void emissiveFacesAreOnlyInTheEmissivePassAndEachQuadIsCapturedOnce() {
        BlockOpticalPipe block = new BlockOpticalPipe(OpticalPipeType.NORMAL);
        IPipeTile<?, ?> tile = (IPipeTile<?, ?>) Proxy.newProxyInstance(
                IPipeTile.class.getClassLoader(),
                new Class<?>[] {IPipeTile.class},
                (self, method, args) -> switch (method.getName()) {
                    case "getPipeType" -> OpticalPipeType.NORMAL;
                    case "getPipeBlock" -> block;
                    case "getPaintingColor" -> -1;
                    default -> null;
                });
        int body = 6 * 4, glow = 6 * 4;
        // the emissive pass, meshed on its own
        assertEquals(glow, vertices(tile, null, true));
        // the game's layers: without a meshed emissive layer its faces fall back to cutout
        int all = 0;
        for (BlockRenderLayer layer : BlockRenderLayer.values()) {
            all += vertices(tile, layer, false);
        }
        assertEquals(body + glow, all);
        assertEquals(body + glow, vertices(tile, BlockRenderLayer.CUTOUT, false));
    }

    private int vertices(IPipeTile<?, ?> tile, BlockRenderLayer layer, boolean emissive) {
        PipeLookState look = new PipeLookState.Look()
                .key(PipeLookKeys.optical(false))
                .build(0, 0, null, 0xFFFFFF, 0x3F, false, tile);
        BufferBuilder captured = renderer.captureDrawing(tile, 0, 0, null, layer, emissive, look);
        List<List<Integer>> quads = new ArrayList<>();
        int stride = captured.getVertexFormat().getIntegerSize() * 4;
        int[] data =
                new int[captured.getVertexCount() * captured.getVertexFormat().getIntegerSize()];
        captured.getByteBuffer().asIntBuffer().get(data);
        for (int at = 0; at < data.length; at += stride) {
            List<Integer> quad = new ArrayList<>(stride);
            for (int i = 0; i < stride; i++) quad.add(data[at + i]);
            quads.add(quad);
        }
        assertEquals(quads.size(), quads.stream().distinct().count(), "a quad captured twice");
        return captured.getVertexCount();
    }

    private static final class Sprite extends TextureAtlasSprite {

        Sprite(String name, int x) {
            super(name);
            setIconWidth(16);
            setIconHeight(16);
            initSprite(256, 256, x, 0, false);
        }
    }

    private static final class Glow extends PipeRenderer {

        private final TextureAtlasSprite body = new Sprite("body", 0), glow = new Sprite("glow", 16);

        Glow() {
            super("test", new ResourceLocation("gtaddon", "test"));
        }

        @Override
        public void registerIcons(TextureMap map) {}

        @Override
        public void buildRenderer(
                PipeRenderContext context,
                BlockPipe<?, ?> pipe,
                IPipeTile<?, ?> tile,
                IPipeType<?> type,
                Material material) {
            IconTransformation sprite = new IconTransformation(body);
            context.addOpenFaceRender(false, sprite).addSideRender(false, sprite);
        }

        @Override
        protected boolean canRenderInEmissiveLayer() {
            return true;
        }

        @Override
        protected void renderEmissiveLayer(CCRenderState renderState, PipeRenderContext context) {
            IconTransformation sprite = new IconTransformation(glow);
            for (EnumFacing side : EnumFacing.VALUES) {
                renderFace(
                        renderState,
                        new IconTransformation[] {sprite},
                        side,
                        BlockPipe.getSideBox(null, context.getPipeThickness()));
            }
        }

        @Override
        public TextureAtlasSprite getParticleTexture(IPipeType<?> type, Material material) {
            return body;
        }
    }
}
