package gregtech.integration.ctm;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.util.BlockRenderLayer;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import team.chisel.ctm.client.model.AbstractCTMBakedModel;

/** The layers of the Connected Textures Mod's models. Nothing may name this class unless that mod is loaded. */
@SideOnly(Side.CLIENT)
public final class ConnectedLayers {

    private ConnectedLayers() {}

    /** @return whether the model draws in the layer, or {@code null} if it is not one of the mod's */
    @Nullable
    public static Boolean of(@NotNull IBakedModel model, @NotNull IBlockState state, @NotNull BlockRenderLayer layer) {
        return model instanceof AbstractCTMBakedModel connected
                ? connected.getModel().canRenderInLayer(state, layer)
                : null;
    }
}
