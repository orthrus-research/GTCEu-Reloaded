package gregtech.client.renderer.pipe;

import codechicken.lib.render.BlockRenderer;
import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.ColourMultiplier;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Cuboid6;
import codechicken.lib.vec.Matrix4;
import codechicken.lib.vec.uv.IconTransformation;
import gregtech.api.cover.Cover;
import gregtech.api.cover.CoverHolder;
import gregtech.api.look.PipeLookState;
import gregtech.api.pipenet.block.BlockPipe;
import gregtech.api.pipenet.block.IPipeType;
import gregtech.api.pipenet.block.material.TileEntityMaterialPipeBase;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.api.pipenet.tile.TileEntityPipeBase;
import gregtech.api.unification.material.Material;
import gregtech.api.unification.material.info.MaterialIconType;
import gregtech.api.util.GTLog;
import gregtech.api.util.GTUtility;
import gregtech.client.renderer.CaptureBuffer;
import gregtech.client.renderer.CubeRendererState;
import gregtech.client.renderer.EmissiveLayer;
import gregtech.client.renderer.cclop.LightMapOperation;
import gregtech.client.renderer.look.PipeItemModel;
import gregtech.client.renderer.texture.Textures;
import gregtech.client.utils.RenderUtil;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.ModelBakeEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;

/**
 * A kind of pipe's sprites and drawing: the body, frame, blocked sides and emissive faces a pipe block puts into the
 * pipe model, and its particles. The pipe model ({@code PipeModel}) draws a placed pipe from the look its block
 * describes; a pipe that describes none it draws by capturing this drawing ({@link #captureDrawing}).
 * {@code PipeItemModel} draws the item from the look the block describes.
 */
@SideOnly(Side.CLIENT)
public abstract class PipeRenderer {

    /** The covers that threw while drawn on a pipe: each is logged once. Pipes are meshed on several threads. */
    private static final Set<ResourceLocation> FAILED_COVERS = ConcurrentHashMap.newKeySet();

    private static final ThreadLocal<BufferBuilder> ONE_COVER = ThreadLocal.withInitial(() -> new CaptureBuffer(1024));

    public final ModelResourceLocation modelLocation;
    protected static final ThreadLocal<BlockRenderer.BlockFace> blockFaces =
            ThreadLocal.withInitial(BlockRenderer.BlockFace::new);
    private static final Cuboid6 FRAME_RENDER_CUBOID = new Cuboid6(0.001, 0.001, 0.001, 0.999, 0.999, 0.999);
    private static final EnumMap<EnumFacing, EnumMap<Border, EnumFacing>> FACE_BORDER_MAP =
            new EnumMap<>(EnumFacing.class);
    private static final Int2ObjectMap<IVertexOperation[]> RESTRICTOR_MAP = new Int2ObjectOpenHashMap<>();

    @SuppressWarnings("unused")
    public static void initializeRestrictor(TextureMap map) {
        addRestrictor(Textures.PIPE_BLOCKED_OVERLAY_UP, Border.TOP);
        addRestrictor(Textures.PIPE_BLOCKED_OVERLAY_DOWN, Border.BOTTOM);
        addRestrictor(Textures.PIPE_BLOCKED_OVERLAY_UD, Border.TOP, Border.BOTTOM);
        addRestrictor(Textures.PIPE_BLOCKED_OVERLAY_LEFT, Border.LEFT);
        addRestrictor(Textures.PIPE_BLOCKED_OVERLAY_UL, Border.TOP, Border.LEFT);
        addRestrictor(Textures.PIPE_BLOCKED_OVERLAY_DL, Border.BOTTOM, Border.LEFT);
        addRestrictor(Textures.PIPE_BLOCKED_OVERLAY_NR, Border.TOP, Border.BOTTOM, Border.LEFT);
        addRestrictor(Textures.PIPE_BLOCKED_OVERLAY_RIGHT, Border.RIGHT);
        addRestrictor(Textures.PIPE_BLOCKED_OVERLAY_UR, Border.TOP, Border.RIGHT);
        addRestrictor(Textures.PIPE_BLOCKED_OVERLAY_DR, Border.BOTTOM, Border.RIGHT);
        addRestrictor(Textures.PIPE_BLOCKED_OVERLAY_NL, Border.TOP, Border.BOTTOM, Border.RIGHT);
        addRestrictor(Textures.PIPE_BLOCKED_OVERLAY_LR, Border.LEFT, Border.RIGHT);
        addRestrictor(Textures.PIPE_BLOCKED_OVERLAY_ND, Border.TOP, Border.LEFT, Border.RIGHT);
        addRestrictor(Textures.PIPE_BLOCKED_OVERLAY_NU, Border.BOTTOM, Border.LEFT, Border.RIGHT);
        addRestrictor(Textures.PIPE_BLOCKED_OVERLAY, Border.TOP, Border.BOTTOM, Border.LEFT, Border.RIGHT);
    }

