package gregtech.client.renderer.look;

import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * A named place where the machine's code may let smoke, sparks or steam appear.
 *
 * @param cell   the cell it is in
 * @param place  where in it, in 1/1024 of a block from its low corner
 * @param toward the way it goes, of which only the direction counts
 */
@SideOnly(Side.CLIENT)
record MultimeshPoint(String name, BlockPos cell, BlockPos place, BlockPos toward) {

    MultimeshPoint turned(MultimeshTurn turn) {
        return new MultimeshPoint(
                name, turn.vector(cell), turn.point(place.getX(), place.getY(), place.getZ()), turn.vector(toward));
    }

    /** @return this point moved by so many cells */
    MultimeshPoint shifted(BlockPos shift) {
        return new MultimeshPoint(name, cell.add(shift), place, toward);
    }
}
