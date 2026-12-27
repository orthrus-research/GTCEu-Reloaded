package gregtech.api.look;

import java.util.Arrays;
import net.minecraft.util.EnumFacing;
import org.jetbrains.annotations.NotNull;

/**
 * A turn of a block about its centre by whole quarter turns: one of the 24 rotations of a cube, as a matrix of -1, 0
 * and 1. A machine's look turns its later parts as a multiblock controller turns its drawing for its upwards facing.
 */
public final class LookTurn {

    /** No turn. */
    public static final LookTurn NONE = new LookTurn(new int[] {1, 0, 0, 0, 1, 0, 0, 0, 1});

    // Row-major: x' = m[0]x + m[1]y + m[2]z, and so on.
    private final int[] m;

    private LookTurn(int[] m) {
        this.m = m;
    }

    /**
     * @param axis         the axis turned about, pointing the way of this side
     * @param quarterTurns right-handed quarter turns about it
     * @return the turn
     */
    public static @NotNull LookTurn about(@NotNull EnumFacing axis, int quarterTurns) {
        int x = axis.getXOffset(), y = axis.getYOffset(), z = axis.getZOffset();
        int turns = Math.floorMod(quarterTurns, 4);
        // Rodrigues' rotation for an axis-aligned unit axis and an angle of a multiple of 90 degrees.
        int cos = turns == 0 ? 1 : turns == 2 ? -1 : 0;
        int sin = turns == 1 ? 1 : turns == 3 ? -1 : 0;
        int[] a = {x, y, z};
        int[] r = new int[9];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                int identity = i == j ? 1 : 0;
                r[i * 3 + j] = cos * identity + (1 - cos) * a[i] * a[j] + sin * cross(i, j, a);
            }
        }
        return new LookTurn(r);
    }

    // The (i, j) entry of the cross-product matrix of a.
    private static int cross(int i, int j, int[] a) {
        if (i == j) return 0;
        int k = 3 - i - j;
        int sign = (j - i + 3) % 3 == 1 ? -1 : 1;
        return sign * a[k];
    }

    /** @return this turn after {@code first}: a point is turned by {@code first}, then by this */
    public @NotNull LookTurn after(@NotNull LookTurn first) {
        int[] r = new int[9];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                int sum = 0;
                for (int k = 0; k < 3; k++) sum += m[i * 3 + k] * first.m[k * 3 + j];
                r[i * 3 + j] = sum;
            }
        }
        return new LookTurn(r);
    }

    /** @return the matrix entry at a row and column, each 0 to 2 */
    public int at(int row, int column) {
        return m[row * 3 + column];
    }

    public boolean isNone() {
        return equals(NONE);
    }

    /** @return the side a side faces once turned */
    public @NotNull EnumFacing turn(@NotNull EnumFacing side) {
        int x = side.getXOffset(), y = side.getYOffset(), z = side.getZOffset();
        return EnumFacing.getFacingFromVector(
                m[0] * x + m[1] * y + m[2] * z, m[3] * x + m[4] * y + m[5] * z, m[6] * x + m[7] * y + m[8] * z);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LookTurn turn && Arrays.equals(m, turn.m);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(m);
    }

    @Override
    public String toString() {
        return "LookTurn" + Arrays.toString(m);
    }
}
