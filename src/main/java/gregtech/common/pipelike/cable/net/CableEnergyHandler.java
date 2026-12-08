package gregtech.common.pipelike.cable.net;

import gregtech.api.capability.GregtechCapabilities;
import gregtech.api.capability.IEnergyContainer;
import gregtech.api.pipenet.engine.PipeGraph;
import gregtech.api.pipenet.engine.PipeGroup;
import gregtech.api.pipenet.engine.PipeNode;
import gregtech.api.pipenet.engine.Route;
import gregtech.api.pipenet.engine.RouteSearch;
import gregtech.api.pipenet.engine.Run;
import gregtech.api.util.GTLog;
import gregtech.api.util.GTUtility;
import gregtech.common.pipelike.cable.tile.TileEntityCable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.World;

/**
 * What a face of a cable offers. A cable holds no energy: a packet offered at the face is
 * handed, during the call, to the machines the cable's routes end at, the route that loses least first, and the call
 * answers with the amperes they took. A route that would lose all of a packet's voltage is not looked for at all.
 */
public class CableEnergyHandler implements IEnergyContainer {

    private static final EnumFacing[] FACES = EnumFacing.VALUES;

    /** What a group of cables carried in the last second, kept on the group and so started anew when it changes. */
    private static final class Flux {

        private long lastSecond;
        private long thisSecond;
        private long since;

        long perSecond(World world) {
            long now = world.getTotalWorldTime();
            if (now - since >= 20) {
                since = now;
                lastSecond = thisSecond;
                thisSecond = 0;
            }
            return lastSecond;
        }
    }

    private final TileEntityCable cable;
    private final EnumFacing facing;
    private boolean transfer;

    public CableEnergyHandler(TileEntityCable cable, EnumFacing facing) {
        this.cable = Objects.requireNonNull(cable);
        this.facing = facing;
    }

    /** This cable in its graph, when the cable is the live, loaded tile at its position; else null. */
    private PipeNode node() {
        if (cable.isInvalid()
                || !cable.hasWorld()
                || cable.getWorld().isRemote
                || !cable.getWorld().isBlockLoaded(cable.getPos())) {
            return null;
        }
        return cable.graphNode();
    }

    private Flux flux(PipeNode node) {
        PipeGroup group = cable.pipeGraph().group(node);
        if (group.payload instanceof Flux flux) return flux;
        Flux flux = new Flux();
        group.payload = flux;
        return flux;
    }

    private long fluxPerSecond() {
        PipeNode node = node();
        return node == null ? 0 : flux(node).perSecond(cable.getWorld());
    }

    @Override
    public long getInputPerSec() {
        return fluxPerSecond();
    }

    @Override
    public long getOutputPerSec() {
        return fluxPerSecond();
    }

    @Override
    public long getEnergyCanBeInserted() {
        return transfer ? 0 : getEnergyCapacity();
    }

    @Override
    public long acceptEnergyFromNetwork(EnumFacing side, long voltage, long amperage) {
        if (transfer || voltage <= 0 || amperage <= 0) return 0;
        if (side == null) {
            if (facing == null) return 0;
            side = facing;
        }
        PipeNode source = node();
        if (source == null) return 0;
        PipeGraph graph = cable.pipeGraph();
        int entry = side.getIndex();
        long now = cable.getWorld().getTotalWorldTime();
        CableFlows flows = CableFlows.of(graph, cable.getWorld());

        long amperesUsed = 0L;
        // Routes already offered the packet by a search that went stale during this call: a cable burned, or a
        // machine changed the network while taking its share. The call goes on with a fresh search and skips these.
        List<Route> offered = null;
        RouteSearch search = graph.routes(source);
        search.lastUsed = now;
        int index = 0;
        while (amperesUsed < amperage) {
            if (search.stale()) {
                if (source.removed() || cable.isInvalid()) break;
                if (offered == null) offered = new ArrayList<>();
                for (int i = 0; i < index; i++) {
                    Route seen = search.get(i, Long.MAX_VALUE);
                    if (seen != null) offered.add(seen);
                }
                search = graph.routes(source);
                search.lastUsed = now;
                index = 0;
            }
            // a route that loses the whole voltage carries nothing, and routes come by loss, so the search stops there
            Route route = search.get(index, voltage);
            if (route == null) {
                if (search.stale()) continue;
                break;
            }
            index++;
            if (route.target == source && route.face == entry) continue; // not back into what offered it
            if (offered != null && wasOffered(offered, route)) continue;
            if (!(route.target.payload instanceof TileEntityCable last)) continue;

            EnumFacing out = FACES[route.face];
            TileEntity machine = last.getNeighbor(out);
            if (machine == null) continue;
            EnumFacing into = out.getOpposite();
            IEnergyContainer dest = machine.getCapability(GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER, into);
            if (dest == null || !dest.inputsEnergy(into) || dest.getEnergyCanBeInserted() <= 0) continue;

            Plan plan = plan(search, route);
            long amps = plan.least >= voltage
                    ? carry(search, route, plan, flows, dest, into, voltage, amperage - amperesUsed, now)
                    : carryCableByCable(route, dest, into, voltage, amperage - amperesUsed);
            amperesUsed += amps;
        }

        if (!source.removed()) flux(source).thisSecond += amperesUsed * voltage;
        return amperesUsed;
    }

