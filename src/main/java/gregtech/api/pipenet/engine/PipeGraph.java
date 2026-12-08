package gregtech.api.pipenet.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.function.Consumer;

/**
 * The pipes of one kind in one world, and the routes between them. It knows positions, faces and numbers, and nothing
 * of blocks or tiles: its owner tells it of every pipe that comes and goes and of every face that opens or closes.
 *
 * <p>Two pipes side by side are joined when each is open towards the other and their marks agree: equal, or either
 * the default. A route crosses joins, and enters no pipe through a face that pipe has blocked. Which pipes are joined
 * into one group is worked out when a route is first asked for, and again after a change; nothing is repaired in
 * place, so a change costs nothing until the next route is wanted.
 *
 * <p>For one thread: the server's.
 */
public final class PipeGraph {

    public static final int FACES = 6;
    public static final int ALL_FACES = (1 << FACES) - 1;
    public static final int DEFAULT_MARK = 0;

    private static final int[] DX = {0, 0, 0, 0, -1, 1};
    private static final int[] DY = {-1, 1, 0, 0, 0, 0};
    private static final int[] DZ = {0, 0, -1, 1, 0, 0};

    private record Position(int x, int y, int z) {}

    private final HashMap<Position, PipeNode> nodes = new HashMap<>();

    /** Adds a pipe; throws when there is one at the position already. */
    public PipeNode add(int x, int y, int z, int open, int blocked, int mark, long weight) {
        if (weight < 0) throw new IllegalArgumentException("a pipe's weight cannot be negative: " + weight);
        PipeNode node = new PipeNode(x, y, z);
        if (nodes.putIfAbsent(new Position(x, y, z), node) != null) {
            throw new IllegalStateException("there is a pipe at " + x + "," + y + "," + z + " already");
        }
        node.open = open & ALL_FACES;
        node.blocked = blocked & ALL_FACES;
        node.mark = mark;
        node.weight = weight;
        rejoin(node);
        return node;
    }

    /** The pipe at a position, or null. */
    public PipeNode at(int x, int y, int z) {
        return nodes.get(new Position(x, y, z));
    }

    public int size() {
        return nodes.size();
    }

    /** Takes a pipe out; its routes and those of the pipes it was joined to are found again when next wanted. */
    public void remove(PipeNode node) {
        if (node.removed) return;
        if (nodes.remove(new Position(node.x, node.y, node.z)) != node) {
            throw new IllegalStateException(node + " is not in this graph");
        }
        node.removed = true;
        changed(node);
        for (int face = 0; face < FACES; face++) {
            PipeNode other = node.joined[face];
            if (other == null) continue;
            other.joined[face ^ 1] = null;
            node.joined[face] = null;
            changed(other);
        }
    }

    /** Sets the faces a pipe is open at. */
    public void setOpen(PipeNode node, int open) {
        open &= ALL_FACES;
        if (node.open == open) return;
        node.open = open;
        // an endpoint is only met through an open face, so routes may end elsewhere now even if no join changed
        changed(node);
        rejoin(node);
    }

    /** Sets the faces nothing may enter a pipe through. */
    public void setBlocked(PipeNode node, int blocked) {
        blocked &= ALL_FACES;
        if (node.blocked == blocked) return;
        node.blocked = blocked;
        changed(node);
    }

    public void setMark(PipeNode node, int mark) {
        if (node.mark == mark) return;
        node.mark = mark;
        rejoin(node);
    }

    public void setWeight(PipeNode node, long weight) {
        if (weight < 0) throw new IllegalArgumentException("a pipe's weight cannot be negative: " + weight);
        if (node.weight == weight) return;
        node.weight = weight;
        changed(node);
    }

    /** Says whether something outside the network takes what it carries at a face of a pipe. */
    public void setEndpoint(PipeNode node, int face, boolean present) {
        int bit = 1 << face;
        if (((node.endpoints & bit) != 0) == present) return;
        node.endpoints ^= bit;
        // the pipes and joins stand; only where routes end has changed
        if (node.group != null) node.group.epoch++;
    }

    /**
     * The routes from a pipe: the search it already has if nothing changed since, else a new one. Ask again for
     * every use rather than keeping the answer, and ask again when a search in hand turns {@link RouteSearch#stale()}.
     */
    public RouteSearch routes(PipeNode source) {
        if (source.removed) throw new IllegalStateException(source + " has been removed");
        PipeGroup group = source.group;
        if (group == null || group.stale) group = find(source);
        RouteSearch search = source.search;
        if (search == null || search.stale()) {
            search = new RouteSearch(group, source);
            source.search = search;
        }
        return search;
    }

    /** How many pipes are joined, directly or through others, to a pipe, itself included. */
    public int groupSize(PipeNode node) {
        return group(node).size;
    }

    /** The group a pipe is in now, found afresh if a change made the last one stale. */
    public PipeGroup group(PipeNode node) {
        PipeGroup group = node.group;
        if (group == null || group.stale) group = find(node);
        return group;
    }

    /** Every pipe in the graph, in no particular order; the action must not add or remove pipes. */
    public void forEach(Consumer<PipeNode> action) {
        nodes.values().forEach(action);
    }

    /** Drops the search of a pipe, for an owner that sees it has not been used for long. */
    public void forget(PipeNode node) {
        node.search = null;
    }

    private void rejoin(PipeNode node) {
        for (int face = 0; face < FACES; face++) {
            PipeNode other = nodes.get(new Position(node.x + DX[face], node.y + DY[face], node.z + DZ[face]));
            boolean join = other != null
                    && (node.open & (1 << face)) != 0
                    && (other.open & (1 << (face ^ 1))) != 0
                    && (node.mark == other.mark || node.mark == DEFAULT_MARK || other.mark == DEFAULT_MARK);
            PipeNode joined = node.joined[face];
            if (join == (joined != null)) continue;
            if (join) {
                node.joined[face] = other;
                other.joined[face ^ 1] = node;
                changed(other);
            } else {
                node.joined[face] = null;
                joined.joined[face ^ 1] = null;
                changed(joined);
            }
            changed(node);
        }
    }

    private static void changed(PipeNode node) {
        if (node.group != null) node.group.stale = true;
    }

    /** Finds every pipe joined to {@code start}, directly or through others, and makes them one fresh group. */
    private static PipeGroup find(PipeNode start) {
        PipeGroup group = new PipeGroup();
        ArrayList<PipeNode> found = new ArrayList<>();
        start.group = group;
        start.index = 0;
        found.add(start);
        for (int next = 0; next < found.size(); next++) {
            PipeNode node = found.get(next);
            for (int face = 0; face < FACES; face++) {
                PipeNode other = node.joined[face];
                if (other == null || other.group == group) continue;
                other.group = group;
                other.index = found.size();
                found.add(other);
            }
        }
        group.size = found.size();
        return group;
    }
}
