package com.example.gtaddon.pipes;

import gregtech.api.pipenet.engine.PipeNode;
import gregtech.api.pipenet.engine.Route;
import gregtech.api.pipenet.engine.RouteSearch;

import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.FluidTankProperties;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidTankProperties;

import org.jetbrains.annotations.Nullable;

/**
 * What a face of a routed fluid pipe is to whatever fills it: the tanks its network reaches, the nearest first.
 * Nothing is held, so nothing can be drained.
 */
final class RoutedFluidHandler implements IFluidHandler {

    private static final IFluidTankProperties[] TANKS = {new FluidTankProperties(null, Integer.MAX_VALUE, true, false)};

    private final TileRoutedFluidPipe pipe;
    /** The face fluid comes in by, which no route leads back out of; -1 for the pipe asked without a face. */
    private final int entry;

    RoutedFluidHandler(TileRoutedFluidPipe pipe, int entry) {
        this.pipe = pipe;
        this.entry = entry;
    }

    @Override
    public IFluidTankProperties[] getTankProperties() {
        return TANKS;
    }

    @Override
    public int fill(FluidStack resource, boolean doFill) {
        if (resource == null || resource.amount <= 0) return 0;
        // the pipe in its graph, entered and brought up to date if need be; null on the client
        PipeNode source = pipe.graphNode();
        if (source == null) return 0;
        long now = pipe.getWorld().getTotalWorldTime();
        // asked for anew on every use: it is the search the pipe already has unless something it reached changed
        RouteSearch search = pipe.pipeGraph().routes(source);
        search.lastUsed = now;

        int alreadyPassed = pipe.passedThisWindow(now);
        int offered = resource.amount;
        int left = offered;
        for (int index = 0; left > 0; index++) {
            // routes come in order of cost and are looked for only as far as they are asked for
            Route route = search.get(index, Long.MAX_VALUE);
            if (route == null) break;
            if (route.target == source && route.face == entry) continue;
            // what a route means to fluid is worked out once and kept with the route, which is found anew whenever
            // a pipe or a cover of its network changes
            RoutedFluidWay way = route.memo instanceof RoutedFluidWay kept ? kept : RoutedFluidWay.read(search, route);
            int room = way.perWindow() - alreadyPassed - (offered - left);
            if (room <= 0 || !way.holds(resource) || !way.lets(resource)) continue;
            IFluidHandler into = way.destination();
            if (into == null) continue;
            FluidStack part = resource.copy();
            int most = part.amount = Math.min(left, room);
            left -= Math.max(0, Math.min(most, into.fill(part, doFill)));
        }
        int moved = offered - left;
        if (doFill && moved > 0) pipe.pass(now, moved);
        return moved;
    }

    @Nullable
    @Override
    public FluidStack drain(FluidStack resource, boolean doDrain) {
        return null;
    }

    @Nullable
    @Override
    public FluidStack drain(int maxDrain, boolean doDrain) {
        return null;
    }
}
