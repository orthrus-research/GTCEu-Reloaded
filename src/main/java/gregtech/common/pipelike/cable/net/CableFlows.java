package gregtech.common.pipelike.cable.net;

import gregtech.api.pipenet.engine.PipeGraph;
import gregtech.api.pipenet.engine.Run;
import gregtech.common.pipelike.cable.tile.TileEntityCable;
import net.minecraft.world.World;

/**
 * What the cables of one graph keep for their runs. A run's tally stands as long as the run does; when the run ends,
 * what it kept is handed to each of its cables, so that nothing a cable would have counted for itself is lost or
 * changed by cables being put in or taken out anywhere.
 */
public final class CableFlows {

    private final PipeGraph graph;
    private final World world;

    /** The graph's count of changes when a run's tally was last begun, and the tick that was first seen changed in. */
    private long seenChanges;

    private long changedTick = Long.MIN_VALUE;

    private CableFlows(PipeGraph graph, World world) {
        this.graph = graph;
        this.world = world;
        this.seenChanges = graph.changes();
    }

    /** The flows of the cables on {@code graph}, begun when first asked for. */
    public static CableFlows of(PipeGraph graph, World world) {
        if (graph.payload instanceof CableFlows flows) return flows;
        CableFlows flows = new CableFlows(graph, world);
        graph.payload = flows;
        graph.onRunEnded(flows::runEnded);
        return flows;
    }

    /** The tally of a run that stands, begun if it had none. */
    public RunFlow of(Run run, long now) {
        if (run.payload instanceof RunFlow flow) return flow;
        TileEntityCable first = (TileEntityCable) run.pipe(0).payload;
        RunFlow flow = new RunFlow(run.length(), first.getNodeData().getLossPerBlock(), first.getMaxAmperage());
        if (graph.changes() != seenChanges) {
            seenChanges = graph.changes();
            changedTick = now;
        }
        if (changedTick == now) {
            // cables were put in or taken out this tick, so a cable of this run may have counted amperes this tick
            // already, as a junction or in a run that has ended; the run must not let them be forgotten
            for (int place = 0; place < run.length(); place++) {
                FlowTally own = ((TileEntityCable) run.pipe(place).payload).ownFlow();
                if (own != null) flow.memberTallied(now, own.amperesAt(now));
            }
        }
        run.payload = flow;
        return flow;
    }

    private void runEnded(Run run) {
        if (!(run.payload instanceof RunFlow flow)) return;
        run.payload = null;
        long now = world.getTotalWorldTime();
        if (flow.idle(now)) return;
        for (int place = 0; place < run.length(); place++) {
            if (run.pipe(place).payload instanceof TileEntityCable cable) flow.handTo(cable.ownFlowBegun(), place, now);
        }
    }
}
