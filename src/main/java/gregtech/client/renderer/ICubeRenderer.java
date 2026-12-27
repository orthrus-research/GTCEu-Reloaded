package gregtech.client.renderer;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Cuboid6;
import codechicken.lib.vec.Matrix4;
import gregtech.api.look.LookKey;
import gregtech.api.util.ResourceHelper;
import gregtech.client.renderer.look.CubeLook;
import gregtech.client.renderer.look.LookKeys;
import gregtech.client.renderer.look.TextureProbe;
import gregtech.client.texture.IconRegistrar;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public interface ICubeRenderer extends IconRegistrar {

    String EMISSIVE = "_emissive";

    @SideOnly(Side.CLIENT)
    default void render(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {
        render(renderState, translation, pipeline, Cuboid6.full);
    }

    @SideOnly(Side.CLIENT)
    TextureAtlasSprite getParticleSprite();

    @SideOnly(Side.CLIENT)
    default void render(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline, Cuboid6 bounds) {
        for (EnumFacing side : EnumFacing.values()) {
            renderSided(side, bounds, renderState, pipeline, translation);
        }
    }

    @SideOnly(Side.CLIENT)
    default void renderSided(
            EnumFacing side, CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {
        renderSided(side, Cuboid6.full, renderState, pipeline, translation);
    }

    @SideOnly(Side.CLIENT)
    default void renderSided(
            EnumFacing side,
            Cuboid6 bounds,
            CCRenderState renderState,
            IVertexOperation[] pipeline,
            Matrix4 translation) {
        renderOrientedState(renderState, translation, pipeline, bounds, side, false, false);
    }

    @SideOnly(Side.CLIENT)
    default void renderOriented(
            CCRenderState renderState,
            Matrix4 translation,
            IVertexOperation[] pipeline,
            Cuboid6 bounds,
            EnumFacing frontFacing) {
        renderOrientedState(renderState, translation, pipeline, bounds, frontFacing, false, false);
    }

    @SideOnly(Side.CLIENT)
    default void renderOriented(
            CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline, EnumFacing frontFacing) {
        renderOriented(renderState, translation, pipeline, Cuboid6.full, frontFacing);
    }

    @SideOnly(Side.CLIENT)
    void renderOrientedState(
            CCRenderState renderState,
            Matrix4 translation,
            IVertexOperation[] pipeline,
            Cuboid6 bounds,
            EnumFacing frontFacing,
            boolean isActive,
            boolean isWorkingEnabled);

    @SideOnly(Side.CLIENT)
    default void renderOrientedState(
            CCRenderState renderState,
            Matrix4 translation,
            IVertexOperation[] pipeline,
            EnumFacing frontFacing,
            boolean isActive,
            boolean isWorkingEnabled) {
        renderOrientedState(renderState, translation, pipeline, Cuboid6.full, frontFacing, isActive, isWorkingEnabled);
    }

    /**
     * What this renderer draws, as data (step G4): the same faces {@link #renderOrientedState} draws over the whole
     * block, with the textures the probe finds.
     *
     * @return the look, or {@code null} for a renderer that has none yet
     */
    @Nullable
    @SideOnly(Side.CLIENT)
    default CubeLook look(TextureProbe probe) {
        return null;
    }

    /**
     * @return the renderer the client binds a look key to
     * @throws IllegalStateException for a key no renderer is registered under
     */
    static ICubeRenderer of(LookKey key) {
        return LookKeys.renderer(key);
    }

    /**
     * @return the key this renderer is registered under, by which a machine's look names it
     * @throws IllegalStateException for a renderer that is not registered
     */
    @SideOnly(Side.CLIENT)
    default LookKey key() {
        return LookKeys.keyOf(this);
    }

    @Nullable
    @SideOnly(Side.CLIENT)
    static TextureAtlasSprite getResource(@NotNull TextureMap textureMap, @NotNull String modid, @NotNull String name) {
        if (ResourceHelper.doResourcepacksHaveTexture(modid, name, true)) {
            return textureMap.registerSprite(new ResourceLocation(modid, name));
        }
        return null;
    }
}
