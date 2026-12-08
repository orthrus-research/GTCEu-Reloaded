package gregtech.api.pipenet.engine;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;

/**
 * The routes from one pipe to the endpoints of its group, cheapest first: by cost, then by the number of pipes, then
 * by where the pipe a route ends at stands (x, then y, then z), then by face. Where two ways to a pipe cost the same
 * and cross as many pipes, the way taken is the one that enters it from the lesser position. So the routes, their
 * order and the ways they take depend only on the pipes and their faces, not on the order anything was added or asked.
 *
 * <p>The search goes only as far as it is asked to and picks up where it stopped, so a caller that is satisfied by
 * the first few routes, or that cannot use a route beyond some cost, never pays for the rest of the group. It steps
 * from junction to junction, crossing each {@link Run} between them at once.
 *
 * <p>A search is good until something changes at a pipe it has reached, or along a stretch it has looked at. From then
 * on it is {@link #stale()}: it still answers with the routes it had found, so a caller part-way through them can
 * finish, but it finds no more, and the graph hands out a new search the next time it is asked. Routes found are
 * never changed or taken back. A change beyond what the search has reached leaves it standing, however much of the
 * group lies between: no pipe weighs less than nothing, so nothing that far out comes before what it has found.
 *
 * <p>A junction a search has reached has a <em>place</em> in it, a number. A route is read back from its
 * {@link Route#end()} with {@link #pipe}, {@link #run} and {@link #before}, junction by junction to the source,
 * without anything being built for it.
 */
public final class RouteSearch {

    private final PipeGraph graph;
    private final PipeNode source;
    /** The group of the source when this search last made sure of itself; it only tells when to make sure again. */
    private PipeGroup group;
    /** What the graph's count of touches stood at when this search last made sure nothing it had reached was touched. */
    private long sureAt;
    /** Set once something this search had reached was touched: it finds nothing more. */
    private boolean done;

    /** For each face, how the position on its far side ranks among the six, least first: the face a way enters by. */
    private static final int[] RANK = {1, 4, 2, 3, 0, 5};

    /**
     * Junctions the search has reached: their slot, by the pipe's number in the graph. A search that stays near its
     * source keeps them in a small map; one that has reached an eighth as many as the graph has numbers has a table
     * of them all, which is quicker to look in and by then no larger.
     */
    private Int2IntOpenHashMap slotOf = new Int2IntOpenHashMap();

    private int[] slotTable;

    private PipeNode[] node = new PipeNode[8];
    private long[] cost = new long[8];
    private int[] pipes = new int[8];
    private int[] parent = new int[8];
    /** The run crossed from the parent to reach the junction, or null where the two are joined directly. */
    private Run[] via = new Run[8];
    /** Whether {@link #via} was crossed from its first end to its last. */
    private boolean[] forwards = new boolean[8];
    /** The face of the junction the way to it enters by. */
    private byte[] entered = new byte[8];

    private boolean[] settled = new boolean[8];
    private int slots;
    private int settledCount;

    /** A heap of reached junctions not yet settled, least first; an entry whose junction has since improved is skipped. */
    private long[] heapCost = new long[8];

    private int[] heapPipes = new int[8];
    /** Where each entry's junction stands, kept beside the entry so that equal entries are ordered without a look. */
    private int[] heapX = new int[8];

    private int[] heapY = new int[8];
    private int[] heapZ = new int[8];
    private int[] heapSlot = new int[8];
    private int heapSize;

    private final ArrayList<Route> routes = new ArrayList<>();

    /** The tick this search was last asked for a route, for the owner to drop searches nobody uses. */
    public long lastUsed;

    /** Whatever the owner works out from this search's routes and wants to find again; it goes with the search. */
    public Object memo;

    RouteSearch(PipeGraph graph, PipeGroup group, PipeNode source) {
        this.graph = graph;
        this.group = group;
        this.sureAt = graph.touches();
        this.source = source;
        this.slotOf.defaultReturnValue(-1);
        push(reach(source, source.weight, 1, -1, null, false, 0));
    }

