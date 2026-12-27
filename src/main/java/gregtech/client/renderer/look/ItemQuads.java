package gregtech.client.renderer.look;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;

/**
 * A look's block quads rewritten as item quads, the item counterpart of {@link LookQuads}: the {@code ITEM} format, with
 * a normal in place of the light, a tint slot's colour written into the vertices and no tint index left, so that no
 * item colour is asked for them, and each face's corners starting where the drawing of items started them. The glass of
 * a quantum chest blends in the order of the corners as of the quads.
 */
@SideOnly(Side.CLIENT)
final class ItemQuads {

    private ItemQuads() {}

    /**
     * @param quad    a quad of a whole block face or of a box's face, in the {@code BLOCK} format
     * @param colours the colours of the tint slots as {@code 0xRRGGBB}
     */
    static @NotNull BakedQuad item(@NotNull BakedQuad quad, int @NotNull [] colours) {
        VertexFormat from = quad.getFormat();
        VertexFormat to = DefaultVertexFormats.ITEM;
        int stride = from.getIntegerSize();
        int[] data = quad.getVertexData();
        float[][] at = new float[4][3];
        for (int v = 0; v < 4; v++) {
            for (int axis = 0; axis < 3; axis++) {
                at[v][axis] = Float.intBitsToFloat(data[v * stride + axis]);
            }
        }
        // the diagonals' cross product points out of a quad wound counterclockwise
        float ax = at[2][0] - at[0][0], ay = at[2][1] - at[0][1], az = at[2][2] - at[0][2];
        float bx = at[3][0] - at[1][0], by = at[3][1] - at[1][1], bz = at[3][2] - at[1][2];
        float x = ay * bz - az * by, y = az * bx - ax * bz, z = ax * by - ay * bx;
        float length = (float) Math.sqrt(x * x + y * y + z * z);
        int normal = packed(x / length) | packed(y / length) << 8 | packed(z / length) << 16;
        EnumFacing facing = EnumFacing.getFacingFromVector(x, y, z);
        int uv = from.getUvOffsetById(0) / 4;
        int first = first(at, facing);
        // the drawing of items turned a top or bottom overlay with the machine's front, and its corners with it: the
        // face then starts at the corner opposite, which holds the texture's greatest u, the least on a bottom face
        int opposite = (first + 2) % 4;
        float u = Float.intBitsToFloat(data[first * stride + uv]);
        float across = Float.intBitsToFloat(data[opposite * stride + uv]);
        if (facing == EnumFacing.DOWN ? across < u : across > u) first = opposite;

        int toStride = to.getIntegerSize();
        int[] out = new int[toStride * 4];
        for (int v = 0; v < 4; v++) {
            int source = (first + v) % 4 * stride;
            int target = v * toStride;
            System.arraycopy(data, source, out, target, 3);
            int colour = data[source + from.getColorOffset() / 4];
            out[target + to.getColorOffset() / 4] =
                    quad.hasTintIndex() ? tinted(colour, colours[quad.getTintIndex()]) : colour;
            System.arraycopy(data, source + uv, out, target + to.getUvOffsetById(0) / 4, 2);
            out[target + to.getNormalOffset() / 4] = normal;
        }
        return new BakedQuad(out, -1, facing, quad.getSprite(), true, to);
    }

    /** The corner an unturned face starts with: the least of these, over the face's four corners. */
    private static int first(float[][] at, EnumFacing facing) {
        int first = 0;
        float least = Float.MAX_VALUE;
        for (int v = 0; v < 4; v++) {
            float x = at[v][0], y = at[v][1], z = at[v][2];
            float corner = switch (facing) {
                case DOWN -> x - z;
                case UP -> -x - z;
                case NORTH -> x + y;
                case SOUTH -> -x + y;
                case WEST -> y - z;
                case EAST -> y + z;
            };
            if (corner < least) {
                least = corner;
                first = v;
            }
        }
        return first;
    }

    /** A vertex colour, red in its low byte, multiplied by {@code 0xRRGGBB} as the game multiplies a tint. */
    private static int tinted(int colour, int rgb) {
        return colour & 0xFF000000
                | ((colour >> 16 & 0xFF) * (rgb & 0xFF) / 255) << 16
                | ((colour >> 8 & 0xFF) * (rgb >> 8 & 0xFF) / 255) << 8
                | (colour & 0xFF) * (rgb >> 16 & 0xFF) / 255;
    }

    private static int packed(float component) {
        return (int) (component * 127) & 0xFF;
    }
}
