package gregtech.client.renderer.look;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** A side of a cell that the block there draws itself, in place of a face of the casing. */
@SideOnly(Side.CLIENT)
record MultimeshHanded(BlockPos cell, EnumFacing side) {}
