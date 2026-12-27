package gregtech.client.renderer.look;

import java.util.Map;
import java.util.Set;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * What gives a part its fraction.
 *
 * @param ticks the period of a clock, the times of a progress or the travel of a pose, and 0 for a value
 * @param phase  where in its period a clock starts, in 1/1024, and 0 for the others
 * @param offset how much farther on each copy of a clock is, in 1/1024, and 0 for the others
 * @param in    the states a clock runs in, or {@code null} for the others
 * @param at    the fraction of each state of a pose, in 1/1024, or {@code null} for the others
 * @param name  the name of a value, or {@code null} for the others
 */
@SideOnly(Side.CLIENT)
record MultimeshDriver(
        Kind kind,
        int ticks,
        int phase,
        int offset,
        @Nullable Set<MultimeshCondition.State> in,
        @Nullable Map<MultimeshCondition.State, Integer> at,
        @Nullable String name) {

    enum Kind {
        CLOCK,
        PROGRESS,
        POSE,
        VALUE
    }
}
