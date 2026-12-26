package com.example.gtaddon.pipes;

import gregtech.api.cover.Cover;
import gregtech.api.fluids.FluidConstants;
import gregtech.api.fluids.FluidState;
import gregtech.api.fluids.attribute.AttributedFluid;
import gregtech.api.fluids.attribute.FluidAttribute;
import gregtech.api.pipenet.engine.Route;
import gregtech.api.pipenet.engine.RouteSearch;
import gregtech.api.unification.material.properties.FluidPipeProperties;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fluids.capability.FluidTankProperties;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidTankProperties;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What a route means to fluid, read once from the search that found it: the least its pipes are rated for, what
 * every pipe on it must be able to hold, and the covers that stand in the way. Only the junctions of a route are
 * asked. The pipes of a run between two junctions are of the kind of the junctions at its ends, and bear no cover,
 * since a pipe with one is kept a junction.
 */
final class RoutedFluidWay {

    private static final EnumFacing[] FACES = EnumFacing.VALUES;

    private final TileRoutedFluidPipe target;
    private final EnumFacing face;
    private final int least;
    private final List<FluidPipeProperties> kinds = new ArrayList<>(1);
    private final List<Cover> covers = new ArrayList<>(0);
    /** For each cover, whether fluid on this route comes into its pipe through it rather than leaves by it. */
    private final List<Boolean> entering = new ArrayList<>(0);

    private RoutedFluidWay(RouteSearch search, Route route) {
        this.target = (TileRoutedFluidPipe) route.target.payload;
        this.face = FACES[route.face];
        int least = Integer.MAX_VALUE;
        // from the route's last junction back to the pipe the search started at
        for (int place = route.end(); place >= 0; ) {
            TileRoutedFluidPipe entered = (TileRoutedFluidPipe) search.pipe(place).payload;
            FluidPipeProperties kind = entered.getNodeData();
            least = Math.min(least, kind.getThroughput());
            if (!kinds.contains(kind)) kinds.add(kind);
            int before = search.before(place);
            if (before >= 0) {
                TileRoutedFluidPipe left = (TileRoutedFluidPipe) search.pipe(before).payload;
                gate(left, search.leftBy(place), false);
                gate(entered, search.enteredBy(place), true);
            }
            place = before;
        }
        // and the cover, if any, on the face the route ends at
        gate(target, route.face, false);
        this.least = least;
    }

    static RoutedFluidWay read(RouteSearch search, Route route) {
        RoutedFluidWay way = new RoutedFluidWay(search, route);
        route.memo = way;
        return way;
    }

    private void gate(TileRoutedFluidPipe pipe, int face, boolean entering) {
        Cover cover = pipe.getCoverableImplementation().getCoverAtSide(FACES[face]);
        if (cover == null) return;
        covers.add(cover);
        this.entering.add(entering);
    }

    /** What the route lets through in one window of ticks. */
    int perWindow() {
        return (int) Math.min(Integer.MAX_VALUE, (long) least * TileRoutedFluidPipe.WINDOW);
    }

    /** Whether every pipe on the route can hold this fluid; a route with a pipe that cannot is passed over. */
    boolean holds(FluidStack stack) {
        Fluid fluid = stack.getFluid();
        int temperature = fluid.getTemperature(stack);
        boolean gas = fluid.isGaseous(stack);
        for (int i = 0; i < kinds.size(); i++) {
            FluidPipeProperties kind = kinds.get(i);
            boolean plasma = fluid instanceof AttributedFluid attributed && attributed.getState() == FluidState.PLASMA;
            if (kind.getMaxFluidTemperature() < temperature && !(plasma && kind.canContain(FluidState.PLASMA))) {
                return false;
            }
            if (gas && !kind.isGasProof()) return false;
            if (temperature < FluidConstants.CRYOGENIC_FLUID_THRESHOLD && !kind.isCryoProof()) return false;
            if (fluid instanceof AttributedFluid attributed) {
                if (!kind.canContain(attributed.getState())) return false;
                for (FluidAttribute attribute : attributed.getAttributes()) {
                    if (!kind.canContain(attribute)) return false;
                }
            }
        }
        return true;
    }

    /**
     * Whether the covers on the route let this fluid by, asked whenever fluid is offered, so that a shutter worked
     * or a filter set another way takes effect at once. Each cover is asked for the fluid handler it would put in
     * front of its pipe, as it is by a tanked pipe: none shuts the way, and one of its own is offered the fluid.
     */
    boolean lets(FluidStack stack) {
        for (int i = 0; i < covers.size(); i++) {
            IFluidHandler inFront = covers.get(i).getCapability(CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY, OPEN);
            if (inFront == null) return false;
            if (inFront == OPEN) continue;
            if (entering.get(i)) {
                if (inFront.fill(stack.copy(), false) <= 0) return false;
            } else if (inFront.drain(stack.copy(), false) == null) {
                return false;
            }
        }
        return true;
    }

    /** What the route ends at, asked for on every use, since whatever stands there may have changed. */
    @Nullable
    IFluidHandler destination() {
        TileEntity neighbour = target.getNeighbor(face);
        return neighbour == null
                ? null
                : neighbour.getCapability(CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY, face.getOpposite());
    }

    /** A handler that takes and gives whatever it is asked for, for a cover to stand in front of. */
    private static final IFluidHandler OPEN = new IFluidHandler() {

        private final IFluidTankProperties[] tanks = {new FluidTankProperties(null, Integer.MAX_VALUE)};

        @Override
        public IFluidTankProperties[] getTankProperties() {
            return tanks;
        }

        @Override
        public int fill(FluidStack resource, boolean doFill) {
            return resource == null ? 0 : resource.amount;
        }

        @Override
        public FluidStack drain(FluidStack resource, boolean doDrain) {
            return resource == null ? null : resource.copy();
        }

        @Override
        public FluidStack drain(int maxDrain, boolean doDrain) {
            return null;
        }
    };
}
