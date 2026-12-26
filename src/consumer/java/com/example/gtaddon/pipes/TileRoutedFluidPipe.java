package com.example.gtaddon.pipes;

import gregtech.api.pipenet.block.material.TileEntityMaterialPipeBase;
import gregtech.api.unification.material.properties.FluidPipeProperties;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;

import org.jetbrains.annotations.Nullable;

/**
 * A fluid pipe that holds nothing. What makes it a pipe of a routed family is here: what crossing it costs a route,
 * where its routes end, that covers decide what its routes let by, and what it hands to whatever is filled through
 * one of its faces.
 */
public class TileRoutedFluidPipe extends TileEntityMaterialPipeBase<RoutedFluidPipeType, FluidPipeProperties> {

    /** A pipe lets its rating a tick through over this many ticks, counted where the fluid comes in. */
    static final int WINDOW = 20;

    private static final EnumFacing[] FACES = EnumFacing.VALUES;

    private final RoutedFluidHandler[] handlers = new RoutedFluidHandler[FACES.length + 1];
    private long window = Long.MIN_VALUE;
    private int passed;

    @Override
    public Class<RoutedFluidPipeType> getPipeTypeClass() {
        return RoutedFluidPipeType.class;
    }

    @Override
    public boolean supportsTicking() {
        return false;
    }

    /** Every pipe costs a route the same, so the nearest tank is the first route. */
    @Override
    protected long graphWeight() {
        return 1;
    }

    // graphKind() is left as it is: the pipe's properties. They have an equals of their own, which is what lets
    // pipes of one material stand in one run; node data that is equal only to itself makes every pipe a junction.

    /** A shutter or a filter between two pipes decides what a route lets by, so a covered pipe is kept a junction. */
    @Override
    protected boolean coversShapeRoutes() {
        return true;
    }

    /** A route ends at anything that takes fluid and is no pipe of this family; a tanked fluid pipe is such a thing. */
    @Override
    protected boolean isGraphEndpoint(EnumFacing face) {
        TileEntity neighbour = getNeighbor(face);
        return neighbour != null
                && !(neighbour instanceof TileRoutedFluidPipe)
                && neighbour.getCapability(CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY, face.getOpposite())
                        != null;
    }

    /** Naming what fluid pipes name is all it takes for the two families to open their faces to each other. */
    @Override
    public Capability<?> getCarriedCapability() {
        return CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY;
    }

    @Nullable
    @Override
    public <T> T getCapabilityInternal(Capability<T> capability, @Nullable EnumFacing facing) {
        if (capability == CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY) {
            int side = facing == null ? FACES.length : facing.getIndex();
            RoutedFluidHandler handler = handlers[side];
            if (handler == null) handlers[side] = handler = new RoutedFluidHandler(this, facing == null ? -1 : side);
            return CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY.cast(handler);
        }
        return super.getCapabilityInternal(capability, facing);
    }

    /** How much has come in through this pipe in the window that {@code now} falls in. */
    int passedThisWindow(long now) {
        long current = Math.floorDiv(now, (long) WINDOW);
        if (current != window) {
            window = current;
            passed = 0;
        }
        return passed;
    }

    void pass(long now, int amount) {
        passed = passedThisWindow(now) + amount;
    }
}
