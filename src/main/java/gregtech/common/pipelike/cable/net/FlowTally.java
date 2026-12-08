package gregtech.common.pipelike.cable.net;

/**
 * What crossed a cable, tick by tick, for the last second: the amperes, the voltages of the packets added up, how many
 * packets there were, and the highest voltage of the tick. Each tick is kept under its own number, so what a tally
 * answers for a tick depends only on what was added, never on when the tally was last asked.
 *
 * <p>The latest tick anything was added for is kept in the tally itself, where a packet is counted without anything
 * else being read; a tick that is over is put away with the earlier ones.
 */
public final class FlowTally {

    /** How many ticks a tally reaches back, the tick it is asked in included. */
    public static final int TICKS = 20;

    /** How many numbers are put away for a tick: the tick, then its amperes, volts and packets. */
    private static final int PER_TICK = 4;

    /** The latest tick anything was added for, and what was added for it. */
    private long tick = Long.MIN_VALUE;

    private long amperes;
    private long volts;
    private long packets;
    private long peakTick = Long.MIN_VALUE;
    private long peak;
    /** The ticks before {@link #tick}, each at the place its number falls on; null until there is one. */
    private long[] earlier;

    private static int place(long ofTick) {
        return (int) Math.floorMod(ofTick, (long) TICKS) * PER_TICK;
    }

    private static boolean counts(long ofTick, long now) {
        return ofTick <= now && ofTick > now - TICKS;
    }

    /** Adds to what crossed in the tick {@code ofTick}. */
    public void add(long ofTick, long addAmperes, long addVolts, long addPackets) {
        if (ofTick == tick) {
            amperes += addAmperes;
            volts += addVolts;
            packets += addPackets;
        } else if (ofTick > tick) {
            if (tick != Long.MIN_VALUE) {
                long[] put = earlier();
                int at = place(tick);
                put[at] = tick;
                put[at + 1] = amperes;
                put[at + 2] = volts;
                put[at + 3] = packets;
            }
            tick = ofTick;
            amperes = addAmperes;
            volts = addVolts;
            packets = addPackets;
        } else {
            // a tick before the latest, as when another tally hands over what it kept
            long[] put = earlier();
            int at = place(ofTick);
            if (put[at] != ofTick) {
                put[at] = ofTick;
                put[at + 1] = 0;
                put[at + 2] = 0;
                put[at + 3] = 0;
            }
            put[at + 1] += addAmperes;
            put[at + 2] += addVolts;
            put[at + 3] += addPackets;
        }
    }

    private long[] earlier() {
        long[] put = earlier;
        if (put == null) {
            put = new long[TICKS * PER_TICK];
            for (int at = 0; at < put.length; at += PER_TICK) put[at] = Long.MIN_VALUE;
            earlier = put;
        }
        return put;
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

    /**
     * Counts one packet in the tick {@code now}: its amperes, its voltage and that voltage as a peak.
     *
     * @return the amperes of the tick {@code now} so far, this packet's included
     */
    public long count(long now, long packetAmperes, long voltage) {
        add(now, packetAmperes, voltage, 1);
        peak(now, voltage);
        return now == tick ? amperes : amperesAt(now);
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
        if (now == tick) return amperes;
        long[] put = earlier;
        if (now > tick || put == null) return 0;
        int at = place(now);
        return put[at] == now ? put[at + 1] : 0;
    }

    /** Whether nothing was added in the second up to {@code now}. */
    public boolean idle(long now) {
        return tick <= now - TICKS || tick > now;
    }

    public long amperes(long now) {
        return sum(now, 1);
    }

    public long volts(long now) {
        return sum(now, 2);
    }

    public long packets(long now) {
        return sum(now, 3);
    }

    /** One of the three numbers kept for a tick, added up over the second up to {@code now}. */
    private long sum(long now, int which) {
        long sum = 0;
        if (counts(tick, now)) sum += which == 1 ? amperes : which == 2 ? volts : packets;
        long[] put = earlier;
        if (put != null) {
            for (int at = 0; at < put.length; at += PER_TICK) {
                // the latest tick is never among the earlier ones, so nothing is added twice
                if (counts(put[at], now)) sum += put[at + which];
            }
        }
        return sum;
    }

    /**
     * Adds to {@code other}, tick for tick, what this tally has of the second up to {@code now}, each packet's
     * voltage lessened by {@code drop}.
     */
    void handTo(FlowTally other, long drop, long now) {
        long[] put = earlier;
        if (put != null) {
            for (int at = 0; at < put.length; at += PER_TICK) {
                if (!counts(put[at], now)) continue;
                other.add(put[at], put[at + 1], put[at + 2] - put[at + 3] * drop, put[at + 3]);
            }
        }
        if (counts(tick, now)) other.add(tick, amperes, volts - packets * drop, packets);
        if (peakTick == now) other.peak(now, peak - drop);
    }
}
