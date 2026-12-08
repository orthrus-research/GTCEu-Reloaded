package gregtech.common.pipelike.cable.net;

import gregtech.api.capability.GregtechCapabilities;
import gregtech.api.capability.IEnergyContainer;
import gregtech.api.pipenet.engine.PipeGraph;
import gregtech.api.pipenet.engine.PipeGroup;
import gregtech.api.pipenet.engine.PipeNode;
import gregtech.api.pipenet.engine.Route;
import gregtech.api.pipenet.engine.RouteSearch;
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

            long pathVoltage = voltage - route.cost;
            PipeNode[] path = route.path();
            boolean cableBroken = false;
            for (PipeNode crossed : path) {
                TileEntityCable onPath = (TileEntityCable) crossed.payload;
                if (onPath.getMaxVoltage() < voltage) {
                    // a custom cable limit can sit in the same tier as the voltage; log(0) would cool it
                    int tierDifference = Math.max(
                            1,
                            GTUtility.getTierByVoltage(voltage) - GTUtility.getTierByVoltage(onPath.getMaxVoltage()));
                    int heat = (int) (Math.log(tierDifference) * 45 + 36.5);
                    onPath.applyHeat(heat);

                    cableBroken = onPath.isInvalid();
                    if (cableBroken) {
                        // a cable burned away (or insulation melted)
                        break;
                    }

                    // limit transfer to cables max and void rest
                    pathVoltage = Math.min(onPath.getMaxVoltage(), pathVoltage);
                }
            }
            if (cableBroken) continue;

            long amps;
            transfer = true;
            try {
                amps = dest.acceptEnergyFromNetwork(into, pathVoltage, amperage - amperesUsed);
            } finally {
                transfer = false;
            }
            amps = Math.max(0, Math.min(amps, amperage - amperesUsed));
            if (amps == 0) continue;

            amperesUsed += amps;
            long voltageTraveled = voltage;
            for (PipeNode crossed : path) {
                TileEntityCable onPath = (TileEntityCable) crossed.payload;
                voltageTraveled -= onPath.getNodeData().getLossPerBlock();
                if (voltageTraveled <= 0) break;

                if (!onPath.isInvalid()) {
                    onPath.incrementAmperage(amps, voltageTraveled);
                }
            }
        }

        if (!source.removed()) flux(source).thisSecond += amperesUsed * voltage;
        return amperesUsed;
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
