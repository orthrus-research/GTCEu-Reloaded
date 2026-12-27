package gregtech.client.renderer.look;

import dev.orthlib.api.geometry.Bounds3;
import net.minecraft.util.EnumFacing;

/**
 * The lava a working primitive blast furnace shows: the top face of a whole block in the block behind the furnace,
 * set 0.3 down, glowing and never culled, as the furnace draws it toward its front.
 *
 * @param sprite the lava's sprite
 */
public record LavaLook(String sprite) implements CubeLook {

    private static final Bounds3 FULL = Bounds3.of(0, 0, 0, 1, 1, 1);

    @Override
    public void describe(LookState state, LookSink sink) {
        EnumFacing back = state.front().getOpposite();
        sink.glowingBoxFace(EnumFacing.UP, FULL, sprite, back.getXOffset(), -0.3, back.getZOffset());
    }
}
