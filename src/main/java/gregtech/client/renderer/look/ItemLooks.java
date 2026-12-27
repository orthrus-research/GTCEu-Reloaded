package gregtech.client.renderer.look;

import gregtech.api.util.GTLog;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The finished item models of one bake of the looks, at most {@link #BOUND} of them, the least recently used going first.
 * The bound is needed because paint is any colour and a key may hold any tag. Every bake of the looks has its own, so a
 * resource reload or a changed emissive setting drops the models of the bake before. Another mod may ask from another
 * thread, so it is synchronized.
 */
@SideOnly(Side.CLIENT)
final class ItemLooks<K, V> {

    static final int BOUND = 1024;

    private final Map<K, V> models = new LinkedHashMap<>(16, 0.75f, true) {

        @Override
        protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
            return size() > BOUND;
        }
    };

    synchronized @Nullable V get(@NotNull K key) {
        return models.get(key);
    }

    synchronized void put(@NotNull K key, @NotNull V model) {
        models.put(key, model);
    }

    synchronized int size() {
        return models.size();
    }

    /**
     * Keeps a failing drawing from stopping the game: what throws is answered with a stand-in and logged once for each
     * machine or block until the failures are cleared. Nothing is remembered of the failure itself, so the next draw
     * tries again.
     */
    static final class Failures {

        private final Set<Object> logged = ConcurrentHashMap.newKeySet();
        private final BiConsumer<Object, Throwable> log;

        Failures() {
            this((id, failure) -> GTLog.logger.error("Could not draw the item of {}", id, failure));
        }

        Failures(@NotNull BiConsumer<Object, Throwable> log) {
            this.log = log;
        }

        /**
         * @return what the work gives, or the stand-in where it throws a {@link RuntimeException} or, as an addon's
         *         missing class does, a {@link LinkageError}
         */
        <T> T contain(@NotNull Object id, @NotNull Supplier<T> work, @NotNull Supplier<T> standIn) {
            try {
                return work.get();
            } catch (RuntimeException | LinkageError e) {
                report(id, e);
                return standIn.get();
            }
        }

        /** Logs what one machine or block threw, unless it was logged since the failures were cleared. */
        void report(@NotNull Object id, @NotNull Throwable failure) {
            if (logged.add(id)) log.accept(id, failure);
        }

        void clear() {
            logged.clear();
        }
    }
}
