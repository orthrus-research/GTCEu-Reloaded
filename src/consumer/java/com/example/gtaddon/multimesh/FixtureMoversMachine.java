package com.example.gtaddon.multimesh;

import gregtech.api.capability.GregtechDataCodes;
import gregtech.api.capability.IControllable;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;

import net.minecraft.network.PacketBuffer;
import net.minecraft.util.ResourceLocation;

/**
 * The drum's structure drawn from {@code example:movers}, the sample drum with parts that turn, swing, slide and
 * stretch. It works while formed unless it is given nothing to do, and it can be suspended.
 */
public class FixtureMoversMachine extends FixtureDrumMachine implements IControllable {

    public static final ResourceLocation MODEL = new ResourceLocation("example", "movers");

    private boolean workingEnabled = true;
    private boolean busy = true;

    public FixtureMoversMachine(ResourceLocation id) {
        super(id);
    }

    @Override
    public MetaTileEntity createMetaTileEntity(IGregTechTileEntity tileEntity) {
        return new FixtureMoversMachine(metaTileEntityId);
    }

    @Override
    public ResourceLocation getMultimesh() {
        return MODEL;
    }

    /** Gives the machine work or takes it away. */
    public void setBusy(boolean busy) {
        this.busy = busy;
    }

    @Override
    public boolean isActive() {
        return super.isActive() && workingEnabled && busy;
    }

    @Override
    public boolean isWorkingEnabled() {
        return workingEnabled;
    }

    @Override
    public void setWorkingEnabled(boolean workingEnabled) {
        this.workingEnabled = workingEnabled;
        writeCustomData(GregtechDataCodes.WORKING_ENABLED, buf -> buf.writeBoolean(workingEnabled));
    }

    @Override
    public void writeInitialSyncData(PacketBuffer buf) {
        super.writeInitialSyncData(buf);
        buf.writeBoolean(workingEnabled);
    }

    @Override
    public void receiveInitialSyncData(PacketBuffer buf) {
        super.receiveInitialSyncData(buf);
        workingEnabled = buf.readBoolean();
    }

    @Override
    public void receiveCustomData(int dataId, PacketBuffer buf) {
        super.receiveCustomData(dataId, buf);
        if (dataId == GregtechDataCodes.WORKING_ENABLED) workingEnabled = buf.readBoolean();
    }
}
