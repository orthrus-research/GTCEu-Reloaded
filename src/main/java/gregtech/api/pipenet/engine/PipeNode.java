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

    /** The pipe joined to this one at each face, or null. */
    final PipeNode[] joined = new PipeNode[PipeGraph.FACES];

    /** The connected group this pipe was last found in; null or stale until the next search from it. */
    PipeGroup group;
    /** This pipe's number within {@link #group}. */
    int index;
    /** The routes last searched from this pipe. */
    RouteSearch search;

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

    /** Whether the pipe has been taken out of its graph. */
    public boolean removed() {
        return removed;
    }

    @Override
    public String toString() {
        return "pipe at " + x + "," + y + "," + z;
    }
}
