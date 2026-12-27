package gregtech.api.block.hit;

import dev.orthlib.api.geometry.ShapeHit;
import dev.orthlib.minecraft.geometry.GamePicking;
import gregtech.api.util.GTUtility;
import java.util.Objects;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Where a click hit a block of GTCEuR's: the block, the face hit, the point in world coordinates, the part hit, the
 * index of its shape among the block's hit shapes and the shape's box in the block's own coordinates. The tool-click
 * methods of machines, covers and pipes take it; the game's {@link RayTraceResult} stays at the game's boundary,
 * where {@link #of} reads it.
 */
public record BlockHit(
        @NotNull BlockPos pos,
        @NotNull EnumFacing face,
        @NotNull Vec3d point,
        @NotNull HitPart part,
        int index,
        @NotNull AxisAlignedBB box) {

    public BlockHit {
        Objects.requireNonNull(pos);
        Objects.requireNonNull(face);
        Objects.requireNonNull(point);
        Objects.requireNonNull(part);
        Objects.requireNonNull(box);
    }

    /** The hit a trace of {@link HitShapes} put in a game result, or {@code null} for a miss or another trace's. */
    public static @Nullable BlockHit of(@Nullable RayTraceResult result) {
        ShapeHit<HitShape> hit = GamePicking.shapeHit(result, HitShape.class);
        if (hit == null || result.sideHit == null) return null;
        HitShape shape = hit.value();
        return new BlockHit(
                result.getBlockPos(), result.sideHit, result.hitVec, shape.part(), hit.shapeIndex(), shape.box());
    }

    /** The point in the block's own coordinates. */
    public @NotNull Vec3d localPoint() {
        return point.subtract(pos.getX(), pos.getY(), pos.getZ());
    }

    /** The face of the placement grid drawn on the face hit that the point falls in. */
    public @Nullable EnumFacing gridSide() {
        Vec3d local = localPoint();
        return GTUtility.determineWrenchingSide(face, (float) local.x, (float) local.y, (float) local.z);
    }

    /** The face of the block the click acts on, as the part hit decides: see {@link HitPart#side}. */
    public @Nullable EnumFacing side() {
        return part.side(this);
    }
}
