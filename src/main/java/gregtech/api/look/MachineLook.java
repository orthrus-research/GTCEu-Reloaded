package gregtech.api.look;

import gregtech.api.pipenet.tile.IPipeTile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a placed machine looks like now, as data: the cube looks it draws, each in a state and with a tint, a lift and a
 * turn, and what the model still captures from the machine's own drawing (its body, where the machine does not
 * describe it yet, and its covers). The machine block's model draws from it. It is made from the machine's state each
 * time the game asks the block for its extended state, as the machine's drawing read that state before, and holds
 * nothing that changes after.
 *
 * @param entries   the cube looks, in the order drawn
 * @param colours   the tint colours as {@code 0xRRGGBB}, by tint slot
 * @param body      the machine whose drawing and covers the model captures, or {@code null} for none
 * @param capture   whether the model captures the machine's body: it does not describe its look as data yet
 * @param covers    whether the machine has covers, which the model captures
 * @param shownMask the sides that can be seen, a bit for each side by index
 * @param layerMask the game layers the machine's body draws in, a bit for each by ordinal
 */
public record MachineLook(
        @NotNull List<Entry> entries,
        int @NotNull [] colours,
        @Nullable Object body,
        boolean capture,
        boolean covers,
        int shownMask,
        int layerMask) {

    /** The tint slot of a machine's paint. */
    public static final int PAINT = 0;
    /** The number of tint slots. */
    public static final int TINTS = 3;

    /**
     * One cube look of a machine.
     *
     * @param key     the look
     * @param front   the side it is drawn toward
     * @param active  whether it is drawn active
     * @param working whether it is drawn working-enabled
     * @param tint    the tint slot, or -1 for none
     * @param lift    the side its faces are lifted toward, or {@code null} for none
     * @param steps   how many steps of lift
     * @param turn    the turn applied to it, after the lift
     */
    public record Entry(
            @NotNull LookKey key,
            @NotNull EnumFacing front,
            boolean active,
            boolean working,
            int tint,
            @Nullable EnumFacing lift,
            int steps,
            @NotNull LookTurn turn) {}

    public boolean shows(@NotNull EnumFacing side) {
        return (shownMask >> side.getIndex() & 1) != 0;
    }

    /** Collects a machine's look; the machine adds its cube looks in the order it drew them. */
    public static final class Builder {

        private final List<Entry> entries = new ArrayList<>();
        private final int[] colours = new int[TINTS];
        private LookTurn turn = LookTurn.NONE;
        private boolean capture;

        private @Nullable MachineLook last;
        private @Nullable IBlockAccess world;
        private @Nullable BlockPos pos;

        public Builder() {
            Arrays.fill(colours, 0xFFFFFF);
        }

        /**
         * Empties this builder to collect a look again. What comes out equal to what {@code last} holds is handed back as
         * {@code last} holds it, so that a look described on every draw and found unchanged allocates nothing.
         */
        @ApiStatus.Internal
        public @NotNull Builder again(@Nullable MachineLook last) {
            entries.clear();
            Arrays.fill(colours, 0xFFFFFF);
            turn = LookTurn.NONE;
            capture = false;
            world = null;
            pos = null;
            this.last = last;
            return this;
        }

        /** Sets the place the machine stands, so that its look may ask what stands beside it. */
        @ApiStatus.Internal
        public @NotNull Builder at(@NotNull IBlockAccess world, @NotNull BlockPos pos) {
            this.world = world;
            this.pos = pos;
            return this;
        }

        /**
         * @return whether a cable or pipe beside the machine is connected to this side of it; {@code false} for a
         *         machine that stands nowhere, such as an item
         */
        public boolean isPipeConnected(@NotNull EnumFacing side) {
            return world != null
                    && world.getTileEntity(pos.offset(side)) instanceof IPipeTile<?, ?> pipe
                    && pipe.isConnected(side.getOpposite());
        }

        /**
         * @return whether an opaque block beside the machine hides this side of it, by the game's own test for the faces
         *         of a block; {@code false} for a machine that stands nowhere. A glass block, a slab or air beside it
         *         hides nothing.
         */
        public boolean isSideHidden(@NotNull EnumFacing side) {
            return world != null
                    && world.getBlockState(pos.offset(side)).isOpaqueCube()
                    && !world.getBlockState(pos).shouldSideBeRendered(world, pos, side);
        }

        /** Sets the colour of a tint slot, as {@code 0xRRGGBB}. */
        public @NotNull Builder colour(int slot, int rgb) {
            colours[slot] = rgb & 0xFFFFFF;
            return this;
        }

        /** Turns every look added from now on by this turn too, after the turns before it. */
        public @NotNull Builder turn(@NotNull LookTurn next) {
            turn = turn.after(next);
            return this;
        }

        /**
         * Adds a cube look drawn whole, as a renderer's {@code render} draws it: toward each side in turn, inactive.
         */
        public @NotNull Builder addWhole(@NotNull LookKey key, int tint) {
            for (EnumFacing side : EnumFacing.VALUES) add(key, side, false, false, tint);
            return this;
        }

        /** Adds a cube look in a state, untinted. */
        public @NotNull Builder add(@NotNull LookKey key, @NotNull EnumFacing front, boolean active, boolean working) {
            return add(key, front, active, working, -1);
        }

        /** Adds a cube look in a state, with a tint slot or -1. */
        public @NotNull Builder add(
                @NotNull LookKey key, @NotNull EnumFacing front, boolean active, boolean working, int tint) {
            return entry(key, front, active, working, tint, null, 0);
        }

        /** Adds a cube look in a state, with a tint slot or -1, its faces lifted a number of steps toward a side. */
        public @NotNull Builder addLifted(
                @NotNull LookKey key,
                @NotNull EnumFacing front,
                boolean active,
                boolean working,
                int tint,
                @NotNull EnumFacing lift,
                int steps) {
            return entry(key, front, active, working, tint, lift, steps);
        }

        private Builder entry(
                LookKey key,
                EnumFacing front,
                boolean active,
                boolean working,
                int tint,
                @Nullable EnumFacing lift,
                int steps) {
            int at = entries.size();
            if (last != null && at < last.entries.size()) {
                Entry had = last.entries.get(at);
                if (had.front == front
                        && had.active == active
                        && had.working == working
                        && had.tint == tint
                        && had.lift == lift
                        && had.steps == steps
                        && had.turn.equals(turn)
                        && had.key.equals(key)) {
                    entries.add(had);
                    return this;
                }
            }
            entries.add(new Entry(key, front, active, working, tint, lift, steps, turn));
            return this;
        }

        /** Marks the machine's body as captured from its drawing: it is not described as data. */
        public @NotNull Builder captureBody() {
            capture = true;
            return this;
        }

        public boolean capturesBody() {
            return capture;
        }

        /** @return the look, with what the block adds about the machine's place */
        public @NotNull MachineLook build(@Nullable Object body, boolean covers, int shownMask, int layerMask) {
            if (last != null && isLast(body, covers, shownMask, layerMask)) return last;
            return new MachineLook(List.copyOf(entries), colours.clone(), body, capture, covers, shownMask, layerMask);
        }

        private boolean isLast(@Nullable Object body, boolean covers, int shownMask, int layerMask) {
            if (entries.size() != last.entries.size()
                    || body != last.body
                    || capture != last.capture
                    || covers != last.covers
                    || shownMask != last.shownMask
                    || layerMask != last.layerMask
                    || !Arrays.equals(colours, last.colours)) {
                return false;
            }
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i) != last.entries.get(i)) return false;
            }
            return true;
        }
    }
}
