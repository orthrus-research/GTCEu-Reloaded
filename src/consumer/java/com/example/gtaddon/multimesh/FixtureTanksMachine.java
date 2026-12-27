package com.example.gtaddon.multimesh;

import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.metatileentity.multiblock.MultimeshState;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.fluids.FluidStack;

import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;

/**
 * The structure of {@link FixtureDrumMachine} drawn from {@code example:tanks}: two tanks in front of it, a pane before
 * the one named {@code left}, and on every pair of bays a point for smoke and one for steam. Its tanks hold what they
 * are told to, and it smokes while it is shown running.
 */
public class FixtureTanksMachine extends FixtureDrumMachine {

    public static final ResourceLocation MODEL = new ResourceLocation("example", "tanks");

    private final Map<String, FluidStack> tanks = new HashMap<>();
    private final Map<String, Float> levels = new HashMap<>();
    private boolean running = true;

    public FixtureTanksMachine(ResourceLocation id) {
        super(id);
        tanks.put("left", null);
        tanks.put("right", null);
        levels.put("left", 0F);
        levels.put("right", 0F);
    }

    @Override
    public MetaTileEntity createMetaTileEntity(IGregTechTileEntity tileEntity) {
        return new FixtureTanksMachine(metaTileEntityId);
    }

    /**
     * @param tank  {@code left} or {@code right}
     * @param fluid what it holds, or {@code null} for nothing
     * @param level how full it is, 0 to 1
     */
    public void setTank(String tank, FluidStack fluid, float level) {
        tanks.put(tank, fluid);
        levels.put(tank, level);
        markDirty();
    }

    public void setRunning(boolean running) {
        this.running = running;
        markDirty();
    }

    @Override
    public boolean isActive() {
        return running && super.isActive();
    }

    @Override
    public ResourceLocation getMultimesh() {
        return MODEL;
    }

    @Override
    public @NotNull Map<String, FluidStack> getMultimeshFluids() {
        return tanks;
    }

    @Override
    public @NotNull Map<String, Float> getMultimeshValues() {
        return levels;
    }

    @Override
    public void tickMultimeshPoint(@NotNull String name, @NotNull Vec3d place, @NotNull Vec3d direction) {
        if (getMultimeshShown().state() != MultimeshState.ACTIVE || getMultimeshShown().suspended()) return;
        EnumParticleTypes particle = name.equals("steam") ? EnumParticleTypes.CLOUD : EnumParticleTypes.SMOKE_LARGE;
        getWorld().spawnParticle(particle, place.x, place.y, place.z,
                direction.x * 0.1, direction.y * 0.1, direction.z * 0.1);
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound data) {
        super.writeToNBT(data);
        data.setBoolean("Running", running);
        for (String tank : levels.keySet()) {
            NBTTagCompound held = new NBTTagCompound();
            if (tanks.get(tank) != null) tanks.get(tank).writeToNBT(held);
            held.setFloat("Level", levels.get(tank));
            data.setTag("Tank_" + tank, held);
        }
        return data;
    }

    @Override
    public void readFromNBT(NBTTagCompound data) {
        super.readFromNBT(data);
        running = !data.hasKey("Running") || data.getBoolean("Running");
        for (String tank : new String[] {"left", "right"}) {
            NBTTagCompound held = data.getCompoundTag("Tank_" + tank);
            tanks.put(tank, FluidStack.loadFluidStackFromNBT(held));
            levels.put(tank, held.getFloat("Level"));
        }
    }
}
