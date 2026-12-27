package gregtech.client.renderer.look;

import gregtech.api.look.LookTurn;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * A look's baked quads as a machine draws them: with its tint slot, its faces lifted toward a side as a machine lifts
 * an overlay over another, and turned about the block's centre as a multiblock controller turns its drawing. The lift
 * comes first, then the turn; a turned quad faces, culls and is lit by the side it is turned to.
 */
@SideOnly(Side.CLIENT)
final class LookQuads {

    record Key(int part, int tint, @Nullable EnumFacing lift, int steps, LookTurn turn) {}

    private LookQuads() {}

    static List<BakedQuad> transform(
            List<BakedQuad> quads, int tint, @Nullable EnumFacing lift, int steps, LookTurn turn) {
        List<BakedQuad> out = new ArrayList<>(quads.size());
        double distance = lift == null ? 0 : steps * LookSink.LIFT;
        for (BakedQuad quad : quads) {
            VertexFormat format = quad.getFormat();
            int stride = format.getIntegerSize();
            int[] data = quad.getVertexData().clone();
            int normal = format.hasNormal() ? format.getNormalOffset() / 4 : -1;
            for (int v = 0; v < 4; v++) {
                int at = v * stride;
                double x = Float.intBitsToFloat(data[at]),
                        y = Float.intBitsToFloat(data[at + 1]),
                        z = Float.intBitsToFloat(data[at + 2]);
                if (lift != null) {
                    x += distance * lift.getXOffset();
                    y += distance * lift.getYOffset();
                    z += distance * lift.getZOffset();
                }
                if (!turn.isNone()) {
                    double cx = x - 0.5, cy = y - 0.5, cz = z - 0.5;
                    x = turned(turn, 0, cx, cy, cz) + 0.5;
                    y = turned(turn, 1, cx, cy, cz) + 0.5;
                    z = turned(turn, 2, cx, cy, cz) + 0.5;
                    if (normal >= 0) data[at + normal] = turnNormal(turn, data[at + normal]);
                }
                data[at] = Float.floatToRawIntBits((float) x);
                data[at + 1] = Float.floatToRawIntBits((float) y);
                data[at + 2] = Float.floatToRawIntBits((float) z);
            }
            out.add(new BakedQuad(
                    data,
                    tint >= 0 ? tint : quad.getTintIndex(),
                    turn.turn(quad.getFace()),
                    quad.getSprite(),
                    quad.shouldApplyDiffuseLighting(),
                    format));
        }
        return List.copyOf(out);
    }

    private static double turned(LookTurn turn, int row, double x, double y, double z) {
        return turn.at(row, 0) * x + turn.at(row, 1) * y + turn.at(row, 2) * z;
    }

    // A normal packed as three signed bytes and a padding byte, low byte first.
    private static int turnNormal(LookTurn turn, int packed) {
        int x = (byte) packed, y = (byte) (packed >> 8), z = (byte) (packed >> 16);
        int nx = turn.at(0, 0) * x + turn.at(0, 1) * y + turn.at(0, 2) * z;
        int ny = turn.at(1, 0) * x + turn.at(1, 1) * y + turn.at(1, 2) * z;
        int nz = turn.at(2, 0) * x + turn.at(2, 1) * y + turn.at(2, 2) * z;
        return (packed & 0xFF000000) | (nz & 0xFF) << 16 | (ny & 0xFF) << 8 | (nx & 0xFF);
    }
}
