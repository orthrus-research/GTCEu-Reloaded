package gregtech.api.block.hit;

import java.util.Arrays;
import java.util.function.DoubleFunction;
import org.jetbrains.annotations.NotNull;

/**
 * Shapes made once for each thickness, such as a pipe's middle and arms or a cover's plates, and given again for that
 * thickness. The shapes are a function of the thickness alone, so a set kept here is never out of date. A game has
 * few thicknesses, so they are found by looking through them in turn.
 */
public final class ByThickness {

    private record Entry(long thickness, HitShape[] shapes) {}

    private final DoubleFunction<HitShape[]> make;
    private volatile Entry[] entries = new Entry[0];

    /** Shapes that {@code make} writes for a thickness, in an order its callers know. */
    public ByThickness(@NotNull DoubleFunction<HitShape[]> make) {
        this.make = make;
    }

    /** The shapes of {@code thickness}, made the first time it is asked for. The array is shared: do not change it. */
    public @NotNull HitShape[] get(double thickness) {
        long bits = Double.doubleToLongBits(thickness);
        for (Entry entry : entries) {
            if (entry.thickness == bits) return entry.shapes;
        }
        synchronized (this) {
            Entry[] known = entries;
            for (Entry entry : known) {
                if (entry.thickness == bits) return entry.shapes;
            }
            HitShape[] shapes = make.apply(thickness);
            Entry[] grown = Arrays.copyOf(known, known.length + 1);
            grown[known.length] = new Entry(bits, shapes);
            entries = grown;
            return shapes;
        }
    }
}
