package gregtech.client.renderer.look;

import java.util.function.IntConsumer;
import net.minecraft.util.EnumFacing;

/**
 * Which faces a pipe draws for its connections, as the pipe drawing chose them: a pure function of the connection
 * bits, the blocked faces and whether the pipe is active, giving each face as a code in the order the drawing drew it.
 * A code names a kind of face, a box, the side of the box and, for a restrictor, which of its borders are blocked; the
 * pipe looks bake a part for each code ({@link PipeParts}).
 *
 * <p>The connection bits are a pipe's visual connections: bits 0 to 5 a connection on that side by index, 6 to 11 a
 * thinner pipe connected on that side (the arm's end is closed), 12 to 17 a cover on that side (the arm's open end
 * stands off the cover).
 */
public final class PipeFaces {

    /** The open face, the pipe's inside: its open-face layers. */
    public static final int OPEN = 0;
    /** The side of the pipe: its side layers. */
    public static final int SIDE = 1;
    /** A restrictor over a side face, by the borders of that face whose sides are blocked and connected. */
    public static final int RESTRICT = 2;
    /** The blocked overlay over an arm's side face, for an arm whose side is blocked. */
    public static final int BLOCKED = 3;
    /** The emissive overlay over a side face of an active pipe that has one. */
    public static final int EMISSIVE = 4;
    /** An open face of a pipe with no connections at all, which some pipes draw differently. */
    public static final int ISOLATED = 5;

    /** The core box, in the middle. */
    public static final int CORE = 0;

    /** @return the box of the arm toward a side */
    public static int arm(EnumFacing side) {
        return 1 + side.getIndex();
    }

    /** @return the box of the arm toward a side with its end standing off a cover on that side */
    public static int coverArm(EnumFacing side) {
        return 7 + side.getIndex();
    }

    /** The number of boxes: the core, six arms and six arms standing off a cover. */
    public static final int BOXES = 13;

    private static final EnumFacing[][] BORDERS = new EnumFacing[6][];

    static {
        // top, bottom, left, right of each face, as the drawing's restrictor sprites name them
        border(EnumFacing.DOWN, EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.WEST, EnumFacing.EAST);
        border(EnumFacing.UP, EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.WEST, EnumFacing.EAST);
        border(EnumFacing.NORTH, EnumFacing.UP, EnumFacing.DOWN, EnumFacing.EAST, EnumFacing.WEST);
        border(EnumFacing.SOUTH, EnumFacing.UP, EnumFacing.DOWN, EnumFacing.WEST, EnumFacing.EAST);
        border(EnumFacing.WEST, EnumFacing.UP, EnumFacing.DOWN, EnumFacing.NORTH, EnumFacing.SOUTH);
        border(EnumFacing.EAST, EnumFacing.UP, EnumFacing.DOWN, EnumFacing.SOUTH, EnumFacing.NORTH);
    }

    private PipeFaces() {}

    private static void border(EnumFacing face, EnumFacing top, EnumFacing bottom, EnumFacing left, EnumFacing right) {
        BORDERS[face.getIndex()] = new EnumFacing[] {top, bottom, left, right};
    }

    /** @return a face's code */
    public static int code(int kind, int box, EnumFacing side, int mask) {
        return kind | box << 3 | side.getIndex() << 7 | mask << 10;
    }

    public static int kind(int code) {
        return code & 7;
    }

    public static int box(int code) {
        return code >> 3 & 15;
    }

    public static EnumFacing side(int code) {
        return EnumFacing.VALUES[code >> 7 & 7];
    }

    public static int mask(int code) {
        return code >> 10 & 15;
    }

    /** The number of codes, all below it. */
    public static final int CODES = 1 << 14;

    /**
     * Gives the faces a pipe draws in its game layer, in the drawing's order.
     *
     * @param connections the visual connection bits
     * @param blocked     the blocked faces, a bit for each side by index
     */
    public static void faces(int connections, int blocked, IntConsumer out) {
        int connected = connections & 63;
        if (connected == 0) {
            for (EnumFacing side : EnumFacing.VALUES) out.accept(code(ISOLATED, CORE, side, 0));
            return;
        }
        for (EnumFacing side : EnumFacing.VALUES) {
            if ((connected & bit(side)) == 0) {
                if (onlyOpposite(connected, side)) {
                    out.accept(code(OPEN, CORE, side, 0));
                } else {
                    side(out, CORE, side, connections, blocked);
                }
            } else {
                int box = arm(side);
                boolean blockedArm = (blocked & bit(side)) != 0;
                for (EnumFacing face : EnumFacing.VALUES) {
                    if (face.getAxis() == side.getAxis()) continue;
                    side(out, box, face, connections, blocked);
                    if (blockedArm) out.accept(code(BLOCKED, box, face, 0));
                }
                if ((connections & 1 << (6 + side.getIndex())) != 0) {
                    side(out, box, side, connections, blocked);
                } else if ((connections & 1 << (12 + side.getIndex())) != 0) {
                    out.accept(code(OPEN, coverArm(side), side, 0));
                } else {
                    out.accept(code(OPEN, box, side, 0));
                }
            }
        }
    }

    /** Gives the emissive faces an active pipe draws in the emissive layer, in the drawing's order. */
    public static void emissiveFaces(int connections, IntConsumer out) {
        int connected = connections & 63;
        if (connected == 0) return;
        for (EnumFacing side : EnumFacing.VALUES) {
            if ((connected & bit(side)) == 0) {
                if (!onlyOpposite(connected, side)) out.accept(code(EMISSIVE, CORE, side, 0));
            } else {
                for (EnumFacing face : EnumFacing.VALUES) {
                    if (face.getAxis() != side.getAxis()) out.accept(code(EMISSIVE, arm(side), face, 0));
                }
            }
        }
    }

    /** A side face and its restrictor, where a border's side is blocked and connected. */
    private static void side(IntConsumer out, int box, EnumFacing face, int connections, int blocked) {
        out.accept(code(SIDE, box, face, 0));
        int mask = restrictor(face, connections, blocked);
        if (mask != 0) out.accept(code(RESTRICT, box, face, mask));
    }

    /** @return the borders of a face whose sides are blocked and connected: top 1, bottom 2, left 4, right 8 */
    public static int restrictor(EnumFacing face, int connections, int blocked) {
        if (blocked == 0) return 0;
        int mask = 0;
        EnumFacing[] borders = BORDERS[face.getIndex()];
        for (int i = 0; i < 4; i++) {
            int at = bit(borders[i]);
            if ((blocked & at) != 0 && (connections & at) != 0) mask |= 1 << i;
        }
        return mask;
    }

    /** Whether the only connection is on the side opposite. */
    private static boolean onlyOpposite(int connected, EnumFacing side) {
        int opposite = bit(side.getOpposite());
        return (connected & opposite) != 0 && (connected & ~opposite) == 0;
    }

    private static int bit(EnumFacing side) {
        return 1 << side.getIndex();
    }
}
