package gregtech.common.pipelike.beam.net;

import gregtech.api.pipenet.engine.PipeNode;
import gregtech.api.pipenet.engine.Route;
import gregtech.api.pipenet.engine.RouteSearch;
import gregtech.common.pipelike.beam.tile.TileEntityBeamPipe;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Serves one face of a beam pipe, or its unsided queries: it finds the endpoint at the other end of the line and
 * lights the line while requests reach that endpoint. The family's handler is the capability the pipe exposes, and
 * forwards each request to the endpoint's capability. Where the family's pipes run on a pipe graph the handler has no
 * net, and reads the line from the graph.
 */
public abstract class BeamNetHandler<NetType extends BeamPipeNet<?, RouteType>, RouteType extends BeamRoutePath<?>> {

    private NetType net;
    private TileEntityBeamPipe<?, ?, NetType> pipe;
    private final EnumFacing facing;

    protected BeamNetHandler(
            NetType net, @NotNull TileEntityBeamPipe<?, ?, NetType> pipe, @Nullable EnumFacing facing) {
        this.net = net;
        this.pipe = pipe;
        this.facing = facing;
    }

    public void updateNetwork(NetType net) {
        this.net = net;
    }

    public void updatePipe(@NotNull TileEntityBeamPipe<?, ?, NetType> pipe) {
        this.pipe = pipe;
    }

    public NetType getNet() {
        return net;
    }

    /**
     * The route from this handler's face to the endpoint at the other end of the line; null when there is none, or
     * when the pipe is removed, unloaded, replaced, on a client or in no net.
     */
    @Nullable
    protected RouteType getRoute() {
        if (pipe == null
                || pipe.isInvalid()
                || !pipe.hasWorld()
                || pipe.getWorld().isRemote
                || !pipe.getWorld().isBlockLoaded(pipe.getPipePos())
                || pipe.getWorld().getTileEntity(pipe.getPipePos()) != pipe) {
            return null;
        }
        if (pipe.runsOnGraph()) return routeOnGraph();

        this.net = pipe.getPipeNet();
        if (net == null || !net.isValid()) return null;
        return net.getNetData(pipe.getPipePos(), facing);
    }

    /** Whether a query that names no face has a route. */
    protected boolean answersUnsided() {
        return true;
    }

    /**
     * Where a face stands in the order the family tries a pipe's faces in. Of two ends of a line equally far from
     * the pipe asked, a request goes to the one whose way parts from the other's through the earlier face.
     */
    protected int faceRank(int face) {
        return face;
    }

    /** Whether a request that entered the source through {@code entry} can take a route the graph found. */
    protected boolean follows(PipeNode source, @Nullable EnumFacing entry, Route route) {
        return true;
    }

    /** The family's route to the endpoint at a face of a pipe of the line, {@code distance} pipes from the source. */
    protected abstract RouteType createRoute(
            TileEntityBeamPipe<?, ?, ?> targetPipe, EnumFacing faceToHandler, int distance);

    /** What a search keeps of the routes found from its pipe: one for each face asked, and one for no face. */
    private static final class LineRoutes {

        private static final Object NONE = new Object();

        private final Object[] bySide = new Object[EnumFacing.VALUES.length + 1];
    }

    @Nullable
    @SuppressWarnings("unchecked")
    private RouteType routeOnGraph() {
        if (facing == null && !answersUnsided()) return null;
        PipeNode source = pipe.lineNode();
        if (source == null) return null;
        RouteSearch search = pipe.pipeGraph().routes(source);
        search.lastUsed = pipe.getWorld().getTotalWorldTime();
        LineRoutes routes;
        if (search.memo instanceof LineRoutes kept) {
            routes = kept;
        } else {
            routes = new LineRoutes();
            search.memo = routes;
        }
        int side = facing == null ? EnumFacing.VALUES.length : facing.getIndex();
        Object known = routes.bySide[side];
        if (known == null) {
            // a beam pipe never changes its tile for another, so the route can keep the tile it ends at
            Route route = nearest(search, source);
            known = route != null && route.target.payload instanceof TileEntityBeamPipe<?, ?, ?> targetPipe
                    ? createRoute(targetPipe, EnumFacing.VALUES[route.face], route.pipes)
                    : LineRoutes.NONE;
            routes.bySide[side] = known;
        }
        return known == LineRoutes.NONE ? null : (RouteType) known;
    }

    /**
     * The route to the nearest endpoint, counted in pipes, that a request from this handler's face can take, the
     * endpoint at that face excepted; of those equally near, the one the family's walk would have met first.
     */
    @Nullable
    private Route nearest(RouteSearch search, PipeNode source) {
        int entry = facing == null ? -1 : facing.getIndex();
        Route nearest = null;
        for (int index = 0; ; index++) {
            Route route = search.get(index, Long.MAX_VALUE);
            // routes come nearest first, so the first that is farther ends the looking
            if (route == null || nearest != null && route.pipes != nearest.pipes) return nearest;
            if (route.target == source && route.face == entry) continue; // not back to whoever asks
            if (!follows(source, facing, route)) continue;
            if (nearest == null || metBefore(route, nearest)) nearest = route;
        }
    }

    /**
     * Whether, of two routes over as many pipes, the walk would have met the first before the second: the routes run
     * together up to some pipe, and the one that leaves that pipe through the earlier face is met first.
     */
    private boolean metBefore(Route first, Route second) {
        PipeNode[] firstPath = first.path();
        PipeNode[] secondPath = second.path();
        for (int step = 1; step < firstPath.length; step++) {
            if (firstPath[step] == secondPath[step]) continue;
            return faceRank(faceTowards(firstPath[step - 1], firstPath[step]))
                    < faceRank(faceTowards(secondPath[step - 1], secondPath[step]));
        }
        return faceRank(first.face) < faceRank(second.face);
    }

    /** The face of a pipe that the pipe next to it stands at. */
    private static int faceTowards(PipeNode from, PipeNode to) {
        if (to.y != from.y) return to.y < from.y ? 0 : 1;
        if (to.z != from.z) return to.z < from.z ? 2 : 3;
        return to.x < from.x ? 4 : 5;
    }

    /** Lights the loaded pipes of the line, after a request through {@link #getRoute} reached the endpoint. */
    protected void setPipesActive() {
        if (pipe.runsOnGraph()) {
            pipe.lightLine();
            return;
        }
        // every request arrives here; walking the whole line once a second keeps it lit
        World world = pipe.getWorld();
        if (!net.shouldMarkActive(world.getTotalWorldTime())) return;
        for (BlockPos pos : net.getAllNodes().keySet()) {
            // the family's pipes, told apart by their pipe type as the pipe net framework does
            if (world.isBlockLoaded(pos)
                    && world.getTileEntity(pos) instanceof TileEntityBeamPipe<?, ?, ?> line
                    && line.getPipeTypeClass() == pipe.getPipeTypeClass()) {
                line.setActive(true, 100);
            }
        }
    }
}
