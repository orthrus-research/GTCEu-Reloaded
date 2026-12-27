package gregtech.client.renderer.look;

import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** What one id would draw at a position. */
@SideOnly(Side.CLIENT)
record MultimeshClaim(long id, MultimeshCell cell) {}
