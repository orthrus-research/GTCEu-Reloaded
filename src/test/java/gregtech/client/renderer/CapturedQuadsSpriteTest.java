package gregtech.client.renderer;

import static org.junit.jupiter.api.Assertions.*;

import codechicken.lib.render.CCRenderState;
import gregtech.client.model.pipeline.VertexLighterFlatSpecial;
import gregtech.client.model.pipeline.VertexLighterSmoothAoSpecial;
import gregtech.client.utils.AdvCCRSConsumer;
import java.util.List;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraftforge.client.model.pipeline.IVertexConsumer;
import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.GL11;

/** Which sprite a captured quad names, by which a renderer finds its connected texture. */
class CapturedQuadsSpriteTest {

    private final Sprite first = new Sprite("first", 16), second = new Sprite("second", 48);

    @Test
    void aQuadNamesItsSpriteOnlyWhenItShowsAllOfIt() {
        BufferBuilder buffer = begin(new CaptureBuffer(256));
        CaptureBuffer.nameNext(buffer, first);
        quad(buffer, first, 0, 16);
        quad(buffer, first, 0, 16); // not named by its drawing
        CaptureBuffer.nameNext(buffer, second);
        quad(buffer, second, 0.03, 15.97); // held off the edge as a facade's face is
        CaptureBuffer.nameNext(buffer, second);
        quad(buffer, second, 0, 8);
        CaptureBuffer.nameNext(buffer, second);
        quad(buffer, first, 0, 16); // draws another than it named
        List<BakedQuad> quads = captured(buffer);

        assertSame(first, quads.get(0).getSprite());
        assertNotSame(first, quads.get(1).getSprite());
        assertSame(second, quads.get(2).getSprite());
        for (int own : new int[] {1, 3, 4}) {
            assertEquals("gregtech:captured", quads.get(own).getSprite().getIconName());
        }
    }

    @Test
    void namesFollowTheirQuadsIntoAnotherBufferAndEndWithAReset() {
        BufferBuilder one = begin(new CaptureBuffer(256)), all = begin(new CaptureBuffer(256));
        quad(all, first, 0, 16);
        quad(one, first, 0, 16);
        CaptureBuffer.nameNext(one, second);
        quad(one, second, 0, 16);
        one.finishDrawing();
        CaptureBuffer.append(all, one);
        List<BakedQuad> quads = captured(all);
        assertEquals(3, quads.size());
        assertNotSame(first, quads.get(0).getSprite());
        assertNotSame(first, quads.get(1).getSprite());
        assertSame(second, quads.get(2).getSprite());

        one.reset();
        begin(one);
        quad(one, first, 0, 16);
        quad(one, second, 0, 16);
        assertNotSame(second, captured(one).get(1).getSprite());
    }

    @Test
    void aFacadesLightersPassTheSpriteOn() {
        CCRenderState state = CCRenderState.instance();
        for (VertexLighterFlatSpecial lighter :
                List.of(new VertexLighterFlatSpecial(null), new VertexLighterSmoothAoSpecial(null))) {
            BufferBuilder buffer = begin(new CaptureBuffer(256));
            state.reset();
            state.bind(buffer);
            lighter.setParent(new AdvCCRSConsumer(state));
            lighter.setTexture(first);
            quad(buffer, first, 0, 16);
            assertSame(first, captured(buffer).get(0).getSprite());
        }
    }

    @Test
    void aFacadeQuadsColoursCarryNoShade() {
        CCRenderState state = CCRenderState.instance();
        // without a world to read the light from
        VertexLighterFlatSpecial flat = new VertexLighterFlatSpecial(null) {

            @Override
            protected void updateLightmap(float[] normal, float[] lightmap, float x, float y, float z) {}
        };
        VertexLighterFlatSpecial smooth = new VertexLighterSmoothAoSpecial(null) {

            @Override
            protected void updateLightmap(float[] normal, float[] lightmap, float x, float y, float z) {}
        };
        for (VertexLighterFlatSpecial lighter : List.of(flat, smooth)) {
            BufferBuilder buffer = begin(new CaptureBuffer(256));
            state.reset();
            state.bind(buffer);
            lighter.setParent(new AdvCCRSConsumer(state));
            lighter.setApplyDiffuseLighting(true);
            lighter.setTexture(first);
            sideFace(lighter);
            BakedQuad quad = captured(buffer).get(0);
            int stride = DefaultVertexFormats.BLOCK.getIntegerSize();
            for (int v = 0; v < 4; v++) {
                assertEquals(0xFFFFFFFF, quad.getVertexData()[v * stride + 3]);
            }
            // the mesher shades it instead
            assertTrue(quad.shouldApplyDiffuseLighting());
        }
    }

    /** Feeds a white side face, which diffuse light dims, through a lighter. */
    private static void sideFace(IVertexConsumer consumer) {
        VertexFormat format = consumer.getVertexFormat();
        for (int v = 0; v < 4; v++) {
            float x = v == 1 || v == 2 ? 1 : 0, y = v > 1 ? 1 : 0;
            for (int e = 0; e < format.getElementCount(); e++) {
                switch (format.getElement(e).getUsage()) {
                    case POSITION -> consumer.put(e, x, y, 0, 1);
                    case COLOR -> consumer.put(e, 1, 1, 1, 1);
                    case UV -> consumer.put(e, 0, 0, 0, 1);
                    default -> consumer.put(e);
                }
            }
        }
    }

    @Test
    void aPlainBufferTakesNoNames() {
        BufferBuilder buffer = begin(new BufferBuilder(256));
        CaptureBuffer.nameNext(buffer, first);
        quad(buffer, first, 0, 16);
        assertNotSame(first, captured(buffer).get(0).getSprite());
    }

    private static BufferBuilder begin(BufferBuilder buffer) {
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
        return buffer;
    }

    private static List<BakedQuad> captured(BufferBuilder buffer) {
        buffer.finishDrawing();
        return CapturedQuads.of(buffer);
    }

    /** A quad across a sprite from one texel to another. */
    private static void quad(BufferBuilder buffer, TextureAtlasSprite sprite, double from, double to) {
        for (int v = 0; v < 4; v++) {
            boolean right = v == 1 || v == 2, up = v > 1;
            buffer.pos(right ? 1 : 0, up ? 1 : 0, 0)
                    .color(255, 255, 255, 255)
                    .tex(sprite.getInterpolatedU(right ? to : from), sprite.getInterpolatedV(up ? to : from))
                    .lightmap(0, 0)
                    .endVertex();
        }
    }

    private static final class Sprite extends TextureAtlasSprite {

        Sprite(String name, int x) {
            super(name);
            setIconWidth(16);
            setIconHeight(16);
            initSprite(256, 256, x, 0, false);
        }
    }
}
