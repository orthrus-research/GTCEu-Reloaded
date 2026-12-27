package gregtech.common.metatileentities.multi.multiblockpart.appeng;

import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.me.helpers.BaseActionSource;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.ToLongFunction;

/** Deterministic monitor boundary; the stocking part's production polling and extraction code runs unchanged. */
final class StockingTestStorage<T extends IAEStack<T>> {

    final List<T> contents = new ArrayList<>();
    final IMEMonitor<T> monitor;
    final IActionSource actionSource = new BaseActionSource();
    long extractionLimit = Long.MAX_VALUE;
    /** Applies only to real extraction, for a network that promises more than it gives. */
    long realExtractionLimit = Long.MAX_VALUE;

    ToLongFunction<T> extractionRule = stack -> Long.MAX_VALUE;
    boolean mutateRequests;
    /** Whether insertion is expected at all. */
    boolean acceptsInjections;
    /** The most one insertion takes; the rest is handed back. */
    long injectionLimit = Long.MAX_VALUE;

    int simulations;
    int modulations;
    int injections;
    int listScans;

    @SuppressWarnings("unchecked")
    StockingTestStorage(BiPredicate<T, T> sameType) {
        IItemList<T> list = (IItemList<T>) Proxy.newProxyInstance(
                IItemList.class.getClassLoader(), new Class<?>[] {IItemList.class}, (proxy, method, args) -> {
                    if (method.getName().equals("iterator")) return contents.iterator();
                    throw new AssertionError("Unexpected list operation: " + method.getName());
                });
        this.monitor = (IMEMonitor<T>) Proxy.newProxyInstance(
                IMEMonitor.class.getClassLoader(), new Class<?>[] {IMEMonitor.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getStorageList")) {
                        listScans++;
                        return list;
                    }
                    if (method.getName().equals("extractItems")) {
                        assertSame(actionSource, args[2], "stocking extraction must preserve its action source");
                        T request = (T) args[0];
                        boolean simulate = args[1] == Actionable.SIMULATE;
                        if (simulate) simulations++;
                        else modulations++;
                        for (T stored : contents) {
                            assertNotSame(stored, request, "the monitor must receive a copied request");
                            if (!sameType.test(stored, request)) continue;
                            long amount = Math.min(
                                    Math.min(extractionLimit, extractionRule.applyAsLong(stored)),
                                    Math.min(stored.getStackSize(), request.getStackSize()));
                            if (!simulate) amount = Math.min(amount, realExtractionLimit);
                            if (amount <= 0) return null;
                            T result = stored.copy().setStackSize(amount);
                            if (mutateRequests) request.setStackSize(0);
                            if (!simulate) stored.decStackSize(amount);
                            return result;
                        }
                        return null;
                    }
                    if (method.getName().equals("injectItems") && acceptsInjections) {
                        assertSame(actionSource, args[2], "insertion must preserve its action source");
                        T input = (T) args[0];
                        if (args[1] == Actionable.SIMULATE) return null;
                        injections++;
                        long accepted = Math.min(injectionLimit, input.getStackSize());
                        T refused = accepted == input.getStackSize()
                                ? null
                                : input.copy().setStackSize(input.getStackSize() - accepted);
                        if (accepted == 0) return refused;
                        for (T stored : contents) {
                            if (sameType.test(stored, input)) {
                                stored.incStackSize(accepted);
                                return refused;
                            }
                        }
                        contents.add(input.copy().setStackSize(accepted));
                        return refused;
                    }
                    throw new AssertionError("Unexpected monitor operation: " + method.getName());
                });
    }
}
