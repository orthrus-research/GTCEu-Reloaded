package gregtech.api.pipenet.engine;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;

/**
 * The routes from one pipe to the endpoints of its group, cheapest first: by cost, then by the number of pipes, then
 * in the order the search meets them, which depends only on the pipes and their faces. The search goes only as far
 * as it is asked to and picks up where it stopped, so a caller that is satisfied by the first few routes, or that
 * cannot use a route beyond some cost, never pays for the rest of the group.
 *
 * <p>A search is good until its group changes. From then on it is {@link #stale()}: it still answers with the routes
 * it had found, so a caller part-way through them can finish, but it finds no more, and the graph hands out a new
 * search the next time it is asked. Routes found are never changed or taken back.
 */
public final class RouteSearch {

    private final PipeGroup group;
    private final int epoch;
    private final PipeNode source;

    /** Pipes the search has reached: their slot, by the pipe's number in the group. */
    private final Int2IntOpenHashMap slotOf = new Int2IntOpenHashMap();

    private PipeNode[] node = new PipeNode[8];
    private long[] cost = new long[8];
    private int[] pipes = new int[8];
    private int[] parent = new int[8];
    private boolean[] settled = new boolean[8];
    private int slots;
    private int settledCount;

    /** A heap of reached pipes that are not settled, least first; an entry whose pipe has since improved is skipped. */
    private long[] heapCost = new long[8];

    private int[] heapPipes = new int[8];
    private int[] heapOrder = new int[8];
    private int[] heapSlot = new int[8];
    private int heapSize;
    private int pushed;

    private final ArrayList<Route> routes = new ArrayList<>();

    /** The tick this search was last asked for a route, for the owner to drop searches nobody uses. */
    public long lastUsed;

    RouteSearch(PipeGroup group, PipeNode source) {
        this.group = group;
        this.epoch = group.epoch;
        this.source = source;
        this.slotOf.defaultReturnValue(-1);
        int slot = reach(source, source.weight, 1, -1);
        push(slot);
    }

    /** Whether the group has changed since this search began. */
    public boolean stale() {
        return group.stale || group.epoch != epoch || source.removed;
    }

    /**
     * The route at {@code index} in the order of this search, if its cost is under {@code bound}; null when there is
     * no such route. Routes come in order of cost, so the first null for a bound means no later route is under it.
     */
    public Route get(int index, long bound) {
        while (routes.size() <= index) {
            if (stale() || !advance(bound)) return null;
        }
        Route route = routes.get(index);
        return route.cost < bound ? route : null;
    }

    /** How many pipes the search has settled so far. */
    public int explored() {
        return settledCount;
    }

    /** Settles pipes until a route is found; false when none is left to find under {@code bound}. */
    private boolean advance(long bound) {
        int before = routes.size();
        while (heapSize > 0 && routes.size() == before) {
            if (heapCost[0] >= bound) return false;
            long entryCost = heapCost[0];
            int entryPipes = heapPipes[0];
            int slot = heapSlot[0];
            pop();
            if (settled[slot] || cost[slot] != entryCost || pipes[slot] != entryPipes) continue;
            settled[slot] = true;
            settledCount++;
            PipeNode at = node[slot];
            for (int face = 0; face < PipeGraph.FACES; face++) {
                PipeNode next = at.joined[face];
                if (next == null) {
                    int bit = 1 << face;
                    if ((at.endpoints & bit) != 0 && (at.open & bit) != 0) {
                        routes.add(new Route(this, slot, at, face, entryCost, entryPipes));
                    }
                    continue;
                }
                if ((next.blocked & (1 << (face ^ 1))) != 0) continue;
                long nextCost = entryCost + next.weight;
                int nextPipes = entryPipes + 1;
                int nextSlot = slotOf.get(next.index);
                if (nextSlot < 0) {
                    push(reach(next, nextCost, nextPipes, slot));
                } else if (!settled[nextSlot]
                        && (nextCost < cost[nextSlot] || (nextCost == cost[nextSlot] && nextPipes < pipes[nextSlot]))) {
                    cost[nextSlot] = nextCost;
                    pipes[nextSlot] = nextPipes;
                    parent[nextSlot] = slot;
                    push(nextSlot);
                }
            }
        }
        return routes.size() > before;
    }

    private int reach(PipeNode pipe, long pipeCost, int pipeCount, int from) {
        if (slots == node.length) {
            int size = slots * 2;
            node = Arrays.copyOf(node, size);
            cost = Arrays.copyOf(cost, size);
            pipes = Arrays.copyOf(pipes, size);
            parent = Arrays.copyOf(parent, size);
            settled = Arrays.copyOf(settled, size);
        }
        int slot = slots++;
        node[slot] = pipe;
        cost[slot] = pipeCost;
        pipes[slot] = pipeCount;
        parent[slot] = from;
        slotOf.put(pipe.index, slot);
        return slot;
    }

    void fillPath(int slot, PipeNode[] path) {
        for (int i = path.length - 1; i >= 0; i--) {
            path[i] = node[slot];
            slot = parent[slot];
        }
    }

    private void push(int slot) {
        if (heapSize == heapCost.length) {
            int size = heapSize * 2;
            heapCost = Arrays.copyOf(heapCost, size);
            heapPipes = Arrays.copyOf(heapPipes, size);
            heapOrder = Arrays.copyOf(heapOrder, size);
            heapSlot = Arrays.copyOf(heapSlot, size);
        }
        long entryCost = cost[slot];
        int entryPipes = pipes[slot];
        int order = pushed++;
        int at = heapSize++;
        while (at > 0) {
            int up = (at - 1) >> 1;
            if (!less(entryCost, entryPipes, order, up)) break;
            move(up, at);
            at = up;
        }
        set(at, entryCost, entryPipes, order, slot);
    }

    private void pop() {
        int last = --heapSize;
        if (last == 0) return;
        long entryCost = heapCost[last];
        int entryPipes = heapPipes[last];
        int order = heapOrder[last];
        int slot = heapSlot[last];
        int at = 0;
        while (true) {
            int child = 2 * at + 1;
            if (child >= last) break;
            if (child + 1 < last && less(heapCost[child + 1], heapPipes[child + 1], heapOrder[child + 1], child)) {
                child++;
            }
            if (!less(heapCost[child], heapPipes[child], heapOrder[child], entryCost, entryPipes, order)) break;
            move(child, at);
            at = child;
        }
        set(at, entryCost, entryPipes, order, slot);
    }

    private boolean less(long aCost, int aPipes, int aOrder, int other) {
        return less(aCost, aPipes, aOrder, heapCost[other], heapPipes[other], heapOrder[other]);
    }

    private static boolean less(long aCost, int aPipes, int aOrder, long bCost, int bPipes, int bOrder) {
        if (aCost != bCost) return aCost < bCost;
        if (aPipes != bPipes) return aPipes < bPipes;
        return aOrder < bOrder;
    }

    private void move(int from, int to) {
        heapCost[to] = heapCost[from];
        heapPipes[to] = heapPipes[from];
        heapOrder[to] = heapOrder[from];
        heapSlot[to] = heapSlot[from];
    }

    private void set(int at, long entryCost, int entryPipes, int order, int slot) {
        heapCost[at] = entryCost;
        heapPipes[at] = entryPipes;
        heapOrder[at] = order;
        heapSlot[at] = slot;
    }
}
