package gregtech.client.renderer.handler;

import codechicken.lib.colour.Colour;
import codechicken.lib.render.CCQuad;
import codechicken.lib.render.CCRenderState;
import codechicken.lib.vec.Cuboid6;
import codechicken.lib.vec.Matrix4;
import codechicken.lib.vec.Vector3;
import codechicken.lib.vec.uv.UV;
import gregtech.client.model.pipeline.VertexLighterFlatSpecial;
import gregtech.client.model.pipeline.VertexLighterSmoothAoSpecial;
import gregtech.client.utils.AdvCCRSConsumer;
import gregtech.client.utils.FacadeBlockAccess;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockRendererDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.VertexFormatElement;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.client.model.pipeline.IVertexConsumer;
import net.minecraftforge.client.model.pipeline.VertexLighterFlat;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * Mostly based on and (copied from) ThermalDynamics with minor tweaks
 * <p/>
 * <a href="https://github.com/CoFH/ThermalDynamics/">Link</a>
 */
@SideOnly(Side.CLIENT)
public class FacadeRenderer {

    static final int[] sideOffsets = {1, 1, 2, 2, 0, 0};
    static final float[] sideSoftBounds = {0, 1, 0, 1, 0, 1};

    private static final float FACADE_RENDER_OFFSET = 2.0f / 512.0f;
    private static final float FACADE_RENDER_OFFSET2 = 1 - FACADE_RENDER_OFFSET;

    public static final ThreadLocal<VertexLighterFlat> lighterFlat = ThreadLocal.withInitial(
            () -> new VertexLighterFlatSpecial(Minecraft.getMinecraft().getBlockColors()));
    public static final ThreadLocal<VertexLighterFlat> lighterSmooth = ThreadLocal.withInitial(
            () -> new VertexLighterSmoothAoSpecial(Minecraft.getMinecraft().getBlockColors()));

    public static boolean renderBlockCover(
            CCRenderState ccrs,
            Matrix4 translation,
            IBlockAccess world,
            BlockPos pos,
            int side,
            IBlockState state,
            Cuboid6 bounds,
            BlockRenderLayer layer) {
        EnumFacing face = EnumFacing.VALUES[side];
        IBlockAccess coverAccess = new FacadeBlockAccess(world, pos, face, state);
        if (layer != null && !state.getBlock().canRenderInLayer(state, layer)) {
            return false;
        }
        BlockRendererDispatcher dispatcher = Minecraft.getMinecraft().getBlockRendererDispatcher();

        try {
            state = state.getActualState(coverAccess, pos);
        } catch (Exception ignored) {
        }

        IBakedModel model = dispatcher.getModelForState(state);

        try {
            state = state.getBlock().getExtendedState(state, coverAccess, pos);
        } catch (Exception ignored) {
        }
        long posRand = MathHelper.getPositionRandom(pos);
        List<BakedQuad> bakedQuads = new ArrayList<>(model.getQuads(state, null, posRand));

        for (EnumFacing face2 : EnumFacing.VALUES) {
            bakedQuads.addAll(model.getQuads(state, face2, posRand));
        }

        List<CCQuad> quads = fromArray(bakedQuads);
        quads = sliceQuads(quads, side, bounds);

        if (!quads.isEmpty()) {
            VertexLighterFlat lighter = setupLighter(ccrs, translation, state, coverAccess, pos, model);
            return renderBlockQuads(lighter, coverAccess, state, quads, pos);
        }
        return false;
    }

    public static VertexLighterFlat setupLighter(
            CCRenderState ccrs,
            Matrix4 translation,
            IBlockState state,
            IBlockAccess access,
            BlockPos pos,
            IBakedModel model) {
        boolean renderAO = Minecraft.isAmbientOcclusionEnabled()
                && state.getLightValue(access, pos) == 0
                && model.isAmbientOcclusion();
        VertexLighterFlat lighter = renderAO ? lighterSmooth.get() : lighterFlat.get();

        AdvCCRSConsumer consumer = new AdvCCRSConsumer(ccrs);
        lighter.setParent(consumer);
        consumer.setTranslation(translation);
        return lighter;
    }

    public static boolean renderBlockQuads(
            VertexLighterFlat lighter, IBlockAccess access, IBlockState state, List<CCQuad> quads, BlockPos pos) {
        if (!quads.isEmpty()) {
            lighter.setWorld(access);
            lighter.setState(state);
            lighter.setBlockPos(pos);
            lighter.updateBlockInfo();
            for (CCQuad quad : quads) {
                quad.pipe(lighter);
            }
            return true;
        }
        return false;
    }

