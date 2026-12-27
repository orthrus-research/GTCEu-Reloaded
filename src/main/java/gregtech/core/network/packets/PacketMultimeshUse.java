package gregtech.core.network.packets;

import gregtech.api.metatileentity.multiblock.MultimeshUse;
import gregtech.api.network.IClientExecutor;
import gregtech.api.network.IPacket;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.PacketBuffer;

/** Tells a player who joins whether large machines use their models on this server. */
public class PacketMultimeshUse implements IPacket, IClientExecutor {

    private boolean used;

    @SuppressWarnings("unused")
    public PacketMultimeshUse() {}

    public PacketMultimeshUse(boolean used) {
        this.used = used;
    }

    @Override
    public void encode(PacketBuffer buf) {
        buf.writeBoolean(used);
    }

    @Override
    public void decode(PacketBuffer buf) {
        this.used = buf.readBoolean();
    }

    @Override
    public void executeClient(NetHandlerPlayClient handler) {
        MultimeshUse.setOnClient(used);
    }
}
