package gregtech.client.renderer;

import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;

/**
 * Quads a renderer drew into a buffer, taken out as baked quads: how geometry still drawn through a renderer, rather
 * than described as data, joins a baked model. The buffer holds quads in the game's {@code BLOCK} format.
 */
@SideOnly(Side.CLIENT)
public final class CapturedQuads {

    private CapturedQuads() {}

    /**
     * The buffer's quads, each naming a sprite that spans its own texture coordinates, so that the game's breaking
     * overlay, which maps a quad's coordinates through its sprite, covers each quad once. A quad that shows the whole
     * of a sprite its drawing named ({@link CaptureBuffer}) names that one, which spans the same.
     *
     * @param buffer a finished buffer of quads in the {@code BLOCK} format
     */
    public static List<BakedQuad> of(BufferBuilder buffer) {
        return of(buffer, null);
    }

    /**
     * @param buffer a finished buffer of quads in the {@code BLOCK} format
     * @param sprite the sprite the quads name, for the breaking overlay and particles, or {@code null} for a sprite
     *               spanning each quad's own texture coordinates
     * @return the buffer's quads in the order drawn, each facing the way its first three corners turn
     */
    public static List<BakedQuad> of(BufferBuilder buffer, TextureAtlasSprite sprite) {
        VertexFormat format = buffer.getVertexFormat();
        if (buffer.getDrawMode() != GL11.GL_QUADS || !DefaultVertexFormats.BLOCK.equals(format)) {
            throw new IllegalArgumentException("Only quads in the BLOCK format are captured");
        }
        int stride = format.getIntegerSize();
        int quads = buffer.getVertexCount() / 4;
        IntBuffer ints = buffer.getByteBuffer().asIntBuffer();
        List<BakedQuad> captured = new ArrayList<>(quads);
        for (int q = 0; q < quads; q++) {
            int[] data = new int[stride * 4];
            ints.get(q * stride * 4, data);
            TextureAtlasSprite named = sprite != null
                    ? sprite
                    : Span.of(data, stride, format.getUvOffsetById(0) / 4, CaptureBuffer.named(buffer, q));
            captured.add(new BakedQuad(data, -1, facing(data, stride), named, true, DefaultVertexFormats.BLOCK));
        }
        return captured;
    }

    /**
     * @param buffer a finished buffer of quads in the {@code ITEM} format
     * @return the buffer's quads in the order drawn, all naming one sprite that spans the atlas and counts as animated,
     *         as what was drawn afresh may differ the next time
     */
    public static List<BakedQuad> items(BufferBuilder buffer) {
        VertexFormat format = buffer.getVertexFormat();
        if (buffer.getDrawMode() != GL11.GL_QUADS || !DefaultVertexFormats.ITEM.equals(format)) {
            throw new IllegalArgumentException("Only quads in the ITEM format are taken as item quads");
        }
        int stride = format.getIntegerSize();
        int quads = buffer.getVertexCount() / 4;
        IntBuffer ints = buffer.getByteBuffer().asIntBuffer();
        List<BakedQuad> captured = new ArrayList<>(quads);
        for (int q = 0; q < quads; q++) {
            int[] data = new int[stride * 4];
            ints.get(q * stride * 4, data);
            captured.add(new BakedQuad(data, -1, facing(data, stride), Atlas.INSTANCE, true, format));
        }
        return captured;
    }

    /** The way the first three corners turn, worked out without allocating: live item drawing asks on every draw. */
    private static EnumFacing facing(int[] data, int stride) {
        float x = Float.intBitsToFloat(data[0]), y = Float.intBitsToFloat(data[1]), z = Float.intBitsToFloat(data[2]);
        float ax = Float.intBitsToFloat(data[stride]) - x;
        float ay = Float.intBitsToFloat(data[stride + 1]) - y;
        float az = Float.intBitsToFloat(data[stride + 2]) - z;
        float bx = Float.intBitsToFloat(data[2 * stride]) - x;
        float by = Float.intBitsToFloat(data[2 * stride + 1]) - y;
        float bz = Float.intBitsToFloat(data[2 * stride + 2]) - z;
        float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
        // EnumFacing.getFacingFromVector, which copies the array of faces on every call
        EnumFacing facing = EnumFacing.NORTH;
        float most = Float.MIN_VALUE;
        for (EnumFacing side : EnumFacing.VALUES) {
            float along = nx * side.getXOffset() + ny * side.getYOffset() + nz * side.getZOffset();
            if (along > most) {
                most = along;
                facing = side;
            }
        }
        return facing;
    }

    /**
     * The stand-in for the sprites of a drawing, spanning the whole atlas. It reports two frames, so that a list that
     * keeps the pictures of still items, as HEI's buffered ingredient list does, draws these each frame.
     */
    private static final class Atlas extends TextureAtlasSprite {

        private static final Atlas INSTANCE = new Atlas();

        private Atlas() {
            super("gregtech:item_drawing");
            setIconWidth(1);
            setIconHeight(1);
            initSprite(1, 1, 0, 0, false);
        }

        @Override
        public int getFrameCount() {
            return 2;
        }
    }

    /** A sprite standing for the part of the atlas one quad's texture coordinates span. */
    private static final class Span extends TextureAtlasSprite {

        // Fine enough that the span's bounds are the quad's own to within a float's precision.
        private static final int UNITS = 1 << 22;
        // How far, in parts of a sprite, a quad may stop short of the sprite's edge and still show all of it.
        private static final float EDGE = 0.01F;

        private Span() {
            super("gregtech:captured");
        }

        /** The named sprite if the quad shows all of it, and otherwise a span of its own. */
        static TextureAtlasSprite of(int[] data, int stride, int uv, @Nullable TextureAtlasSprite shown) {
            float minU = Float.MAX_VALUE, minV = Float.MAX_VALUE, maxU = -Float.MAX_VALUE, maxV = -Float.MAX_VALUE;
            for (int v = 0; v < 4; v++) {
                float u = Float.intBitsToFloat(data[v * stride + uv]);
                float w = Float.intBitsToFloat(data[v * stride + uv + 1]);
                minU = Math.min(minU, u);
                maxU = Math.max(maxU, u);
                minV = Math.min(minV, w);
                maxV = Math.max(maxV, w);
            }
            if (shown != null
                    && near(minU, maxU, shown.getMinU(), shown.getMaxU())
                    && near(minV, maxV, shown.getMinV(), shown.getMaxV())) {
                return shown;
            }
            Span span = new Span();
            int x = Math.round(minU * UNITS), y = Math.round(minV * UNITS);
            span.setIconWidth(Math.max(1, Math.round(maxU * UNITS) - x));
            span.setIconHeight(Math.max(1, Math.round(maxV * UNITS) - y));
            span.initSprite(UNITS, UNITS, x, y, false);
            return span;
        }

        private static boolean near(float min, float max, float from, float to) {
            float edge = (to - from) * EDGE;
            return Math.abs(min - from) <= edge && Math.abs(max - to) <= edge;
        }
    }
}
