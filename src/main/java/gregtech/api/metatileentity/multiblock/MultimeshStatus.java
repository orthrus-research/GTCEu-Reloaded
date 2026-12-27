package gregtech.api.metatileentity.multiblock;

import net.minecraft.network.PacketBuffer;

/**
 * What a formed machine with a model shows.
 *
 * @param state     what it does, or what it did when its owner suspended it
 * @param suspended whether its owner has suspended it
 * @param progress  how far the work that has begun has come, 0 without any
 * @param duration  how far it has to come, 0 without any
 */
public record MultimeshStatus(MultimeshState state, boolean suspended, int progress, int duration) {

    /** A machine with nothing to do. */
    public static final MultimeshStatus IDLE = new MultimeshStatus(MultimeshState.IDLE, false, 0, 0);

    private static final int SUSPENDED = 4;
    /** Set beside the state where the progress is that of another recipe than the client was told of before. */
    private static final int ANOTHER = 8;

    void write(PacketBuffer buf, boolean another) {
        buf.writeByte(state.ordinal() | (suspended ? SUSPENDED : 0) | (another ? ANOTHER : 0));
        buf.writeVarInt(progress);
        buf.writeVarInt(duration);
    }

    /** @return whether what {@link #read} reads next is of another recipe */
    static boolean isOfAnotherRecipe(PacketBuffer buf) {
        return (buf.getByte(buf.readerIndex()) & ANOTHER) != 0;
    }

    static MultimeshStatus read(PacketBuffer buf) {
        int packed = buf.readByte();
        return new MultimeshStatus(
                MultimeshState.values()[packed & SUSPENDED - 1],
                (packed & SUSPENDED) != 0,
                buf.readVarInt(),
                buf.readVarInt());
    }
}
