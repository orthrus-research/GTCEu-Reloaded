package gregtech.api.cover;

import java.util.Arrays;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the facades on a block's sides show, as it was at one moment. It never changes, so a tile entity that keeps the
 * newest one in a volatile field can be asked from any thread, as a renderer that joins connected textures does, while
 * its covers themselves belong to the thread of their world.
 */
public final class ShownFaces {

    /** No side has a facade. */
    public static final ShownFaces NONE = new ShownFaces(new IBlockState[EnumFacing.VALUES.length]);

    private final @Nullable IBlockState @NotNull [] states;

    private ShownFaces(@Nullable IBlockState @NotNull [] states) {
        this.states = states;
    }

    /** Reads the covers as they are now, on the thread they belong to. */
    public static @NotNull ShownFaces of(@NotNull CoverableView covers) {
        if (!covers.hasAnyCover()) return NONE;
        IBlockState[] states = null;
        for (EnumFacing side : EnumFacing.VALUES) {
            if (!(covers.getCoverAtSide(side) instanceof IFacadeCover facade)) continue;
            if (states == null) states = new IBlockState[EnumFacing.VALUES.length];
            states[side.getIndex()] = facade.getVisualState();
        }
        return states == null ? NONE : new ShownFaces(states);
    }

    /**
     * @param stored the state of the block itself
     * @return the state the facade on the side shows, or {@code stored} for a side without one
     */
    public @NotNull IBlockState on(@NotNull EnumFacing side, @NotNull IBlockState stored) {
        IBlockState shown = states[side.getIndex()];
        return shown == null ? stored : shown;
    }

    @Override
    public String toString() {
        return "ShownFaces" + Arrays.toString(states);
    }
}
