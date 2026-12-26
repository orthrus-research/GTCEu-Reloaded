package gregtech.api.worldgen.populator;

import gregtech.api.worldgen.config.OreDepositDefinition;
import gregtech.api.worldgen.generator.GridEntryInfo;
import java.util.Random;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public interface VeinBufferPopulator extends IVeinPopulator {

    void populateBlockBuffer(
            Random random,
            GridEntryInfo gridEntryInfo,
            IBlockModifierAccess modifier,
            OreDepositDefinition depositDefinition);

    IBlockState getBlockByIndex(World world, BlockPos pos, int index);
}
