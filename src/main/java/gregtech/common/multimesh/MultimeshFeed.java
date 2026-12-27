package gregtech.common.multimesh;

import gregtech.api.metatileentity.multiblock.StructureRecord;
import gregtech.api.metatileentity.multiblock.StructureRegister;
import gregtech.api.util.GTLog;
import gregtech.core.network.packets.PacketMultimeshes.Change;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What one world's players are still to be told of its formed machines. It listens to the world's
 * {@link StructureRegister}, hears of the cubes players come to watch, and hands each player their changes of a tick
 * at once. Machines without a model are never sent, nor is one the server has refused, and nothing is kept for a
 * player who has nothing to be told.
 * <p>
 * The game sends a player the blocks that changed in a tick when the next tick starts on its world. A change is
 * therefore held back over that: what is heard before a tick starts is sent when that tick ends, so that no record
 * reaches a client before the blocks it speaks of.
 * <p>
 * The exception is a server that limits how much of a cubic world it sends in a tick (Cubature's
 * {@code maxCubeSendTimeMillis} and {@code maxCubeSendBytesPerTick}, both off by default): a cube in which many blocks
 * changed is then sent whole, and may arrive after the record.
 *
 * @param <P> a player
 */
public final class MultimeshFeed<P> implements StructureRegister.Listener {

    /** The players watching any of these cubes. */
    private final Function<Set<BlockPos>, Collection<P>> watchers;

    /** What was heard since the last tick started, and what is sent at the end of this one. */
    private Map<P, Map<Long, Change>> heard = new LinkedHashMap<>();

    private Map<P, Map<Long, Change>> due = new LinkedHashMap<>();
    private final Set<String> refused = new HashSet<>();

    public MultimeshFeed(@NotNull Function<Set<BlockPos>, Collection<P>> watchers) {
        this.watchers = watchers;
    }

    @Override
    public void added(@NotNull StructureRecord record) {
        MultimeshRecord told = told(record);
        if (told != null) put(watchers.apply(told.cubes()), record.id(), told);
    }

    @Override
    public void replaced(@NotNull StructureRecord old, @NotNull StructureRecord record) {
        MultimeshRecord before = told(old);
        MultimeshRecord now = told(record);
        if (before == null) {
            if (now != null) put(watchers.apply(now.cubes()), record.id(), now);
        } else if (now == null) {
            Set<BlockPos> cubes = new HashSet<>(before.cubes());
            cubes.addAll(record.cells().keySet());
            put(watchers.apply(cubes), record.id(), null);
        } else if (!now.equals(before)) {
            Collection<P> staying = watchers.apply(now.cubes());
            put(staying, record.id(), now);
            // who watched only a cube the machine has left is told that it is gone
            List<P> left = new ArrayList<>(watchers.apply(before.cubes()));
            left.removeAll(staying);
            put(left, record.id(), null);
        }
    }

    @Override
    public void removed(@NotNull StructureRecord record) {
        MultimeshRecord told = told(record);
        if (told != null) put(watchers.apply(told.cubes()), record.id(), null);
    }

    /** A player has come to watch a cube, and these are the records of the machines that stand with a block in it. */
    public void watched(@NotNull P player, @NotNull Collection<StructureRecord> records) {
        for (StructureRecord record : records) {
            MultimeshRecord told = told(record);
            if (told != null) put(List.of(player), record.id(), told);
        }
    }

    /** To be called as a tick of the world starts, before it sends the blocks that changed. */
    public void startTick() {
        if (heard.isEmpty()) return;
        heard.forEach((player, changes) -> {
            Map<Long, Change> queued = due.computeIfAbsent(player, key -> new LinkedHashMap<>());
            changes.values().forEach(change -> latest(queued, change));
        });
        heard = new LinkedHashMap<>();
    }

    /** To be called as a tick of the world ends. */
    public void endTick(@NotNull BiConsumer<P, List<Change>> send) {
        if (due.isEmpty()) return;
        Map<P, Map<Long, Change>> sending = due;
        due = new LinkedHashMap<>();
        sending.forEach((player, changes) -> send.accept(player, new ArrayList<>(changes.values())));
    }

    private void put(Collection<P> players, long id, @Nullable MultimeshRecord record) {
        Change change = new Change(id, record);
        for (P player : players) {
            latest(heard.computeIfAbsent(player, key -> new LinkedHashMap<>()), change);
        }
    }

    /** Keeps the last change of each id, in the order the last changes came. */
    private static void latest(Map<Long, Change> changes, Change change) {
        changes.remove(change.id());
        changes.put(change.id(), change);
    }

    /** @return what a client is told of a record, or null for one it is not told of */
    private @Nullable MultimeshRecord told(StructureRecord record) {
        if (record.model().isEmpty()) return null;
        MultimeshRecord told = MultimeshRecord.of(record);
        String fault = told.fault();
        if (fault == null) return told;
        if (refused.add(record.machine())) {
            GTLog.logger.error(
                    "Not sending the multimesh of {} at {} to clients: it has {}",
                    record.machine(),
                    record.controller(),
                    fault);
        }
        return null;
    }
}
