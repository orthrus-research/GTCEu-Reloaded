package gregtech.api.block;

import dev.orthlib.minecraft.appearance.LayerSet;
import java.util.function.BooleanSupplier;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.common.property.IExtendedBlockState;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What an {@link IMultimeshBlock} asks about its slice. On a server, and on a client with no model loaded, nothing is
 * added to what the block answers by itself. Any thread may ask.
 */
public final class MultimeshSlices {

    @Nullable
    private static volatile MultimeshSliceSource source;

    /** Per thread, since several threads mesh at once: whether blocks are asked about their cubes alone. */
    private static final ThreadLocal<Boolean> CUBE_ONLY = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private MultimeshSlices() {}

    /** @param now where the answers come from, or {@code null} while no model is loaded */
    @ApiStatus.Internal
    public static void use(@Nullable MultimeshSliceSource now) {
        source = now;
    }

    /**
     * @param state the block's extended state, not yet wrapped for connected textures unless the game did so
     * @return the state with the slice the block draws there, or {@code state} itself where it draws its cube
     */
    @NotNull
    public static IBlockState with(@NotNull IBlockState state, @NotNull IBlockAccess world, @NotNull BlockPos pos) {
        MultimeshSliceSource from = source;
        if (from == null || !(state instanceof IExtendedBlockState extended)) return state;
        MultimeshSlice slice = from.at(world, pos, state);
        return slice == null ? state : extended.withProperty(IMultimeshBlock.SLICE, slice);
    }

    /** @return whether the block there draws a slice that does not cover {@code side} fully, so it hides nothing */
    public static boolean opens(
            @NotNull IBlockState state, @NotNull IBlockAccess world, @NotNull BlockPos pos, @NotNull EnumFacing side) {
        MultimeshSliceSource from = source;
        if (from == null) return false;
        MultimeshSlice slice = from.at(world, pos, state);
        return slice != null && !slice.covers(side);
    }

    /**
     * What a block answers for a layer instead of its own answer. A renderer asks about a state once and not about a
     * position, so every such block is in every layer that a loaded model draws in; its model then draws nothing extra.
     *
     * @return the answer, or {@code null} for the block's own
     */
    @Nullable
    public static Boolean layer(@NotNull IBlockState state, @NotNull BlockRenderLayer layer) {
        MultimeshSliceSource from = source;
        if (from == null) return null;
        return addsLayer(layer) ? Boolean.TRUE : from.modelLayer(state, layer);
    }

    /**
     * The answer of an {@link IMultimeshBlock} that implements
     * {@link dev.orthlib.minecraft.appearance.LayersByPosition}: removes the layers added for the models that the block
     * draws nothing in at this position, which a renderer then does not mesh it in. Layers the block draws in by itself
     * stay.
     *
     * @param state the block's stored state, neither actual nor extended
     * @param layers what the block's state allows
     */
    public static void narrow(
            @NotNull IBlockAccess world, @NotNull BlockPos pos, @NotNull IBlockState state, @NotNull LayerSet layers) {
        MultimeshSliceSource from = source;
        if (from != null) from.narrow(world, pos, state, layers);
    }

    /** @return whether a loaded model has faces that blocks draw in the layer */
    public static boolean addsLayer(@NotNull BlockRenderLayer layer) {
        MultimeshSliceSource from = source;
        return from != null && !CUBE_ONLY.get() && from.addsLayer(layer);
    }

    /** @return whether a loaded model has glowing faces that blocks draw */
    public static boolean glows() {
        MultimeshSliceSource from = source;
        return from != null && !CUBE_ONLY.get() && from.glows();
    }

    /** @return the answer to a question about a block's cube, with nothing added for the models */
    @ApiStatus.Internal
    public static boolean ofCube(@NotNull BooleanSupplier question) {
        boolean before = CUBE_ONLY.get();
        CUBE_ONLY.set(Boolean.TRUE);
        try {
            return question.getAsBoolean();
        } finally {
            CUBE_ONLY.set(before);
        }
    }
}