    public static List<CCQuad> sliceQuads(List<CCQuad> quads, int side, Cuboid6 bounds) {
        boolean flag, flag2;

        double[][] quadPos = new double[4][3];
        boolean[] flat = new boolean[3];
        int verticesPerFace = 4;
        List<CCQuad> finalQuads = new ArrayList<>();

        for (CCQuad quad : quads) {

            flag = flag2 = false;
            for (int i = 0; i < 3; i++) {
                flat[i] = true;
            }

            Vector3 first = quad.vertices[0].vec;

            for (int v = 0; v < 4; v++) {
                quadPos[v] = quad.vertices[v].vec.toArrayD();

                flag = flag || quadPos[v][sideOffsets[side]] != sideSoftBounds[side];
                flag2 = flag2 || quadPos[v][sideOffsets[side]] != (1 - sideSoftBounds[side]);

                if (v != 0) {
                    flat[0] = flat[0] && quad.vertices[v].vec.x == first.x;
                    flat[1] = flat[1] && quad.vertices[v].vec.y == first.y;
                    flat[2] = flat[2] && quad.vertices[v].vec.z == first.z;
                }
            }

            int s = -1;

            if (flag && flag2) {
                for (int vi = 0; vi < 3; vi++) {
                    if (flat[vi]) {
                        if (vi != sideOffsets[side]) {
                            s = vi;
                            break;
                        } else {
                            flag = false;
                        }
                    }
                }
            }

            for (int k2 = 0; k2 < verticesPerFace; k2++) {
                boolean flag3 = quadPos[k2][sideOffsets[side]] != sideSoftBounds[side];
                for (int j = 0; j < 3; j++) {
                    if (j == sideOffsets[side]) {
                        quadPos[k2][j] = clampF(quadPos[k2][j], bounds, j);
                    } else {
                        if (flag && flag2 && flag3) {
                            quadPos[k2][j] =
                                    MathHelper.clamp(quadPos[k2][j], FACADE_RENDER_OFFSET, FACADE_RENDER_OFFSET2);
                        }
                    }
                }

                if (s != -1) {
                    double u, v;

                    if (s == 0) {
                        u = quadPos[k2][1];
                        v = quadPos[k2][2];
                    } else if (s == 1) {
                        u = quadPos[k2][0];
                        v = quadPos[k2][2];
                    } else {
                        u = quadPos[k2][0];
                        v = quadPos[k2][1];
                    }

                    u = MathHelper.clamp(u, 0, 1) * 16;
                    v = MathHelper.clamp(v, 0, 1) * 16;

                    TextureAtlasSprite sideTexture = quad.sprite;
                    u = sideTexture.getInterpolatedU(u);
                    v = sideTexture.getInterpolatedV(v);
                    quad.vertices[k2].uv.set(u, v);
                    quad.tintIndex = -1;
                }
                quad.vertices[k2].vec.set(quadPos[k2]);
            }
            finalQuads.add(quad);
        }

        return finalQuads;
    }

    private static final EnumFacing[][] sides = {
        {EnumFacing.WEST, EnumFacing.EAST},
        {EnumFacing.DOWN, EnumFacing.UP},
        {EnumFacing.NORTH, EnumFacing.SOUTH}
    };

    private static double clampF(double x, Cuboid6 b, int j) {
        double l = b.getSide(sides[j][0]);
        double u = b.getSide(sides[j][1]);

        if (x < l) {
            return l - (l - x) * 0.001953125f;
        } else if (x > u) {
            return u + (x - u) * 0.001953125f;
        } else {
            return x;
        }
    }

    private static List<CCQuad> fromArray(List<BakedQuad> bakedQuads) {
        List<CCQuad> quads = new ArrayList<>();
        for (BakedQuad quad : bakedQuads) {
            quads.add(new FixedCCQuad(quad));
        }
        return quads;
    }

    /**
     * Fixes incorrect arithmetic operation in {@link CCQuad#pipe(IVertexConsumer)}.
     */
    private static class FixedCCQuad extends CCQuad {

        public FixedCCQuad(BakedQuad quad) {
            super(quad);
        }

        @Override
        public void pipe(IVertexConsumer consumer) {
            quadulate();
            computeNormals();
            consumer.setApplyDiffuseLighting(applyDifuseLighting);
            consumer.setTexture(sprite);
            consumer.setQuadOrientation(getQuadFace());
            consumer.setQuadTint(tintIndex);
            for (int v = 0; v < 4; v++) {
                for (int e = 0; e < consumer.getVertexFormat().getElementCount(); e++) {
                    VertexFormatElement element = consumer.getVertexFormat().getElement(e);
                    switch (element.getUsage()) {
                        case POSITION -> {
                            Vector3 pos = vertices[v].vec;
                            consumer.put(e, (float) pos.x, (float) pos.y, (float) pos.z, 1);
                        }
                        case NORMAL -> {
                            Vector3 normal = normals[v];
                            consumer.put(e, (float) normal.x, (float) normal.y, (float) normal.z, 0);
                        }
                        case COLOR -> {
                            Colour colour = colours[v];
                            consumer.put(
                                    e,
                                    (colour.r & 0xFF) / 255F,
                                    (colour.g & 0xFF) / 255F,
                                    (colour.b & 0xFF) / 255F,
                                    (colour.a & 0xFF) / 255F);
                        }
                        case UV -> {
                            if (element.getIndex() == 0) {
                                UV uv = vertices[v].uv;
                                consumer.put(e, (float) uv.u, (float) uv.v, 0, 1);
                            } else {
                                // fix
                                int brightness = lightMaps[v];
                                consumer.put(
                                        e,
                                        ((float) (brightness & 0xFFFF) / 0xFFFF) * 2,
                                        ((float) (brightness >> 16 & 0xFFFF) / 0xFFFF) * 2,
                                        0,
                                        1);
                            }
                        }
                        default -> consumer.put(e);
                    }
                }
            }
        }
    }
}
