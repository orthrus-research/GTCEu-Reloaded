package gregtech.client.renderer.look;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * How a machine stands: the ways in which the file's +x, +y and +z point, about the middle of the controller's cell.
 * A machine the game formed the other way round is mirrored: its x points the opposite way, and the result is the
 * format's four mirror steps in one.
 */
@SideOnly(Side.CLIENT)
record MultimeshTurn(EnumFacing x, EnumFacing y, EnumFacing z) {

    /** The letters of each stand, by front (N, E, S, W, U, D) and then upwards facing (N, E, S, W). */
    private static final String[] PLAIN = {
        "EUS", "UWS", "WDS", "DES", "SUW", "UNW", "NDW", "DSW", "WUN", "UEN", "EDN", "DWN",
        "NUE", "USE", "SDE", "DNE", "WND", "NED", "ESD", "SWD", "ENU", "SEU", "WSU", "NWU"
    };

    private static final String FRONTS = "NESWUD";

    private static final String LETTERS = "NSEWUD";

    private static final EnumFacing[] FACINGS = {
        EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.EAST, EnumFacing.WEST, EnumFacing.UP, EnumFacing.DOWN
    };

    /**
     * @param front   the way the controller faces
     * @param upwards its upwards facing, one of the four horizontal directions
     * @param flipped whether the game formed it mirrored
     */
    static MultimeshTurn of(EnumFacing front, EnumFacing upwards, boolean flipped) {
        int row = FRONTS.indexOf(letter(front));
        int column = FRONTS.indexOf(letter(upwards));
        if (column > 3) throw new IllegalArgumentException("no upwards facing " + upwards);
        String letters = PLAIN[row * 4 + column];
        EnumFacing x = facing(letters.charAt(0));
        return new MultimeshTurn(flipped ? x.getOpposite() : x, facing(letters.charAt(1)), facing(letters.charAt(2)));
    }

    private static char letter(EnumFacing facing) {
        for (int i = 0; i < FACINGS.length; i++) {
            if (FACINGS[i] == facing) return LETTERS.charAt(i);
        }
        throw new IllegalArgumentException("no facing " + facing);
    }

    private static EnumFacing facing(char letter) {
        return FACINGS[LETTERS.indexOf(letter)];
    }

    /** @return whether the stand is a mirror image, which turns faces inside out */
    boolean mirrors() {
        return x.getXOffset() * (y.getYOffset() * z.getZOffset() - y.getZOffset() * z.getYOffset())
                        + x.getYOffset() * (y.getZOffset() * z.getXOffset() - y.getXOffset() * z.getZOffset())
                        + x.getZOffset() * (y.getXOffset() * z.getYOffset() - y.getYOffset() * z.getXOffset())
                < 0;
    }

    /** @return a cell, a step or a shift, turned */
    BlockPos vector(BlockPos from) {
        return vector(from.getX(), from.getY(), from.getZ());
    }

    private BlockPos vector(int a, int b, int c) {
        return new BlockPos(
                a * x.getXOffset() + b * y.getXOffset() + c * z.getXOffset(),
                a * x.getYOffset() + b * y.getYOffset() + c * z.getYOffset(),
                a * x.getZOffset() + b * y.getZOffset() + c * z.getZOffset());
    }

    /** @return a point in 1/1024 of a block, turned about the middle of the block it is counted from */
    BlockPos point(int a, int b, int c) {
        return vector(a - 512, b - 512, c - 512).add(512, 512, 512);
    }

    /** @return the axis of a turn, which a mirror also reverses, so that the angle stays the same */
    BlockPos axis(BlockPos axis) {
        BlockPos turned = vector(axis);
        return mirrors() ? new BlockPos(-turned.getX(), -turned.getY(), -turned.getZ()) : turned;
    }
}
