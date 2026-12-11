package gregtech.common.blocks.wood;

import gregtech.api.items.toolitem.ToolClasses;
import gregtech.common.creativetab.GTCreativeTabs;
import gregtech.common.items.MetaItems;
import java.util.Random;
import net.minecraft.block.BlockLog;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.util.NonNullList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import org.jetbrains.annotations.NotNull;

public class BlockRubberLog extends BlockLog {

    public static final PropertyBool NATURAL = PropertyBool.create("natural");

    public BlockRubberLog() {
        this.setDefaultState(this.blockState
                .getBaseState()
                .withProperty(LOG_AXIS, BlockLog.EnumAxis.Y)
                .withProperty(NATURAL, false));
        setTranslationKey("rubber_log");
        setCreativeTab(GTCreativeTabs.TAB_GREGTECH);
        setHarvestLevel(ToolClasses.AXE, 0);
    }

    @NotNull
    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, LOG_AXIS, NATURAL);
    }

    @NotNull
    @Override
    public IBlockState getStateFromMeta(int meta) {
        return getDefaultState()
                .withProperty(NATURAL, (meta & 1) == 1)
                // callers that enumerate metadata can pass 8-15; the axis uses two bits
                .withProperty(LOG_AXIS, EnumAxis.values()[(meta >> 1) & 3]);
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        return (state.getValue(NATURAL) ? 1 : 0) | (state.getValue(LOG_AXIS).ordinal() << 1);
    }

    @Override
    public void getDrops(
            @NotNull NonNullList<ItemStack> drops,
            @NotNull IBlockAccess world,
            @NotNull BlockPos pos,
            IBlockState state,
            int fortune) {
        Random rand = world instanceof World ? ((World) world).rand : RANDOM;
        if (state.getValue(NATURAL)) {
            if (rand.nextDouble() <= .85D) {
                drops.add(MetaItems.STICKY_RESIN.getStackForm());
            }
        }
        drops.add(new ItemStack(this));
    }
}
