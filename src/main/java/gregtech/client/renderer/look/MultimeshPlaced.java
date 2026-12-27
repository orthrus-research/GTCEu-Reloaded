package gregtech.client.renderer.look;

import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * A piece where it stands at one count. Its cells, lights and body groups are moved by {@code shift} cells, and the
 * corners and pivots of its moving parts by 1024 times that.
 */
@SideOnly(Side.CLIENT)
record MultimeshPlaced(String name, MultimeshPiece piece, BlockPos shift) {}
