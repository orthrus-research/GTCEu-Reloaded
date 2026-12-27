package gregtech.client.renderer.look;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a preview draws its blocks from. Such an access carries the machine it shows with it: it never draws what the
 * client's world holds, and no other access draws what it carries.
 */
@SideOnly(Side.CLIENT)
public interface MultimeshPreviewAccess extends IBlockAccess {

    /** @return the machine shown with its model, or {@code null} to draw the blocks */
    @Nullable
    MultimeshPreview multimeshPreview();

    /** @return the place in the preview of the block this access has at a position */
    @NotNull
    default BlockPos previewPosition(@NotNull BlockPos pos) {
        return pos;
    }
}
