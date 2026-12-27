package gregtech.api.block.hit;

import net.minecraft.util.EnumFacing;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a hit shape of a block is: the part of the block a click on that shape acts on. The kinds GTCEuR uses are
 * {@link Body}, {@link Cover}, {@link PipeMiddle} and {@link PipeArm}; a block of an addon may add its own.
 */
public interface HitPart {

    /** A machine's own box, the whole block a tool shows a pipe as, or a framed pipe. */
    HitPart BODY = new Body();

    /**
     * The face of the block a click on this part acts on: for a cover the face it sits on, for an arm the face it
     * reaches, otherwise the face of the placement grid the point falls in.
     */
    default @Nullable EnumFacing side(@NotNull BlockHit hit) {
        return hit.gridSide();
    }

    /** A machine's own box, the whole block a tool shows a pipe as, or a framed pipe. */
    record Body() implements HitPart {

        @Override
        public @NotNull String toString() {
            return "body";
        }
    }

    /** The plate of the cover on the face {@code side}. */
    record Cover(@NotNull EnumFacing side) implements HitPart {

        @Override
        public @NotNull EnumFacing side(@NotNull BlockHit hit) {
            return side;
        }

        @Override
        public @NotNull String toString() {
            return "cover-" + side.getName();
        }
    }

    /**
     * A pipe's middle. With {@code grid}, the player holds what shows the pipe's placement grid, and a click acts on
     * the face of the grid the point falls in; without, on the face hit.
     */
    record PipeMiddle(boolean grid) implements HitPart {

        @Override
        public @Nullable EnumFacing side(@NotNull BlockHit hit) {
            return grid ? hit.gridSide() : hit.face();
        }

        @Override
        public @NotNull String toString() {
            return grid ? "middle-grid" : "middle";
        }
    }

    /** A pipe's arm towards the face {@code side}. */
    record PipeArm(@NotNull EnumFacing side) implements HitPart {

        @Override
        public @NotNull EnumFacing side(@NotNull BlockHit hit) {
            return side;
        }

        @Override
        public @NotNull String toString() {
            return "arm-" + side.getName();
        }
    }
}
