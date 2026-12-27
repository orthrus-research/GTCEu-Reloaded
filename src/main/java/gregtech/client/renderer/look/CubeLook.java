package gregtech.client.renderer.look;

import net.minecraft.util.EnumFacing;

/**
 * What a cube renderer draws, as data: the faces it draws in a {@link LookState}, given to a {@link LookSink}. A look
 * draws what its renderer's {@code renderOrientedState} draws over the whole block, and runs no machine code.
 */
public interface CubeLook {

    /** Adds the faces drawn in a state. Pure: the same state always adds the same faces. */
    void describe(LookState state, LookSink sink);

    /** Adds the faces of the whole cube, as a renderer's {@code render} draws them: each side as its own front. */
    default void describeCube(LookSink sink) {
        for (EnumFacing side : EnumFacing.VALUES) {
            describe(LookState.of(side), sink);
        }
    }
}
