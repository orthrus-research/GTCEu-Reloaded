package gregtech.api.metatileentity.multiblock;

import org.jetbrains.annotations.Nullable;

/**
 * Follows a machine on the server, tick by tick, to tell what it does. Nothing of it is saved: after a load it starts
 * from the machine's saved progress.
 */
final class MultimeshObserver {

    /**
     * The ticks in a row in which paused work has to advance to be taken as running again, so that a machine that is
     * short of energy, and so advances now and then, stays paused.
     */
    static final int RESUMED = 10;

    private @Nullable MultimeshStatus last;
    private long at;
    private int recipes;
    private int advancing;

    /** @return what was told last, or {@code null} before anything was */
    @Nullable
    MultimeshStatus last() {
        return last;
    }

    /** Forgets the machine, which has been formed anew. */
    void forget() {
        last = null;
        advancing = 0;
    }

    /**
     * @param tick      the machine's tick, in which it is asked any number of times
     * @param recipes   how many recipes have begun since the machine was loaded
     * @param suspended whether its owner has suspended it
     * @param held      whether it is known to be held up, whatever its progress says
     */
    MultimeshStatus recipe(long tick, int progress, int duration, int recipes, boolean suspended, boolean held) {
        if (last != null && tick == at && suspended == last.suspended()) return last;
        MultimeshState state;
        if (progress <= 0) {
            // also while suspended: the work it was suspended in is gone, as with a machine that was broken
            state = MultimeshState.IDLE;
        } else if (suspended && last != null) {
            state = last.state();
        } else if (last == null) {
            state = held ? MultimeshState.PAUSED : MultimeshState.ACTIVE;
        } else if (held || recipes == this.recipes && progress <= last.progress()) {
            state = MultimeshState.PAUSED;
            advancing = 0;
        } else if (last.state() == MultimeshState.PAUSED && !last.suspended() && ++advancing < RESUMED) {
            state = MultimeshState.PAUSED;
        } else {
            state = MultimeshState.ACTIVE;
        }
        if (state != MultimeshState.PAUSED) advancing = 0;
        at = tick;
        this.recipes = recipes;
        int shown = Math.max(progress, 0);
        return last = new MultimeshStatus(state, suspended, shown, shown == 0 ? 0 : duration);
    }

    /** For a machine that only runs or does not. */
    MultimeshStatus running(boolean active, boolean suspended) {
        MultimeshState state = suspended && last != null
                ? last.state()
                : active && !suspended ? MultimeshState.ACTIVE : MultimeshState.IDLE;
        return last = new MultimeshStatus(state, suspended, 0, 0);
    }
}