    static {
        FACE_BORDER_MAP.put(
                EnumFacing.DOWN, borderMap(EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.WEST, EnumFacing.EAST));
        FACE_BORDER_MAP.put(
                EnumFacing.UP, borderMap(EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.WEST, EnumFacing.EAST));
        FACE_BORDER_MAP.put(
                EnumFacing.NORTH, borderMap(EnumFacing.UP, EnumFacing.DOWN, EnumFacing.EAST, EnumFacing.WEST));
        FACE_BORDER_MAP.put(
                EnumFacing.SOUTH, borderMap(EnumFacing.UP, EnumFacing.DOWN, EnumFacing.WEST, EnumFacing.EAST));
        FACE_BORDER_MAP.put(
                EnumFacing.WEST, borderMap(EnumFacing.UP, EnumFacing.DOWN, EnumFacing.NORTH, EnumFacing.SOUTH));
        FACE_BORDER_MAP.put(
                EnumFacing.EAST, borderMap(EnumFacing.UP, EnumFacing.DOWN, EnumFacing.SOUTH, EnumFacing.NORTH));
    }

    /**
     * @param name          the kind's name
     * @param modelLocation the item model location that draws the items of this kind's pipes
     */
    public PipeRenderer(String name, ModelResourceLocation modelLocation) {
        this.modelLocation = modelLocation;
    }

    public PipeRenderer(String name, ResourceLocation modelLocation) {
        this(name, new ModelResourceLocation(modelLocation, "normal"));
    }

    public void preInit() {
        MinecraftForge.EVENT_BUS.register(this);
    }

    public ModelResourceLocation getModelLocation() {
        return modelLocation;
    }

    public abstract void registerIcons(TextureMap map);

    @SubscribeEvent
    public void onModelsBake(ModelBakeEvent event) {
        PipeItemModel.INSTANCE.forgetFailures();
        event.getModelRegistry().putObject(modelLocation, PipeItemModel.INSTANCE);
    }

    public abstract void buildRenderer(
            PipeRenderContext renderContext,
            BlockPipe<?, ?> blockPipe,
            @Nullable IPipeTile<?, ?> pipeTile,
            IPipeType<?> pipeType,
            @Nullable Material material);

    /**
     * Draws a pipe as it looks in a layer, at the block's origin and with light left to the game: its body, frame and
     * emissive faces as the tile gives them, but with the connections, blocked sides and activity given, and its
     * covers. The pipe model captures it for a pipe that describes no look, and the parity check compares it
     * with the model of one that does.
     *
     * @param connections the visual connections, as {@link IPipeTile#getVisualConnections()} gives them
     * @param active      whether the pipe is drawn active, or {@code null} for as its tile says
     * @param layer       the game layer being meshed, or {@code null} for everything the pipe draws
     * @param look        the pipe's look, for the sides the game draws
     * @return a finished buffer of quads in the {@code BLOCK} format
     */
    public BufferBuilder captureDrawing(
            IPipeTile<?, ?> pipeTile,
            int connections,
            int blocked,
            @Nullable Boolean active,
            @Nullable BlockRenderLayer layer,
            PipeLookState look) {
        return captureDrawing(pipeTile, connections, blocked, active, layer, false, look);
    }

