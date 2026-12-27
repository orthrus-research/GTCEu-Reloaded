package gregtech.api.cover;

import codechicken.lib.vec.Cuboid6;
import gregtech.api.block.hit.ByThickness;
import gregtech.api.block.hit.HitPart;
import gregtech.api.block.hit.HitShape;
import java.util.List;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;

public class CoverUtil {

    /** How far two boxes must reach into each other before a cover's plate is taken to meet a box. */
    private static final double PLATE_OVERLAP = 1.0E-5;

    /** The plate a cover stands on at a face of a block, in the block's own coordinates. */
    /** The hit shape of the plate of a cover on {@code side}: {@link #getCoverPlateBounds} as a {@link HitShape}. */
    public static @NotNull HitShape getCoverPlateShape(@NotNull EnumFacing side, double plateThickness) {
        return COVER_PLATES.get(plateThickness)[side.getIndex()];
    }

    /** The plates of covers on each face, in the order of the faces, for each thickness: values of the thickness. */
    private static final ByThickness COVER_PLATES = new ByThickness(thickness -> {
        HitShape[] plates = new HitShape[EnumFacing.VALUES.length];
        for (EnumFacing side : EnumFacing.VALUES) {
            plates[side.getIndex()] = new HitShape(getCoverPlateBounds(side, thickness), new HitPart.Cover(side));
        }
        return plates;
    });

    public static AxisAlignedBB getCoverPlateBounds(@NotNull EnumFacing side, double plateThickness) {
        return switch (side) {
            case UP -> new AxisAlignedBB(0.0, 1.0 - plateThickness, 0.0, 1.0, 1.0, 1.0);
            case DOWN -> new AxisAlignedBB(0.0, 0.0, 0.0, 1.0, plateThickness, 1.0);
            case NORTH -> new AxisAlignedBB(0.0, 0.0, 0.0, 1.0, 1.0, plateThickness);
            case SOUTH -> new AxisAlignedBB(0.0, 0.0, 1.0 - plateThickness, 1.0, 1.0, 1.0);
            case WEST -> new AxisAlignedBB(0.0, 0.0, 0.0, plateThickness, 1.0, 1.0);
            case EAST -> new AxisAlignedBB(1.0 - plateThickness, 0.0, 0.0, 1.0, 1.0, 1.0);
        };
    }

    /** The plate a cover stands on at a face of a block, as a box to draw it in or trace a click against. */
    @SideOnly(Side.CLIENT)
    public static Cuboid6 getCoverPlateBox(@NotNull EnumFacing side, double plateThickness) {
        return new Cuboid6(getCoverPlateBounds(side, plateThickness));
    }

    public static boolean doesCoverCollide(
            @NotNull EnumFacing side, @NotNull List<AxisAlignedBB> collisionBoxes, double plateThickness) {
        if (plateThickness > 0.0) {
            AxisAlignedBB coverPlateBox = getCoverPlateBounds(side, plateThickness);
            for (AxisAlignedBB collisionBox : collisionBoxes) {
                if (meets(collisionBox, coverPlateBox)) {
                    // collision box intersects with machine bounding box, so the cover cannot be placed on this side
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Whether a box reaches into a plate by more than {@link #PLATE_OVERLAP} along every axis: boxes that only touch,
     * or overlap by less, leave room for the plate.
     */
    static boolean meets(@NotNull AxisAlignedBB box, @NotNull AxisAlignedBB plate) {
        return box.maxX - PLATE_OVERLAP > plate.minX
                && box.maxY - PLATE_OVERLAP > plate.minY
                && box.maxZ - PLATE_OVERLAP > plate.minZ
                && plate.maxX - PLATE_OVERLAP > box.minX
                && plate.maxY - PLATE_OVERLAP > box.minY
                && plate.maxZ - PLATE_OVERLAP > box.minZ;
    }
}
