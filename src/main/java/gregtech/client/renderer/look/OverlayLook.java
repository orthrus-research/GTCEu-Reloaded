package gregtech.client.renderer.look;

import gregtech.client.renderer.texture.cube.OrientedOverlayRenderer.OverlayFace;
import java.util.Map;
import net.minecraft.util.EnumFacing;

/**
 * An overlay drawn on each side by where that side stands to the front (front, back, top, bottom or side), lifted one
 * step over the casing and changing with the machine's state: the look of an oriented overlay. The top and bottom
 * turn with a horizontal front; an aligned overlay also turns its sides with a vertical front, and its sides with
 * the front at their left, so that the picture keeps its direction.
 *
 * @param faces   the sprites of each face that has an overlay
 * @param aligned whether the sides turn as well as the top and bottom
 */
public record OverlayLook(Map<OverlayFace, OverlaySprites> faces, boolean aligned) implements CubeLook {

    @Override
    public void describe(LookState state, LookSink sink) {
        for (EnumFacing side : EnumFacing.VALUES) {
            OverlaySprites sprites = faces.get(OverlayFace.bySide(side, state.front()));
            if (sprites == null) continue;
            int turns = turns(side, state.front());
            sink.face(side, sprites.sprite(state.active(), state.workingEnabled()), 1, turns);
            String emissive = sprites.emissive(state.active(), state.workingEnabled());
            if (emissive != null) {
                sink.emissiveFace(side, emissive, 1, turns, false);
            }
        }
    }

    /** The quarter turns of a side's overlay in its plane, right-handed about the positive axis of the side. */
    int turns(EnumFacing side, EnumFacing front) {
        if (side.getAxis() == EnumFacing.Axis.Y) {
            return switch (front) {
                case NORTH -> 2;
                case EAST -> 1;
                case WEST -> -1;
                default -> 0;
            };
        }
        if (!aligned) return 0;
        return switch (side) {
            case EAST -> front == EnumFacing.NORTH ? 2 : front == EnumFacing.UP ? -1 : front == EnumFacing.DOWN ? 1 : 0;
            case WEST -> front == EnumFacing.SOUTH ? 2 : front == EnumFacing.UP ? 1 : front == EnumFacing.DOWN ? -1 : 0;
            case NORTH -> front == EnumFacing.WEST ? 2 : front == EnumFacing.UP ? 1 : front == EnumFacing.DOWN ? -1 : 0;
            case SOUTH -> front == EnumFacing.EAST ? 2 : front == EnumFacing.UP ? -1 : front == EnumFacing.DOWN ? 1 : 0;
            default -> 0;
        };
    }
}