    /**
     * As {@link #captureDrawing(IPipeTile, int, int, Boolean, BlockRenderLayer, PipeLookState)}, also while a renderer
     * meshes the emissive layer, when only emissive faces are drawn, and of the covers what falls back to their game
     * layer.
     *
     * @param layer    Forge's layer, {@code null} while the emissive layer is meshed
     * @param emissive whether the emissive layer is being meshed
     */
    public BufferBuilder captureDrawing(
            IPipeTile<?, ?> pipeTile,
            int connections,
            int blocked,
            @Nullable Boolean active,
            @Nullable BlockRenderLayer layer,
            boolean emissive,
            PipeLookState look) {
        BufferBuilder buffer = new CaptureBuffer(4096);
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
        CCRenderState renderState = CCRenderState.instance();
        renderState.reset();
        renderState.bind(buffer);
        // no light, as the model's: what a cover drew last on this thread must not light the pipe
        renderState.brightness = 0;
        IPipeType<?> pipeType = pipeTile.getPipeType();
        BlockPipe<?, ?> blockPipe = pipeTile.getPipeBlock();
        Material pipeMaterial = pipeTile instanceof TileEntityMaterialPipeBase<?, ?> materialPipe
                ? materialPipe.getPipeMaterial()
                : null;
        boolean[] sideMask = new boolean[EnumFacing.VALUES.length];
        for (EnumFacing side : EnumFacing.VALUES) {
            sideMask[side.getIndex()] = look.shows(side.getIndex());
        }
        Textures.RENDER_STATE.set(new CubeRendererState(layer, sideMask, pipeTile.getPipeWorld(), true));
        try {
            PipeRenderContext renderContext = new PipeRenderContext(connections, blocked, pipeType.getThickness());
            renderContext.color =
                    GTUtility.convertRGBtoOpaqueRGBA_CL(getPipeColor(pipeMaterial, pipeTile.getPaintingColor()));
            buildRenderer(renderContext, blockPipe, pipeTile, pipeType, pipeMaterial);
            if (active != null) renderContext.setActive(active);
            if (!emissive) {
                if (layer == null || layer == BlockRenderLayer.CUTOUT && canRenderInLayer(layer)) {
                    renderPipeBlock(renderState, renderContext);
                    renderFrame(pipeTile, renderState, connections);
                } else if (canRenderInLayer(layer)) {
                    renderOtherLayers(layer, renderState, renderContext);
                }
            }
            if (canRenderInEmissiveLayer() && (emissive || layer == null || layer == EmissiveLayer.gameLayer())) {
                renderEmissiveLayer(renderState, renderContext);
            }
            if (look.covers()) {
                LightMapOperation dark = new LightMapOperation(0, 0);
                BlockRenderLayer coverLayer = emissive ? EmissiveLayer.FALLBACK : layer;
                for (BlockRenderLayer drawn :
                        coverLayer == null ? BlockRenderLayer.values() : new BlockRenderLayer[] {coverLayer}) {
                    drawCovers(pipeTile.getCoverableImplementation(), renderState, buffer, drawn, dark);
                }
            }
        } finally {
            Textures.RENDER_STATE.remove();
        }
        buffer.finishDrawing();
        return buffer;
    }

    /**
     * Draws a pipe's covers into a buffer to capture them into the pipe's model: at the block's origin, with light left
     * to the game.
     *
     * @param layer    the game layer being meshed, or {@code null} for every layer, as for the breaking overlay
     * @param emissive whether the emissive layer is being meshed; covers draw what falls back to its game layer
     * @return a finished buffer of quads in the {@code BLOCK} format
     */
    public static BufferBuilder captureCovers(
            IPipeTile<?, ?> pipeTile, PipeLookState look, @Nullable BlockRenderLayer layer, boolean emissive) {
        BufferBuilder buffer = new CaptureBuffer(1024);
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
        CCRenderState renderState = CCRenderState.instance();
        renderState.reset();
        renderState.bind(buffer);
        BlockRenderLayer coverLayer = emissive ? EmissiveLayer.FALLBACK : layer;
        boolean[] sideMask = new boolean[EnumFacing.VALUES.length];
        for (EnumFacing side : EnumFacing.VALUES) {
            sideMask[side.getIndex()] = look.shows(side.getIndex());
        }
        LightMapOperation dark = new LightMapOperation(0, 0);
        Textures.RENDER_STATE.set(new CubeRendererState(layer, sideMask, pipeTile.getPipeWorld(), true));
        try {
            for (BlockRenderLayer drawn :
                    coverLayer == null ? BlockRenderLayer.values() : new BlockRenderLayer[] {coverLayer}) {
                drawCovers(pipeTile.getCoverableImplementation(), renderState, buffer, drawn, dark);
            }
        } finally {
            Textures.RENDER_STATE.remove();
        }
        buffer.finishDrawing();
        return buffer;
    }

