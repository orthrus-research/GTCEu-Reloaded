package gregtech.api.metatileentity.multiblock;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

/**
 * What a client knows of a controller's state: what the server told it last, and the progress worked out from it and
 * the world's time. Running work has advanced by as much as that time has since the server saw it so. Paused work is
 * where the server told it last; where it is told so again, as of work that runs back, the progress slides there.
 */
public final class MultimeshShown {

    /** The longest name of a value. */
    static final int NAME = 64;
    /** The most tanks of one machine. */
    public static final int TANKS = 16;
    /** The most values of one machine. */
    static final int VALUES = 32;
    /** The ticks in which a paused progress slides to where it is told to be: those between two corrections. */
    static final int SLIDE = MultimeshSender.DRIFT_APART;

    private MultimeshStatus status = MultimeshStatus.IDLE;
    /** The world's time at which the server saw {@link #status}. */
    private long seen = Long.MIN_VALUE;

    private double progress, before;
    /** The ticks the progress still slides. */
    private int sliding;

    private final Map<String, Integer> values = new HashMap<>();
    /** The fluid of each tank the server has told of, {@code null} for an empty one. */
    private final Map<String, FluidStack> fluids = new HashMap<>();
    /** Whether the server has sent the machine's values, even none. */
    private boolean toldValues;

    MultimeshShown() {}

    /**
     * @param told what the server saw at the world's time {@code at}; left out if something it saw later is known, as
     *             an update that waited for a watcher may arrive after the whole state
     * @param now  the world's time on this client
     */
    void receive(MultimeshStatus told, long at, long now) {
        receive(told, false, at, now);
    }

    /** Reads what {@link #writeStatus} wrote. */
    void receive(PacketBuffer buf, long now) {
        boolean another = MultimeshStatus.isOfAnotherRecipe(buf);
        MultimeshStatus told = MultimeshStatus.read(buf);
        receive(told, another, buf.readVarLong(), now);
    }

    static void writeStatus(PacketBuffer buf, MultimeshStatus status, boolean another, long seen) {
        status.write(buf, another);
        buf.writeVarLong(seen);
    }

    private void receive(MultimeshStatus told, boolean another, long at, long now) {
        if (at < seen) return;
        boolean slides = !another && paused(status) && paused(told) && told.duration() == status.duration();
        status = told;
        seen = at;
        if (slides) {
            sliding = SLIDE;
        } else {
            sliding = 0;
            progress = before = reached(now);
        }
    }

    private static boolean paused(MultimeshStatus status) {
        return status.state() == MultimeshState.PAUSED && !status.suspended();
    }

    /** @return the progress at a time of the world, never past the end */
    private int reached(long now) {
        if (status.state() != MultimeshState.ACTIVE || status.suspended()) return status.progress();
        long reached = status.progress() + Math.max(0, now - seen);
        return (int) Math.min(Math.max(status.duration(), status.progress()), reached);
    }

    void receiveValues(PacketBuffer buf) {
        toldValues = true;
        for (int i = buf.readVarInt(); i > 0; i--) {
            String name = buf.readString(NAME);
            int value = buf.readUnsignedByte();
            if (values.size() < VALUES || values.containsKey(name)) values.put(name, value);
        }
    }

    static void writeValues(PacketBuffer buf, Map<String, Integer> values) {
        buf.writeVarInt(values.size());
        values.forEach((name, value) -> {
            buf.writeString(name);
            buf.writeByte(value);
        });
    }

    /** Reads what {@link #writeFluids} wrote. A fluid this side does not have reads as an empty tank. */
    void receiveFluids(PacketBuffer buf) {
        for (int i = buf.readVarInt(); i > 0; i--) {
            String tank = buf.readString(NAME);
            String name = buf.readString(Short.MAX_VALUE);
            FluidStack stack = null;
            if (!name.isEmpty()) {
                NBTTagCompound tag;
                try {
                    tag = buf.readCompoundTag();
                } catch (IOException e) {
                    throw new IllegalStateException("the tag of " + name, e);
                }
                Fluid fluid = FluidRegistry.getFluid(name);
                if (fluid != null) stack = new FluidStack(fluid, Fluid.BUCKET_VOLUME, tag);
            }
            if (fluids.size() < TANKS || fluids.containsKey(tank)) fluids.put(tank, stack);
        }
    }

    static void writeFluids(PacketBuffer buf, Map<String, FluidStack> fluids) {
        buf.writeVarInt(fluids.size());
        fluids.forEach((tank, stack) -> {
            buf.writeString(tank);
            if (stack == null) {
                buf.writeString("");
            } else {
                buf.writeString(FluidRegistry.getFluidName(stack.getFluid()));
                buf.writeCompoundTag(stack.tag);
            }
        });
    }

    void reset() {
        status = MultimeshStatus.IDLE;
        seen = Long.MIN_VALUE;
        progress = before = 0;
        sliding = 0;
        values.clear();
        fluids.clear();
        toldValues = false;
    }

    /**
     * One tick of the game. The progress of running work does not go back where the world's time on the client is set
     * back, which the server does to a client that has run ahead of it.
     */
    void tick(long now) {
        before = progress;
        if (sliding > 0) {
            progress += (status.progress() - progress) / sliding--;
        } else {
            progress = Math.max(progress, reached(now));
        }
    }

    public MultimeshState state() {
        return status.state();
    }

    public boolean suspended() {
        return status.suspended();
    }

    /** @return how far the work has come, 0 to 1, {@code partial} of a tick after the last but one */
    public double progress(float partial) {
        if (status.duration() <= 0) return 0;
        return Math.min(1, (before + (progress - before) * partial) / status.duration());
    }

    /**
     * @return whether the server has sent the machine's values: until then {@link #knows} and {@link #knowsTank} say
     *         nothing of what the machine gives
     */
    public boolean toldValues() {
        return toldValues;
    }

    /** @return a value, 0 to 1, and 0 for a name the server has not sent */
    public float value(String name) {
        return values.getOrDefault(name, 0) / 255F;
    }

    /** @return whether the server has sent a value of this name, as it does for every name the machine gives */
    public boolean knows(String name) {
        return values.containsKey(name);
    }

    /**
     * @return the fluid in a tank, its amount meaning nothing, or {@code null} for an empty tank or one the server has
     *         not told of. Read only: it is what this client holds, not a copy.
     */
    public @Nullable FluidStack fluid(String tank) {
        return fluids.get(tank);
    }

    /** @return whether the server has told of a tank of this name, as it does for every tank the machine gives */
    public boolean knowsTank(String tank) {
        return fluids.containsKey(tank);
    }
}
