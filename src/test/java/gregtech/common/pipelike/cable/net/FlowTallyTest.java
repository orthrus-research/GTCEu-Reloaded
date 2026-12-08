package gregtech.common.pipelike.cable.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class FlowTallyTest {

    /** A tally that keeps every tick it was ever told of, and adds up the second asked for the long way. */
    private static final class Slow {

        final Map<Long, long[]> ticks = new HashMap<>();
        final Map<Long, Long> peaks = new HashMap<>();

        void add(long tick, long amperes, long volts, long packets) {
            long[] kept = ticks.computeIfAbsent(tick, ignored -> new long[3]);
            kept[0] += amperes;
            kept[1] += volts;
            kept[2] += packets;
        }

        void peak(long tick, long voltage) {
            peaks.merge(tick, voltage, Math::max);
        }

        long sum(long now, int which) {
            long sum = 0;
            for (long tick = now - FlowTally.TICKS + 1; tick <= now; tick++) {
                long[] kept = ticks.get(tick);
                if (kept != null) sum += kept[which];
            }
            return sum;
        }

        long at(long tick) {
            long[] kept = ticks.get(tick);
            return kept == null ? 0 : kept[0];
        }

        boolean idle(long now) {
            for (long tick = now - FlowTally.TICKS + 1; tick <= now; tick++) {
                if (ticks.containsKey(tick)) return false;
            }
            return true;
        }
    }

    private static void same(Slow slow, FlowTally tally, long now, String when) {
        assertEquals(slow.sum(now, 0), tally.amperes(now), when + ": amperes of the second");
        assertEquals(slow.sum(now, 1), tally.volts(now), when + ": volts of the second");
        assertEquals(slow.sum(now, 2), tally.packets(now), when + ": packets of the second");
        assertEquals(slow.at(now), tally.amperesAt(now), when + ": amperes of the tick");
        assertEquals(slow.idle(now), tally.idle(now), when + ": idle");
        assertEquals(slow.peaks.containsKey(now), tally.hasPeak(now), when + ": has a peak");
        if (tally.hasPeak(now)) assertEquals(slow.peaks.get(now), tally.peak(), when + ": peak");
    }

    /**
     * Packets are counted as time goes on, with gaps of any length between them, and the tally is asked at every
     * step and now and then about a tick later than the last it was told of. It answers as one that keeps every tick.
     */
    @Test
    void aTallyAnswersAsOneThatKeepsEveryTickAndAddsUpTheLongWay() {
        Random random = new Random(20261208);
        for (int round = 0; round < 200; round++) {
            Slow slow = new Slow();
            FlowTally tally = new FlowTally();
            long now = random.nextInt(1000);
            same(slow, tally, now, "round " + round + " before anything");
            for (int step = 0; step < 300; step++) {
                // mostly the next tick or the same one; sometimes a pause, short or longer than a second
                int pause = random.nextInt(10);
                now += pause < 5 ? 0 : pause < 8 ? 1 : pause == 8 ? random.nextInt(5) : random.nextInt(45);
                String when = "round " + round + " step " + step + " tick " + now;
                if (random.nextInt(6) > 0) {
                    long amperes = 1 + random.nextInt(8);
                    long voltage = 1 + random.nextInt(512);
                    long counted = tally.count(now, amperes, voltage);
                    slow.add(now, amperes, voltage, 1);
                    slow.peak(now, voltage);
                    assertEquals(slow.at(now), counted, when + ": what counting answers");
                }
                same(slow, tally, now, when);
                same(slow, tally, now + random.nextInt(30), when + ", asked ahead");
            }
        }
    }

    /**
     * A run's tally hands what it kept to a cable's own, tick for tick, lessened by what the cable's place in the run
     * costs; the cable's tally may have counted packets of its own in any of those ticks.
     */
    @Test
    void whatATallyHandsOverIsAddedTickForTickToWhatTheOtherKept() {
        Random random = new Random(8);
        for (int round = 0; round < 300; round++) {
            Slow slowRun = new Slow();
            Slow slowOwn = new Slow();
            FlowTally run = new FlowTally();
            FlowTally own = new FlowTally();
            long now = random.nextInt(1000);
            for (int step = 0; step < 60; step++) {
                now += random.nextInt(4) == 0 ? random.nextInt(12) : random.nextInt(2);
                boolean toRun = random.nextBoolean();
                long amperes = 1 + random.nextInt(8);
                long voltage = 100 + random.nextInt(412);
                (toRun ? run : own).count(now, amperes, voltage);
                (toRun ? slowRun : slowOwn).add(now, amperes, voltage, 1);
                (toRun ? slowRun : slowOwn).peak(now, voltage);
            }
            long drop = random.nextInt(50);
            run.handTo(own, drop, now);
            for (long tick = now - FlowTally.TICKS + 1; tick <= now; tick++) {
                long[] kept = slowRun.ticks.get(tick);
                if (kept != null) slowOwn.add(tick, kept[0], kept[1] - kept[2] * drop, kept[2]);
            }
            if (slowRun.peaks.containsKey(now)) slowOwn.peak(now, slowRun.peaks.get(now) - drop);
            String when = "round " + round;
            same(slowOwn, own, now, when);
            // and the cable goes on counting afterwards as if it had counted all of it itself
            for (int step = 0; step < 40; step++) {
                now += random.nextInt(3);
                long amperes = 1 + random.nextInt(8);
                long voltage = 100 + random.nextInt(412);
                own.count(now, amperes, voltage);
                slowOwn.add(now, amperes, voltage, 1);
                slowOwn.peak(now, voltage);
                same(slowOwn, own, now, when + " afterwards, step " + step);
            }
        }
    }

    @Test
    void aTallyNothingWasAddedToIsIdleAndAnswersNought() {
        FlowTally tally = new FlowTally();
        assertTrue(tally.idle(0));
        assertTrue(tally.idle(Long.MAX_VALUE));
        assertEquals(0, tally.amperes(40));
        assertEquals(0, tally.amperesAt(40));
        assertFalse(tally.hasPeak(40));
        tally.count(40, 3, 32);
        assertFalse(tally.idle(40));
        assertFalse(tally.idle(59), "counted for the twenty ticks from the one it was added in");
        assertTrue(tally.idle(60));
        assertEquals(3, tally.amperes(59));
        assertEquals(0, tally.amperes(60));
        assertTrue(tally.idle(39), "and not before the tick it was added in");
    }
}
