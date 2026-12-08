package gregtech.api.pipenet.engine;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Objects;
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
 * <p>A stretch of plain pipes between two junctions is a {@link Run}, crossed by a search in one step. Runs change
 * nothing about which routes there are, what they cost or the way they take: they only make them cheaper to find and
 * give the owner one place to keep what holds for every pipe of a stretch.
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

    /** Whatever the owner keeps for the whole graph; the graph never reads it. */
    public Object payload;

    private Consumer<Run> runEnded;

    private long changes;

    /** Counts every {@link #touch}; a pipe and a search each remember what it stood at. */
    private long touches;

    /** The numbers of pipes taken out, to be given to the next ones added, so that the numbers in use stay few. */
    private final IntArrayList freeIds = new IntArrayList();

    private int nextId;

    private long searchSerials;

    /** The pipes with a face open towards something that is no pipe of this graph, in no particular order. */
    private final ArrayList<PipeNode> openToOthers = new ArrayList<>();

    /** The pipes routes were searched from and whose search has not been dropped, in no particular order. */
    private final ArrayList<PipeNode> searched = new ArrayList<>();

    /** A number that is different after any pipe was added, taken out or changed. */
    public long changes() {
        return changes;
    }

    /**
     * Names what is to be told of every run that ends while it has a {@link Run#payload}, so that what was kept for
     * the run can be handed on to its pipes. It is called before the change that ends the run is made, or right after;
     * it must not change the graph.
     */
    public void onRunEnded(Consumer<Run> listener) {
        this.runEnded = listener;
    }

    /** Adds a pipe; throws when there is one at the position already. */
    public PipeNode add(int x, int y, int z, int open, int blocked, int mark, long weight) {
        if (weight < 0) throw new IllegalArgumentException("a pipe's weight cannot be negative: " + weight);
        PipeNode node = new PipeNode(x, y, z);
        if (nodes.putIfAbsent(new Position(x, y, z), node) != null) {
            throw new IllegalStateException("there is a pipe at " + x + "," + y + "," + z + " already");
        }
        node.id = freeIds.isEmpty() ? nextId++ : freeIds.popInt();
        node.open = open & ALL_FACES;
        node.blocked = blocked & ALL_FACES;
        node.mark = mark;
        node.weight = weight;
        rejoin(node);
        endRunsAround(node);
        noteOpenToOthers(node);
        return node;
    }

    /** A number no search of this graph has had: they begin at one, and a pipe no search looked up bears nought. */
    long nextSearchSerial() {
        return ++searchSerials;
    }

    /** One more than the greatest number a pipe of this graph has had. */
    int idLimit() {
        return nextId;
    }

    /** What the count of touches stands at: a search that has looked at everything up to now remembers this. */
    long touches() {
        return touches;
    }

    /**
     * Says that something changed at a pipe which a search that had looked at the pipe could answer differently for.
     * A search reads the graph as it goes and never looks back, so one that has reached a touched pipe is done with,
     * while one that has not yet come that far is none the worse for the change and stands.
     *
     * <p>What a search looks at without reaching it is covered by touching what it did reach: a run is looked at
     * from the junctions at its ends, both of which are touched when it ends, and a pipe that refuses entry is looked
     * at from the pipes joined to it, which are touched when what it refuses changes.
     */
    private void touch(PipeNode node) {
        node.touched = ++touches;
        if (node.group != null) node.group.touched = touches;
    }

    private void touchJoined(PipeNode node) {
        for (int face = 0; face < FACES; face++) {
            PipeNode other = node.joined[face];
            if (other != null) touch(other);
        }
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
        endRunsAround(node);
        node.removed = true;
        freeIds.add(node.id);
        changed(node);
        for (int face = 0; face < FACES; face++) {
            PipeNode other = node.joined[face];
            if (other == null) continue;
            unjoin(node, face, other);
            changed(other);
            noteOpenToOthers(other);
        }
        noteOpenToOthers(node);
        dropSearch(node);
    }

    /** Sets the faces a pipe is open at. */
    public void setOpen(PipeNode node, int open) {
        open &= ALL_FACES;
        if (node.open == open) return;
        endRunsAround(node);
        node.open = open;
        // an endpoint is only met through an open face, so routes may end elsewhere now even if no join changed
        changed(node);
        rejoin(node);
        endRunsAround(node);
        noteOpenToOthers(node);
    }

    /** Sets the faces nothing may enter a pipe through. */
    public void setBlocked(PipeNode node, int blocked) {
        blocked &= ALL_FACES;
        if (node.blocked == blocked) return;
        endRunsAround(node);
        node.blocked = blocked;
        changed(node);
        // a search that was refused entry here never reached this pipe; it stood at one joined to it
        touchJoined(node);
    }

    public void setMark(PipeNode node, int mark) {
        if (node.mark == mark) return;
        endRunsAround(node);
        node.mark = mark;
        rejoin(node);
        endRunsAround(node);
    }

    public void setWeight(PipeNode node, long weight) {
        if (weight < 0) throw new IllegalArgumentException("a pipe's weight cannot be negative: " + weight);
        if (node.weight == weight) return;
        endRunsAround(node);
        node.weight = weight;
        changed(node);
    }

    /**
     * Says what kind of pipe this is: anything with an {@code equals}, or null. Routes do not depend on it; it keeps
     * pipes of different kinds out of one {@link Run}, so that what the owner keeps for a run holds for all its pipes.
     */
    public void setKind(PipeNode node, Object kind) {
        if (Objects.equals(node.kind, kind)) return;
        endRunsAround(node);
        node.kind = kind;
        changed(node);
        // a junction beside this pipe may be one for being of another kind, and no more now, or the other way about
        touchJoined(node);
    }

    /** Makes a pipe a junction for as long as it is in the graph, whatever its joins. Routes do not depend on it. */
    public void pin(PipeNode node) {
        if (node.pinned) return;
        // a pipe that is a junction anyway stays what it was, and the runs beside it stand; one inside a run was
        // reached by no search, and ending its run tells those that crossed it
        if (inside(node)) endRunsAround(node);
        node.pinned = true;
    }

    /** Says whether something outside the network takes what it carries at a face of a pipe. */
    public void setEndpoint(PipeNode node, int face, boolean present) {
        int bit = 1 << face;
        if (((node.endpoints & bit) != 0) == present) return;
        node.endpoints ^= bit;
        // the pipes and joins stand; only where routes end has changed
        touch(node);
    }

    /**
     * Makes a pipe a junction for as long as {@code held} is set, whatever its joins: for a pipe that differs from
     * its neighbours in a way the owner's routes care about. Routes themselves do not depend on it.
     */
    public void hold(PipeNode node, boolean held) {
        if (node.held == held) return;
        // only a pipe that is, or becomes, the inside of a run changes any run; a junction anyway stays what it was
        if (held && inside(node)) endRunsAround(node);
        node.held = held;
        if (!held && inside(node)) endRunsAround(node);
        // the routes through it are the same either way, but a search that has it as a junction, or does not, tells
        // its owner so
        touch(node);
    }

    /**
     * Says that something about a pipe changed that the graph does not know of but the routes' owner does, so that
     * the searches that have come by the pipe are made anew and with them whatever the owner worked out from them.
     */
    public void renew(PipeNode node) {
        touch(node);
        // a search that crossed a run this pipe is inside never reached the pipe; it stood at the run's ends
        Run run = node.run;
        if (run != null && !run.ended && inside(node)) {
            touch(run.a);
            touch(run.b);
        }
    }

    /**
     * The routes from a pipe: the search it already has if nothing changed since, else a new one. Ask again for
     * every use rather than keeping the answer, and ask again when a search in hand turns {@link RouteSearch#stale()}.
     */
    public RouteSearch routes(PipeNode source) {
        if (source.removed) throw new IllegalStateException(source + " has been removed");
        // a search starts at a junction; a pipe that takes something in is one already, having a face open to it
        pin(source);
        RouteSearch search = source.search;
        if (search == null || search.stale()) {
            search = new RouteSearch(this, group(source), source);
            source.search = search;
            if (source.searchedAt < 0) {
                source.searchedAt = searched.size();
                searched.add(source);
            }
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

    /**
     * Every pipe that has a face open towards something that is no pipe of this graph, in no particular order: the
     * pipes a route can end at, now or once something stands at such a face. The action may tell the graph where
     * routes end; if it changes pipes or faces, a pipe may be passed by or come up twice.
     */
    public void forEachOpenToOthers(Consumer<PipeNode> action) {
        for (int i = openToOthers.size() - 1; i >= 0; i--) {
            if (i < openToOthers.size()) action.accept(openToOthers.get(i));
        }
    }

    /** Puts a pipe among those open to others, or takes it out, to match its faces and joins as they are now. */
    private void noteOpenToOthers(PipeNode node) {
        boolean is = !node.removed && (node.open & ~node.joins) != 0;
        if (is == (node.openToOthersAt >= 0)) return;
        if (is) {
            node.openToOthersAt = openToOthers.size();
            openToOthers.add(node);
        } else {
            node.openToOthersAt = takeOut(openToOthers, node.openToOthersAt, true);
        }
    }

    /** Takes the pipe at a place out of one of the two lists, moving the last into its place; answers -1. */
    private static int takeOut(ArrayList<PipeNode> list, int place, boolean openToOthers) {
        PipeNode last = list.remove(list.size() - 1);
        if (place < list.size()) {
            list.set(place, last);
            if (openToOthers) last.openToOthersAt = place;
            else last.searchedAt = place;
        }
        return -1;
    }

    private void dropSearch(PipeNode node) {
        node.search = null;
        if (node.searchedAt >= 0) node.searchedAt = takeOut(searched, node.searchedAt, false);
    }

    /**
     * Drops every search that was last used before {@code tick} or that a change has made stale, for an owner that
     * calls this now and then. A search is as large as the part of its group it has reached, and one that nobody
     * asks for again would otherwise be kept for as long as its pipe stands. A search dropped is made again when it
     * is next asked for.
     *
     * @return how many searches were dropped
     */
    public int forgetSearchesUnusedSince(long tick) {
        int dropped = 0;
        for (int i = searched.size() - 1; i >= 0; i--) {
            PipeNode node = searched.get(i);
            RouteSearch search = node.search;
            if (search.lastUsed < tick || search.stale()) {
                dropSearch(node);
                dropped++;
            }
        }
        return dropped;
    }

    /** Drops the search of a pipe, for an owner that sees it has not been used for long. */
    public void forget(PipeNode node) {
        dropSearch(node);
    }

    /**
     * Makes and breaks the joins of a pipe to match its faces and those of the pipes beside it. The caller ends the
     * runs around the pipe before and after: before reaches the pipes it stops being joined to, after the new ones.
     */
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
                node.joins |= 1 << face;
                other.joins |= 1 << (face ^ 1);
                changed(other);
                noteOpenToOthers(other);
            } else {
                unjoin(node, face, joined);
                changed(joined);
                noteOpenToOthers(joined);
            }
            changed(node);
        }
        noteOpenToOthers(node);
    }

    private static void unjoin(PipeNode node, int face, PipeNode other) {
        node.joined[face] = null;
        other.joined[face ^ 1] = null;
        node.joins &= ~(1 << face);
        other.joins &= ~(1 << (face ^ 1));
    }

    /**
     * Whether a pipe is inside a run rather than a junction: joined to exactly two pipes and open nowhere else, with
     * no blocked face, neither pinned nor held, and of the same kind as both pipes it is joined to. A face open to something that
     * is not a pipe makes a junction whether or not anything takes from the network there, so an endpoint that comes
     * or goes never changes a run.
     */
    static boolean inside(PipeNode node) {
        int joins = node.joins;
        if (node.pinned || node.held || node.blocked != 0 || node.open != joins || Integer.bitCount(joins) != 2) {
            return false;
        }
        PipeNode one = node.joined[Integer.numberOfTrailingZeros(joins)];
        PipeNode other = node.joined[31 - Integer.numberOfLeadingZeros(joins)];
        return Objects.equals(node.kind, one.kind) && Objects.equals(node.kind, other.kind);
    }

    /**
     * The run a pipe that is {@link #inside} is in, worked out if it was not known or had ended; null for a ring of
     * nothing but such pipes, which no route can reach.
     */
    static Run runOf(PipeNode start) {
        Run known = start.run;
        if (known != null && !known.ended) return known;
        // walk to one end
        PipeNode first = start;
        int face = Integer.numberOfTrailingZeros(start.joins);
        for (PipeNode next = first.joined[face]; inside(next); next = first.joined[face]) {
            if (next == start) return null;
            face = Integer.numberOfTrailingZeros(next.joins & ~(1 << (face ^ 1)));
            first = next;
        }
        PipeNode a = first.joined[face];
        int faceToA = face;
        // and from there to the other, counting the pipes
        ArrayList<PipeNode> found = new ArrayList<>();
        long cost = 0;
        PipeNode at = first;
        face = Integer.numberOfTrailingZeros(first.joins & ~(1 << faceToA));
        while (true) {
            found.add(at);
            cost += at.weight;
            PipeNode next = at.joined[face];
            if (!inside(next)) break;
            face = Integer.numberOfTrailingZeros(next.joins & ~(1 << (face ^ 1)));
            at = next;
        }
        Run run = new Run(found.toArray(new PipeNode[0]), a, faceToA, at.joined[face], face, cost);
        for (int place = 0; place < run.nodes.length; place++) {
            PipeNode node = run.nodes[place];
            if (node.run != null && !node.run.ended) {
                throw new IllegalStateException(node + " is already in " + node.run + ", found again in " + run);
            }
            node.run = run;
            node.place = place;
        }
        return run;
    }

    /**
     * Ends the runs a change at {@code node} could alter: its own, and those of every pipe it is joined to and of the
     * pipes joined to them. Whether a pipe is inside a run depends on itself and on the pipes it is joined to, and a
     * run also ends where a junction beside it stops being one, so this reaches two joins out. Called before a change
     * and, when the change can make new joins, after it as well.
     */
    private void endRunsAround(PipeNode node) {
        changes++;
        endRunsAt(node);
        for (int face = 0; face < FACES; face++) {
            PipeNode other = node.joined[face];
            if (other != null) endRunsAt(other);
        }
    }

    private void endRunsAt(PipeNode node) {
        end(node.run);
        for (int face = 0; face < FACES; face++) {
            PipeNode other = node.joined[face];
            if (other != null) end(other.run);
        }
    }

    private void end(Run run) {
        if (run == null || run.ended) return;
        run.ended = true;
        // a search that crossed the run, or looked at it and went no further, stood at one of its ends
        touch(run.a);
        touch(run.b);
        if (runEnded != null && run.payload != null) runEnded.accept(run);
    }

    /** Marks the group of a pipe whose joins or own nature changed as stale, and the pipe as touched. */
    private void changed(PipeNode node) {
        if (node.group != null) node.group.stale = true;
        touch(node);
    }

    /** Finds every pipe joined to {@code start}, directly or through others, and makes them one fresh group. */
    private static PipeGroup find(PipeNode start) {
        PipeGroup group = new PipeGroup();
        ArrayList<PipeNode> found = new ArrayList<>();
        start.group = group;
        found.add(start);
        for (int next = 0; next < found.size(); next++) {
            PipeNode node = found.get(next);
            for (int face = 0; face < FACES; face++) {
                PipeNode other = node.joined[face];
                if (other == null || other.group == group) continue;
                other.group = group;
                found.add(other);
            }
        }
        group.size = found.size();
        return group;
    }
}
