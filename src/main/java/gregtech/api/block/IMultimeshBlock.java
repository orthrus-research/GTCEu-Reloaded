package gregtech.api.block;

/**
 * A block that can draw its slice of a formed machine's model. {@link VariantBlock}, {@link VariantActiveBlock} and the
 * material blocks are such blocks already. A block with another base implements this and does the following:
 *
 * <ul>
 * <li>{@code createBlockState} returns an {@link net.minecraftforge.common.property.ExtendedBlockState} with
 * {@link #SLICE} among its unlisted properties;
 * <li>{@code getExtendedState} passes its result through {@link MultimeshSlices#with}, and wraps it for connected
 * textures only after that;
 * <li>{@code doesSideBlockRendering} answers {@code false} where {@link MultimeshSlices#opens} answers {@code true};
 * <li>only if the block overrides {@code shouldSideBeRendered} to hide its own side towards certain neighbours, it does
 * not hide one where {@link MultimeshSlices#opens} answers {@code true} for the neighbour, asked with the neighbour's
 * state and position and the opposite side;
 * <li>{@code canRenderInLayer} answers {@link MultimeshSlices#layer} where that is not {@code null}.
 * </ul>
 *
 * <p>One more step is optional. The last one puts the block in every layer a loaded model draws in, so a renderer
 * meshes it in layers it then draws nothing in. A block that also implements
 * {@link dev.orthlib.minecraft.appearance.LayersByPosition}, and passes it on to {@link MultimeshSlices#narrow}, is
 * left out of those at each position. Without it the block draws the same, at that cost. A block whose quads are asked
 * with another state than its stored one, because it overrides {@code getActualState}, leaves this step out.
 *
 * <p>The block's baked model needs no change. A block that leaves one of the first or last out keeps its cube.
 */
public interface IMultimeshBlock {

    /** The slice the block draws at its position, or unset for its cube. */
    MultimeshSliceProperty SLICE = new MultimeshSliceProperty();
}
