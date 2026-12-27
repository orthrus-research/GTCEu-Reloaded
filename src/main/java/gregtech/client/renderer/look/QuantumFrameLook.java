package gregtech.client.renderer.look;

import dev.orthlib.api.geometry.Bounds3;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.util.EnumFacing;

/**
 * The frame and front glass of a quantum chest or tank, as its storage renderer draws them toward the front: the glass
 * face inset one pixel at the front, and a two-pixel frame slab on each other side with its outer and inner faces,
 * plus, for a front on a side, the faces of the four slabs around the front that face it.
 *
 * @param glass the sprite of the front glass
 * @param hull  the sprite of the frame
 */
public record QuantumFrameLook(String glass, String hull) implements CubeLook {

    private static final double PIXEL = 1 / 16.0;
    private static final Bounds3 GLASS = Bounds3.of(PIXEL, PIXEL, PIXEL, 1 - PIXEL, 1 - PIXEL, 1 - PIXEL);
    private static final Map<EnumFacing, Bounds3> SLABS = new EnumMap<>(EnumFacing.class);

    static {
        double in = 2 * PIXEL;
        SLABS.put(EnumFacing.UP, Bounds3.of(0, 1 - in, 0, 1, 1, 1));
        SLABS.put(EnumFacing.DOWN, Bounds3.of(0, 0, 0, 1, in, 1));
        SLABS.put(EnumFacing.WEST, Bounds3.of(0, 0, 0, in, 1, 1));
        SLABS.put(EnumFacing.EAST, Bounds3.of(1 - in, 0, 0, 1, 1, 1));
        SLABS.put(EnumFacing.SOUTH, Bounds3.of(0, 0, 1 - in, 1, 1, 1));
        SLABS.put(EnumFacing.NORTH, Bounds3.of(0, 0, 0, 1, 1, in));
    }

    @Override
    public void describe(LookState state, LookSink sink) {
        EnumFacing front = state.front();
        sink.boxFace(front, GLASS, glass);
        for (EnumFacing side : SLABS.keySet()) {
            if (side == front) continue;
            sink.boxFace(side, SLABS.get(side), hull);
            sink.boxFace(side.getOpposite(), SLABS.get(side), hull);
        }
        if (front.getAxis() == EnumFacing.Axis.Y) return;
        sink.boxFace(front, SLABS.get(EnumFacing.DOWN), hull);
        sink.boxFace(front, SLABS.get(EnumFacing.UP), hull);
        EnumFacing left = front.rotateYCCW();
        sink.boxFace(front, SLABS.get(left), hull);
        sink.boxFace(front, SLABS.get(left.getOpposite()), hull);
    }
}
