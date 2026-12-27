package gregtech.client.renderer.look;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * One face of a multimesh: four corners, counterclockwise seen from outside.
 *
 * @param light in a state group, the cell the face takes its light from, counted from the group's cell, and otherwise
 *              {@code null}
 */
@SideOnly(Side.CLIENT)
record MultimeshFace(List<Corner> corners, @Nullable BlockPos light) {

    private static final int BLOCK = 1024;

    /**
     * One corner: a point in 1/1024 of a block, and its place on the sprite in 1/1024 of the sprite, from the top left.
     * The point counts from the low corner of its group's cell, or of the controller's cell in a moving part.
     */
    record Corner(int x, int y, int z, int u, int v) {}

    /** @return this face turned, its points counted from a low corner that turns with it */
    MultimeshFace turned(MultimeshTurn turn) {
        List<Corner> turned = new ArrayList<>(4);
        for (Corner corner : corners) {
            BlockPos at = turn.point(corner.x(), corner.y(), corner.z());
            turned.add(new Corner(at.getX(), at.getY(), at.getZ(), corner.u(), corner.v()));
        }
        // a mirror turns a face inside out: the order 1, 4, 3, 2 turns it back
        if (turn.mirrors()) turned = List.of(turned.get(0), turned.get(3), turned.get(2), turned.get(1));
        return new MultimeshFace(List.copyOf(turned), light == null ? null : turn.vector(light));
    }

    /**
     * @return the cell a face of a body lies in, counted from its own, each of -1, 0 or 1, and {@code null} if it crosses
     *         a border; a face in a border counts as inside
     */
    @Nullable
    BlockPos standsIn() {
        int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] high = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (Corner corner : corners) {
            int[] at = {corner.x(), corner.y(), corner.z()};
            for (int k = 0; k < 3; k++) {
                low[k] = Math.min(low[k], at[k]);
                high[k] = Math.max(high[k], at[k]);
            }
        }
        int[] aside = new int[3];
        for (int k = 0; k < 3; k++) {
            if (low[k] >= 0 && high[k] <= BLOCK) aside[k] = 0;
            else if (high[k] <= 0) aside[k] = -1;
            else if (low[k] >= BLOCK) aside[k] = 1;
            else return null;
        }
        return new BlockPos(aside[0], aside[1], aside[2]);
    }

    /**
     * @return the side of its cell that a face of a body lies on and faces out of, whole or in part, or {@code null} for
     *         an inset, slanted or relief face and for one that faces into its cell
     */
    @Nullable
    EnumFacing border() {
        int[] normal = normal();
        for (EnumFacing side : EnumFacing.VALUES) {
            int axis = side.getAxis().ordinal();
            int out = side.getAxisDirection().getOffset();
            if (normal[axis] * out <= 0) continue;
            int plane = out > 0 ? BLOCK : 0;
            boolean on = true;
            for (Corner corner : corners) {
                int[] at = {corner.x(), corner.y(), corner.z()};
                int a = at[(axis + 1) % 3];
                int b = at[(axis + 2) % 3];
                on &= at[axis] == plane && a >= 0 && a <= BLOCK && b >= 0 && b <= BLOCK;
            }
            if (on) return side;
        }
        return null;
    }

    /**
     * @return the side of its cell that a face of a body is the whole of and faces out of, or {@code null} for any other
     *         face
     */
    @Nullable
    EnumFacing side() {
        EnumFacing side = border();
        if (side == null) return null;
        int axis = side.getAxis().ordinal();
        // a bit for each of the four corners of the side, as it is found
        int found = 0;
        for (Corner corner : corners) {
            int[] at = {corner.x(), corner.y(), corner.z()};
            int a = at[(axis + 1) % 3];
            int b = at[(axis + 2) % 3];
            if (a % BLOCK != 0 || b % BLOCK != 0) return null;
            found |= 1 << (a / BLOCK * 2 + b / BLOCK);
        }
        return found == 0b1111 ? side : null;
    }

    /**
     * @return the cell a face of a state group takes its light from, counted from the group's: the one it stands in as
     *         relief, else the group's if that cell is {@code open}, else the one beyond the side the face points to most,
     *         of equal sides y before z and z before x
     */
    BlockPos lightCell(boolean open) {
        BlockPos aside = standsIn();
        // a face that crosses a border refuses its file, and needs no light
        if (aside != null && !aside.equals(BlockPos.ORIGIN)) return aside;
        if (open) return BlockPos.ORIGIN;
        int[] normal = normal();
        int most = 1;
        if (Math.abs(normal[2]) > Math.abs(normal[most])) most = 2;
        if (Math.abs(normal[0]) > Math.abs(normal[most])) most = 0;
        int[] beyond = new int[3];
        beyond[most] = Integer.signum(normal[most]);
        return new BlockPos(beyond[0], beyond[1], beyond[2]);
    }

    /** The diagonals crossed, which points out of the face. A corner of a body lies close enough for whole numbers. */
    private int[] normal() {
        Corner a = corners.get(0);
        Corner b = corners.get(1);
        Corner c = corners.get(2);
        Corner d = corners.get(3);
        int ax = c.x() - a.x(), ay = c.y() - a.y(), az = c.z() - a.z();
        int bx = d.x() - b.x(), by = d.y() - b.y(), bz = d.z() - b.z();
        return new int[] {ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx};
    }
}
