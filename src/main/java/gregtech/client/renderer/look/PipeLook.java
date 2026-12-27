package gregtech.client.renderer.look;

import gregtech.api.look.PipeLookState;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * What a kind of pipe draws on its faces, as data: the layers of its open face and of its side, each a sprite and a
 * tint slot, the layers of an open face where it has no connection at all if they differ, and the sprite of its
 * emissive overlay while active if it has one. With a thickness it gives every part a pipe of that kind can draw
 * ({@link PipeParts}). It names sprites by id and holds no game object, so it is described and checked without a
 * client.
 *
 * @param open      the open face's layers, in the order drawn
 * @param side      the side's layers, in the order drawn
 * @param isolated  the open face's layers where the pipe has no connection, or {@code null} for {@code open}
 * @param emissive  the emissive overlay of the side while active, or {@code null} for none
 * @param thickness the pipe's thickness, as its type gives it
 */
public record PipeLook(
        List<Layer> open,
        List<Layer> side,
        @Nullable List<Layer> isolated,
        @Nullable String emissive,
        float thickness) {

    /** The tint slot of a pipe's colour: its paint, or its material's colour. */
    public static final int COLOUR = PipeLookState.COLOUR;
    /** The tint slot of a cable's insulation. */
    public static final int INSULATION = PipeLookState.INSULATION;
    /** The tint slot of a frame's material colour. */
    public static final int FRAME = PipeLookState.FRAME;

    public PipeLook {
        open = List.copyOf(open);
        side = List.copyOf(side);
        isolated = isolated == null ? null : List.copyOf(isolated);
    }

    /**
     * One layer of a face.
     *
     * @param sprite the sprite, as a namespaced id
     * @param tint   the tint slot, or -1 for none
     */
    public record Layer(String sprite, int tint) {}

    public static Layer layer(String sprite, int tint) {
        return new Layer(sprite, tint);
    }
}
