package gregtech.api.cover;

import gregtech.api.block.hit.BlockHit;
import gregtech.api.block.hit.HitShapes;
import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.util.GTUtility;
import gregtech.api.util.HitProbe;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.RayTraceResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class CoverRayTracer {

    private CoverRayTracer() {}

    /** The face of a cover holder that {@code player} aims at, for a cover put on; {@code null} on a miss. */
    public static @Nullable EnumFacing rayTraceCoverableSide(
            @NotNull CoverableView coverableView, @NotNull EntityPlayer player) {
        BlockHit hit =
                coverableView.getWorld().getBlockState(coverableView.getPos()).getBlock()
                                instanceof BlockPipe<?, ?> pipe
                        ? pipe.traceClick(player, coverableView.getPos(), coverableView.getWorld())
                        : HitShapes.retrace(coverableView.getWorld(), player, coverableView.getPos());
        if (HitProbe.ON) HitProbe.clicked(coverableView.getWorld().isRemote, "cover", coverableView.getPos(), hit);
        return hit == null ? null : traceCoverSide(hit);
    }

    /** The face of the block a click acts on: see {@link BlockHit#side}. */
    public static @Nullable EnumFacing traceCoverSide(@NotNull BlockHit hit) {
        return hit.side();
    }

    /** The face of the placement grid drawn on the face hit that the hit's point falls in. */
    public static @Nullable EnumFacing determineGridSideHit(@NotNull BlockHit hit) {
        return hit.gridSide();
    }

    /** The face of the placement grid drawn on the face hit that the hit's point falls in, for any block. */
    public static @Nullable EnumFacing determineGridSideHit(@NotNull RayTraceResult result) {
        return GTUtility.determineWrenchingSide(
                result.sideHit,
                (float) (result.hitVec.x - result.getBlockPos().getX()),
                (float) (result.hitVec.y - result.getBlockPos().getY()),
                (float) (result.hitVec.z - result.getBlockPos().getZ()));
    }
}
