package gregtech.api.pipenet.engine;

/**
 * A stretch of plain pipes between two junctions: each pipe of it is joined to exactly two others, is open nowhere
 * else, blocks no face, and is of the same kind as both. Nothing can enter or leave a network inside a run, so a route
 * that enters it at one end leaves it at the other, and a search crosses it in one step however long it is.
 *
 * <p>A run stands until one of its pipes, a junction at its ends, or a pipe beside either changes. Then it has
 * {@link #ended()}: it keeps its pipes as they were, for whoever is part-way through a route across it, and the
 * stretch is worked out again when a search next comes to it.
 */
public final class Run {

    /** Whatever the owner of the graph keeps for the run, such as what crossed it lately. */
    public Object payload;

    /** The pipes of the run in order, from the one beside {@link #a} to the one beside {@link #b}. */
    final PipeNode[] nodes;

    final PipeNode a;
    final PipeNode b;
    /** The face of the first pipe that looks at {@link #a}, and of the last that looks at {@link #b}. */
    final int faceToA;

    final int faceToB;
    /** The weights of the run's pipes; the junctions at its ends are not counted. */
    final long cost;

    boolean ended;

    Run(PipeNode[] nodes, PipeNode a, int faceToA, PipeNode b, int faceToB, long cost) {
        this.nodes = nodes;
        this.a = a;
        this.faceToA = faceToA;
        this.b = b;
        this.faceToB = faceToB;
        this.cost = cost;
    }

    /** How many pipes the run has. */
    public int length() {
        return nodes.length;
    }

    /** The pipe at {@code place}, counted from the first end. */
    public PipeNode pipe(int place) {
        return nodes[place];
    }

    /** The weights of the run's pipes together. */
    public long cost() {
        return cost;
    }

    /** Whether something changed so that these pipes are no longer one run; an ended run never stands again. */
    public boolean ended() {
        return ended;
    }

    @Override
    public String toString() {
        return "run of " + nodes.length + " from " + nodes[0] + " to " + nodes[nodes.length - 1];
    }
}
