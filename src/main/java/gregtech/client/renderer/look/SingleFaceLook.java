package gregtech.client.renderer.look;

import org.jetbrains.annotations.Nullable;

/**
 * One sprite on the side drawn toward, with an optional emissive sprite over it: the look of a simple overlay or a
 * simple cube.
 *
 * @param sprite   the sprite
 * @param emissive the emissive sprite, or {@code null}
 */
public record SingleFaceLook(String sprite, @Nullable String emissive) implements CubeLook {

    @Override
    public void describe(LookState state, LookSink sink) {
        sink.face(state.front(), sprite, 0, 0);
        if (emissive != null) {
            sink.emissiveFace(state.front(), emissive, 0, 0, false);
        }
    }
}