    /**
     * What a route means to the cables on it, worked out once and kept with the route: the least voltage any of
     * them is rated for, and, from the first packet that goes this way, where that packet is to be counted. Routes
     * are found anew after any change that touches them, so this never outlives the cables it names.
     */
    private static final class Plan {

        /** The least voltage rating on the route. */
        final long least;

        /** The tick a packet last went this way. */
        long lastUsed;

        /** The junctions of the route: each one's own tally, what a packet has lost when past it, and its rating. */
        FlowTally[] junctionTally;

        long[] junctionLoss;
        long[] junctionAmperes;
        PipeNode[] junction;

        /** The runs of the route: each one's tally, what a packet has lost when it enters, and which way it goes. */
        RunFlow[] runFlow;

        long[] runLoss;
        boolean[] runAlong;
        Run[] run;

        Plan(long least) {
            this.least = least;
        }

        int size() {
            return junction == null ? 0 : junction.length + run.length;
        }

        void forget() {
            junctionTally = null;
            junctionLoss = null;
            junctionAmperes = null;
            junction = null;
            runFlow = null;
            runLoss = null;
            runAlong = null;
            run = null;
        }
    }

    /**
     * The plans of one search that say where packets are counted, so that those no packet has taken for a while
     * can be let go of. A plan names every junction and run of its route, and routes share their first stretches,
     * so the plans of a source that feeds many machines are together far larger than its search.
     */
    private static final class Plans {

        /** How many junctions and runs the plans of one search may name before the idle ones are let go of. */
        static final int ROOM = 1 << 15;

        /** How many ticks a plan is kept after a packet last went its way, once there is no room. */
        static final int KEEP_TICKS = 20;

        final ArrayList<Plan> counted = new ArrayList<>();
        int size;

        void add(Plan plan, long now) {
            if (size + plan.size() > ROOM) {
                size = 0;
                int kept = 0;
                for (int i = 0; i < counted.size(); i++) {
                    Plan other = counted.get(i);
                    if (other.lastUsed <= now - KEEP_TICKS) {
                        other.forget();
                    } else {
                        counted.set(kept++, other);
                        size += other.size();
                    }
                }
                counted.subList(kept, counted.size()).clear();
            }
            counted.add(plan);
            size += plan.size();
        }
    }

    /**
     * The plan of a route, begun if it had none with the least voltage rating on it. Only the junctions are asked:
     * the cables of a run are of the same kind as the junctions at its ends, and so rated as they are.
     */
    private static Plan plan(RouteSearch search, Route route) {
        if (route.memo instanceof Plan plan) return plan;
        long least = Long.MAX_VALUE;
        for (int place = route.end(); place >= 0; place = search.before(place)) {
            least = Math.min(least, ((TileEntityCable) search.pipe(place).payload).getMaxVoltage());
        }
        Plan plan = new Plan(least);
        route.memo = plan;
        return plan;
    }

