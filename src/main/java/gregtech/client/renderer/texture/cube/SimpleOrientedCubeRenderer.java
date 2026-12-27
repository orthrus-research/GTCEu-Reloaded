package gregtech.client.renderer.texture.cube;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Cuboid6;
import codechicken.lib.vec.Matrix4;
import gregtech.api.GTValues;
import gregtech.api.util.ResourceHelper;
import gregtech.client.renderer.ICubeRenderer;
import gregtech.client.renderer.cclop.LightMapOperation;
import gregtech.client.renderer.look.CubeLook;
import gregtech.client.renderer.look.OrientedCubeLook;
import gregtech.client.renderer.look.TextureProbe;
import gregtech.client.renderer.texture.Textures;
import gregtech.common.ConfigHolder;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.apache.commons.lang3.ArrayUtils;

public class SimpleOrientedCubeRenderer implements ICubeRenderer {

    private final String basePath;

    @SideOnly(Side.CLIENT)
    private Map<CubeSide, TextureAtlasSprite> sprites;

    @SideOnly(Side.CLIENT)
    private Map<CubeSide, TextureAtlasSprite> spritesEmissive;

    private enum CubeSide {
        FRONT,
        BACK,
        RIGHT,
        LEFT,
        TOP,
        BOTTOM;

        public static final CubeSide[] VALUES = values();
    }

    public SimpleOrientedCubeRenderer(String basePath) {
        this.basePath = basePath;
        Textures.CUBE_RENDERER_REGISTRY.put(basePath, this);
        Textures.iconRegisters.add(this);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerIcons(TextureMap textureMap) {
        String modID = GTValues.MODID;
        String basePath = this.basePath;
        String[] split = this.basePath.split(":");
        if (split.length == 2) {
            modID = split[0];
            basePath = split[1];
        }
        this.sprites = new EnumMap<>(CubeSide.class);
        this.spritesEmissive = new EnumMap<>(CubeSide.class);
        for (CubeSide cubeSide : CubeSide.VALUES) {
            String fullPath =
                    String.format("blocks/%s/%s", basePath, cubeSide.name().toLowerCase(Locale.ROOT));
            this.sprites.put(cubeSide, textureMap.registerSprite(new ResourceLocation(modID, fullPath)));
            String emissive = fullPath + EMISSIVE;
            if (ResourceHelper.doResourcepacksHaveTexture(modID, emissive, true)) {
                this.spritesEmissive.put(cubeSide, textureMap.registerSprite(new ResourceLocation(modID, emissive)));
            }
        }
    }

    @SideOnly(Side.CLIENT)
    public TextureAtlasSprite getParticleSprite() {
        return sprites.get(CubeSide.FRONT);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void renderOrientedState(
            CCRenderState renderState,
            Matrix4 translation,
            IVertexOperation[] pipeline,
            Cuboid6 bounds,
            EnumFacing frontFacing,
            boolean isActive,
            boolean isWorkingEnabled) {
        IVertexOperation[] lightPipeline = ConfigHolder.client.machinesEmissiveTextures
                ? ArrayUtils.add(pipeline, new LightMapOperation(240, 240))
                : pipeline;

        // Front
        Textures.renderFace(
                renderState,
                translation,
                pipeline,
                frontFacing,
                bounds,
                sprites.get(CubeSide.FRONT),
                BlockRenderLayer.CUTOUT_MIPPED);
        if (spritesEmissive.containsKey(CubeSide.FRONT))
            Textures.renderEmissiveFace(
                    renderState, translation, lightPipeline, frontFacing, bounds, spritesEmissive.get(CubeSide.FRONT));

        // Back
        Textures.renderFace(
                renderState,
                translation,
                pipeline,
                frontFacing.getOpposite(),
                bounds,
                sprites.get(CubeSide.BACK),
                BlockRenderLayer.CUTOUT_MIPPED);
        if (spritesEmissive.containsKey(CubeSide.BACK))
            Textures.renderEmissiveFace(
                    renderState,
                    translation,
                    lightPipeline,
                    frontFacing.getOpposite(),
                    bounds,
                    spritesEmissive.get(CubeSide.BACK));

        // Left
        // best guess in this weird case
        EnumFacing left = frontFacing.getAxis() != EnumFacing.Axis.Y ? frontFacing.rotateYCCW() : EnumFacing.NORTH;
        Textures.renderFace(
                renderState,
                translation,
                pipeline,
                left,
                bounds,
                sprites.get(CubeSide.LEFT),
                BlockRenderLayer.CUTOUT_MIPPED);
        if (spritesEmissive.containsKey(CubeSide.LEFT))
            Textures.renderEmissiveFace(
                    renderState, translation, lightPipeline, left, bounds, spritesEmissive.get(CubeSide.LEFT));

        // Right
        Textures.renderFace(
                renderState,
                translation,
                pipeline,
                left.getOpposite(),
                bounds,
                sprites.get(CubeSide.RIGHT),
                BlockRenderLayer.CUTOUT_MIPPED);
        if (spritesEmissive.containsKey(CubeSide.RIGHT))
            Textures.renderEmissiveFace(
                    renderState,
                    translation,
                    lightPipeline,
                    left.getOpposite(),
                    bounds,
                    spritesEmissive.get(CubeSide.RIGHT));

        // Up
        // best guess in this weird case
        EnumFacing up = frontFacing.getAxis() != EnumFacing.Axis.Y ? EnumFacing.UP : EnumFacing.WEST;
        Textures.renderFace(
                renderState,
                translation,
                pipeline,
                up,
                bounds,
                sprites.get(CubeSide.TOP),
                BlockRenderLayer.CUTOUT_MIPPED);
        if (spritesEmissive.containsKey(CubeSide.TOP))
            Textures.renderEmissiveFace(
                    renderState, translation, lightPipeline, up, bounds, spritesEmissive.get(CubeSide.TOP));

        // Down
        Textures.renderFace(
                renderState,
                translation,
                pipeline,
                up.getOpposite(),
                bounds,
                sprites.get(CubeSide.BOTTOM),
                BlockRenderLayer.CUTOUT_MIPPED);
        if (spritesEmissive.containsKey(CubeSide.BOTTOM))
            Textures.renderEmissiveFace(
                    renderState,
                    translation,
                    lightPipeline,
                    up.getOpposite(),
                    bounds,
                    spritesEmissive.get(CubeSide.BOTTOM));
    }

    @Override
    @SideOnly(Side.CLIENT)
    public CubeLook look(TextureProbe probe) {
        String[] sprites = new String[6];
        String[] emissive = new String[6];
        for (CubeSide side : CubeSide.VALUES) {
            String sprite =
                    TextureProbe.sprite(basePath, "blocks/%s/" + side.name().toLowerCase(Locale.ROOT));
            sprites[side.ordinal()] = sprite;
            emissive[side.ordinal()] = probe.has(sprite + EMISSIVE) ? sprite + EMISSIVE : null;
        }
        return new OrientedCubeLook(Arrays.asList(sprites), Arrays.asList(emissive));
    }
}
