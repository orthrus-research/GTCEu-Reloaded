package gregtech.api.pipenet.block;

import gregtech.api.config.GTConfig;
import gregtech.api.pipenet.tile.IPipeTile;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.NotNull;

public class ItemBlockPipe<PipeType extends Enum<PipeType> & IPipeType<NodeDataType>, NodeDataType> extends ItemBlock {

    protected final BlockPipe<PipeType, NodeDataType> blockPipe;

    public ItemBlockPipe(BlockPipe<PipeType, NodeDataType> block) {
        super(block);
        this.blockPipe = block;
        setHasSubtypes(true);
    }

    @Override
    public int getMetadata(int damage) {
        return damage;
    }

    @Override
    public boolean placeBlockAt(
            @NotNull ItemStack stack,
            @NotNull EntityPlayer player,
            @NotNull World world,
            @NotNull BlockPos pos,
            @NotNull EnumFacing side,
            float hitX,
            float hitY,
            float hitZ,
            @NotNull IBlockState newState) {
        boolean superVal = super.placeBlockAt(stack, player, world, pos, side, hitX, hitY, hitZ, newState);
        if (superVal && !world.isRemote && world.getTileEntity(pos) instanceof IPipeTile<?, ?> selfTile) {
            openFacesOfPlacedPipe(selfTile, side);
        }
        return superVal;
    }

    /**
     * Opens the faces of a pipe that has just been placed against {@code side} of a block: the face that looks at
     * that block if the pipe can join what is there, each face a pipe beside it already has open to it, and, where
     * pipes open by themselves, each face with something to join.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void openFacesOfPlacedPipe(IPipeTile selfTile, EnumFacing side) {
        if (selfTile.getPipeBlock().canConnect(selfTile, side.getOpposite())) {
            selfTile.setConnection(side.getOpposite(), true, false);
        }
        for (EnumFacing facing : EnumFacing.VALUES) {
            TileEntity te = selfTile.getNeighbor(facing);
            if (te instanceof IPipeTile otherPipe) {
                if (otherPipe.isConnected(facing.getOpposite())) {
                    if (otherPipe.getPipeBlock().canJoinPipe(otherPipe, facing.getOpposite(), selfTile)) {
                        selfTile.setConnection(facing, true, true);
                    } else {
                        otherPipe.setConnection(facing.getOpposite(), false, true);
                    }
                }
            } else if (!GTConfig.get().gt6StylePipesCables()
                    && selfTile.getPipeBlock().canPipeConnectToBlock(selfTile, facing, te)) {
                selfTile.setConnection(facing, true, false);
            }
        }
    }
}
