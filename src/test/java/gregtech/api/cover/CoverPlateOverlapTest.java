package gregtech.api.cover;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import codechicken.lib.vec.Cuboid6;
import java.util.List;
import java.util.Random;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import org.junit.jupiter.api.Test;

/**
 * Whether a cover's plate meets a box is decided as it was when both were CodeChickenLib cuboids: the box must reach
 * into the plate by more than a hundred-thousandth of a block on every axis.
 */
class CoverPlateOverlapTest {

    @Test
    void aBoxThatOnlyTouchesOrBarelyReachesAPlateLeavesRoomForIt() {
        double plate = 1.0 / 16.0;
        assertFalse(CoverUtil.doesCoverCollide(EnumFacing.NORTH, List.of(box(0, 0, plate, 1, 1, 1)), plate));
        assertFalse(CoverUtil.doesCoverCollide(EnumFacing.NORTH, List.of(box(0, 0, plate - 0.5E-5, 1, 1, 1)), plate));
        assertTrue(CoverUtil.doesCoverCollide(EnumFacing.NORTH, List.of(box(0, 0, plate - 2.0E-5, 1, 1, 1)), plate));
        assertFalse(CoverUtil.doesCoverCollide(EnumFacing.NORTH, List.of(box(0, 0, 0, 1, 1, 1)), 0.0));
    }

    @Test
    void theOverlapIsTheOneCuboidsHad() {
        Random random = new Random(214);
        double[] near = {0.0, 1.0E-5, -1.0E-5, 0.5E-5, -0.5E-5, 2.0E-5, -2.0E-5};
        for (int i = 0; i < 20_000; i++) {
            EnumFacing side = EnumFacing.VALUES[random.nextInt(6)];
            double thickness = random.nextBoolean() ? 1.0 / 16.0 : random.nextDouble() / 2;
            AxisAlignedBB plate = CoverUtil.getCoverPlateBounds(side, thickness);
            // corners on or about the plate's own faces, where the overlap decides
            double[] faces = {plate.minX, plate.minY, plate.minZ, plate.maxX, plate.maxY, plate.maxZ};
            double[] corners = new double[6];
            for (int c = 0; c < 6; c++) {
                corners[c] = random.nextInt(3) == 0
                        ? random.nextDouble()
                        : faces[random.nextInt(6)] + near[random.nextInt(near.length)];
            }
            AxisAlignedBB box = box(corners[0], corners[1], corners[2], corners[3], corners[4], corners[5]);
            boolean cuboids = new Cuboid6(box).intersects(CoverUtil.getCoverPlateBox(side, thickness));
            assertEquals(cuboids, CoverUtil.meets(box, plate), box + " against " + plate);
        }
    }

    private static AxisAlignedBB box(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new AxisAlignedBB(x1, y1, z1, x2, y2, z2);
    }
}
