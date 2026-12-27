package gregtech.client.renderer.look;

import java.util.List;
import net.minecraft.util.EnumFacing;

/**
 * Six sprites placed by the front: front, back, right, left, top and bottom, each with an optional emissive sprite:
 * the look of a simple oriented cube. With a vertical front, left is north and top is west.
 *
 * @param sprites  the front, back, right, left, top and bottom sprites
 * @param emissive the same faces' emissive sprites, each {@code null} where there is none
 */
public record OrientedCubeLook(List<String> sprites, List<String> emissive) implements CubeLook {

    @Override
    public void describe(LookState state, LookSink sink) {
        EnumFacing front = state.front();
        boolean vertical = front.getAxis() == EnumFacing.Axis.Y;
        EnumFacing left = vertical ? EnumFacing.NORTH : front.rotateYCCW();
        EnumFacing up = vertical ? EnumFacing.WEST : EnumFacing.UP;
        EnumFacing[] sides = {front, front.getOpposite(), left.getOpposite(), left, up, up.getOpposite()};
        int[] order = {0, 1, 3, 2, 4, 5};
        for (int i : order) {
            sink.face(sides[i], sprites.get(i), 0, 0);
            String glow = emissive.get(i);
            if (glow != null) {
                sink.emissiveFace(sides[i], glow, 0, 0, false);
            }
        }
    }
}
