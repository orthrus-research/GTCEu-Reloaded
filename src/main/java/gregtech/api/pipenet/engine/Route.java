package gregtech.api.pipenet.engine;

/** A way from the pipe a search started at to an endpoint: the face {@link #face} of the pipe {@link #target}. */
public final class Route {

    public final PipeNode target;
    public final int face;
    /** The weights of every pipe on the route, the first and the last included. */
    public final long cost;
    /** How many pipes the route crosses, the first and the last included. */
    public final int pipes;

    /**
     * Whatever the owner of the graph works out once for the route and wants to find again, such as the least rating
     * of the pipes on it. A route is found anew after any change to its group, so what is kept here goes with it.
     */
    public Object memo;

    private final RouteSearch search;
    private final int slot;

    Route(RouteSearch search, int slot, PipeNode target, int face, long cost, int pipes) {
        this.search = search;
        this.slot = slot;
        this.target = target;
        this.face = face;
        this.cost = cost;
        this.pipes = pipes;
    }

    /**
     * The route's last junction as a place in its search, from which {@link RouteSearch#pipe}, {@link RouteSearch#run}
     * and {@link RouteSearch#before} read the route back to its source without building anything.
     */
    public int end() {
        return slot;
    }

    /** The search this route was found by. */
    public RouteSearch search() {
        return search;
    }

    /** The pipes of the route in order, from the pipe the search started at to {@link #target}; built on every call. */
    public PipeNode[] path() {
        PipeNode[] path = new PipeNode[pipes];
        search.fillPath(slot, path);
        return path;
    }

    @Override
    public String toString() {
        return "route to face " + face + " of " + target + ", cost " + cost + ", " + pipes + " pipes";
    }
}