    /**
     * Whether something this search had reached has changed since it reached it. A change anywhere else leaves the
     * search standing: it had not come that far, and reads the graph as it is when it does.
     */
    public boolean stale() {
        if (done) return true;
        if (!group.stale && group.touched <= sureAt) return false;
        // something in the group changed: was it anything this search has reached? Its own pipe, taken out, is.
        for (int slot = 0; slot < slots; slot++) {
            if (node[slot].touched > sureAt) return done = true;
        }
        group = graph.group(source);
        sureAt = graph.touches();
        return false;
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

    /** The junction at a place in this search. */
    public PipeNode pipe(int place) {
        return node[place];
    }

    /** The place of the junction the way to {@code place} comes from; -1 for the pipe the search started at. */
    public int before(int place) {
        return parent[place];
    }

    /** The run crossed between {@link #before} and {@code place}, or null where the two junctions are joined directly. */
    public Run run(int place) {
        return via[place];
    }

    /** Whether {@link #run} is crossed from its first pipe to its last on the way to {@code place}. */
    public boolean forwards(int place) {
        return forwards[place];
    }

    /** The face of the junction at {@code place} that the way to it enters by; meaningless for the source. */
    public int enteredBy(int place) {
        return entered[place];
    }

    /** The face of the junction {@link #before} {@code place} that the way to {@code place} leaves it by. */
    public int leftBy(int place) {
        Run run = via[place];
        if (run == null) return entered[place] ^ 1;
        return (forwards[place] ? run.faceToA : run.faceToB) ^ 1;
    }

    /** The weights of every pipe on the way to {@code place}, the junction there included. */
    public long costAt(int place) {
        return cost[place];
    }

    /** How many junctions the search has settled so far. */
    public int explored() {
        return settledCount;
    }

    /** Settles junctions until a route is found; false when none is left to find under {@code bound}. */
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
                Run run = null;
                boolean along = false;
                int enter = face ^ 1;
                long nextCost = entryCost;
                int nextPipes = entryPipes;
                if (PipeGraph.inside(next)) {
                    run = PipeGraph.runOf(next);
                    if (run == null) continue;
                    along = run.nodes[0] == next && (run.nodes.length > 1 || run.a == at);
                    next = along ? run.b : run.a;
                    // a run that comes back to where it left is never the cheapest way anywhere
                    if (next == at) continue;
                    enter = (along ? run.faceToB : run.faceToA) ^ 1;
                    nextCost += run.cost;
                    nextPipes += run.nodes.length;
                }
                if ((next.blocked & (1 << enter)) != 0) continue;
                nextCost += next.weight;
                nextPipes++;
                int nextSlot =
                        slotTable == null ? slotOf.get(next.id) : next.id < slotTable.length ? slotTable[next.id] : -1;
                if (nextSlot < 0) {
                    push(reach(next, nextCost, nextPipes, slot, run, along, enter));
                } else if (!settled[nextSlot]) {
                    boolean better =
                            nextCost < cost[nextSlot] || (nextCost == cost[nextSlot] && nextPipes < pipes[nextSlot]);
                    boolean sameByLesserFace = nextCost == cost[nextSlot]
                            && nextPipes == pipes[nextSlot]
                            && RANK[enter] < RANK[entered[nextSlot]];
                    if (better || sameByLesserFace) {
                        cost[nextSlot] = nextCost;
                        pipes[nextSlot] = nextPipes;
                        parent[nextSlot] = slot;
                        via[nextSlot] = run;
                        forwards[nextSlot] = along;
                        entered[nextSlot] = (byte) enter;
                        if (better) push(nextSlot);
                    }
                }
            }
        }
        return routes.size() > before;
    }

    private int reach(PipeNode pipe, long pipeCost, int pipeCount, int from, Run run, boolean along, int enter) {
        if (slots == node.length) {
            int size = slots * 2;
            node = Arrays.copyOf(node, size);
            cost = Arrays.copyOf(cost, size);
            pipes = Arrays.copyOf(pipes, size);
            parent = Arrays.copyOf(parent, size);
            via = Arrays.copyOf(via, size);
            forwards = Arrays.copyOf(forwards, size);
            entered = Arrays.copyOf(entered, size);
            settled = Arrays.copyOf(settled, size);
        }
        int slot = slots++;
        node[slot] = pipe;
        cost[slot] = pipeCost;
        pipes[slot] = pipeCount;
        parent[slot] = from;
        via[slot] = run;
        forwards[slot] = along;
        entered[slot] = (byte) enter;
        if (slotTable == null && slots > graph.idLimit() >> 3) {
            slotTable = new int[graph.idLimit()];
            Arrays.fill(slotTable, -1);
            for (int reached = 0; reached < slots - 1; reached++) slotTable[node[reached].id] = reached;
            slotOf = null;
        }
        if (slotTable == null) {
            slotOf.put(pipe.id, slot);
        } else {
            if (pipe.id >= slotTable.length) {
                // pipes added since the table was made
                int had = slotTable.length;
                slotTable = Arrays.copyOf(slotTable, graph.idLimit());
                Arrays.fill(slotTable, had, slotTable.length, -1);
            }
            slotTable[pipe.id] = slot;
        }
        return slot;
    }

    /** Fills {@code path} with every pipe on the way to {@code slot}, the pipes inside runs included. */
    void fillPath(int slot, PipeNode[] path) {
        int i = path.length - 1;
        while (slot >= 0) {
            path[i--] = node[slot];
            Run run = via[slot];
            if (run != null) {
                if (forwards[slot]) {
                    for (int place = run.nodes.length - 1; place >= 0; place--) path[i--] = run.nodes[place];
                } else {
                    for (int place = 0; place < run.nodes.length; place++) path[i--] = run.nodes[place];
                }
            }
            slot = parent[slot];
        }
    }

    private void push(int slot) {
        if (heapSize == heapCost.length) {
            int size = heapSize * 2;
            heapCost = Arrays.copyOf(heapCost, size);
            heapPipes = Arrays.copyOf(heapPipes, size);
            heapX = Arrays.copyOf(heapX, size);
            heapY = Arrays.copyOf(heapY, size);
            heapZ = Arrays.copyOf(heapZ, size);
            heapSlot = Arrays.copyOf(heapSlot, size);
        }
        long entryCost = cost[slot];
        int entryPipes = pipes[slot];
        PipeNode pipe = node[slot];
        int at = heapSize++;
        while (at > 0) {
            int up = (at - 1) >> 1;
            if (!less(entryCost, entryPipes, pipe.x, pipe.y, pipe.z, up)) break;
            move(up, at);
            at = up;
        }
        set(at, entryCost, entryPipes, pipe.x, pipe.y, pipe.z, slot);
    }

    private void pop() {
        int last = --heapSize;
        if (last == 0) return;
        long entryCost = heapCost[last];
        int entryPipes = heapPipes[last];
        int x = heapX[last];
        int y = heapY[last];
        int z = heapZ[last];
        int slot = heapSlot[last];
        int at = 0;
        while (true) {
            int child = 2 * at + 1;
            if (child >= last) break;
            if (child + 1 < last
                    && less(
                            heapCost[child + 1],
                            heapPipes[child + 1],
                            heapX[child + 1],
                            heapY[child + 1],
                            heapZ[child + 1],
                            child)) {
                child++;
            }
            if (less(entryCost, entryPipes, x, y, z, child)) break;
            move(child, at);
            at = child;
        }
        set(at, entryCost, entryPipes, x, y, z, slot);
    }

    /**
     * Whether an entry comes before the one at {@code other} in the heap: by cost, then pipes, then where its
     * junction stands. No two entries that count are equal in all of these, a junction having one entry that counts.
     */
    private boolean less(long aCost, int aPipes, int x, int y, int z, int other) {
        if (aCost != heapCost[other]) return aCost < heapCost[other];
        if (aPipes != heapPipes[other]) return aPipes < heapPipes[other];
        if (x != heapX[other]) return x < heapX[other];
        if (y != heapY[other]) return y < heapY[other];
        return z < heapZ[other];
    }

    private void move(int from, int to) {
        heapCost[to] = heapCost[from];
        heapPipes[to] = heapPipes[from];
        heapX[to] = heapX[from];
        heapY[to] = heapY[from];
        heapZ[to] = heapZ[from];
        heapSlot[to] = heapSlot[from];
    }

    private void set(int at, long entryCost, int entryPipes, int x, int y, int z, int slot) {
        heapCost[at] = entryCost;
        heapPipes[at] = entryPipes;
        heapX[at] = x;
        heapY[at] = y;
        heapZ[at] = z;
        heapSlot[at] = slot;
    }
}
