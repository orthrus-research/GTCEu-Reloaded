package gregtech.client.renderer.look;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/** What {@link MultimeshCells} asks of the running game. */
@SideOnly(Side.CLIENT)
interface MultimeshGame {

    /** @return whether this is the client's own world, or a view of it for meshing. Any thread may ask. */
    boolean owns(IBlockAccess world);

    /** @return why the block in this state cannot draw the cell, or {@code null} if it can. Any thread may ask. */
    @Nullable
    String refusal(MultimeshCell cell, IBlockState state);

    /**
     * @return what the block shows by itself in this state, or {@code null} if its model is not one that draws slices.
     *         Any thread may ask.
     */
    @Nullable
    MultimeshCasings casings(IBlockState state);

    /** @return the block at a position of the client's world, or {@code null} where none is loaded. Client thread. */
    @Nullable
    IBlockState loaded(BlockPos pos);

    /**
     * @return whether the block at a position of the client's world is a part of machines by itself, such as a hatch or
     *         a bus, which a structure may take in place of a wall block. Client thread.
     */
    boolean part(BlockPos pos);

    /**
     * @return whether the block at a position of the client's world is a machine the client has not been told of yet, so
     *         that nobody knows what it is. Client thread.
     */
    boolean arriving(BlockPos pos);

    /** Has a section of 16 by 16 by 16 blocks meshed again. Client thread. */
    void rebuild(int x, int y, int z);
}