    /**
     * Draws the item of a pipe that describes no item look: the pipe's body, connected north and south and unpainted.
     * The renderer is asked with no tile. It draws nothing in other game layers or in the emissive layer. The item
     * model takes the quads on every draw.
     *
     * @param buffer      a buffer being filled with quads in the {@code ITEM} format
     * @param connections the sides the item is connected on
     * @param type        the stack's pipe type
     * @param material    the stack's material, or {@code null} for a pipe that has none
     */
    public void drawItem(
            BufferBuilder buffer,
            BlockPipe<?, ?> blockPipe,
            int connections,
            IPipeType<?> type,
            @Nullable Material material) {
        CCRenderState renderState = CCRenderState.instance();
        BufferBuilder outer = renderState.r;
        var outerModel = renderState.model;
        int baseColour = renderState.baseColour;
        int alphaOverride = renderState.alphaOverride;
        boolean computeLighting = renderState.computeLighting;
        renderState.reset();
        renderState.bind(buffer);
        try {
            PipeRenderContext renderContext = new PipeRenderContext(connections, 0, type.getThickness());
            renderContext.color = GTUtility.convertRGBtoOpaqueRGBA_CL(getPipeColor(material, -1));
            buildRenderer(renderContext, blockPipe, null, type, material);
            renderPipeBlock(renderState, renderContext);
        } finally {
            renderState.reset();
            renderState.r = outer;
            renderState.model = outerModel;
            renderState.baseColour = baseColour;
            renderState.alphaOverride = alphaOverride;
            renderState.computeLighting = computeLighting;
        }
    }

    /**
     * Draws each cover of a holder in a layer, left unlit, at the block's origin. Each is drawn into a buffer of its own
     * first, so that one that throws is left out whole and takes nothing else with it.
     */
    static void drawCovers(
            CoverHolder holder,
            CCRenderState renderState,
            BufferBuilder buffer,
            BlockRenderLayer layer,
            IVertexOperation light) {
        IVertexOperation[] platePipeline = {
            light, new ColourMultiplier(GTUtility.convertRGBtoOpaqueRGBA_CL(holder.getPaintingColorForRendering()))
        };
        IVertexOperation[] coverPipeline = {light};
        BufferBuilder one = ONE_COVER.get();
        for (EnumFacing side : EnumFacing.VALUES) {
            Cover cover = holder.getCoverAtSide(side);
            if (cover == null) continue;
            one.begin(GL11.GL_QUADS, buffer.getVertexFormat());
            renderState.reset();
            renderState.bind(one);
            renderState.brightness = 0;
            boolean drawn = false;
            try {
                holder.renderCoverAtSide(cover, side, renderState, new Matrix4(), layer, platePipeline, coverPipeline);
                drawn = true;
            } catch (RuntimeException | LinkageError e) {
                ResourceLocation id = cover.getDefinition().getResourceLocation();
                if (FAILED_COVERS.add(id)) GTLog.logger.error("Could not draw the cover {} on a pipe", id, e);
            } finally {
                one.finishDrawing();
            }
            if (drawn && one.getVertexCount() > 0) {
                CaptureBuffer.append(buffer, one);
            }
        }
        renderState.bind(buffer);
    }

    /** Logs failing covers again: the models have been baked anew. */
    public static void forgetCoverFailures() {
        FAILED_COVERS.clear();
    }

