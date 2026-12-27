package gregtech.api.block;

import dev.orthlib.minecraft.appearance.LayerSet;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Where {@link MultimeshSlices} takes its answers from while a client has a model loaded. Any thread may ask. */
@ApiStatus.Internal
public interface MultimeshSliceSource {

    /** @return the slice the block in this state draws there, or {@code null} for its cube */
    @Nullable
    MultimeshSlice at(@NotNull IBlockAccess world, @NotNull BlockPos pos, @NotNull IBlockState state);

    /** @return whether a loaded model has faces that blocks draw in the layer */
    boolean addsLayer(@NotNull BlockRenderLayer layer);

    /** @return whether a loaded model has glowing faces that blocks draw */
    boolean glows();

    /** @return what the block's own model says of the layer, or {@code null} if it leaves that to the block */
    @Nullable
    Boolean modelLayer(@NotNull IBlockState state, @NotNull BlockRenderLayer layer);

    /** Removes the layers added for the models that the block in this state draws nothing in there. */
    void narrow(
            @NotNull IBlockAccess world, @NotNull BlockPos pos, @NotNull IBlockState state, @NotNull LayerSet layers);
}
