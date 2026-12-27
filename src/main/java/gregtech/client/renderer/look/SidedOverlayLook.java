package gregtech.client.renderer.look;

import gregtech.client.renderer.texture.cube.OrientedOverlayRenderer.OverlayFace;
import java.util.Map;
import net.minecraft.util.EnumFacing;

/**
 * A sprite on each side by where that side stands to the front, with optional emissive sprites, not lifted and not
 * turned: the look of a sided cube. A firebox glows only on its back and sides, and keeps its glow where emissive
 * textures are off.
 *
 * @param sprites  the sprite of each face that has one
 * @param emissive the emissive sprite of each face that has one
 * @param firebox  whether this is a firebox
 */
public record SidedOverlayLook(Map<OverlayFace, String> sprites, Map<OverlayFace, String> emissive, boolean firebox)
        implements CubeLook {

    @Override
    public void describe(LookState state, LookSink sink) {
        EnumFacing front = state.front();
        for (EnumFacing side : EnumFacing.VALUES) {
            OverlayFace face = OverlayFace.bySide(side, front);
            String sprite = sprites.get(face);
            if (sprite == null) continue;
            sink.face(side, sprite, 0, 0);
            String glow = emissive.get(face);
            if (glow == null) continue;
            if (!firebox) {
                sink.emissiveFace(side, glow, 0, 0, false);
            } else if (side != front && side.getAxis() != EnumFacing.Axis.Y) {
                sink.emissiveFace(side, glow, 0, 0, true);
            }
        }
    }
}
