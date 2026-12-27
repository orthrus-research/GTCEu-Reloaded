package gregtech.api.metatileentity.multiblock;

import static gregtech.api.capability.GregtechDataCodes.*;

import codechicken.lib.render.CCRenderState;
import codechicken.lib.render.pipeline.ColourMultiplier;
import codechicken.lib.render.pipeline.IVertexOperation;
import codechicken.lib.vec.Matrix4;
import codechicken.lib.vec.Rotation;
import gregtech.api.GregTechAPI;
import gregtech.api.block.VariantActiveBlock;
import gregtech.api.block.hit.BlockHit;
import gregtech.api.capability.GregtechCapabilities;
import gregtech.api.capability.GregtechDataCodes;
import gregtech.api.capability.IControllable;
import gregtech.api.capability.IMultiblockController;
import gregtech.api.capability.IMultipleRecipeMaps;
import gregtech.api.capability.impl.AbstractRecipeLogic;
import gregtech.api.look.LookTurn;
import gregtech.api.look.MachineLook;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.pattern.BlockPattern;
import gregtech.api.pattern.BlockWorldState;
import gregtech.api.pattern.MultiblockShapeInfo;
import gregtech.api.pattern.PatternMatchContext;
import gregtech.api.pattern.PatternTakenError;
import gregtech.api.pattern.TraceabilityPredicate;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.api.unification.material.Material;
import gregtech.api.util.BlockInfo;
import gregtech.api.util.GTLog;
import gregtech.api.util.GTUtility;
import gregtech.api.util.RelativeDirection;
import gregtech.api.util.world.DummyWorld;
import gregtech.api.util.world.LoadedWorld;
import gregtech.client.renderer.ICubeRenderer;
import gregtech.client.renderer.handler.MultiblockPreviewRenderer;
import gregtech.client.renderer.texture.Textures;
import gregtech.client.renderer.texture.cube.SimpleOrientedCubeRenderer;
import gregtech.common.blocks.MetaBlocks;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Stack;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public abstract class MultiblockControllerBase extends MetaTileEntity implements IMultiblockController {

    @Nullable
    public BlockPattern structurePattern;

    private final Map<MultiblockAbility<Object>, AbilityInstances> multiblockAbilities = new HashMap<>();
    private final List<IMultiblockPart> multiblockParts = new ArrayList<>();
    private boolean structureFormed;
    private boolean structureSuspending;
    private int structureRevision;

    protected EnumFacing upwardsFacing = EnumFacing.NORTH;
    protected boolean isFlipped;

    /** The owned positions of the last full check, as the register holds them, and which check that was. */
    private Map<BlockPos, short[]> ownedCells;

    private BlockPattern ownedFrom;
    private int ownedRevision;

    /** Only a client has one, for a machine with a model. */
    @SideOnly(Side.CLIENT)
    private MultimeshMovingParts movingParts;

    /** On the server, for a machine with a model: what it does, and what its clients have been told of it. */
    private final MultimeshObserver observer = new MultimeshObserver();

    private final MultimeshSender sender = new MultimeshSender(getClass());
    /** Whether the machine's own tick is asking for its status, which alone follows what it does. */
    private boolean observing;

    private int sentStructure;
    /** The world's time at which the machine's tick last saw its status. */
    private long multimeshSeen;
    /** On a client, what the server has told. */
    private final MultimeshShown shown = new MultimeshShown();

    public MultiblockControllerBase(ResourceLocation metaTileEntityId) {
        super(metaTileEntityId);
    }

    @Override
    public void onPlacement(EntityLivingBase placer) {
        super.onPlacement(placer);
        reinitializeStructurePattern();
    }

    public void reinitializeStructurePattern() {
        this.structurePattern = createStructurePattern();
    }

    @Override
    public void update() {
        super.update();
        if (getWorld().isRemote) tickMovingParts();
        if (!getWorld().isRemote) {
            if (getOffsetTimer() % 20 == 0 || isFirstTick()) {
                checkStructurePattern();
            }
            // DummyWorld is the world for the JEI preview. We do not want to update the Multi in this world,
            // besides initially forming it in checkStructurePattern
            if (isStructureFormed() && !(getWorld() instanceof DummyWorld)) {
                updateFormedValid();
                sendMultimesh();
            }
        }
    }

    void sendMultimesh() {
        if (!usesMultimesh()) return;
        // a machine formed anew has been forgotten by its clients, and keeps nothing of what it showed
        if (sentStructure != structureRevision) {
            sentStructure = structureRevision;
            sender.reset();
            observer.forget();
        }
        long tick = getOffsetTimer();
        AbstractRecipeLogic logic = getRecipeLogic();
        MultimeshStatus now = observeMultimesh();
        multimeshSeen = getWorld().getTotalWorldTime();
        MultimeshStatus status = sender.status(now, logic == null ? 0 : logic.getRecipesBegun(), tick);
        if (status != null) {
            boolean another = sender.ofAnotherRecipe();
            writeCustomData(
                    GregtechDataCodes.MULTIMESH_STATUS,
                    buf -> MultimeshShown.writeStatus(buf, status, another, multimeshSeen));
        }
        boolean first = !sender.hasLooked();
        if (sender.looksAtValues(tick)) {
            Map<String, Integer> changed = sender.changed(getMultimeshValues());
            // the first time even if there are none, so that a client knows it has been told
            if (first || !changed.isEmpty()) {
                writeCustomData(GregtechDataCodes.MULTIMESH_VALUES, buf -> MultimeshShown.writeValues(buf, changed));
            }
            Map<String, FluidStack> fluids = sender.changedFluids(getMultimeshFluids());
            if (!fluids.isEmpty()) {
                writeCustomData(GregtechDataCodes.MULTIMESH_FLUIDS, buf -> MultimeshShown.writeFluids(buf, fluids));
            }
        }
    }

    private void receiveStatus(PacketBuffer buf) {
        shown.receive(buf, getWorld().getTotalWorldTime());
    }

    /** The status as of this tick, asked once a tick after the machine has done its work. */
    MultimeshStatus observeMultimesh() {
        observing = true;
        try {
            return getMultimeshStatus();
        } finally {
            observing = false;
        }
    }

    @SideOnly(Side.CLIENT)
    private void tickMovingParts() {
        if (!usesMultimesh()) {
            movingParts = null;
            return;
        }
        if (movingParts == null) movingParts = MultimeshMovingParts.of(this);
        shown.tick(getWorld().getTotalWorldTime());
        if (movingParts != null) movingParts.tick();
    }

    /** @return on a client, what draws the moving parts of this machine's model now, or {@code null} */
    @ApiStatus.Internal
    @SideOnly(Side.CLIENT)
    @Nullable
    public MultimeshMovingParts getMovingParts() {
        return movingParts != null && movingParts.moves() ? movingParts : null;
    }

    /**
     * @return the model this machine is drawn with when formed, or null for a machine drawn as its blocks. A machine
     *         with a model owns its blocks alone. The server and its clients answer alike. A server may have models
     *         turned off, see {@link #usesMultimesh()}; the answer here does not depend on it.
     */
    @Nullable
    public ResourceLocation getMultimesh() {
        return null;
    }

    /**
     * @return whether this machine has a model and its server uses models. Without, it is a machine like any other: it
     *         may share blocks, and is drawn as its blocks. A player who turned models off for themselves does not
     *         change the answer.
     */
    public final boolean usesMultimesh() {
        return getMultimesh() != null && getWorld() != null && MultimeshUse.in(getWorld());
    }

    /**
     * @return the size of a model that comes in sizes: by default how often the only repeatable aisle of the formed
     *         structure repeats, and 1 for a structure in which none does, as a model that does not grow has that size.
     *         It is 0 without a pattern, and where more than one aisle repeats. A machine with more than one repeatable
     *         aisle, or whose size is off from the repeats by some number, overrides this.
     */
    public int getMultimeshCount() {
        if (structurePattern == null) return 0;
        int found = -1;
        for (int aisle = 0; aisle < structurePattern.aisleRepetitions.length; aisle++) {
            int[] repetitions = structurePattern.aisleRepetitions[aisle];
            if (repetitions[0] == repetitions[1]) continue;
            if (found >= 0) return 0;
            found = aisle;
        }
        return found < 0 ? 1 : structurePattern.formedRepetitionCount[found];
    }

    /** @return on a client, what the server has told of this machine's state */
    public MultimeshShown getMultimeshShown() {
        return shown;
    }

    /**
     * What this machine's model shows it doing. Asked on the server, every tick, of a formed machine with a model. By
     * default a machine with a recipe logic is idle until a recipe begins, active while it advances and paused while it
     * is held up; any other is idle or active as {@link #isActive()} says. A machine its owner has suspended keeps the
     * state it was suspended in until it is formed anew: its model's parts stand by that state, while its state groups
     * show it as paused if it is not idle. A machine whose {@code isActive} does not tell overrides
     * this, with {@link #multimeshRunning}. A machine with a recipe logic that is asked at any other time answers as
     * at its last tick, once it has had one.
     */
    @NotNull
    public MultimeshStatus getMultimeshStatus() {
        AbstractRecipeLogic logic = getRecipeLogic();
        if (logic == null) {
            boolean suspended = this instanceof IControllable controllable && !controllable.isWorkingEnabled();
            return multimeshRunning(isActive(), suspended);
        }
        // between two ticks the work has not advanced, which would read as held up
        MultimeshStatus last = observer.last();
        if (!observing && last != null) return last;
        return observer.recipe(
                getOffsetTimer(),
                logic.getProgress(),
                logic.getMaxProgress(),
                logic.getRecipesBegun(),
                !logic.isWorkingEnabled(),
                logic.isAwaitingOutputs());
    }

    /**
     * @return the status of a machine that only runs or does not, kept while its owner has suspended it; the machine
     *         remembers it as what it showed last
     */
    @NotNull
    protected final MultimeshStatus multimeshRunning(boolean active, boolean suspended) {
        return observer.running(active, suspended);
    }

    /**
     * @return the values that the parts of the model follow, each 0 to 1 by its name in the model file, such as the
     *         level of a tank. Asked on the server, of a formed machine with a model, at most every 10 ticks. A name the
     *         model declares and this leaves out stands at 0. No more than 32 names are told; further ones are logged
     *         and left out.
     */
    @NotNull
    public Map<String, Float> getMultimeshValues() {
        return Collections.emptyMap();
    }

    /**
     * @return the fluid in each tank of the model, by the tank's name in the model file, at most 16 tanks. Asked on
     *         the server, of a
     *         formed machine with a model, when {@link #getMultimeshValues} is; how full a tank is goes there. A name
     *         that is left out, {@code null} or an amount of nothing is an empty tank; give every tank's name, {@code
     *         null} for an empty one, so that a client knows the name is meant. With Quadrature, water in front of a tank
     *         hides its fluid.
     */
    @NotNull
    public Map<String, FluidStack> getMultimeshFluids() {
        return Collections.emptyMap();
    }

    /**
     * Called on a client, once in each tick of the game for each point of the model, while the machine is formed and
     * loaded: a place where it may let smoke, sparks or steam appear. {@link #getMultimeshShown} tells whether it runs.
     *
     * @param name      the point's name in the model file
     * @param place     where it is in the world
     * @param direction the way it goes, of length one
     */
    public void tickMultimeshPoint(@NotNull String name, @NotNull Vec3d place, @NotNull Vec3d direction) {}

    /**
     * @return what is fitted in the model's places: the class of the component by the name of the place. The names
     *         must match the places in the model file. A place that is not in the map holds nothing. Asked at every
     *         check of the formed structure, so it answers from what stands there now: a component exchanged for
     *         another is then drawn at the next check.
     */
    @NotNull
    public Map<String, String> getMultimeshFitted() {
        return Collections.emptyMap();
    }

    /**
     * Called when the multiblock is formed and validation predicate is matched
     */
    protected abstract void updateFormedValid();

    /**
     * @return structure pattern of this multiblock
     */
    @NotNull
    protected abstract BlockPattern createStructurePattern();

    public EnumFacing getUpwardsFacing() {
        return upwardsFacing;
    }

    public void setUpwardsFacing(EnumFacing upwardsFacing) {
        if (!allowsExtendedFacing()) return;
        if (upwardsFacing == null || upwardsFacing == EnumFacing.UP || upwardsFacing == EnumFacing.DOWN) {
            GTLog.logger.error("Tried to set upwards facing to invalid facing {}! Skipping", upwardsFacing);
            return;
        }
        if (this.upwardsFacing != upwardsFacing) {
            this.upwardsFacing = upwardsFacing;
            if (getWorld() != null && !getWorld().isRemote) {
                notifyBlockUpdate();
                markDirty();
                writeCustomData(UPDATE_UPWARDS_FACING, buf -> buf.writeByte(upwardsFacing.getIndex()));
                if (structurePattern != null) {
                    structurePattern.clearCache();
                    checkStructurePattern();
                }
            }
        }
    }

    public boolean isFlipped() {
        return isFlipped;
    }

    /** <strong>Should not be called outside of structure formation logic!</strong> */
    @ApiStatus.Internal
    protected void setFlipped(boolean isFlipped) {
        if (this.isFlipped != isFlipped) {
            this.isFlipped = isFlipped;
            notifyBlockUpdate();
            markDirty();
            writeCustomData(UPDATE_FLIP, buf -> buf.writeBoolean(isFlipped));
        }
    }

    @SideOnly(Side.CLIENT)
    public abstract ICubeRenderer getBaseTexture(IMultiblockPart sourcePart);

    public boolean shouldRenderOverlay(IMultiblockPart sourcePart) {
        return true;
    }

    /**
     * Override this method to change the Controller overlay
     *
     * @return The overlay to render on the Multiblock Controller
     */
    @SideOnly(Side.CLIENT)
    @NotNull
    protected ICubeRenderer getFrontOverlay() {
        return Textures.MULTIBLOCK_WORKABLE_OVERLAY;
    }

    @SideOnly(Side.CLIENT)
    public TextureAtlasSprite getFrontDefaultTexture() {
        return getFrontOverlay().getParticleSprite();
    }

    public static TraceabilityPredicate tilePredicate(
            @NotNull BiFunction<BlockWorldState, MetaTileEntity, Boolean> predicate,
            @Nullable Supplier<BlockInfo[]> candidates) {
        return new TraceabilityPredicate(
                blockWorldState -> {
                    TileEntity tileEntity = blockWorldState.getTileEntity();
                    if (!(tileEntity instanceof IGregTechTileEntity)) return false;
                    MetaTileEntity metaTileEntity = ((IGregTechTileEntity) tileEntity).getMetaTileEntity();
                    if (predicate.apply(blockWorldState, metaTileEntity)) {
                        if (metaTileEntity instanceof IMultiblockPart) {
                            Set<IMultiblockPart> partsFound =
                                    blockWorldState.getMatchContext().getOrCreate("MultiblockParts", HashSet::new);
                            partsFound.add((IMultiblockPart) metaTileEntity);
                        }
                        return true;
                    }
                    return false;
                },
                candidates);
    }

    public static TraceabilityPredicate metaTileEntities(MetaTileEntity... metaTileEntities) {
        ResourceLocation[] ids = Arrays.stream(metaTileEntities)
                .filter(Objects::nonNull)
                .map(tile -> tile.metaTileEntityId)
                .toArray(ResourceLocation[]::new);
        return tilePredicate(
                (state, tile) -> ArrayUtils.contains(ids, tile.metaTileEntityId), getCandidates(metaTileEntities));
    }

    /** @return the preview blocks of these machines, each facing south */
    protected static Supplier<BlockInfo[]> getCandidates(MetaTileEntity... metaTileEntities) {
        return () -> Arrays.stream(metaTileEntities)
                .filter(Objects::nonNull)
                .map(tile -> {
                    // TODO
                    MetaTileEntityHolder holder = new MetaTileEntityHolder();
                    holder.setMetaTileEntity(tile);
                    holder.getMetaTileEntity().onPlacement();
                    holder.getMetaTileEntity().setFrontFacing(EnumFacing.SOUTH);
                    return new BlockInfo(tile.getBlock().getDefaultState(), holder);
                })
                .toArray(BlockInfo[]::new);
    }

    private static Supplier<BlockInfo[]> getCandidates(IBlockState... allowedStates) {
        return () -> Arrays.stream(allowedStates)
                .map(state -> new BlockInfo(state, null))
                .toArray(BlockInfo[]::new);
    }

    public static TraceabilityPredicate abilities(MultiblockAbility<?>... allowedAbilities) {
        return tilePredicate(
                (state, tile) -> {
                    if (tile instanceof IMultiblockAbilityPart<?> abilityPart) {
                        for (var ability : abilityPart.getAbilities()) {
                            if (ArrayUtils.contains(allowedAbilities, ability)) return true;
                        }
                    }
                    return false;
                },
                () -> getCandidates(Arrays.stream(allowedAbilities)
                                // an ability can have no registered part: an add-on ability, or a part registered
                                // conditionally
                                .flatMap(ability ->
                                        MultiblockAbility.REGISTRY
                                                .getOrDefault(ability, Collections.emptyList())
                                                .stream())
                                .toArray(MetaTileEntity[]::new))
                        .get());
    }

    public static TraceabilityPredicate states(IBlockState... allowedStates) {
        return new TraceabilityPredicate(
                blockWorldState -> {
                    IBlockState state = blockWorldState.getBlockState();
                    if (state.getBlock() instanceof VariantActiveBlock) {
                        blockWorldState
                                .getMatchContext()
                                .getOrCreate("VABlock", LinkedList::new)
                                .add(blockWorldState.getPos());
                    }
                    return ArrayUtils.contains(allowedStates, state);
                },
                getCandidates(allowedStates));
    }

    /**
     * Use this predicate for Frames in your Multiblock. Allows for Framed Pipes as well as normal Frame blocks.
     */
    public static TraceabilityPredicate frames(Material... frameMaterials) {
        return states(Arrays.stream(frameMaterials)
                        .map(m -> MetaBlocks.FRAMES.get(m).getBlock(m))
                        .toArray(IBlockState[]::new))
                .or(new TraceabilityPredicate(blockWorldState -> {
                    TileEntity tileEntity = blockWorldState.getTileEntity();
                    if (!(tileEntity instanceof IPipeTile)) {
                        return false;
                    }
                    IPipeTile<?, ?> pipeTile = (IPipeTile<?, ?>) tileEntity;
                    return ArrayUtils.contains(frameMaterials, pipeTile.getFrameMaterial());
                }));
    }

    public static TraceabilityPredicate blocks(Block... block) {
        return new TraceabilityPredicate(
                blockWorldState -> ArrayUtils.contains(
                        block, blockWorldState.getBlockState().getBlock()),
                getCandidates(Arrays.stream(block).map(Block::getDefaultState).toArray(IBlockState[]::new)));
    }

    public static TraceabilityPredicate air() {
        return TraceabilityPredicate.AIR;
    }

    public static TraceabilityPredicate any() {
        return TraceabilityPredicate.ANY;
    }

    public static TraceabilityPredicate heatingCoils() {
        return TraceabilityPredicate.HEATING_COILS.get();
    }

    public TraceabilityPredicate selfPredicate() {
        return metaTileEntities(this).setCenter();
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void describeLook(MachineLook.Builder look) {
        ICubeRenderer baseTexture = getBaseTexture(null);
        if (baseTexture instanceof SimpleOrientedCubeRenderer) {
            look.add(baseTexture.key(), getFrontFacing(), false, false, MachineLook.PAINT);
        } else {
            look.addWhole(baseTexture.key(), MachineLook.PAINT);
        }
        if (allowsExtendedFacing()) {
            // As the drawing turns what it draws next: about the front by the upwards facing, after a half turn
            // about Y for a controller facing down whose upwards facing is on the Z axis.
            if (frontFacing == EnumFacing.DOWN && upwardsFacing.getAxis() == EnumFacing.Axis.Z) {
                look.turn(LookTurn.about(EnumFacing.UP, 2));
            }
            int quarterTurns = upwardsFacing == EnumFacing.EAST
                    ? -1
                    : upwardsFacing == EnumFacing.SOUTH ? 2 : upwardsFacing == EnumFacing.WEST ? 1 : 0;
            look.turn(LookTurn.about(frontFacing, quarterTurns));
        }
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void renderMetaTileEntity(CCRenderState renderState, Matrix4 translation, IVertexOperation[] pipeline) {
        ICubeRenderer baseTexture = getBaseTexture(null);
        pipeline = ArrayUtils.add(
                pipeline, new ColourMultiplier(GTUtility.convertRGBtoOpaqueRGBA_CL(getPaintingColorForRendering())));
        if (baseTexture instanceof SimpleOrientedCubeRenderer) {
            baseTexture.renderOriented(renderState, translation, pipeline, getFrontFacing());
        } else {
            baseTexture.render(renderState, translation, pipeline);
        }

        if (allowsExtendedFacing()) {
            double degree = Math.PI
                    / 2
                    * (upwardsFacing == EnumFacing.EAST
                            ? -1
                            : upwardsFacing == EnumFacing.SOUTH ? 2 : upwardsFacing == EnumFacing.WEST ? 1 : 0);
            Rotation rotation =
                    new Rotation(degree, frontFacing.getXOffset(), frontFacing.getYOffset(), frontFacing.getZOffset());
            translation.translate(0.5, 0.5, 0.5);
            if (frontFacing == EnumFacing.DOWN && upwardsFacing.getAxis() == EnumFacing.Axis.Z) {
                translation.apply(new Rotation(Math.PI, 0, 1, 0));
            }
            translation.apply(rotation);
            translation.scale(1.0000f);
            translation.translate(-0.5, -0.5, -0.5);
        }
    }

    @SideOnly(Side.CLIENT)
    @Override
    public Pair<TextureAtlasSprite, Integer> getParticleTexture() {
        return Pair.of(getBaseTexture(null).getParticleSprite(), getPaintingColorForRendering());
    }

    /**
     * Override to disable Multiblock pattern from being added to Jei
     */
    public boolean shouldShowInJei() {
        return true;
    }

    /**
     * Used if MultiblockPart Abilities need to be sorted a certain way, like
     * Distillation Tower and Assembly Line.
     */
    protected Function<BlockPos, Integer> multiblockPartSorter() {
        return BlockPos::hashCode;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public void checkStructurePattern() {
        if (structurePattern == null) return;
        if (structureFormed && holdsUnloadedPart()) suspendStructure();
        PatternMatchContext context = structurePattern.checkPatternFastAt(
                getWorld(), getPos(), getFrontFacing().getOpposite(), getUpwardsFacing(), allowsFlip());
        if (context == null && structurePattern.metUnloaded()) {
            // The structure reaches into a part of the world that is not loaded, so there is no answer. Looking
            // further would load that part. A formed structure got here because something in it did change, and
            // cannot go on as it was; it is set aside, with its work kept, until the whole of it can be seen.
            if (structureFormed) suspendStructure();
            refuseTakenRecord();
            return;
        }
        if (context != null && structureFormed && !holdsThePartsOf(context)) {
            // the pattern still matches, with other parts than the ones held: let go of those and take these
            suspendStructure();
        }
        if (context != null && !structureFormed) {
            Set<IMultiblockPart> rawPartsSet = context.getOrCreate("MultiblockParts", HashSet::new);
            ArrayList<IMultiblockPart> parts = new ArrayList<>(rawPartsSet);
            for (IMultiblockPart part : parts) {
                if (part.isAttachedToMultiBlock()) {
                    if (!part.canPartShare()) {
                        forgetStructure();
                        return;
                    }
                }
            }
            if (!mayBeFormed(context)) {
                forgetStructure();
                return;
            }
            if (isStructureTaken()) return;
            this.setFlipped(context.neededFlip());
            // the sorter once per sort; ties in its key are broken by position, so the order never depends
            // on set iteration
            Function<BlockPos, Integer> sorter = multiblockPartSorter();
            parts.sort(Comparator.<IMultiblockPart, Integer>comparing(
                            it -> sorter.apply(((MetaTileEntity) it).getPos()))
                    .thenComparingLong(it -> ((MetaTileEntity) it).getPos().toLong()));
            Map<MultiblockAbility<Object>, AbilityInstances> abilities = new HashMap<>();
            for (IMultiblockPart part : parts) {
                if (part instanceof IMultiblockAbilityPart abilityPart) {
                    List<MultiblockAbility> abilityList = abilityPart.getAbilities();
                    for (MultiblockAbility ability : abilityList) {
                        if (!checkAbilityPart(ability, ((MetaTileEntity) abilityPart).getPos())) continue;

                        AbilityInstances instances = abilities.computeIfAbsent(ability, AbilityInstances::new);
                        instances.registerFrom(abilityPart);
                    }
                }
            }
            this.multiblockParts.addAll(parts);
            this.multiblockAbilities.putAll(abilities);
            this.structureRevision++;
            parts.forEach(part -> part.addToMultiBlock(this));
            this.structureFormed = true;
            writeCustomData(STRUCTURE_FORMED, buf -> buf.writeBoolean(true));
            formStructure(context);
            // a machine may refuse in formStructure and invalidate itself
            if (structureFormed) recordStructure();
            else forgetStructure();
        } else if (context == null) {
            if (structureFormed) invalidateStructure();
            forgetStructure();
        } else {
            if (!mayBeFormed(context)) {
                invalidateStructure();
                forgetStructure();
                return;
            }
            // ensure flip is ok, possibly not necessary but good to check just in case
            if (context.neededFlip() != isFlipped()) {
                setFlipped(context.neededFlip());
            }
            // a full check may have found the structure to reach further, into another machine's blocks
            if (!isOwnedCurrent() && isStructureTaken()) {
                invalidateStructure();
                return;
            }
            recordStructure();
        }
    }

    /**
     * Asks the register whether the structure that matches needs a position that another machine keeps, where either
     * of the two has a model. A taken machine loses its record, and its pattern's error says where. On a server
     * without models nothing is taken, whatever the records say of models.
     */
    private boolean isStructureTaken() {
        StructureRegister register = StructureRegister.get(getWorld());
        if (register == null) return false;
        BlockPos taken = MultimeshUse.in(getWorld())
                ? register.findTaken(getPos(), registryName(), usesMultimesh(), ownedCells())
                : null;
        structurePattern.setFormationError(taken == null ? null : new PatternTakenError(taken));
        if (taken == null) return false;
        forgetStructure();
        return true;
    }

    /** Keeps the model's name also on a server without models, which finds the machine as it was when they are back. */
    private void recordStructure() {
        StructureRegister register = StructureRegister.get(getWorld());
        if (register == null) return;
        ResourceLocation model = getMultimesh();
        Map<String, String> fitted = new HashMap<>();
        getMultimeshFitted().forEach((place, component) -> {
            if (place != null && !place.isEmpty() && component != null && !component.isEmpty()) {
                fitted.put(place, component);
            }
        });

        StructureRecord old = register.get(getPos());
        StructureRecord record = register.put(
                getPos(),
                registryName(),
                getFrontFacing(),
                getUpwardsFacing(),
                isFlipped(),
                getMultimeshCount(),
                model == null ? "" : model.toString(),
                fitted,
                ownedCells());
        // the record's own map from here on, so that the next check sees at once that nothing changed
        ownedCells = record.cells();
        if (old == record || !MultimeshUse.in(getWorld())) return;
        // a machine that has a model only now may share what it no longer can, and asks at its next check
        if (old != null && old.model().isEmpty() && model != null) structurePattern.clearCache();

        // one recorded later that shares with this one, which may only now have a model, has to look again
        for (StructureRecord later : register.laterSharing(record)) {
            if (LoadedWorld.getTile(getWorld(), later.controller()) instanceof IGregTechTileEntity tile
                    && tile.getMetaTileEntity() instanceof MultiblockControllerBase other
                    && other.structurePattern != null) {
                other.structurePattern.clearCache();
            }
        }
    }

    /**
     * Takes the machine out of the register. Where a part of what it owned is not loaded to be looked at, the record is
     * kept, and players are told of the machine again only once it forms.
     */
    private void forgetStructure() {
        StructureRegister register = StructureRegister.get(getWorld());
        if (register == null) return;
        StructureRecord record = register.get(getPos());
        if (record == null) return;
        if (StructureRegister.isAllLoaded(getWorld(), record)) register.remove(getPos());
        else register.refuse(getPos());
    }

    /**
     * Where the structure cannot be looked at as a whole, its record may still say that an earlier machine keeps one of
     * its blocks. It will not form then, and players are not to see it as if it had.
     */
    private void refuseTakenRecord() {
        StructureRegister register = StructureRegister.get(getWorld());
        if (register == null || !MultimeshUse.in(getWorld())) return;
        StructureRecord record = register.get(getPos());
        if (record == null) return;
        if (register.findTaken(getPos(), registryName(), usesMultimesh(), record.cells()) != null) {
            register.refuse(getPos());
        }
    }

    private String registryName() {
        return metaTileEntityId.toString();
    }

    private boolean isOwnedCurrent() {
        return ownedFrom == structurePattern && ownedRevision == structurePattern.getMatchRevision();
    }

    private Map<BlockPos, short[]> ownedCells() {
        if (!isOwnedCurrent()) {
            ownedCells = StructureRecord.group(structurePattern.getOwnedPositions());
            ownedFrom = structurePattern;
            ownedRevision = structurePattern.getMatchRevision();
        }
        return ownedCells;
    }

    /**
     * Checks if a multiblock ability at a given block pos should be added to the ability instances
     *
     * @return true if the ability should be added to this multiblocks ability instances
     */
    protected <T> boolean checkAbilityPart(MultiblockAbility<T> ability, BlockPos pos) {
        return true;
    }

    /**
     * Asked when the structure matches its pattern, before it forms, and again at each later check of the formed
     * machine. A machine with a condition that the pattern cannot say answers it here rather than invalidating itself
     * after it has formed, so that it is never taken for a formed one.
     *
     * @param context what the pattern matched, the parts among it
     * @return whether the machine is formed with this
     */
    protected boolean mayBeFormed(PatternMatchContext context) {
        return true;
    }

    protected void formStructure(PatternMatchContext context) {}

    /**
     * @return a number that changes whenever the structure's parts or abilities change, for caching what is built
     *         from them
     */
    public int getStructureRevision() {
        return structureRevision;
    }

    private boolean holdsUnloadedPart() {
        for (IMultiblockPart part : multiblockParts) {
            if (part instanceof MetaTileEntity machine && machine.isUnloaded()) return true;
        }
        return false;
    }

    private boolean holdsThePartsOf(PatternMatchContext context) {
        Set<IMultiblockPart> found = context.getOrCreate("MultiblockParts", HashSet::new);
        return found.size() == multiblockParts.size() && found.containsAll(multiblockParts);
    }

    /**
     * Takes the structure apart without giving up what the machine was doing: its parts are let go, and it works
     * no further, but the recipe it was running, its progress and whatever else it saves stay as they are, the way
     * they are found after the world was loaded and before the structure formed. It forms again, and goes on, once
     * the pattern is whole.
     * <p>
     * This is what happens when a part of the world the structure stands in is unloaded, where
     * {@link #invalidateStructure()} is what happens when the structure is broken. It runs
     * {@link #invalidateStructure()} with {@link #isStructureSuspending()} set, so an override that gives up
     * something the machine saves should leave it alone while that is set.
     */
    public final void suspendStructure() {
        if (!structureFormed || structureSuspending) return;
        this.structureSuspending = true;
        try {
            invalidateStructure();
        } finally {
            this.structureSuspending = false;
        }
        markDirty();
    }

    /**
     * @return whether {@link #invalidateStructure()} is running because the structure is only set aside
     *         ({@link #suspendStructure()}), not broken
     */
    public final boolean isStructureSuspending() {
        return structureSuspending;
    }

    @Override
    public void onOwnPartUnloading() {
        super.onOwnPartUnloading();
        // the parts stay behind in what is still loaded, and must not go on feeding a controller nobody saves
        suspendStructure();
    }

    public void invalidateStructure() {
        this.multiblockParts.forEach(part -> part.removeFromMultiBlock(this));
        this.multiblockAbilities.clear();
        this.multiblockParts.clear();
        this.structureRevision++;
        this.structureFormed = false;
        this.setFlipped(false);
        writeCustomData(STRUCTURE_FORMED, buf -> buf.writeBoolean(false));
    }

    @Override
    public void onRemoval() {
        super.onRemoval();
        if (getWorld().isRemote) return;
        if (structureFormed) invalidateStructure();
        StructureRegister register = StructureRegister.get(getWorld());
        if (register != null) register.remove(getPos());
    }

    public <T> List<T> getAbilities(MultiblockAbility<T> ability) {
        return Collections.unmodifiableList(multiblockAbilities
                .getOrDefault(ability, AbilityInstances.EMPTY)
                .cast());
    }

    /** Null means unclaimed or ambiguously claimed; callers must not treat it as shared ownership. */
    @Nullable
    public <T> IMultiblockPart getAbilityOwner(MultiblockAbility<T> ability, T instance) {
        return multiblockAbilities.getOrDefault(ability, AbilityInstances.EMPTY).getOwner(instance);
    }

    public List<IMultiblockPart> getMultiblockParts() {
        return Collections.unmodifiableList(multiblockParts);
    }

    @Override
    public void readFromNBT(NBTTagCompound data) {
        super.readFromNBT(data);
        if (data.hasKey("UpwardsFacing")) {
            this.upwardsFacing =
                    GTUtility.enumByOrdinal(EnumFacing.VALUES, data.getByte("UpwardsFacing"), EnumFacing.NORTH);
        }
        if (data.hasKey("IsFlipped")) {
            this.isFlipped = data.getBoolean("IsFlipped");
        }
        this.reinitializeStructurePattern();
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound data) {
        super.writeToNBT(data);
        data.setByte("UpwardsFacing", (byte) upwardsFacing.getIndex());
        data.setBoolean("IsFlipped", isFlipped);
        return data;
    }

    @Override
    public void writeInitialSyncData(PacketBuffer buf) {
        super.writeInitialSyncData(buf);
        buf.writeBoolean(structureFormed);
        buf.writeByte(upwardsFacing.getIndex());
        buf.writeBoolean(isFlipped);
        boolean modelled = structureFormed && usesMultimesh();
        buf.writeBoolean(modelled);
        if (modelled) {
            // as it is now, and not as it was last sent: the new client counts on from here
            boolean current = sentStructure == structureRevision;
            MultimeshStatus status = current ? observer.last() : null;
            if (status == null) {
                MultimeshShown.writeStatus(
                        buf, getMultimeshStatus(), false, getWorld().getTotalWorldTime());
            } else {
                MultimeshShown.writeStatus(buf, status, false, multimeshSeen);
                sender.joined(status);
            }
            boolean told = current && sender.hasLooked();
            buf.writeBoolean(told);
            if (told) {
                MultimeshShown.writeValues(buf, sender.values());
                MultimeshShown.writeFluids(buf, sender.fluids());
            }
        }
    }

    @Override
    public void receiveInitialSyncData(PacketBuffer buf) {
        super.receiveInitialSyncData(buf);
        this.structureFormed = buf.readBoolean();
        this.upwardsFacing = EnumFacing.VALUES[buf.readByte()];
        this.isFlipped = buf.readBoolean();
        shown.reset();
        if (buf.readBoolean()) {
            receiveStatus(buf);
            if (buf.readBoolean()) {
                shown.receiveValues(buf);
                shown.receiveFluids(buf);
            }
        }
    }

    @Override
    public void receiveCustomData(int dataId, PacketBuffer buf) {
        super.receiveCustomData(dataId, buf);
        if (dataId == STRUCTURE_FORMED) {
            this.structureFormed = buf.readBoolean();
            if (!structureFormed) {
                shown.reset();
                GregTechAPI.soundManager.stopTileSound(getPos());
            }
        } else if (dataId == GregtechDataCodes.MULTIMESH_STATUS) {
            receiveStatus(buf);
        } else if (dataId == GregtechDataCodes.MULTIMESH_VALUES) {
            shown.receiveValues(buf);
        } else if (dataId == GregtechDataCodes.MULTIMESH_FLUIDS) {
            shown.receiveFluids(buf);
        } else if (dataId == UPDATE_UPWARDS_FACING) {
            this.upwardsFacing = EnumFacing.VALUES[buf.readByte()];
            scheduleRenderUpdate();
        } else if (dataId == UPDATE_FLIP) {
            this.isFlipped = buf.readBoolean();
        }
    }

    @Override
    public <T> T getCapability(Capability<T> capability, EnumFacing side) {
        T result = super.getCapability(capability, side);
        if (result != null) return result;
        if (capability == GregtechCapabilities.CAPABILITY_MULTIBLOCK_CONTROLLER) {
            return GregtechCapabilities.CAPABILITY_MULTIBLOCK_CONTROLLER.cast(this);
        }
        return null;
    }

    public boolean isStructureFormed() {
        return structureFormed;
    }

    @Override
    public void setFrontFacing(EnumFacing frontFacing) {
        EnumFacing oldFrontFacing = getFrontFacing();
        super.setFrontFacing(frontFacing);

        // Set the upwards facing in a way that makes it "look like" the upwards facing wasn't changed
        if (allowsExtendedFacing()) {
            EnumFacing newUpwardsFacing =
                    RelativeDirection.simulateAxisRotation(frontFacing, oldFrontFacing, getUpwardsFacing());
            setUpwardsFacing(newUpwardsFacing);
        }

        if (getWorld() != null && !getWorld().isRemote && structurePattern != null) {
            // clear cache since the cache has no concept of pre-existing facing
            // for the controller block (or any block) in the structure
            structurePattern.clearCache();
            // recheck structure pattern immediately to avoid a slight "lag"
            // on deforming when rotating a multiblock controller
            checkStructurePattern();
        }
    }

    @Override
    public void addToolUsages(ItemStack stack, @Nullable World world, List<String> tooltip, boolean advanced) {
        if (this instanceof IMultipleRecipeMaps) {
            tooltip.add(I18n.format("gregtech.tool_action.screwdriver.toggle_mode_covers"));
        } else {
            tooltip.add(I18n.format("gregtech.tool_action.screwdriver.access_covers"));
        }
        if (allowsExtendedFacing()) {
            tooltip.add(I18n.format("gregtech.tool_action.wrench.extended_facing"));
        } else {
            tooltip.add(I18n.format("gregtech.tool_action.wrench.set_facing"));
        }
        super.addToolUsages(stack, world, tooltip, advanced);
    }

    @Override
    public boolean onRightClick(EntityPlayer playerIn, EnumHand hand, EnumFacing facing, BlockHit hitResult) {
        if (super.onRightClick(playerIn, hand, facing, hitResult)) return true;

        if (this.getWorld().isRemote
                && !this.isStructureFormed()
                && playerIn.isSneaking()
                && playerIn.getHeldItem(hand).isEmpty()) {
            MultiblockPreviewRenderer.renderMultiBlockPreview(this, 60000);
            return true;
        }
        return false;
    }

    @Override
    public boolean onWrenchClick(EntityPlayer playerIn, EnumHand hand, EnumFacing wrenchSide, BlockHit hitResult) {
        if (wrenchSide == getFrontFacing() && allowsExtendedFacing()) {
            if (!getWorld().isRemote) {
                setUpwardsFacing(playerIn.isSneaking() ? upwardsFacing.rotateYCCW() : upwardsFacing.rotateY());
            }
            return true;
        }
        return super.onWrenchClick(playerIn, hand, wrenchSide, hitResult);
    }

    @Override
    public boolean isValidFrontFacing(EnumFacing facing) {
        return allowsExtendedFacing() || super.isValidFrontFacing(facing);
    }

    // todo tooltip on multis saying if this is enabled or disabled?
    /** Whether this multi can be rotated or face upwards. */
    public boolean allowsExtendedFacing() {
        return true;
    }

    /** Set this to false only if your multiblock is set up such that it could have a wall-shared controller. */
    public boolean allowsFlip() {
        return true;
    }

    /**
     * Opt in to the client preview editor. Implementations must support independent factory clones,
     * NBT snapshots and standalone pattern matching without formation callbacks or a real world.
     * One that also names a model ({@link #getMultimesh()}) is formed in the preview world, so its formation
     * callbacks and its parts' run there; if they throw, the preview shows the blocks.
     * Subclasses inherit an implementation's answer; one that no longer meets the contract returns false.
     */
    public boolean supportsPreviewEditing() {
        return false;
    }

    public List<MultiblockShapeInfo> getMatchingShapes() {
        if (this.structurePattern == null) {
            this.reinitializeStructurePattern();
            if (this.structurePattern == null) {
                return Collections.emptyList();
            }
        }
        int[][] aisleRepetitions = this.structurePattern.aisleRepetitions;
        return repetitionDFS(new ArrayList<>(), aisleRepetitions, new Stack<>());
    }

    private List<MultiblockShapeInfo> repetitionDFS(
            List<MultiblockShapeInfo> pages, int[][] aisleRepetitions, Stack<Integer> repetitionStack) {
        if (repetitionStack.size() == aisleRepetitions.length) {
            int[] repetition = new int[repetitionStack.size()];
            for (int i = 0; i < repetitionStack.size(); i++) {
                repetition[i] = repetitionStack.get(i);
            }
            pages.add(new MultiblockShapeInfo(
                    Objects.requireNonNull(this.structurePattern).getPreview(repetition)));
        } else {
            for (int i = aisleRepetitions[repetitionStack.size()][0];
                    i <= aisleRepetitions[repetitionStack.size()][1];
                    i++) {
                repetitionStack.push(i);
                repetitionDFS(pages, aisleRepetitions, repetitionStack);
                repetitionStack.pop();
            }
        }
        return pages;
    }

    @SideOnly(Side.CLIENT)
    public String[] getDescription() {
        String key = String.format(
                "%s.multiblock.%s.description", metaTileEntityId.getNamespace(), metaTileEntityId.getPath());
        return I18n.hasKey(key) ? new String[] {I18n.format(key)} : new String[0];
    }

    @Override
    public int getDefaultPaintingColor() {
        return 0xFFFFFF;
    }

    public void explodeMultiblock(float explosionPower) {
        List<IMultiblockPart> parts = new ArrayList<>(getMultiblockParts());
        for (IMultiblockPart part : parts) {
            part.removeFromMultiBlock(this);
            ((MetaTileEntity) part).doExplosion(explosionPower);
        }
        doExplosion(explosionPower);
    }

    /**
     * @param part the part to check
     * @return if the multiblock part is terrain and weather resistant
     */
    public boolean isMultiblockPartWeatherResistant(@NotNull IMultiblockPart part) {
        return false;
    }
}