    /** Draws the frame a pipe stands in. */
    private static void renderFrame(IPipeTile<?, ?> pipeTile, CCRenderState renderState, int connections) {
        Material frameMaterial = pipeTile.getFrameMaterial();
        if (frameMaterial != null) {
            ResourceLocation rl = MaterialIconType.frameGt.getBlockTexturePath(frameMaterial.getMaterialIconSet());
            TextureAtlasSprite sprite =
                    Minecraft.getMinecraft().getTextureMapBlocks().getAtlasSprite(rl.toString());
            IVertexOperation[] pipeline = new IVertexOperation[] {
                new IconTransformation(sprite),
                new ColourMultiplier(GTUtility.convertRGBtoOpaqueRGBA_CL(frameMaterial.getMaterialRGB()))
            };

            for (EnumFacing side : EnumFacing.VALUES) {
                // only render frame if it doesn't have a cover
                if ((connections & 1 << (12 + side.getIndex())) == 0) {
                    BlockRenderer.BlockFace blockFace = blockFaces.get();
                    blockFace.loadCuboidFace(FRAME_RENDER_CUBOID, side.getIndex());
                    renderState.setPipeline(blockFace, 0, blockFace.verts.length, pipeline);
                    renderState.render();
                }
            }
        }
    }

    private static int getPipeColor(Material material, int paintingColor) {
        if (paintingColor == -1) {
            return material == null ? 0xFFFFFF : material.getMaterialRGB();
        }
        return paintingColor;
    }

    public void renderPipeBlock(CCRenderState renderState, PipeRenderContext renderContext) {
        Cuboid6 cuboid6 = BlockPipe.getSideBox(null, renderContext.pipeThickness);
        if ((renderContext.connections & 63) == 0) {
            // base pipe without connections
            for (EnumFacing renderedSide : EnumFacing.VALUES) {
                renderOpenFace(renderState, renderContext, renderedSide, cuboid6);
            }
        } else {
            for (EnumFacing renderedSide : EnumFacing.VALUES) {
                // if connection is blocked
                if ((renderContext.connections & 1 << renderedSide.getIndex()) == 0) {
                    int oppositeIndex = renderedSide.getOpposite().getIndex();
                    if ((renderContext.connections & 1 << oppositeIndex) > 0
                            && (renderContext.connections & 63 & ~(1 << oppositeIndex)) == 0) {
                        // render open texture if opposite is open and no other
                        renderOpenFace(renderState, renderContext, renderedSide, cuboid6);
                    } else {
                        // else render pipe side
                        renderPipeSide(renderState, renderContext, renderedSide, cuboid6);
                    }
                } else {
                    // else render connection cuboid
                    renderPipeCube(renderState, renderContext, renderedSide);
                }
            }
        }
    }

    protected void renderPipeCube(CCRenderState renderState, PipeRenderContext renderContext, EnumFacing side) {
        Cuboid6 cuboid = BlockPipe.getSideBox(side, renderContext.pipeThickness);
        boolean doRenderBlockedOverlay = (renderContext.blockedConnections & (1 << side.getIndex())) > 0;
        // render connection cuboid
        for (EnumFacing renderedSide : EnumFacing.VALUES) {
            if (renderedSide.getAxis() != side.getAxis()) {
                // render side textures
                renderPipeSide(renderState, renderContext, renderedSide, cuboid);
                if (doRenderBlockedOverlay) {
                    // render blocked connections
                    renderFace(renderState, renderContext.blockedOverlay, renderedSide, cuboid);
                }
            }
        }
        if ((renderContext.connections & 1 << (6 + side.getIndex())) > 0) {
            // if neighbour pipe is smaller, render closed texture
            renderPipeSide(renderState, renderContext, side, cuboid);
        } else {
            if ((renderContext.connections & 1 << (12 + side.getIndex())) > 0) {
                // if face has a cover offset face by 0.001 to avoid z fighting
                cuboid = BlockPipe.getCoverSideBox(side, renderContext.pipeThickness);
            }
            renderOpenFace(renderState, renderContext, side, cuboid);
        }
    }

