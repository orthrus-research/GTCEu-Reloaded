package gregtech.client.renderer.look;

import java.util.List;
import net.minecraft.util.EnumFacing;

/**
 * A sprite for the top, one for the bottom and one for the four sides, each with an optional emissive sprite: the look
 * of a simple sided cube, such as a machine casing. Only the side drawn toward is drawn.
 *
 * @param sprites  the top, bottom and side sprites
 * @param emissive the top, bottom and side emissive sprites, each {@code null} where there is none
 */
public record SidedFaceLook(List<String> sprites, List<String> emissive) implements CubeLook {

    /** The index in the lists of the sprite a side takes: top, bottom or side. */
    public static int slot(EnumFacing side) {
        return side == EnumFacing.UP ? 0 : side == EnumFacing.DOWN ? 1 : 2;
    }

    @Override
    public void describe(LookState state, LookSink sink) {
        int slot = slot(state.front());
        sink.face(state.front(), sprites.get(slot), 0, 0);
        String glow = emissive.get(slot);
        if (glow != null) {
            sink.emissiveFace(state.front(), glow, 0, 0, false);
        }
    }
}
