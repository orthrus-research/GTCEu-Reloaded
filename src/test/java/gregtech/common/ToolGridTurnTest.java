package gregtech.common;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.Vec3i;
import org.junit.jupiter.api.Test;

class ToolGridTurnTest {

    private static final Vec3d SOUTH = new Vec3d(0, 0, 1);
    private static final Vec3d EAST = new Vec3d(1, 0, 0);
    private static final Vec3d UP = new Vec3d(0, 1, 0);

    @Test
    void theSouthGridLandsOnEveryFaceAsAQuarterTurn() {
        for (EnumFacing facing : EnumFacing.VALUES) {
            Vec3i direction = facing.getDirectionVec();
            assertSame3(new Vec3d(direction), ToolEventHandlers.turnGrid(SOUTH, facing), facing.getName());

            Vec3d x = ToolEventHandlers.turnGrid(EAST, facing);
            Vec3d y = ToolEventHandlers.turnGrid(UP, facing);
            Vec3d z = ToolEventHandlers.turnGrid(SOUTH, facing);
            assertSame3(z, x.crossProduct(y), facing.getName() + " keeps the frame right-handed");
        }
    }

    @Test
    void theGridKeepsItsOrientationOnEachFace() {
        // the grid's up on a side face is the world's up; on the top it points north, on the bottom south
        assertSame3(UP, ToolEventHandlers.turnGrid(UP, EnumFacing.WEST));
        assertSame3(UP, ToolEventHandlers.turnGrid(UP, EnumFacing.EAST));
        assertSame3(UP, ToolEventHandlers.turnGrid(UP, EnumFacing.NORTH));
        assertSame3(new Vec3d(0, 0, -1), ToolEventHandlers.turnGrid(UP, EnumFacing.UP));
        assertSame3(new Vec3d(0, 0, 1), ToolEventHandlers.turnGrid(UP, EnumFacing.DOWN));
        // its right on the west face points south, on the east face north, on the north face west
        assertSame3(new Vec3d(0, 0, 1), ToolEventHandlers.turnGrid(EAST, EnumFacing.WEST));
        assertSame3(new Vec3d(0, 0, -1), ToolEventHandlers.turnGrid(EAST, EnumFacing.EAST));
        assertSame3(new Vec3d(-1, 0, 0), ToolEventHandlers.turnGrid(EAST, EnumFacing.NORTH));
    }

    /** Equal coordinates; a turn may give -0.0 where 0.0 is expected. */
    private static void assertSame3(Vec3d expected, Vec3d actual, String... message) {
        String text = message.length == 0 ? expected.toString() : message[0];
        assertArrayEquals(
                new double[] {expected.x, expected.y, expected.z},
                new double[] {actual.x, actual.y, actual.z},
                0.0,
                text);
    }
}
