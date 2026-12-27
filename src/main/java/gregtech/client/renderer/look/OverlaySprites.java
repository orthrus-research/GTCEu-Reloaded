package gregtech.client.renderer.look;

import org.jetbrains.annotations.Nullable;

/**
 * The sprites of one face of an oriented overlay, by the machine's state, each with an optional emissive sprite.
 *
 * @param normal          drawn while the machine is not active, and while it is paused with no paused sprite
 * @param active          drawn while it is active and working
 * @param paused          drawn while it is active and not working, or {@code null} to draw the normal sprite
 * @param normalEmissive  the emissive sprite over the normal one, or {@code null}
 * @param activeEmissive  the emissive sprite over the active one, or {@code null}
 * @param pausedEmissive  the emissive sprite over the paused one, or {@code null} to take the normal one's
 */
public record OverlaySprites(
        String normal,
        String active,
        @Nullable String paused,
        @Nullable String normalEmissive,
        @Nullable String activeEmissive,
        @Nullable String pausedEmissive) {

    /** The sprite drawn in a state. */
    public String sprite(boolean isActive, boolean workingEnabled) {
        if (isActive) {
            if (workingEnabled) return active;
            if (paused != null) return paused;
        }
        return normal;
    }

    /** The emissive sprite drawn in a state, or {@code null} for none. */
    public @Nullable String emissive(boolean isActive, boolean workingEnabled) {
        if (isActive) {
            if (workingEnabled) return activeEmissive;
            if (pausedEmissive != null) return pausedEmissive;
        }
        return normalEmissive;
    }
}
