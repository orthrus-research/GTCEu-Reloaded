package gregtech.api.block;

import net.minecraft.util.EnumFacing;

/** What one block of a formed machine draws of the machine's model instead of its cube. */
public interface MultimeshSlice {

    /**
     * @param side a side of the block, in the world
     * @return whether the slice covers that side fully, so that a neighbour need not draw the side behind it
     */
    boolean covers(EnumFacing side);
}
