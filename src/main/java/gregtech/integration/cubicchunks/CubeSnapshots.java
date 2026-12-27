package gregtech.integration.cubicchunks;

import io.github.opencubicchunks.cubicchunks.api.client.ICubeSnapshot;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;

/**
 * The cubic world's copies of the client's cubes, which terrain is meshed from. Nothing may name this class unless the
 * mod that makes worlds cubic is loaded.
 */
@SideOnly(Side.CLIENT)
public final class CubeSnapshots {

    private CubeSnapshots() {}

    /** @return whether a view is such a copy; there are none of any other world than the client's */
    public static boolean isSnapshot(@NotNull IBlockAccess world) {
        return world instanceof ICubeSnapshot;
    }
}
