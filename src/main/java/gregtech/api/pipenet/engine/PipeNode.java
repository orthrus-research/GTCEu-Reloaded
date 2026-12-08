package gregtech.api.pipenet.engine;

/**
 * One pipe in a {@link PipeGraph}. A face is a number from 0 to 5 in the order down, up, north, south, west, east, so
 * the opposite of face {@code f} is {@code f ^ 1}; a set of faces is a mask with bit {@code f} for face {@code f}.
 */
public final class PipeNode {

    public final int x;
    public final int y;
    public final int z;

    /** Whatever the owner of the graph keeps for this pipe; the graph never reads it. */
    public Object payload;

    int open;
    int blocked;
    int endpoints;
    int mark;
    long weight;
    boolean removed;
    /** What kind of pipe this is to its owner; pipes of different kinds are never put in one run. */
    Object kind;
    /** Set for a pipe that must stay a junction whatever its joins, such as one routes are searched from. */
    boolean pinned;
    /** Set while the owner wants the pipe to be a junction, such as one with something fitted to it. */
    boolean held;

    /** The pipe joined to this one at each face, or null. */
    final PipeNode[] joined = new PipeNode[PipeGraph.FACES];
    /** The faces a pipe is joined at. */
    int joins;

    /** The run this pipe was last found inside, which may have ended since; null for a junction. */
    Run run;
    /** This pipe's place in {@link #run}. */
    int place;

    /** The connected group this pipe was last found in; null or stale until the next search from it. */
    PipeGroup group;
    /** This pipe's number in its graph, which no other pipe has while this one is in it. */
    int id;
    /**
     * The graph's count of changes when something last changed at this pipe that a search which had looked at it
     * could have answered differently for.
     */
    long touched;
    /** The number of the search that last looked this pipe up, and the slot it has there; -1 if it has none. */
    long slotIn;

    int slotAt;
    /** The routes last searched from this pipe. */
    RouteSearch search;
    /** This pipe's place among the graph's pipes that have a search; -1 while it has none. */
    int searchedAt = -1;
    /** This pipe's place among the graph's pipes that are open towards something that is no pipe; -1 if it is not. */
    int openToOthersAt = -1;

    PipeNode(int x, int y, int z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    /** The faces this pipe is open at, towards pipes and towards anything else. */
    public int open() {
        return open;
    }

    /** The faces nothing may enter this pipe through. */
    public int blocked() {
        return blocked;
    }

    /** The open faces where something outside the network takes what the network carries. */
    public int endpoints() {
        return endpoints;
    }

    public int mark() {
        return mark;
    }

    /** What crossing this pipe costs a route. */
    public long weight() {
        return weight;
    }

    /** The pipe joined to this one at {@code face}, or null. */
    public PipeNode joined(int face) {
        return joined[face];
    }

    /** What the owner said this pipe's kind is; null if it said nothing. */
    public Object kind() {
        return kind;
    }

    /** The run this pipe is inside, if one has been worked out and still stands; null otherwise, and for a junction. */
    public Run run() {
        Run in = run;
        return in == null || in.ended ? null : in;
    }

    /** This pipe's place in {@link #run()}, counted from the run's first end. */
    public int placeInRun() {
        return place;
    }

    /** Whether the pipe has been taken out of its graph. */
    public boolean removed() {
        return removed;
    }

    @Override
    public String toString() {
        return "pipe at " + x + "," + y + "," + z;
    }
}