    /** Works out where a packet that goes a route is counted. Only for a search nothing has changed under. */
    private static void fill(Plan plan, RouteSearch search, Route route, CableFlows flows, long now) {
        int junctions = 0;
        int runs = 0;
        for (int place = route.end(); place >= 0; place = search.before(place)) {
            junctions++;
            if (search.run(place) != null) runs++;
        }
        plan.junctionTally = new FlowTally[junctions];
        plan.junctionLoss = new long[junctions];
        plan.junctionAmperes = new long[junctions];
        plan.junction = new PipeNode[junctions];
        plan.runFlow = new RunFlow[runs];
        plan.runLoss = new long[runs];
        plan.runAlong = new boolean[runs];
        plan.run = new Run[runs];
        int junction = 0;
        int run = 0;
        for (int place = route.end(); place >= 0; ) {
            int before = search.before(place);
            PipeNode node = search.pipe(place);
            TileEntityCable cable = (TileEntityCable) node.payload;
            plan.junction[junction] = node;
            plan.junctionTally[junction] = cable.ownFlowBegun();
            plan.junctionLoss[junction] = search.costAt(place);
            plan.junctionAmperes[junction] = cable.getMaxAmperage();
            junction++;
            Run crossed = search.run(place);
            if (crossed != null) {
                plan.run[run] = crossed;
                plan.runFlow[run] = flows.of(crossed, now);
                plan.runLoss[run] = search.costAt(before);
                plan.runAlong[run] = search.forwards(place);
                run++;
            }
            place = before;
        }
        Plans plans;
        if (search.memo instanceof Plans kept) {
            plans = kept;
        } else {
            plans = new Plans();
            search.memo = plans;
        }
        plans.add(plan, now);
    }

    /**
     * Hands a packet to the machine at the end of a route whose cables are all rated for it, and counts what was
     * taken on the cables crossed: on each junction for itself, and on each run once for all its cables, unless that
     * would take a run past its amperes, in which case its cables are counted, and heated, one by one.
     */
    private long carry(
            RouteSearch search,
            Route route,
            Plan plan,
            CableFlows flows,
            IEnergyContainer dest,
            EnumFacing into,
            long voltage,
            long amperage,
            long now) {
        long amps;
        transfer = true;
        try {
            amps = dest.acceptEnergyFromNetwork(into, voltage - route.cost, amperage);
        } finally {
            transfer = false;
        }
        amps = Math.max(0, Math.min(amps, amperage));
        if (amps == 0) return 0;

        // the machine may have changed the network while taking its share; then the route is read cable by cable
        if (search.stale()) {
            countAlongSearch(search, route, flows, voltage, amps, now);
            return amps;
        }
        // nothing the search has reached has changed: every junction of the route is one still, and its runs stand
        if (plan.junction == null) fill(plan, search, route, flows, now);
        plan.lastUsed = now;
        FlowTally[] tallies = plan.junctionTally;
        for (int i = 0; i < tallies.length; i++) {
            long carried = tallies[i].count(now, amps, voltage - plan.junctionLoss[i]);
            long over = carried - plan.junctionAmperes[i];
            if (over > 0) ((TileEntityCable) plan.junction[i].payload).heatBy(over);
        }
        RunFlow[] runFlows = plan.runFlow;
        for (int i = 0; i < runFlows.length; i++) {
            long entered = voltage - plan.runLoss[i];
            boolean along = plan.runAlong[i];
            if (runFlows[i].takes(now, amps)) {
                runFlows[i].cross(now, amps, entered, along);
            } else {
                countCableByCable(plan.run[i], along, entered, amps);
            }
        }
        return amps;
    }

    /** Counts a packet on every cable of a route, read back from its search junction by junction. */
    private static void countAlongSearch(
            RouteSearch search, Route route, CableFlows flows, long voltage, long amps, long now) {
        // from the far end back: what a packet has left after a junction is the voltage less the cost up to there
        for (int place = route.end(); place >= 0; ) {
            int before = search.before(place);
            TileEntityCable junction = (TileEntityCable) search.pipe(place).payload;
            if (!junction.isInvalid()) junction.incrementAmperage(amps, voltage - search.costAt(place));
            Run run = search.run(place);
            if (run != null) {
                long entered = voltage - search.costAt(before);
                boolean along = search.forwards(place);
                RunFlow flow = run.ended() ? null : flows.of(run, now);
                if (flow != null && flow.takes(now, amps)) {
                    flow.cross(now, amps, entered, along);
                } else {
                    countCableByCable(run, along, entered, amps);
                }
            }
            place = before;
        }
    }

