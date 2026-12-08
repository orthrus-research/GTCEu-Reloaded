package gregtech.common.pipelike.laser.net;

import gregtech.api.capability.ILaserContainer;
import gregtech.api.pipenet.engine.PipeNode;
import gregtech.api.pipenet.engine.Route;
import gregtech.common.pipelike.beam.net.BeamNetHandler;
import gregtech.common.pipelike.beam.tile.TileEntityBeamPipe;
import gregtech.common.pipelike.laser.tile.TileEntityLaserPipe;
import net.minecraft.util.EnumFacing;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class LaserNetHandler extends BeamNetHandler<LaserPipeNet, LaserRoutePath> implements ILaserContainer {

    public LaserNetHandler(LaserPipeNet net, @NotNull TileEntityLaserPipe pipe, @Nullable EnumFacing facing) {
        super(net, pipe, facing);
    }

    /** A laser line runs along the axis of the face it is entered from, so an unsided query has no route. */
    @Override
    protected boolean answersUnsided() {
        return false;
    }

    /** Along a line the walk tries west before east, up before down, north before south. */
    @Override
    protected int faceRank(int face) {
        return face < 2 ? face ^ 1 : face;
    }

    /**
     * A laser goes straight on along the axis of the face it entered by: to an endpoint at a face on that axis, of a
     * pipe in line with the source, with nothing but pipes of the line between.
     */
    @Override
    protected boolean follows(PipeNode source, @Nullable EnumFacing entry, Route route) {
        if (entry == null) return false;
        EnumFacing.Axis axis = entry.getAxis();
        if (EnumFacing.VALUES[route.face].getAxis() != axis) return false;
        PipeNode target = route.target;
        int along = switch (axis) {
            case X -> Math.abs(target.x - source.x);
            case Y -> Math.abs(target.y - source.y);
            case Z -> Math.abs(target.z - source.z);
        };
        // a way over no more pipes than lie between the two along the axis is the straight one
        return route.pipes == along + 1;
    }

    @Override
    protected LaserRoutePath createRoute(
            TileEntityBeamPipe<?, ?, ?> targetPipe, EnumFacing faceToHandler, int distance) {
        return new LaserRoutePath((TileEntityLaserPipe) targetPipe, faceToHandler, distance);
    }

    @Nullable
    private ILaserContainer getInnerContainer() {
        LaserRoutePath data = getRoute();
        if (data == null) {
            return null;
        }

        return data.getHandler();
    }

    @Override
    public long acceptEnergyFromNetwork(EnumFacing side, long voltage, long amperage) {
        ILaserContainer handler = getInnerContainer();
        if (handler == null) return 0;
        setPipesActive();
        return handler.acceptEnergyFromNetwork(side, voltage, amperage);
    }

    @Override
    public boolean inputsEnergy(EnumFacing side) {
        ILaserContainer handler = getInnerContainer();
        if (handler == null) return false;
        return handler.inputsEnergy(side);
    }

    @Override
    public boolean outputsEnergy(EnumFacing side) {
        ILaserContainer handler = getInnerContainer();
        if (handler == null) return false;
        return handler.outputsEnergy(side);
    }

    @Override
    public long changeEnergy(long amount) {
        ILaserContainer handler = getInnerContainer();
        if (handler == null) return 0;
        setPipesActive();
        return handler.changeEnergy(amount);
    }

    @Override
    public long getEnergyStored() {
        ILaserContainer handler = getInnerContainer();
        if (handler == null) return 0;
        return handler.getEnergyStored();
    }

    @Override
    public long getEnergyCapacity() {
        ILaserContainer handler = getInnerContainer();
        if (handler == null) return 0;
        return handler.getEnergyCapacity();
    }

    @Override
    public long getInputAmperage() {
        return 0;
    }

    @Override
    public long getInputVoltage() {
        return 0;
    }

    @Override
    public boolean isOneProbeHidden() {
        return true;
    }
}
