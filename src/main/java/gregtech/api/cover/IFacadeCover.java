package gregtech.api.cover;

import net.minecraft.block.state.IBlockState;

/**
 * A cover that shows another block. When the state it shows changes while it is attached, it calls
 * {@link CoverHolder#publishShownFaces()}, and on the client also {@link CoverHolder#scheduleRenderUpdate()}.
 */
public interface IFacadeCover {

    IBlockState getVisualState();
}
