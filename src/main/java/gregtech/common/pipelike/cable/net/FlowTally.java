package gregtech.common.pipelike.cable.net;

import java.util.Arrays;

/**
 * What crossed a cable, tick by tick, for the last second: the amperes, the voltages of the packets added up, how many
 * packets there were, and the highest voltage of the tick. Each tick is kept under its own number, so what a tally
 * answers for a tick depends only on what was added, never on when the tally was last asked.
 */
public final class FlowTally {

    /** How many ticks a tally reaches back, the tick it is asked in included. */
    public static final int TICKS = 20;

    private final long[] tick = new long[TICKS];
    private final long[] amperes = new long[TICKS];
    private final long[] volts = new long[TICKS];
    private final long[] packets = new long[TICKS];
    private long latest = Long.MIN_VALUE;
    private long peakTick = Long.MIN_VALUE;
    private long peak;

    public FlowTally() {
        Arrays.fill(tick, Long.MIN_VALUE);
    }

    private static int slot(long ofTick) {
        return (int) Math.floorMod(ofTick, (long) TICKS);
    }

    private boolean counts(int slot, long now) {
        long at = tick[slot];
        return at <= now && at > now - TICKS;
    }

    /** Adds to what crossed in the tick {@code ofTick}. */
    public void add(long ofTick, long addAmperes, long addVolts, long addPackets) {
        int slot = slot(ofTick);
        if (tick[slot] != ofTick) {
            tick[slot] = ofTick;
            amperes[slot] = 0;
            volts[slot] = 0;
            packets[slot] = 0;
        }
        amperes[slot] += addAmperes;
        volts[slot] += addVolts;
        packets[slot] += addPackets;
        if (ofTick > latest) latest = ofTick;
    }

    /** Notes a packet's voltage in the tick {@code now}, of which the highest is kept. */
    public void peak(long now, long voltage) {
        if (peakTick != now) {
            peakTick = now;
            peak = voltage;
        } else if (voltage > peak) {
            peak = voltage;
        }
    }

    /** Whether a packet's voltage was noted in the tick {@code now}. */
    public boolean hasPeak(long now) {
        return peakTick == now;
    }

    /** The highest voltage noted in the tick {@code now}; only where {@link #hasPeak}. */
    public long peak() {
        return peak;
    }

    /** The amperes of the tick {@code now} so far. */
    public long amperesAt(long now) {
        int slot = slot(now);
        return tick[slot] == now ? amperes[slot] : 0;
    }

    /** Whether nothing was added in the second up to {@code now}. */
    public boolean idle(long now) {
        return latest <= now - TICKS || latest > now;
    }

    public long amperes(long now) {
        long sum = 0;
        for (int slot = 0; slot < TICKS; slot++) if (counts(slot, now)) sum += amperes[slot];
        return sum;
    }

    public long volts(long now) {
        long sum = 0;
        for (int slot = 0; slot < TICKS; slot++) if (counts(slot, now)) sum += volts[slot];
        return sum;
    }

    public long packets(long now) {
        long sum = 0;
        for (int slot = 0; slot < TICKS; slot++) if (counts(slot, now)) sum += packets[slot];
        return sum;
    }

    /**
     * Adds to {@code other}, tick for tick, what this tally has of the second up to {@code now}, each packet's
     * voltage lessened by {@code drop}.
     */
    void handTo(FlowTally other, long drop, long now) {
        for (int slot = 0; slot < TICKS; slot++) {
            if (!counts(slot, now)) continue;
            other.add(tick[slot], amperes[slot], volts[slot] - packets[slot] * drop, packets[slot]);
        }
        if (peakTick == now) other.peak(now, peak - drop);
    }
}
