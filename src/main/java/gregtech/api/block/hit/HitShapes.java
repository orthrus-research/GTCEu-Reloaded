package gregtech.api.block.hit;

import dev.orthlib.api.geometry.IndexedShape;
import dev.orthlib.api.geometry.ShapeSet;
import dev.orthlib.minecraft.geometry.GamePicking;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Collision and clicks from one list of a block's {@link HitShape}s, on both sides. The list is written in this order,
 * which decides between shapes a click meets at the same point (R-209): the earlier shape wins.
 *
 * <ol>
 *   <li>A pipe: the whole block, while the entity holds what shows the pipe's placement grid; then the pipe's middle;
 *       then its arms, in the order of the faces (down, up, north, south, west, east); then what the pipe adds. A
 *       framed pipe is the whole block alone.
 *   <li>A machine: its own shapes, the whole block for most.
 *   <li>Then the plate of each cover, in the order of the faces, where the holder gives covers a plate.
 * </ol>
 *
 * <p>So a machine's body wins over a plate on its face, an arm over the plate at its end, and the whole block a tool
 * shows over everything in it. An entity collides with every shape; a shape without length along an axis, such as the
 * arm of a pipe a whole block thick, takes no click and is left out of the trace, so the index of a hit counts only
 * the shapes that have length.
 *
 * <p>A trace of a player's click reaches as far as {@link #reach}: the crosshair's reach on the client, where it finds
 * what the player aimed at, and the server's own limit on the server, which already accepted the click, so that a
 * click the server took is not dropped at the edge of reach while its copy of the player lags.
 */
public final class HitShapes {

    private HitShapes() {}

    /**
     * How far a trace of {@code player}'s click reaches: {@link GamePicking#crosshairReach} on the client and
     * {@link GamePicking#serverReach} on the server.
     */
    public static double reach(@NotNull EntityPlayer player) {
        return player.world.isRemote ? GamePicking.crosshairReach(player) : GamePicking.serverReach(player);
    }

    /**
     * The shapes a click can hit, in their written order, as OrthLib's shape set. Each shape brings what OrthLib traces
     * it as, made when the shape was; a block with one shape alone gives that shape's own set, made once.
     */
    public static @NotNull ShapeSet<HitShape> pickable(@NotNull List<HitShape> shapes) {
        if (shapes.size() == 1) return shapes.get(0).alone();
        List<IndexedShape<HitShape>> pickable = new ArrayList<>(shapes.size());
        for (HitShape shape : shapes) {
            IndexedShape<HitShape> indexed = shape.indexed();
            if (indexed != null) pickable.add(indexed);
        }
        return ShapeSet.of(pickable, ShapeSet.MAX_SHAPES);
    }

    /**
     * The block's answer to {@code collisionRayTrace}: the segment from {@code start} to {@code end}, in world
     * coordinates, traced against {@code shapes}, which are in the coordinates of the block at {@code pos}. A miss is
     * {@code null}; a hit carries the shape, which {@link BlockHit#of} reads back.
     */
    public static @Nullable RayTraceResult trace(
            @NotNull List<HitShape> shapes, @NotNull BlockPos pos, @NotNull Vec3d start, @NotNull Vec3d end) {
        return GamePicking.trace(pickable(shapes), pos, start, end);
    }

    /** The shape {@code player}'s look meets among {@code shapes} of the block at {@code pos}, or {@code null}. */
    public static @Nullable BlockHit aimed(
            @NotNull List<HitShape> shapes, @NotNull BlockPos pos, @NotNull EntityPlayer player) {
        Vec3d end = GamePicking.reachEnd(player, reach(player));
        return BlockHit.of(trace(shapes, pos, GamePicking.eyes(player), end));
    }

    /**
     * What {@code player}'s look meets of the block at {@code pos}, traced through the block's own
     * {@code collisionRayTrace}; {@code null} for a miss or a block that does not trace with these shapes.
     */
    public static @Nullable BlockHit retrace(
            @NotNull World world, @NotNull EntityPlayer player, @NotNull BlockPos pos) {
        return BlockHit.of(GamePicking.traceBlock(world, player, pos, reach(player)));
    }

    /**
     * Adds to {@code collidingBoxes} the boxes of {@code shapes} of the block at {@code pos} that meet
     * {@code entityBox}, moved to the block, in the shapes' order: the block's answer to {@code addCollisionBoxToList}.
     */
    public static void addCollisionBoxes(
            @NotNull List<HitShape> shapes,
            @NotNull BlockPos pos,
            @NotNull AxisAlignedBB entityBox,
            @NotNull List<AxisAlignedBB> collidingBoxes) {
        for (HitShape shape : shapes) {
            AxisAlignedBB box = shape.box().offset(pos);
            if (box.intersects(entityBox)) collidingBoxes.add(box);
        }
    }

    /** The boxes of {@code shapes}, in their order. */
    public static @NotNull List<AxisAlignedBB> boxes(@NotNull List<HitShape> shapes) {
        List<AxisAlignedBB> boxes = new ArrayList<>(shapes.size());
        for (HitShape shape : shapes) boxes.add(shape.box());
        return boxes;
    }
}
