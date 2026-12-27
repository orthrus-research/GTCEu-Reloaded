package gregtech.client.renderer.look;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.EnumFacing;

/**
 * The state a cube look is described for: the side its renderer is drawn toward, and whether the machine is active
 * and working-enabled. These are three of the five fields of a machine's block word (R-207); kind picks the look and
 * paint is a tint, so neither is part of the state.
 *
 * @param front          the side drawn toward: a machine's front facing, or the one face a single-face renderer draws
 * @param active         whether the machine is active
 * @param workingEnabled whether the machine's work is enabled
 */
public record LookState(EnumFacing front, boolean active, boolean workingEnabled) {

    /** Every state, by side in the game's index order, then inactive before active, then paused before working. */
    public static final List<LookState> ALL = all();

    /** The state a renderer is drawn in when it is not asked for one: inactive and paused. */
    public static LookState of(EnumFacing front) {
        return ALL.get(front.getIndex() * 4);
    }

    /** This state's position in {@link #ALL}. */
    public int index() {
        return front.getIndex() * 4 + (active ? 2 : 0) + (workingEnabled ? 1 : 0);
    }

    @Override
    public String toString() {
        return front.getName() + (active ? ",active" : "") + (workingEnabled ? ",working" : "");
    }

    private static List<LookState> all() {
        List<LookState> states = new ArrayList<>(24);
        for (EnumFacing front : EnumFacing.VALUES) {
            states.add(new LookState(front, false, false));
            states.add(new LookState(front, false, true));
            states.add(new LookState(front, true, false));
            states.add(new LookState(front, true, true));
        }
        return List.copyOf(states);
    }
}
