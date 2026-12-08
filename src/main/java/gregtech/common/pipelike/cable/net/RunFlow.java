package gregtech.common.pipelike.cable.net;

/**
 * What crossed a run of cables, kept once for all of them. Every packet that crosses a run crosses each of its cables,
 * so they all carried the same amperes; the voltage a packet had at one cable is the voltage it entered the run with
 * less the loss of the cables before it, which depends on which end it came in by. So the run keeps one tally for each
 * way, of the voltages packets entered with, and what any one cable would have counted for itself is worked out from
 * the cable's place when it is asked for.
 *
 * <p>This holds while the cables only carry. A packet that would take the amperes of the tick past the rating heats
 * every cable it crosses, each for itself, so such a packet is counted cable by cable instead; see {@link #takes}.
 */
public final class RunFlow {

    final int length;
    final long loss;
    final long maxAmperage;

    private final FlowTally forwards = new FlowTally();
    private final FlowTally backwards = new FlowTally();

    /** The most amperes any cable of the run has counted for itself in the tick {@link #ownTick}. */
    private long ownMost;

    private long ownTick = Long.MIN_VALUE;

    RunFlow(int length, long loss, long maxAmperage) {
        this.length = length;
        this.loss = loss;
        this.maxAmperage = maxAmperage;
    }

    /** Notes that a cable of the run has counted {@code amperes} for itself in the tick {@code now}, all told. */
    public void memberTallied(long now, long amperes) {
        if (ownTick != now) {
            ownTick = now;
            ownMost = amperes;
        } else if (amperes > ownMost) {
            ownMost = amperes;
        }
    }

    /** The amperes that crossed the run in the tick {@code now} so far, not counting what cables counted themselves. */
    public long amperesAt(long now) {
        return forwards.amperesAt(now) + backwards.amperesAt(now);
    }

    /**
     * Whether {@code amperes} more can cross in the tick {@code now} with no cable of the run going over its rating,
     * so that crossing is only counting.
     */
    boolean takes(long now, long amperes) {
        long own = ownTick == now ? ownMost : 0;
        return amperesAt(now) + amperes + own <= maxAmperage;
    }

    /** Counts a packet that entered the run with {@code voltage}, by its first end if {@code along}. */
    void cross(long now, long amperes, long voltage, boolean along) {
        FlowTally way = along ? forwards : backwards;
        way.add(now, amperes, voltage, 1);
        way.peak(now, voltage);
    }

    /** What a packet that entered by the first end, or by the last, has lost when it has crossed the cable at a place. */
    private long drop(int place, boolean along) {
        return loss * (along ? place + 1 : length - place);
    }

    /** The amperes that crossed the run in the second up to {@code now}. */
    public long amperes(long now) {
        return forwards.amperes(now) + backwards.amperes(now);
    }

    /** The voltages packets had at the cable at {@code place}, added up over the second up to {@code now}. */
    public long volts(long now, int place) {
        return forwards.volts(now)
                - forwards.packets(now) * drop(place, true)
                + backwards.volts(now)
                - backwards.packets(now) * drop(place, false);
    }

    /** The highest voltage a packet had at the cable at {@code place} in the tick {@code now}; 0 if none crossed. */
    public long peak(long now, int place) {
        long peak = 0;
        if (forwards.hasPeak(now)) peak = Math.max(peak, forwards.peak() - drop(place, true));
        if (backwards.hasPeak(now)) peak = Math.max(peak, backwards.peak() - drop(place, false));
        return peak;
    }

    boolean idle(long now) {
        return forwards.idle(now) && backwards.idle(now);
    }

    /** Adds to a cable's own tally what the run kept for the cable at {@code place}. */
    void handTo(FlowTally own, int place, long now) {
        forwards.handTo(own, drop(place, true), now);
        backwards.handTo(own, drop(place, false), now);
    }
}
