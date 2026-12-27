package gregtech.api.block.hit;

import dev.orthlib.api.geometry.IndexedShape;
import dev.orthlib.api.geometry.ShapeSet;
import dev.orthlib.minecraft.geometry.GameBoxes;
import java.util.List;
import java.util.Objects;
import net.minecraft.util.math.AxisAlignedBB;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One shape of a block: a box in the block's own coordinates and the part it is. A block's shapes, in their written
 * order, are the boxes an entity collides with and the shapes a click is traced against; see {@link HitShapes}.
 *
 * <p>A shape is a value: two shapes with equal boxes and equal parts are equal. It is built once with what a trace
 * reads, OrthLib's {@link IndexedShape} for it, so that a shape kept and used again, such as a {@link ByThickness} keeps,
 * costs a trace nothing to admit.
 */
public final class HitShape {

    private final AxisAlignedBB box;
    private final HitPart part;
    private final @Nullable IndexedShape<HitShape> indexed;
    private @Nullable ShapeSet<HitShape> alone;

    public HitShape(@NotNull AxisAlignedBB box, @NotNull HitPart part) {
        this.box = Objects.requireNonNull(box);
        this.part = Objects.requireNonNull(part);
        this.indexed = hasVolume() ? new IndexedShape<>(this, GameBoxes.bounds(box)) : null;
    }

    /** The box, in the block's own coordinates. */
    public @NotNull AxisAlignedBB box() {
        return box;
    }

    /** The part of the block a click on this shape acts on. */
    public @NotNull HitPart part() {
        return part;
    }

    /** Whether the box has length along every axis. A shape without it collides, but no click can hit it (R-209). */
    public boolean hasVolume() {
        return box.maxX > box.minX && box.maxY > box.minY && box.maxZ > box.minZ;
    }

    /** This shape as OrthLib traces it, or {@code null} for a shape without volume, which no click can hit. */
    @Nullable
    IndexedShape<HitShape> indexed() {
        return indexed;
    }

    /** The shape set of a block whose only shape is this one: a function of this shape alone, made once. */
    @NotNull
    ShapeSet<HitShape> alone() {
        ShapeSet<HitShape> set = alone;
        if (set == null) {
            set = ShapeSet.of(indexed == null ? List.of() : List.of(indexed), 1);
            alone = set;
        }
        return set;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof HitShape shape && box.equals(shape.box) && part.equals(shape.part);
    }

    @Override
    public int hashCode() {
        return 31 * box.hashCode() + part.hashCode();
    }

    @Override
    public String toString() {
        return "HitShape[box=" + box + ", part=" + part + "]";
    }
}
