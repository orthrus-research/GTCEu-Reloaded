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
 * What a face of a cable offers where cables run on a graph. A cable holds no energy: a packet offered at the face is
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

            long amps = rated(search, route, voltage)
                    ? carry(search, route, flows, dest, into, voltage, amperage - amperesUsed, now)
                    : carryCableByCable(route, dest, into, voltage, amperage - amperesUsed);
            amperesUsed += amps;
        }

        if (!source.removed()) flux(source).thisSecond += amperesUsed * voltage;
        return amperesUsed;
    }

    /**
     * Whether every cable on a route is rated for the packet's voltage, so that nothing heats on the way and the
     * voltage that arrives is what the route leaves of it. The least rating on a route is worked out once and kept
     * with it. Only the junctions are asked: the cables of a run are of the same kind as the junctions at its ends,
     * and so rated as they are.
     */
    private static boolean rated(RouteSearch search, Route route, long voltage) {
        if (route.memo instanceof Long least) return least >= voltage;
        long least = Long.MAX_VALUE;
        for (int place = route.end(); place >= 0; place = search.before(place)) {
            least = Math.min(least, ((TileEntityCable) search.pipe(place).payload).getMaxVoltage());
        }
        route.memo = least;
        return least >= voltage;
    }

    /**
     * Hands a packet to the machine at the end of a route whose cables are all rated for it, and counts what was
     * taken on the cables crossed: on each junction for itself, and on each run once for all its cables, unless that
     * would take a run past its amperes, in which case its cables are counted, and heated, one by one.
     */
    private long carry(
            RouteSearch search,
            Route route,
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

        // from the far end back: what a packet has left after a junction is the voltage less the cost up to there
        for (int place = route.end(); place >= 0; ) {
            int before = search.before(place);
            TileEntityCable junction = (TileEntityCable) search.pipe(place).payload;
            if (!junction.isInvalid()) junction.incrementAmperage(amps, voltage - search.costAt(place));
            Run run = search.run(place);
            if (run != null) {
                long entered = voltage - search.costAt(before);
                boolean along = search.forwards(place);
                // the machine may have changed the network while taking its share, and ended the run
                RunFlow flow = run.ended() ? null : flows.of(run, now);
                if (flow != null && flow.takes(now, amps)) {
                    flow.cross(now, amps, entered, along);
                } else {
                    long left = entered;
                    for (int i = 0; i < run.length(); i++) {
                        TileEntityCable inRun = (TileEntityCable) run.pipe(along ? i : run.length() - 1 - i).payload;
                        left -= inRun.getNodeData().getLossPerBlock();
                        if (!inRun.isInvalid()) inRun.incrementAmperage(amps, left);
                    }
                }
            }
            place = before;
        }
        return amps;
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