    protected void renderOpenFace(
            CCRenderState renderState, PipeRenderContext renderContext, EnumFacing side, Cuboid6 cuboid6) {
        for (IVertexOperation[] vertexOperations : renderContext.openFaceRenderer) {
            renderFace(renderState, vertexOperations, side, cuboid6);
        }
    }

    protected void renderPipeSide(
            CCRenderState renderState, PipeRenderContext renderContext, EnumFacing side, Cuboid6 cuboid6) {
        for (IVertexOperation[] vertexOperations : renderContext.pipeSideRenderer) {
            renderFace(renderState, vertexOperations, side, cuboid6);
        }
        int blockedConnections = renderContext.getBlockedConnections();
        int connections = renderContext.getConnections();
        if (blockedConnections != 0) {
            int borderMask = 0;
            for (Border border : Border.VALUES) {
                EnumFacing borderSide = getSideAtBorder(side, border);
                if (TileEntityPipeBase.isFaceBlocked(blockedConnections, borderSide)
                        && TileEntityPipeBase.isConnected(connections, borderSide)) {
                    // only render when the side is blocked *and* connected
                    borderMask |= border.mask;
                }
            }
            if (borderMask != 0) {
                IVertexOperation[] pipeline =
                        ArrayUtils.addAll(renderContext.getBaseVertexOperation(), RESTRICTOR_MAP.get(borderMask));
                renderFace(renderState, pipeline, side, cuboid6);
            }
        }
    }

    protected void renderFace(
            CCRenderState renderState, IVertexOperation[] pipeline, EnumFacing side, Cuboid6 cuboid6) {
        BlockRenderer.BlockFace blockFace = blockFaces.get();
        blockFace.loadCuboidFace(cuboid6, side.getIndex());
        renderState.setPipeline(blockFace, 0, blockFace.verts.length, pipeline);
        renderState.render();
    }

    /**
     * Override to render in other game layers than {@code CUTOUT}; emissive geometry goes to
     * {@link #renderEmissiveLayer}. {@link #canRenderInLayer} also need to be overridden
     */
    protected void renderOtherLayers(
            BlockRenderLayer layer, CCRenderState renderState, PipeRenderContext renderContext) {}

    /**
     * What layers can be rendered in.
     * See also {@link #renderOtherLayers}
     *
     * @param layer the current layer being rendered too
     * @return true if this should render in {@code layer}
     */
    protected boolean canRenderInLayer(BlockRenderLayer layer) {
        return layer == BlockRenderLayer.CUTOUT;
    }

    /**
     * Override to render in GTCEu's emissive layer, together with {@link #canRenderInEmissiveLayer}. Called where that
     * layer is current: while a renderer meshes it, or with the {@code CUTOUT} layer where none does.
     */
    protected void renderEmissiveLayer(CCRenderState renderState, PipeRenderContext renderContext) {}

    /**
     * @return whether this renderer draws anything in GTCEu's emissive layer; see {@link #renderEmissiveLayer}
     */
    protected boolean canRenderInEmissiveLayer() {
        return false;
    }

    public Pair<TextureAtlasSprite, Integer> getParticleTexture(IPipeTile<?, ?> pipeTile) {
        if (pipeTile == null) {
            return Pair.of(RenderUtil.getMissingSprite(), 0xFFFFFF);
        }
        IPipeType<?> pipeType = pipeTile.getPipeType();
        Material material = pipeTile instanceof TileEntityMaterialPipeBase
                ? ((TileEntityMaterialPipeBase<?, ?>) pipeTile).getPipeMaterial()
                : null;
        if (pipeType == null) {
            return Pair.of(RenderUtil.getMissingSprite(), 0xFFFFFF);
        }
        TextureAtlasSprite atlasSprite = getParticleTexture(pipeType, material);
        int pipeColor = getPipeColor(material, pipeTile.getPaintingColor());
        return Pair.of(atlasSprite, pipeColor);
    }

    public abstract TextureAtlasSprite getParticleTexture(IPipeType<?> pipeType, @Nullable Material material);

    public static class PipeRenderContext {

