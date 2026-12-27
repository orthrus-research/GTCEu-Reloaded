package gregtech.client.renderer.handler;

import dev.orthlib.client.mesh.ItemTransforms;
import net.minecraft.client.renderer.block.model.BuiltInModel;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ItemOverrideList;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;

/**
 * The toolbelt's item model: drawn by {@link ToolbeltItemRenderer}, held as the game's tools are and lit as a flat item.
 */
@SideOnly(Side.CLIENT)
public class ToolbeltItemModel extends BuiltInModel {

    private final IBakedModel belt;

    /** @param belt the belt's own model, whose particle sprite this one has */
    @SuppressWarnings("deprecation")
    public ToolbeltItemModel(@NotNull IBakedModel belt) {
        super(ItemTransforms.current().tool(), ItemOverrideList.NONE);
        this.belt = belt;
    }

    @Override
    public boolean isGui3d() {
        return false;
    }

    @Override
    public @NotNull TextureAtlasSprite getParticleTexture() {
        return belt.getParticleTexture();
    }
}
