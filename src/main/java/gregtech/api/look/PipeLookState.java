package gregtech.api.look;

import java.util.Arrays;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a placed pipe looks like now, as data: the look of its kind, the sides it joins and blocks, its colours, its
 * frame and whether it has covers. The client makes it from the pipe's tile each time it meshes the pipe, and draws the
 * pipe from it.
 *
 * @param key         the look of the pipe's kind, or {@code null} for a pipe that draws no body of its own
 * @param connections the sides the pipe joins (bits 0-5), those where the pipe it joins is thinner (bits 6-11) and
 *                    those with a cover (bits 12-17), by side index
 * @param blocked     the sides blocked, by side index
 * @param active      whether the pipe draws its active overlay
 * @param colours     the tint colours as {@code 0xRRGGBB}, by tint slot
 * @param frame       the sprite of the frame the pipe stands in, or {@code null} for none
 * @param shown       the sides of the block the game draws, by side index
 * @param covers      whether the pipe has covers to draw
 * @param holder      what draws the covers: the pipe's tile
 */
public record PipeLookState(
        @Nullable LookKey key,
        int connections,
        int blocked,
        boolean active,
        int @NotNull [] colours,
        @Nullable String frame,
        int shown,
        boolean covers,
        @NotNull Object holder) {

    /** The tint slot of a pipe's colour: its paint, or its material's colour. */
    public static final int COLOUR = 0;
    /** The tint slot of a cable's insulation. */
    public static final int INSULATION = 1;
    /** The tint slot of the frame's material colour. */
    public static final int FRAME = 2;
    /** The number of tint slots. */
    public static final int TINTS = 3;

    /** @return whether the game draws a side of the block */
    public boolean shows(int side) {
        return (shown >> side & 1) != 0;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PipeLookState that
                && Objects.equals(key, that.key)
                && connections == that.connections
                && blocked == that.blocked
                && active == that.active
                && Arrays.equals(colours, that.colours)
                && Objects.equals(frame, that.frame)
                && shown == that.shown
                && covers == that.covers
                && holder == that.holder;
    }

    @Override
    public int hashCode() {
        return Objects.hash(key, connections, blocked, active, Arrays.hashCode(colours), frame, shown, covers) * 31
                + System.identityHashCode(holder);
    }

    @Override
    public @NotNull String toString() {
        return "PipeLookState[" + key + ", connections=" + Integer.toHexString(connections) + ", blocked="
                + Integer.toHexString(blocked) + (active ? ", active" : "") + ", colours="
                + Arrays.toString(colours) + (frame == null ? "" : ", frame=" + frame) + (covers ? ", covers" : "")
                + "]";
    }

    /** Collects what a pipe's kind says of its look. */
    public static final class Look {

        @Nullable
        private LookKey key;

        private boolean active;
        private final int[] colours = {0xFFFFFF, 0xFFFFFF, 0xFFFFFF};

        /** Forgets all that was set, so the same object can collect another look. */
        public @NotNull Look reset() {
            key = null;
            active = false;
            Arrays.fill(colours, 0xFFFFFF);
            return this;
        }

        /** @return the look of the pipe's kind as set, or {@code null} for none */
        public @Nullable LookKey key() {
            return key;
        }

        /** @return the colour set for a tint slot, as {@code 0xRRGGBB}; white for a slot never set */
        public int colour(int slot) {
            return colours[slot];
        }

        /** Sets the look of the pipe's kind. */
        public @NotNull Look key(@NotNull LookKey key) {
            this.key = key;
            return this;
        }

        /** Sets whether the pipe draws its active overlay. */
        public @NotNull Look active(boolean active) {
            this.active = active;
            return this;
        }

        /** Sets the colour of a tint slot, as {@code 0xRRGGBB}. */
        public @NotNull Look colour(int slot, int rgb) {
            colours[slot] = rgb & 0xFFFFFF;
            return this;
        }

        /** Makes the pipe's look with what the pipe's tile says of the rest. */
        public @NotNull PipeLookState build(
                int connections,
                int blocked,
                @Nullable String frame,
                int frameColour,
                int shown,
                boolean covers,
                @NotNull Object holder) {
            int[] tints = colours.clone();
            tints[FRAME] = frameColour & 0xFFFFFF;
            return new PipeLookState(key, connections, blocked, active, tints, frame, shown, covers, holder);
        }
    }
}
