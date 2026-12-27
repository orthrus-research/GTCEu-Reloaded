package gregtech.api.metatileentity.multiblock;

import gregtech.api.util.GTLog;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

/** What the clients of one controller have been told of its model, and so what there is to tell them now. */
final class MultimeshSender {

    /** The ticks between two sends at least. */
    static final int APART = 5;
    /** The ticks between two sends at least where only the progress has run away from what the clients have. */
    static final int DRIFT_APART = 20;
    /** How far the progress may be from what the clients have. */
    static final int DRIFT = 5;
    /** The ticks between two looks at the values. */
    static final int VALUES_APART = 10;

    /** The names already reported as too long to send. */
    private static final Set<String> TOO_LONG = ConcurrentHashMap.newKeySet();
    /** The machines already reported to give too many values. */
    private static final Set<Class<?>> TOO_MANY = ConcurrentHashMap.newKeySet();

    /** The class of the machine told of. */
    private final Class<?> machine;

    private @Nullable MultimeshStatus sent;
    private long sentAt;
    private int sentRecipes;
    private boolean another;
    /** Whether a client has been told something else than the others were. */
    private boolean again;

    private long looked;
    private boolean everLooked;
    private final Map<String, Integer> values = new HashMap<>();
    /** The fluid of each tank as the clients have it, {@code null} for an empty one. */
    private final Map<String, FluidStack> fluids = new HashMap<>();

    MultimeshSender(Class<?> machine) {
        this.machine = machine;
    }

    /** Forgets what was told, for clients that have forgotten it too. */
    void reset() {
        sent = null;
        again = false;
        everLooked = false;
        values.clear();
        fluids.clear();
    }

    /** @return what to send now, or {@code null} for nothing */
    @Nullable
    MultimeshStatus status(MultimeshStatus now, int recipes, long tick) {
        MultimeshStatus before = sent;
        if (before != null) {
            long since = tick - sentAt;
            boolean changed = again || recipes != sentRecipes || differ(before, now);
            if (changed ? since < APART : since < DRIFT_APART || !drifted(before, now, since)) return null;
        }
        another = before != null && recipes != sentRecipes;
        again = false;
        sent = now;
        sentAt = tick;
        sentRecipes = recipes;
        return now;
    }

    /** @return whether what {@link #status} returned last is of another recipe than what was told before it */
    boolean ofAnotherRecipe() {
        return another;
    }

    /**
     * A client that comes to watch is told the state as it is. Where that is not yet what the others were told, it is
     * sent to all of them once more, since it may change back before it would have been sent.
     */
    void joined(MultimeshStatus told) {
        if (sent != null && differ(sent, told)) again = true;
    }

    private static boolean differ(MultimeshStatus one, MultimeshStatus other) {
        return one.state() != other.state()
                || one.suspended() != other.suspended()
                || one.duration() != other.duration();
    }

    /**
     * A client counts a running machine by itself. Of a paused one it has the progress it was told, though the machine
     * may run back, as one without energy does. A suspended machine keeps what it showed, and so is not told.
     */
    private static boolean drifted(MultimeshStatus before, MultimeshStatus now, long since) {
        if (before.suspended()) return false;
        long counted = before.state() == MultimeshState.ACTIVE
                ? Math.min(before.duration(), before.progress() + since)
                : before.progress();
        return Math.abs(now.progress() - counted) > DRIFT;
    }

    /** @return whether the values have been looked at since the last reset, and so are what the clients have */
    boolean hasLooked() {
        return everLooked;
    }

    /** @return whether it is time to ask the machine for its values */
    boolean looksAtValues(long tick) {
        if (everLooked && tick - looked < VALUES_APART) return false;
        everLooked = true;
        looked = tick;
        return true;
    }

    /**
     * @return the values whose byte is another than the clients have, a name no longer given being at 0; no more than
     *         {@link MultimeshShown#VALUES} names are ever told
     */
    Map<String, Integer> changed(Map<String, Float> now) {
        Map<String, Integer> changed = new LinkedHashMap<>();
        now.forEach((name, value) -> {
            if (name == null || !fits(name)) return;
            int to = toByte(value);
            // the first time whatever it is, so that a client knows which names are given
            Integer had = values.get(name);
            if (had != null && had == to) return;
            if (had == null && values.size() >= MultimeshShown.VALUES) {
                if (TOO_MANY.add(machine)) {
                    GTLog.logger.error(
                            "{} gives more than {} multimesh values; the rest are not sent, the first of them: {}",
                            machine.getName(),
                            MultimeshShown.VALUES,
                            name);
                }
                return;
            }
            values.put(name, to);
            changed.put(name, to);
        });
        values.forEach((name, value) -> {
            if (value != 0 && !now.containsKey(name)) changed.put(name, 0);
        });
        values.putAll(changed);
        return changed;
    }

    /**
     * @return the tanks whose fluid or its tag is another than the clients have, {@code null} for one that is now empty;
     *         a tank no longer given is empty. An amount is not told.
     */
    Map<String, FluidStack> changedFluids(Map<String, FluidStack> now) {
        Map<String, FluidStack> changed = new LinkedHashMap<>();
        now.forEach((name, stack) -> {
            if (name == null || !fits(name)) return;
            FluidStack held = stack != null && stack.amount > 0 && FluidRegistry.getFluidName(stack.getFluid()) != null
                    ? stack
                    : null;
            // the first time whatever it is, so that a client knows which tanks are given
            if (!fluids.containsKey(name)) {
                if (fluids.size() >= MultimeshShown.TANKS) {
                    if (TOO_LONG.add("tanks " + name)) {
                        GTLog.logger.error(
                                "A multimesh has more than {} tanks; this one is not sent: {}",
                                MultimeshShown.TANKS,
                                name);
                    }
                    return;
                }
            } else if (sameFluid(fluids.get(name), held)) {
                return;
            }
            // the machine may change its stack in place, so what is kept is a copy
            FluidStack kept = null;
            if (held != null) {
                kept = held.copy();
                kept.amount = 1;
            }
            fluids.put(name, kept);
            changed.put(name, kept);
        });
        fluids.forEach((name, fluid) -> {
            if (fluid != null && !now.containsKey(name)) changed.put(name, null);
        });
        changed.forEach(fluids::put);
        return changed;
    }

    /** @return the fluids the clients have, by tank */
    Map<String, FluidStack> fluids() {
        return fluids;
    }

    private static boolean sameFluid(@Nullable FluidStack one, @Nullable FluidStack other) {
        // by the fluid and its tag alone: a server asks a fluid nothing of how it looks
        return one == null || other == null ? one == other : one.isFluidEqual(other);
    }

    private static boolean fits(String name) {
        if (name.length() <= MultimeshShown.NAME) return true;
        if (TOO_LONG.add(name)) {
            GTLog.logger.error(
                    "A multimesh name has more than {} characters and is not sent: {}", MultimeshShown.NAME, name);
        }
        return false;
    }

    /** @return the bytes the clients have, by name */
    Map<String, Integer> values() {
        return values;
    }

    static int toByte(@Nullable Float value) {
        if (value == null || Float.isNaN(value)) return 0;
        return Math.round(Math.min(1, Math.max(0, value)) * 255);
    }
}