        protected final List<IVertexOperation[]> openFaceRenderer = new ArrayList<>();
        protected final List<IVertexOperation[]> pipeSideRenderer = new ArrayList<>();
        // Blocked overlay is used for the pipe connector cube, not the main cube
        private final IVertexOperation[] blockedOverlay;
        private final float pipeThickness;
        private int color;
        // per pipe being meshed, so renderers that share one instance across meshing threads can carry state
        private boolean active;
        private final int connections;
        private final int blockedConnections;

        public PipeRenderContext(int connections, int blockedConnections, float thickness) {
            this.connections = connections;
            this.blockedConnections = blockedConnections;
            this.pipeThickness = thickness;
            blockedOverlay = new IVertexOperation[] {new IconTransformation(Textures.PIPE_BLOCKED_OVERLAY)};
        }

        public PipeRenderContext addOpenFaceRender(IVertexOperation... vertexOperations) {
            return addOpenFaceRender(true, vertexOperations);
        }

        public PipeRenderContext addOpenFaceRender(boolean applyDefaultColor, IVertexOperation... vertexOperations) {
            IVertexOperation[] baseVertexOperation = getBaseVertexOperation();
            baseVertexOperation = ArrayUtils.addAll(baseVertexOperation, vertexOperations);
            if (applyDefaultColor) {
                baseVertexOperation = ArrayUtils.addAll(baseVertexOperation, getColorOperation());
            }
            openFaceRenderer.add(baseVertexOperation);
            return this;
        }

        public PipeRenderContext addSideRender(IVertexOperation... vertexOperations) {
            return addSideRender(true, vertexOperations);
        }

        public PipeRenderContext addSideRender(boolean applyDefaultColor, IVertexOperation... vertexOperations) {
            IVertexOperation[] baseVertexOperation = getBaseVertexOperation();
            baseVertexOperation = ArrayUtils.addAll(baseVertexOperation, vertexOperations);
            if (applyDefaultColor) {
                baseVertexOperation = ArrayUtils.addAll(baseVertexOperation, getColorOperation());
            }
            pipeSideRenderer.add(baseVertexOperation);
            return this;
        }

        public ColourMultiplier getColorOperation() {
            return new ColourMultiplier(color);
        }

        /** @return what every face of this pipe is drawn with before its own operations: nothing */
        protected IVertexOperation[] getBaseVertexOperation() {
            return new IVertexOperation[0];
        }

        /**
         * @return whether the pipe being rendered is active, for pipes that render differently while active
         */
        public boolean isActive() {
            return active;
        }

        public PipeRenderContext setActive(boolean active) {
            this.active = active;
            return this;
        }

        public int getConnections() {
            return connections;
        }

        public int getBlockedConnections() {
            return blockedConnections;
        }

        public List<IVertexOperation[]> getPipeSideRenderer() {
            return pipeSideRenderer;
        }

        public List<IVertexOperation[]> getOpenFaceRenderer() {
            return openFaceRenderer;
        }

        public float getPipeThickness() {
            return pipeThickness;
        }
    }

    private static EnumMap<Border, EnumFacing> borderMap(
            EnumFacing topSide, EnumFacing bottomSide, EnumFacing leftSide, EnumFacing rightSide) {
        EnumMap<Border, EnumFacing> sideMap = new EnumMap<>(Border.class);
        sideMap.put(Border.TOP, topSide);
        sideMap.put(Border.BOTTOM, bottomSide);
        sideMap.put(Border.LEFT, leftSide);
        sideMap.put(Border.RIGHT, rightSide);
        return sideMap;
    }

    private static void addRestrictor(TextureAtlasSprite sprite, Border... borders) {
        int mask = 0;
        for (Border border : borders) {
            mask |= border.mask;
        }
        RESTRICTOR_MAP.put(mask, new IVertexOperation[] {new IconTransformation(sprite)});
    }

    protected static EnumFacing getSideAtBorder(EnumFacing side, Border border) {
        return FACE_BORDER_MAP.get(side).get(border);
    }

    public enum Border {
        TOP,
        BOTTOM,
        LEFT,
        RIGHT;

        public static final Border[] VALUES = values();

        public final int mask;

        Border() {
            mask = 1 << this.ordinal();
        }
    }
}
