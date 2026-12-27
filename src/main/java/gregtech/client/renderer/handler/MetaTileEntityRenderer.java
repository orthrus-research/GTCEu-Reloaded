package gregtech.client.renderer.handler;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Cuboid6;
import codechicken.lib.vec.Matrix4;
import gregtech.api.look.MachineLook;
import gregtech.api.metatileentity.IFastRenderMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.util.GTLog;
import gregtech.api.util.GTUtility;
import gregtech.client.renderer.CaptureBuffer;
import gregtech.client.renderer.CubeRendererState;
import gregtech.client.renderer.EmissiveLayer;
import gregtech.client.renderer.ICubeRenderer;
import gregtech.client.renderer.cclop.LightMapOperation;
import gregtech.client.renderer.look.MachineItemModel;
import gregtech.client.renderer.look.MachineModel;
import gregtech.client.renderer.texture.Textures;
import gregtech.client.utils.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.client.event.ModelBakeEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;

/**
 * Places the machine block's and the machine item's models, and draws through the machines' drawing what a model still
 * takes from it.
 */
@SideOnly(Side.CLIENT)
public class MetaTileEntityRenderer {

    public static final ModelResourceLocation MODEL_LOCATION =
            new ModelResourceLocation(GTUtility.gregtechId("machine"), "normal");
    /** Where the machine block's model, which draws machines from their looks, is registered. */
    public static final ModelResourceLocation BLOCK_MODEL_LOCATION =
            new ModelResourceLocation(GTUtility.gregtechId("machine"), "block");

    public static final MetaTileEntityRenderer INSTANCE = new MetaTileEntityRenderer();

    public static void preInit() {
        MinecraftForge.EVENT_BUS.register(INSTANCE);
    }

    @SubscribeEvent
    public void onModelsBake(ModelBakeEvent event) {
        GTLog.logger.info("Injected MetaTileEntity render model");
        MachineItemModel.INSTANCE.forgetFailures();
        event.getModelRegistry().putObject(MODEL_LOCATION, MachineItemModel.INSTANCE);
        event.getModelRegistry().putObject(BLOCK_MODEL_LOCATION, MachineModel.INSTANCE);
    }

    /**
     * Draws a cube renderer over the whole block, toward a side, as this renderer draws it in one game layer, into a
     * new buffer of the {@code BLOCK} format: no world, no light but what the renderer sets, every side shown. The
     * look parity check compares it with the renderer's look. Client thread.
     */
    public static BufferBuilder drawCube(
            ICubeRenderer renderer, BlockRenderLayer layer, EnumFacing front, boolean active, boolean working) {
        BufferBuilder buffer = new BufferBuilder(1024);
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
        CCRenderState renderState = CCRenderState.instance();
        renderState.reset();
        renderState.bind(buffer);
        Textures.RENDER_STATE.set(new CubeRendererState(layer, CubeRendererState.PASS_MASK, null, false));
        try {
            // A dark light stage in place of the world's light matrix: each face is written with its own light, none
            // when it sets none, so that only faces lit fully on purpose carry a lightmap.
            IVertexOperation[] pipeline = {new LightMapOperation(0, 0)};
            renderer.renderOrientedState(renderState, new Matrix4(), pipeline, Cuboid6.full, front, active, working);
        } finally {
            Textures.RENDER_STATE.remove();
        }
        buffer.finishDrawing();
        return buffer;
    }

    /**
     * Draws what a machine's model still takes from its drawing, its body where its look does not describe it and its
     * covers, as this renderer draws them in one layer, into a new buffer of the {@code BLOCK} format, in the block's
     * own coordinates and with no light but what the drawing sets: the game lights the quads as it lights the model's.
     * Any thread: the render state is the thread's own.
     *
     * @param layer    Forge's layer, or {@code null} for every layer
     * @param emissive whether the emissive layer is being meshed, when only emissive faces are drawn
     */
    public static BufferBuilder capture(
            MetaTileEntity machine, MachineLook look, @Nullable BlockRenderLayer layer, boolean emissive) {
        BufferBuilder buffer = new CaptureBuffer(1024);
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
        CCRenderState renderState = CCRenderState.instance();
        renderState.reset();
        renderState.bind(buffer);
        BlockRenderLayer partLayer = emissive ? EmissiveLayer.FALLBACK : layer;
        boolean[] sideMask = new boolean[EnumFacing.VALUES.length];
        for (EnumFacing side : EnumFacing.VALUES) {
            sideMask[side.getIndex()] = look.shows(side);
        }
        LightMapOperation dark = new LightMapOperation(0, 0);
        Textures.RENDER_STATE.set(new CubeRendererState(layer, sideMask, machine.getWorld(), true));
        try {
            if (look.capture() && (partLayer == null || (look.layerMask() >> partLayer.ordinal() & 1) != 0)) {
                machine.renderMetaTileEntity(renderState, new Matrix4(), new IVertexOperation[] {dark});
            }
            if (look.covers()) {
                for (BlockRenderLayer coverLayer :
                        partLayer == null ? BlockRenderLayer.values() : new BlockRenderLayer[] {partLayer}) {
                    machine.renderCovers(renderState, new Matrix4(), coverLayer, dark);
                }
            }
        } finally {
            Textures.RENDER_STATE.remove();
        }
        buffer.finishDrawing();
        return buffer;
    }

    /**
     * Runs a machine's drawing for its item, for the stack set as its context, into a buffer begun for quads in the
     * {@code ITEM} format: the body, and what the machine draws every frame as far through the tick as the frame is. A
     * drawing that draws this item in the middle of its own gets its render state back. Client thread.
     */
    public static void drawItem(MetaTileEntity machine, BufferBuilder buffer) {
        CCRenderState renderState = CCRenderState.instance();
        BufferBuilder outer = renderState.r;
        var outerModel = renderState.model;
        int baseColour = renderState.baseColour;
        int alphaOverride = renderState.alphaOverride;
        boolean computeLighting = renderState.computeLighting;
        renderState.reset();
        renderState.bind(buffer);
        try {
            machine.renderMetaTileEntity(renderState, new Matrix4(), new IVertexOperation[0]);
            if (machine instanceof IFastRenderMetaTileEntity fast) {
                fast.renderMetaTileEntityFast(
                        renderState, new Matrix4(), Minecraft.getMinecraft().getRenderPartialTicks());
            }
        } finally {
            renderState.reset();
            if (outer != null) renderState.bind(outer);
            renderState.model = outerModel;
            renderState.baseColour = baseColour;
            renderState.alphaOverride = alphaOverride;
            renderState.computeLighting = computeLighting;
        }
    }

    public static Pair<TextureAtlasSprite, Integer> getParticleTexture(IBlockAccess world, BlockPos pos) {
        MetaTileEntity metaTileEntity = GTUtility.getMetaTileEntity(world, pos);
        if (metaTileEntity == null) {
            return Pair.of(RenderUtil.getMissingSprite(), 0xFFFFFF);
        } else {
            return metaTileEntity.getParticleTexture();
        }
    }
}