    /** Counts a packet on each cable of a run for itself, which heats those it takes past their amperes. */
    private static void countCableByCable(Run run, boolean along, long entered, long amps) {
        long left = entered;
        for (int i = 0; i < run.length(); i++) {
            TileEntityCable inRun = (TileEntityCable) run.pipe(along ? i : run.length() - 1 - i).payload;
            left -= inRun.getNodeData().getLossPerBlock();
            if (!inRun.isInvalid()) inRun.incrementAmperage(amps, left);
        }
    }

    /**
     * Hands a packet to the machine at the end of a route with a cable on it that is not rated for the packet's
     * voltage: every such cable is heated, and the packet arrives at no more than the least of their ratings.
     */
    private long carryCableByCable(Route route, IEnergyContainer dest, EnumFacing into, long voltage, long amperage) {
        long pathVoltage = voltage - route.cost;
        PipeNode[] path = route.path();
        for (PipeNode crossed : path) {
            TileEntityCable onPath = (TileEntityCable) crossed.payload;
            if (onPath.getMaxVoltage() < voltage) {
                // a custom cable limit can sit in the same tier as the voltage; log(0) would cool it
                int tierDifference = Math.max(
                        1, GTUtility.getTierByVoltage(voltage) - GTUtility.getTierByVoltage(onPath.getMaxVoltage()));
                int heat = (int) (Math.log(tierDifference) * 45 + 36.5);
                onPath.applyHeat(heat);
                // a cable burned away (or insulation melted)
                if (onPath.isInvalid()) return 0;

                // limit transfer to cables max and void rest
                pathVoltage = Math.min(onPath.getMaxVoltage(), pathVoltage);
            }
        }

        long amps;
        transfer = true;
        try {
            amps = dest.acceptEnergyFromNetwork(into, pathVoltage, amperage);
        } finally {
            transfer = false;
        }
        amps = Math.max(0, Math.min(amps, amperage));
        if (amps == 0) return 0;

        long voltageTraveled = voltage;
        for (PipeNode crossed : path) {
            TileEntityCable onPath = (TileEntityCable) crossed.payload;
            voltageTraveled -= onPath.getNodeData().getLossPerBlock();
            if (voltageTraveled <= 0) break;

            if (!onPath.isInvalid()) {
                onPath.incrementAmperage(amps, voltageTraveled);
            }
        }
        return amps;
    }

    private static boolean wasOffered(List<Route> offered, Route route) {
        for (Route seen : offered) {
            if (seen.target == route.target && seen.face == route.face) return true;
        }
        return false;
    }

    @Override
    public long getInputAmperage() {
        return cable.getNodeData().getAmperage();
    }

    @Override
    public long getInputVoltage() {
        return cable.getNodeData().getVoltage();
    }

    @Override
    public long getEnergyCapacity() {
        return getInputVoltage() * getInputAmperage();
    }

    @Override
    public long changeEnergy(long energyToAdd) {
        GTLog.logger.fatal("Do not use changeEnergy() for cables! Use acceptEnergyFromNetwork()");
        if (getInputAmperage() <= 0 || getInputVoltage() <= 0) return 0;
        return acceptEnergyFromNetwork(
                        facing == null ? EnumFacing.UP : facing,
                        energyToAdd / getInputAmperage(),
                        energyToAdd / getInputVoltage())
                * getInputVoltage();
    }

    @Override
    public boolean outputsEnergy(EnumFacing side) {
        return true;
    }

    @Override
    public boolean inputsEnergy(EnumFacing side) {
        return true;
    }

    @Override
    public long getEnergyStored() {
        return 0;
    }

    @Override
    public boolean isOneProbeHidden() {
        return true;
    }
}
