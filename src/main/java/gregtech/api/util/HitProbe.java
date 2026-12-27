package gregtech.api.util;

import gregtech.api.GTValues;
import gregtech.api.block.hit.BlockHit;
import java.lang.management.ManagementFactory;
import java.util.Locale;
import net.minecraft.util.math.BlockPos;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;

/**
 * Evidence for picking, off unless the JVM is started with {@code -Dgregtech.hits=true}: a line for each hit a click is
 * traced to, on each side, so that the client's and the server's can be compared, and the time and the bytes the
 * traces of blocks take, summed by side and kind and written every {@link #WINDOW} traces of looks and {@link #CLICK_WINDOW} of clicks. Both sides run it.
 */
public final class HitProbe {

    /** Whether the probe is on. */
    public static final boolean ON = Boolean.getBoolean("gregtech.hits");

    /** How many traces of a look each line of cost sums: a client traces its crosshair every frame. */
    public static final int WINDOW = 2000;

    /** How many traces of clicks each line of cost sums. */
    public static final int CLICK_WINDOW = 100;

    private static final Logger LOG = LogManager.getLogger(GTValues.MODID + "-hits");
    private static final com.sun.management.@Nullable ThreadMXBean THREADS =
            ON ? (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean() : null;
    private static final String[] KINDS = {"look machine", "look pipe", "click machine", "click pipe"};
    private static final long[][] SUMS = new long[2 * KINDS.length][3];

    /** A trace of a machine for anything but a click: the client's crosshair, or anything else that traces it. */
    public static final int LOOK_MACHINE = 0;

    /** A trace of a pipe for anything but a click. */
    public static final int LOOK_PIPE = 1;

    /** The trace of a click on a machine. */
    public static final int CLICK_MACHINE = 2;

    /** The trace of a click on a pipe. */
    public static final int CLICK_PIPE = 3;

    private HitProbe() {}

    /** The bytes this thread has allocated so far; 0 when the probe is off. */
    public static long bytes() {
        return THREADS == null ? 0 : THREADS.getCurrentThreadAllocatedBytes();
    }

    /**
     * Adds one trace that began at {@code startNanos} and {@code startBytes} to the sums of its side and kind, and
     * writes the sums once they hold a window of traces.
     */
    public static void traced(boolean client, int kind, long startNanos, long startBytes) {
        long nanos = System.nanoTime() - startNanos;
        long bytes = bytes() - startBytes;
        int at = (client ? KINDS.length : 0) + kind;
        long[] sum;
        synchronized (SUMS) {
            sum = SUMS[at];
            sum[0]++;
            sum[1] += nanos;
            sum[2] += bytes;
            if (sum[0] < (kind >= CLICK_MACHINE ? CLICK_WINDOW : WINDOW)) return;
            sum = sum.clone();
            SUMS[at][0] = SUMS[at][1] = SUMS[at][2] = 0;
        }
        LOG.info(String.format(
                Locale.ROOT,
                "picking cost: side=%s kind=%s traces=%d ns/trace=%.1f bytes/trace=%.1f",
                client ? "client" : "server",
                KINDS[kind].replace(' ', '-'),
                sum[0],
                sum[1] / (double) sum[0],
                sum[2] / (double) sum[0]));
    }

    /** Writes the hit a click of the kind {@code action} was traced to. */
    public static void clicked(boolean client, String action, BlockPos pos, @Nullable BlockHit hit) {
        LOG.info(String.format(
                Locale.ROOT,
                "hit: side=%s action=%s pos=%d,%d,%d %s",
                client ? "client" : "server",
                action,
                pos.getX(),
                pos.getY(),
                pos.getZ(),
                hit == null ? "miss" : describe(hit)));
    }

    private static String describe(BlockHit hit) {
        return String.format(
                Locale.ROOT,
                "part=%s index=%d face=%s point=%s,%s,%s",
                hit.part(),
                hit.index(),
                hit.face().getName(),
                hit.point().x,
                hit.point().y,
                hit.point().z);
    }
}
