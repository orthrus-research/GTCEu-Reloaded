package gregtech.api.pipenet.block;

import codechicken.lib.vec.Cuboid6;
import dev.orthlib.minecraft.appearance.BlockAppearance;
import gregtech.api.block.BuiltInRenderBlock;
import gregtech.api.block.IEmissiveLayerBlock;
import gregtech.api.block.hit.BlockHit;
import gregtech.api.block.hit.ByThickness;
import gregtech.api.block.hit.HitPart;
import gregtech.api.block.hit.HitShape;
import gregtech.api.block.hit.HitShapes;
import gregtech.api.config.GTConfig;
import gregtech.api.cover.Cover;
import gregtech.api.cover.CoverRayTracer;
import gregtech.api.cover.IFacadeCover;
import gregtech.api.items.toolitem.ToolClasses;
import gregtech.api.items.toolitem.ToolHelper;
import gregtech.api.look.PipeLookState;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.pipenet.IBlockAppearance;
import gregtech.api.pipenet.block.material.BlockMaterialPipe;
import gregtech.api.pipenet.tile.IPipeTile;
import gregtech.api.pipenet.tile.PipeCoverableImplementation;
import gregtech.api.pipenet.tile.TileEntityPipeBase;
import gregtech.api.unification.material.info.MaterialIconType;
import gregtech.api.util.GTUtility;
import gregtech.api.util.HitProbe;
import gregtech.api.util.world.LoadedWorld;
import gregtech.client.renderer.pipe.PipeRenderer;
import gregtech.common.blocks.BlockFrame;
import gregtech.common.blocks.MetaBlocks;
import gregtech.common.items.MetaItems;
import gregtech.integration.ctm.IFacadeWrapper;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import net.minecraft.block.Block;
import net.minecraft.block.ITileEntityProvider;
import net.minecraft.block.SoundType;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.BlockFaceShape;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.NonNullList;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.common.property.ExtendedBlockState;
import net.minecraftforge.common.property.IExtendedBlockState;
import net.minecraftforge.common.property.IUnlistedProperty;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

@SuppressWarnings("deprecation")
public abstract class BlockPipe<PipeType extends Enum<PipeType> & IPipeType<NodeDataType>, NodeDataType>
        extends BuiltInRenderBlock
        implements ITileEntityProvider, IFacadeWrapper, IBlockAppearance, BlockAppearance, IEmissiveLayerBlock {

    protected final ThreadLocal<IPipeTile<PipeType, NodeDataType>> tileEntities = new ThreadLocal<>();

    public BlockPipe() {
        super(net.minecraft.block.material.Material.IRON);
        setTranslationKey("pipe");
        setSoundType(SoundType.METAL);
        setHardness(2.0f);
        setResistance(3.0f);
        setLightOpacity(0);
        disableStats();
    }

    /**
     * The box of a pipe's middle, or of its arm towards a face, in the block's own coordinates.
     *
     * @param side the face the arm reaches to; null for the middle
     */
    public static AxisAlignedBB getSideBounds(@Nullable EnumFacing side, float thickness) {
        float min = (1.0f - thickness) / 2.0f, max = min + thickness;
        float faceMin = 0f, faceMax = 1f;

        if (side == null) return new AxisAlignedBB(min, min, min, max, max, max);
        return switch (side) {
            case WEST -> new AxisAlignedBB(faceMin, min, min, min, max, max);
            case EAST -> new AxisAlignedBB(max, min, min, faceMax, max, max);
            case NORTH -> new AxisAlignedBB(min, min, faceMin, max, max, min);
            case SOUTH -> new AxisAlignedBB(min, min, max, max, max, faceMax);
            case UP -> new AxisAlignedBB(min, max, min, max, faceMax, max);
            case DOWN -> new AxisAlignedBB(min, faceMin, min, max, min, max);
        };
    }

    /** {@link #getSideBounds} as a box to draw in or trace a click against. */
    @SideOnly(Side.CLIENT)
    public static Cuboid6 getSideBox(EnumFacing side, float thickness) {
        return new Cuboid6(getSideBounds(side, thickness));
    }

    /**
     * @return the pipe cuboid for that side but with a offset one the facing with the cover to prevent z fighting.
     */
    @SideOnly(Side.CLIENT)
    public static Cuboid6 getCoverSideBox(EnumFacing side, float thickness) {
        Cuboid6 cuboid = getSideBox(side, thickness);
        if (side != null)
            cuboid.setSide(side, side.getAxisDirection() == EnumFacing.AxisDirection.NEGATIVE ? 0.001 : 0.999);
        return cuboid;
    }

    public abstract Class<PipeType> getPipeTypeClass();

    public abstract TileEntityPipeBase<PipeType, NodeDataType> createNewTileEntity(boolean supportsTicking);

    public abstract NodeDataType createProperties(IPipeTile<PipeType, NodeDataType> pipeTile);

    public abstract NodeDataType createItemProperties(ItemStack itemStack);

    public abstract ItemStack getDropItem(IPipeTile<PipeType, NodeDataType> pipeTile);

    @NotNull
    @Override
    @SuppressWarnings({"deprecation", "unchecked"})
    public ItemStack getItem(@NotNull World world, @NotNull BlockPos pos, @NotNull IBlockState state) {
        var te = world.getTileEntity(pos);
        if (!(te instanceof IPipeTile<?, ?> pipeTile)) return ItemStack.EMPTY;
        return getDropItem((IPipeTile<PipeType, NodeDataType>) pipeTile);
    }

    protected abstract NodeDataType getFallbackType();

    // TODO this has no reason to need an ItemStack parameter
    public abstract PipeType getItemPipeType(ItemStack itemStack);

    public abstract void setTileEntityData(TileEntityPipeBase<PipeType, NodeDataType> pipeTile, ItemStack itemStack);

    @Override
    public abstract void getSubBlocks(@NotNull CreativeTabs itemIn, @NotNull NonNullList<ItemStack> items);

    /** Pipes are drawn by their model, {@code PipeModel}, from the look in their extended state. */
    @NotNull
    @Override
    @SuppressWarnings("deprecation")
    public EnumBlockRenderType getRenderType(@NotNull IBlockState state) {
        return EnumBlockRenderType.MODEL;
    }

    /** A pipe's look now, in the extended state the client meshes it from. */
    public static final IUnlistedProperty<PipeLookState> LOOK = new IUnlistedProperty<>() {

        @Override
        public String getName() {
            return "look";
        }

        @Override
        public boolean isValid(PipeLookState value) {
            return true;
        }

        @Override
        public Class<PipeLookState> getType() {
            return PipeLookState.class;
        }

        @Override
        public String valueToString(PipeLookState value) {
            return value.toString();
        }
    };

    /** A pipe has no state of its own but its look, which the extended state carries and the actual state does not. */
    @NotNull
    @Override
    protected BlockStateContainer createBlockState() {
        return new ExtendedBlockState(this, new IProperty[0], new IUnlistedProperty[] {LOOK});
    }

    /**
     * Adds the pipe's look, made from its tile now, as its drawing read the tile: the client meshes the pipe from it,
     * on the meshing thread.
     */
    @NotNull
    @Override
    @SideOnly(Side.CLIENT)
    public IBlockState getExtendedState(
            @NotNull IBlockState state, @NotNull IBlockAccess world, @NotNull BlockPos pos) {
        IPipeTile<PipeType, NodeDataType> pipeTile = getPipeTileEntity(world, pos);
        if (!(state instanceof IExtendedBlockState extended) || pipeTile == null || pipeTile.getPipeType() == null) {
            return state;
        }
        PipeLookState.Look look = new PipeLookState.Look();
        describeLook(pipeTile, look);
        int shown = 0;
        for (EnumFacing side : EnumFacing.VALUES) {
            if (state.shouldSideBeRendered(world, pos, side)) shown |= 1 << side.getIndex();
        }
        gregtech.api.unification.material.Material frame = pipeTile.getFrameMaterial();
        String frameSprite = frame == null
                ? null
                : MaterialIconType.frameGt
                        .getBlockTexturePath(frame.getMaterialIconSet())
                        .toString();
        return extended.withProperty(
                LOOK,
                look.build(
                        pipeTile.getVisualConnections(),
                        pipeTile.getBlockedConnections(),
                        frameSprite,
                        frame == null ? 0xFFFFFF : frame.getMaterialRGB(),
                        shown,
                        pipeTile.getCoverableImplementation().hasAnyCover(),
                        pipeTile));
    }

    /**
     * Says what the pipe's kind draws: its look key, its colours and whether it is active, as its renderer chose them
     * from the tile. A pipe that says nothing draws only its frame and covers.
     * <p>
     * As for {@link #describeItemLook}, it counts only when declared at or below every class that overrides
     * {@link #getPipeRenderer}. A pipe that has a renderer and no such declaration is drawn by the renderer each time it
     * is meshed, as {@link gregtech.client.renderer.pipe.PipeRenderer#captureDrawing} captures it. That holds for a
     * subclass of a laser or optical pipe that returns a renderer of its own.
     */
    @SideOnly(Side.CLIENT)
    protected void describeLook(
            @NotNull IPipeTile<PipeType, NodeDataType> pipeTile, PipeLookState.@NotNull Look look) {}

    /**
     * Says what the pipe's item draws: its look key and its colours, as for a pipe connected north and south and not
     * painted, blocked, active, framed or covered. It is asked on every draw, so it may read the stack's tag or the
     * clock; the geometry is made once for each key and colour and reused. A pipe that names no key draws nothing.
     * <p>
     * It counts only when declared at or below every class that overrides {@link #getPipeRenderer}: a subclass with
     * its own renderer does not get its parent's look. The item of a pipe block that does not describe it is drawn by
     * the block's renderer on every draw, and draws the missing model where the block has none. That holds for a
     * subclass of a laser or optical pipe that returns a renderer of its own.
     *
     * @param stack    the pipe's stack; for a pattern, the stack it stands for
     * @param type     the stack's pipe type
     * @param material the stack's material, or {@code null} for a pipe that has none
     */
    @SideOnly(Side.CLIENT)
    protected void describeItemLook(
            @NotNull ItemStack stack,
            @NotNull PipeType type,
            @Nullable gregtech.api.unification.material.Material material,
            PipeLookState.@NotNull Look look) {}

    /**
     * The renderer of the pipe's kind. A pipe that returns one and does not describe its placed look or its item
     * ({@link #describeLook}, {@link #describeItemLook}) is drawn there by the renderer. The renderer's model is the
     * item's: the block registers its item model at {@code PipeRenderer.getModelLocation()}.
     *
     * @return the renderer, or {@code null} for a pipe that has none
     */
    @SideOnly(Side.CLIENT)
    public @Nullable PipeRenderer getPipeRenderer() {
        return null;
    }

    /**
     * Has the pipe describe its item, where its class does.
     *
     * @return whether the class describes its item; {@code false} leaves the look as it was
     */
    @SideOnly(Side.CLIENT)
    public final boolean describeOwnItemLook(@NotNull ItemStack stack, PipeLookState.@NotNull Look look) {
        if (!LookDescription.ITEM.get(getClass())) return false;
        PipeType type = getItemPipeType(stack);
        if (type != null) {
            describeItemLook(
                    stack,
                    type,
                    this instanceof BlockMaterialPipe<?, ?> pipe ? pipe.getItemMaterial(stack) : null,
                    look);
        }
        return true;
    }

    /**
     * @return whether the pipe's class describes its placed look: it declares {@link #describeLook} at or below every
     *         class that overrides {@code getPipeRenderer}. One that does not and has a renderer is drawn by it.
     */
    @SideOnly(Side.CLIENT)
    public final boolean describesOwnLook() {
        return LookDescription.PLACED.get(getClass());
    }

    /**
     * Which pipe classes describe their items and their placed looks; a class of its own so that a server never loads
     * it.
     */
    @SideOnly(Side.CLIENT)
    static final class LookDescription extends ClassValue<Boolean> {

        static final LookDescription ITEM = new LookDescription(
                "describeItemLook",
                ItemStack.class,
                null,
                gregtech.api.unification.material.Material.class,
                PipeLookState.Look.class);
        static final LookDescription PLACED =
                new LookDescription("describeLook", IPipeTile.class, PipeLookState.Look.class);

        private final String name;
        /** The method's parameter types; {@code null} for one that a class names with its own type. */
        private final Class<?>[] parameters;

        private LookDescription(String name, Class<?>... parameters) {
            this.name = name;
            this.parameters = parameters;
        }

        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                boolean ownRenderer = false;
                for (Class<?> at = type; at != BlockPipe.class; at = at.getSuperclass()) {
                    boolean renderer = false;
                    for (Method method : at.getDeclaredMethods()) {
                        if (method.isSynthetic() || Modifier.isStatic(method.getModifiers())) continue;
                        if (describes(method)) return !ownRenderer;
                        renderer |= method.getName().equals("getPipeRenderer") && method.getParameterCount() == 0;
                    }
                    ownRenderer |= renderer;
                }
                return false;
            } catch (LinkageError | TypeNotPresentException e) {
                // an addon's signature may name a class that is not there
                return false;
            }
        }

        private boolean describes(Method method) {
            if (!method.getName().equals(name) || Modifier.isPrivate(method.getModifiers())) return false;
            Class<?>[] taken = method.getParameterTypes();
            if (taken.length != parameters.length) return false;
            for (int i = 0; i < taken.length; i++) {
                if (parameters[i] != null && taken[i] != parameters[i]) return false;
            }
            return true;
        }
    }

    /** The colour of a pipe's faces: its paint, or, as a material pipe's paint stands by default, its material's. */
    protected static int pipeColour(@Nullable gregtech.api.unification.material.Material material, int paint) {
        if (paint == -1) return material == null ? 0xFFFFFF : material.getMaterialRGB();
        return paint;
    }

    @Override
    public void breakBlock(@NotNull World worldIn, @NotNull BlockPos pos, @NotNull IBlockState state) {
        IPipeTile<PipeType, NodeDataType> pipeTile = getPipeTileEntity(worldIn, pos);
        if (pipeTile != null) {
            pipeTile.getCoverableImplementation().dropAllCovers();
            tileEntities.set(pipeTile);
        }
        // the pipe leaves its graph when its tile is removed
        super.breakBlock(worldIn, pos, state);
    }

    @Override
    public void onBlockAdded(World worldIn, @NotNull BlockPos pos, @NotNull IBlockState state) {
        worldIn.scheduleUpdate(pos, this, 1);
    }

    @Override
    public void updateTick(
            @NotNull World worldIn, @NotNull BlockPos pos, @NotNull IBlockState state, @NotNull Random rand) {
        // a pipe enters its graph a tick after it is placed, by when it has been told what it is made of
        if (getPipeTileEntity(worldIn, pos) instanceof TileEntityPipeBase<?, ?> pipe) pipe.graphNode();
    }

    @Override
    public void onBlockPlacedBy(
            @NotNull World worldIn,
            @NotNull BlockPos pos,
            @NotNull IBlockState state,
            @NotNull EntityLivingBase placer,
            @NotNull ItemStack stack) {
        IPipeTile<PipeType, NodeDataType> pipeTile = getPipeTileEntity(worldIn, pos);
        if (pipeTile != null) {
            setTileEntityData((TileEntityPipeBase<PipeType, NodeDataType>) pipeTile, stack);

            // Color pipes/cables on place if holding spray can in off-hand
            if (placer instanceof EntityPlayer) {
                ItemStack offhand = placer.getHeldItemOffhand();
                for (int i = 0; i < EnumDyeColor.values().length; i++) {
                    if (offhand.isItemEqual(MetaItems.SPRAY_CAN_DYES[i].getStackForm())) {
                        MetaItems.SPRAY_CAN_DYES[i]
                                .getBehaviours()
                                .get(0)
                                .onItemUse(
                                        (EntityPlayer) placer, worldIn, pos, EnumHand.OFF_HAND, EnumFacing.UP, 0, 0, 0);
                        break;
                    }
                }
            }
        }
    }

    @Override
    public void neighborChanged(
            @NotNull IBlockState state,
            @NotNull World worldIn,
            @NotNull BlockPos pos,
            @NotNull Block blockIn,
            @NotNull BlockPos fromPos) {
        if (worldIn.isRemote) return;
        IPipeTile<PipeType, NodeDataType> pipeTile = getPipeTileEntity(worldIn, pos);
        if (pipeTile != null) {
            pipeTile.getCoverableImplementation().updateInputRedstoneSignals();
            EnumFacing facing = GTUtility.getFacingToNeighbor(pos, fromPos);
            if (facing == null) return;
            pipeTile.onNeighborChanged(facing);
            if (!GTConfig.get().gt6StylePipesCables()) {
                boolean open = pipeTile.isConnected(facing);
                boolean canConnect = pipeTile.getCoverableImplementation().getCoverAtSide(facing) != null
                        || canConnect(pipeTile, facing);
                if (!open && canConnect && state.getBlock() != blockIn) pipeTile.setConnection(facing, true, false);
                if (open && !canConnect) pipeTile.setConnection(facing, false, false);
            }
        }
    }

    @Override
    public void onNeighborChange(@NotNull IBlockAccess world, @NotNull BlockPos pos, @NotNull BlockPos neighbor) {
        IPipeTile<PipeType, NodeDataType> pipeTile = getPipeTileEntity(world, pos);
        if (pipeTile != null) {
            EnumFacing facing = GTUtility.getFacingToNeighbor(pos, neighbor);
            if (facing != null) {
                pipeTile.onNeighborChanged(facing);
            }
        }
    }

    @Override
    public boolean canConnectRedstone(
            @NotNull IBlockState state, @NotNull IBlockAccess world, @NotNull BlockPos pos, @Nullable EnumFacing side) {
        IPipeTile<PipeType, NodeDataType> pipeTile = getPipeTileEntity(world, pos);
        return pipeTile != null && pipeTile.getCoverableImplementation().canConnectRedstone(side);
    }

    @Override
    public boolean shouldCheckWeakPower(
            @NotNull IBlockState state, @NotNull IBlockAccess world, @NotNull BlockPos pos, @NotNull EnumFacing side) {
        // The check in World::getRedstonePower in the vanilla code base is reversed. Setting this to false will
        // actually cause getWeakPower to be called, rather than prevent it.
        return false;
    }

    @Override
    public int getWeakPower(
            @NotNull IBlockState blockState,
            @NotNull IBlockAccess blockAccess,
            @NotNull BlockPos pos,
            @NotNull EnumFacing side) {
        IPipeTile<PipeType, NodeDataType> pipeTile = getPipeTileEntity(blockAccess, pos);
        return pipeTile == null ? 0 : pipeTile.getCoverableImplementation().getOutputRedstoneSignal(side.getOpposite());
    }

    @Nullable
    @Override
    public TileEntity createNewTileEntity(@NotNull World worldIn, int meta) {
        return createNewTileEntity(false);
    }

    @NotNull
    @Override
    public ItemStack getPickBlock(
            @NotNull IBlockState state,
            @NotNull RayTraceResult target,
            @NotNull World world,
            @NotNull BlockPos pos,
            @NotNull EntityPlayer player) {
        IPipeTile<PipeType, NodeDataType> pipeTile = getPipeTileEntity(world, pos);
        if (pipeTile == null) {
            return ItemStack.EMPTY;
        }
        if (BlockHit.of(target) instanceof BlockHit hit && hit.part() instanceof HitPart.Cover coverPart) {
            Cover cover = pipeTile.getCoverableImplementation().getCoverAtSide(coverPart.side());
            return cover == null ? ItemStack.EMPTY : cover.getPickItem();
        }
        return getDropItem(pipeTile);
    }

    @Override
    public boolean onBlockActivated(
            @NotNull World worldIn,
            @NotNull BlockPos pos,
            @NotNull IBlockState state,
            @NotNull EntityPlayer playerIn,
            @NotNull EnumHand hand,
            @NotNull EnumFacing facing,
            float hitX,
            float hitY,
            float hitZ) {
        IPipeTile<PipeType, NodeDataType> pipeTile = getPipeTileEntity(worldIn, pos);
        BlockHit rayTraceResult = traceClick(playerIn, pos, worldIn, "use");

        if (rayTraceResult == null || pipeTile == null) {
            return false;
        }
        return onPipeActivated(worldIn, state, pos, playerIn, hand, facing, rayTraceResult, pipeTile);
    }

    public boolean onPipeActivated(
            World world,
            IBlockState state,
            BlockPos pos,
            EntityPlayer entityPlayer,
            EnumHand hand,
            EnumFacing side,
            BlockHit hit,
            IPipeTile<PipeType, NodeDataType> pipeTile) {
        ItemStack itemStack = entityPlayer.getHeldItem(hand);

        if (pipeTile.getFrameMaterial() == null
                && pipeTile instanceof TileEntityPipeBase
                && pipeTile.getPipeType().getThickness() < 1) {
            BlockFrame frameBlock = BlockFrame.getFrameBlockFromItem(itemStack);
            if (frameBlock != null) {
                ((TileEntityPipeBase<PipeType, NodeDataType>) pipeTile)
                        .setFrameMaterial(frameBlock.getGtMaterial(itemStack));
                SoundType type = frameBlock.getSoundType(itemStack);
                world.playSound(
                        entityPlayer,
                        pos,
                        type.getPlaceSound(),
                        SoundCategory.BLOCKS,
                        (type.getVolume() + 1.0F) / 2.0F,
                        type.getPitch() * 0.8F);
                if (!entityPlayer.capabilities.isCreativeMode) {
                    itemStack.shrink(1);
                }
                return true;
            }
        }

        if (itemStack.getItem() instanceof ItemBlockPipe) {
            IBlockState blockStateAtSide = world.getBlockState(pos.offset(side));
            if (blockStateAtSide.getBlock() instanceof BlockFrame) {
                ItemBlockPipe<?, ?> itemBlockPipe = (ItemBlockPipe<?, ?>) itemStack.getItem();
                if (itemBlockPipe.blockPipe.getItemPipeType(itemStack) == getItemPipeType(itemStack)) {
                    BlockFrame frameBlock = (BlockFrame) blockStateAtSide.getBlock();
                    boolean wasPlaced = frameBlock.replaceWithFramedPipe(
                            world, pos.offset(side), blockStateAtSide, entityPlayer, itemStack, side);
                    if (wasPlaced) {
                        pipeTile.setConnection(side, true, false);
                    }
                    return wasPlaced;
                }
            }
        }

        EnumFacing coverSide = CoverRayTracer.traceCoverSide(hit);
        if (coverSide == null) {
            return activateFrame(world, state, pos, entityPlayer, hand, hit, pipeTile);
        }

        if (!(hit.part() instanceof HitPart.Cover)) {
            switch (onPipeToolUsed(world, pos, itemStack, coverSide, pipeTile, entityPlayer, hand)) {
                case SUCCESS -> {
                    return true;
                }
                case FAIL -> {
                    return false;
                }
            }
        }

        Cover cover = pipeTile.getCoverableImplementation().getCoverAtSide(coverSide);
        if (cover == null) {
            return activateFrame(world, state, pos, entityPlayer, hand, hit, pipeTile);
        }

        if (itemStack.getItem().getToolClasses(itemStack).contains(ToolClasses.SOFT_MALLET)) {
            if (cover.onSoftMalletClick(entityPlayer, hand, hit) == EnumActionResult.SUCCESS) {
                ToolHelper.damageItem(itemStack, entityPlayer);
                ToolHelper.playToolSound(itemStack, entityPlayer);
                return true;
            }
        }

        if ((itemStack.isEmpty() && entityPlayer.isSneaking())
                || itemStack.getItem().getToolClasses(itemStack).contains(ToolClasses.SCREWDRIVER)) {
            if (cover.onScrewdriverClick(entityPlayer, hand, hit) == EnumActionResult.SUCCESS) {
                if (!itemStack.isEmpty()) {
                    ToolHelper.damageItem(itemStack, entityPlayer);
                    ToolHelper.playToolSound(itemStack, entityPlayer);
                }
                return true;
            }
        }

        if (itemStack.getItem().getToolClasses(itemStack).contains(ToolClasses.CROWBAR)) {
            if (!world.isRemote) {
                pipeTile.getCoverableImplementation().removeCover(coverSide);
                ToolHelper.damageItem(itemStack, entityPlayer);
                ToolHelper.playToolSound(itemStack, entityPlayer);
                return true;
            }
        }

        EnumActionResult result = cover.onRightClick(entityPlayer, hand, hit);
        if (result == EnumActionResult.PASS) {
            if (activateFrame(world, state, pos, entityPlayer, hand, hit, pipeTile)) {
                return true;
            }
            return entityPlayer.isSneaking()
                    && entityPlayer.getHeldItemMainhand().isEmpty()
                    && cover.onScrewdriverClick(entityPlayer, hand, hit) != EnumActionResult.PASS;
        }
        return true;
    }

    private boolean activateFrame(
            World world,
            IBlockState state,
            BlockPos pos,
            EntityPlayer entityPlayer,
            EnumHand hand,
            BlockHit hit,
            IPipeTile<PipeType, NodeDataType> pipeTile) {
        if (pipeTile.getFrameMaterial() != null
                && !(entityPlayer.getHeldItem(hand).getItem() instanceof ItemBlockPipe)) {
            BlockFrame blockFrame = MetaBlocks.FRAMES.get(pipeTile.getFrameMaterial());
            return blockFrame.onBlockActivated(
                    world,
                    pos,
                    state,
                    entityPlayer,
                    hand,
                    hit.face(),
                    (float) hit.point().x,
                    (float) hit.point().y,
                    (float) hit.point().z);
        }
        return false;
    }

    /**
     * @return 1 if successfully used tool, 0 if failed to use tool,
     *         -1 if ItemStack failed the capability check (no action done, continue checks).
     */
    public EnumActionResult onPipeToolUsed(
            World world,
            BlockPos pos,
            ItemStack stack,
            EnumFacing coverSide,
            IPipeTile<PipeType, NodeDataType> pipeTile,
            EntityPlayer entityPlayer,
            EnumHand hand) {
        if (isPipeTool(stack)) {
            if (!entityPlayer.world.isRemote) {
                if (entityPlayer.isSneaking() && pipeTile.canHaveBlockedFaces()) {
                    boolean isBlocked = pipeTile.isFaceBlocked(coverSide);
                    pipeTile.setFaceBlocked(coverSide, !isBlocked);
                    ToolHelper.playToolSound(stack, entityPlayer);
                } else {
                    boolean isOpen = pipeTile.isConnected(coverSide);
                    pipeTile.setConnection(coverSide, !isOpen, false);
                    if (isOpen != pipeTile.isConnected(coverSide)) {
                        ToolHelper.playToolSound(stack, entityPlayer);
                    }
                }
                ToolHelper.damageItem(stack, entityPlayer);
                return EnumActionResult.SUCCESS;
            }
            entityPlayer.swingArm(hand);
            return EnumActionResult.SUCCESS;
        }
        return EnumActionResult.PASS;
    }

    protected boolean isPipeTool(@NotNull ItemStack stack) {
        return ToolHelper.isTool(stack, ToolClasses.WRENCH);
    }

    @Override
    public void onBlockClicked(@NotNull World worldIn, @NotNull BlockPos pos, @NotNull EntityPlayer playerIn) {
        IPipeTile<PipeType, NodeDataType> pipeTile = getPipeTileEntity(worldIn, pos);
        BlockHit rayTraceResult = traceClick(playerIn, pos, worldIn, "attack");
        if (pipeTile == null || rayTraceResult == null) {
            return;
        }
        EnumFacing coverSide = CoverRayTracer.traceCoverSide(rayTraceResult);
        Cover cover =
                coverSide == null ? null : pipeTile.getCoverableImplementation().getCoverAtSide(coverSide);

        if (cover != null) {
            cover.onLeftClick(playerIn, rayTraceResult);
        }
    }

    @Override
    public void onEntityCollision(World worldIn, BlockPos pos, IBlockState state, Entity entityIn) {
        IPipeTile<PipeType, NodeDataType> pipeTile = getPipeTileEntity(worldIn, pos);
        if (pipeTile != null && pipeTile.getFrameMaterial() != null) {
            // make pipe with frame climbable
            BlockFrame blockFrame = MetaBlocks.FRAMES.get(pipeTile.getFrameMaterial());
            blockFrame.onEntityCollision(worldIn, pos, state, entityIn);
        }
    }

    @SuppressWarnings("unchecked")
    @Override
    public void harvestBlock(
            @NotNull World worldIn,
            @NotNull EntityPlayer player,
            @NotNull BlockPos pos,
            @NotNull IBlockState state,
            @Nullable TileEntity te,
            @NotNull ItemStack stack) {
        tileEntities.set(te == null ? tileEntities.get() : (IPipeTile<PipeType, NodeDataType>) te);
        super.harvestBlock(worldIn, player, pos, state, te, stack);
        tileEntities.remove();
    }

    @Override
    public void getDrops(
            @NotNull NonNullList<ItemStack> drops,
            @NotNull IBlockAccess world,
            @NotNull BlockPos pos,
            @NotNull IBlockState state,
            int fortune) {
        // breakBlock parks the removed tile for harvestBlock; a break without a harvest (explosion, another
        // mod's breaker) leaves it behind, so use it only for this position and clear it once read
        IPipeTile<PipeType, NodeDataType> pipeTile = tileEntities.get();
        tileEntities.remove();
        if (pipeTile == null || !pos.equals(pipeTile.getPipePos())) pipeTile = getPipeTileEntity(world, pos);
        if (pipeTile == null) return;
        if (pipeTile.getFrameMaterial() != null) {
            BlockFrame blockFrame = MetaBlocks.FRAMES.get(pipeTile.getFrameMaterial());
            drops.add(blockFrame.getItem(pipeTile.getFrameMaterial()));
        }
        drops.add(getDropItem(pipeTile));
    }

    @Override
    public void addCollisionBoxToList(
            @NotNull IBlockState state,
            @NotNull World worldIn,
            @NotNull BlockPos pos,
            @NotNull AxisAlignedBB entityBox,
            @NotNull List<AxisAlignedBB> collidingBoxes,
            @Nullable Entity entityIn,
            boolean isActualState) {
        // This iterator causes some heap memory overhead
        IPipeTile<PipeType, NodeDataType> pipeTile = getPipeTileEntity(worldIn, pos);
        if (pipeTile != null && pipeTile.getFrameMaterial() != null) {
            AxisAlignedBB box = BlockFrame.COLLISION_BOX.offset(pos);
            if (box.intersects(entityBox)) {
                collidingBoxes.add(box);
            }
            return;
        }
        HitShapes.addCollisionBoxes(getShapes(worldIn, pos, entityIn), pos, entityBox, collidingBoxes);
    }

    @Nullable
    @Override
    public RayTraceResult collisionRayTrace(
            @NotNull IBlockState blockState,
            World worldIn,
            @NotNull BlockPos pos,
            @NotNull Vec3d start,
            @NotNull Vec3d end) {
        if (!HitProbe.ON) return trace(worldIn, pos, start, end);
        long nanos = System.nanoTime(), bytes = HitProbe.bytes();
        RayTraceResult result = trace(worldIn, pos, start, end);
        HitProbe.traced(worldIn.isRemote, HitProbe.LOOK_PIPE, nanos, bytes);
        return result;
    }

    private @Nullable RayTraceResult trace(World worldIn, BlockPos pos, Vec3d start, Vec3d end) {
        if (worldIn.isRemote) {
            return getClientCollisionRayTrace(worldIn, pos, start, end);
        }
        return HitShapes.trace(getShapes(worldIn, pos, null), pos, start, end);
    }

    /** The client's trace, with the shapes the client's own player sees: the crosshair's. */
    @SideOnly(Side.CLIENT)
    public @Nullable RayTraceResult getClientCollisionRayTrace(
            World worldIn, @NotNull BlockPos pos, @NotNull Vec3d start, @NotNull Vec3d end) {
        return HitShapes.trace(getShapes(worldIn, pos, Minecraft.getMinecraft().player), pos, start, end);
    }

    /**
     * What {@code player}'s click on the pipe at {@code pos} hits, on either side: the shapes that player sees, along
     * the player's crosshair. The block's own trace on a server has no player, so it would not see the shapes a held
     * tool shows; a click is traced here instead.
     */
    public @Nullable BlockHit traceClick(EntityPlayer player, BlockPos pos, World world) {
        return HitShapes.aimed(getShapes(world, pos, player), pos, player);
    }

    private @Nullable BlockHit traceClick(EntityPlayer player, BlockPos pos, World world, String action) {
        if (!HitProbe.ON) return traceClick(player, pos, world);
        long nanos = System.nanoTime(), bytes = HitProbe.bytes();
        BlockHit hit = traceClick(player, pos, world);
        HitProbe.traced(world.isRemote, HitProbe.CLICK_PIPE, nanos, bytes);
        HitProbe.clicked(world.isRemote, action, pos, hit);
        return hit;
    }

    @NotNull
    @Override
    public BlockFaceShape getBlockFaceShape(
            @NotNull IBlockAccess worldIn,
            @NotNull IBlockState state,
            @NotNull BlockPos pos,
            @NotNull EnumFacing face) {
        IPipeTile<PipeType, NodeDataType> pipeTile = getPipeTileEntity(worldIn, pos);
        if (pipeTile != null && pipeTile.getCoverableImplementation().getCoverAtSide(face) != null) {
            return BlockFaceShape.SOLID;
        }
        return BlockFaceShape.UNDEFINED;
    }

    @Override
    public boolean recolorBlock(
            @NotNull World world, @NotNull BlockPos pos, @NotNull EnumFacing side, @NotNull EnumDyeColor color) {
        IPipeTile<PipeType, NodeDataType> tileEntityPipe = getPipeTileEntity(world, pos);
        if (tileEntityPipe != null
                && tileEntityPipe.getPipeType() != null
                && tileEntityPipe.getPipeType().isPaintable()
                && tileEntityPipe.getPaintingColor() != color.colorValue) {
            tileEntityPipe.setPaintingColor(color.colorValue);
            return true;
        }
        return false;
    }

    protected boolean isThisPipeBlock(Block block) {
        return block != null && block.getClass().isAssignableFrom(getClass());
    }

    /**
     * Just returns proper pipe tile entity
     */
    public IPipeTile<PipeType, NodeDataType> getPipeTileEntity(IBlockAccess world, BlockPos selfPos) {
        TileEntity tileEntityAtPos = world.getTileEntity(selfPos);
        return getPipeTileEntity(tileEntityAtPos);
    }

    @Nullable
    public IPipeTile<PipeType, NodeDataType> getPipeTileEntity(TileEntity tileEntityAtPos) {
        if (tileEntityAtPos instanceof IPipeTile
                && isThisPipeBlock(((IPipeTile<PipeType, NodeDataType>) tileEntityAtPos).getPipeBlock())) {
            return (IPipeTile<PipeType, NodeDataType>) tileEntityAtPos;
        }
        return null;
    }

    public boolean canConnect(IPipeTile<PipeType, NodeDataType> selfTile, EnumFacing facing) {
        // what stands in a part of the world that is not loaded is unknown, so the face stays as it is
        if (!LoadedWorld.isLoaded(selfTile.getPipeWorld(), selfTile.getPipePos().offset(facing))) {
            return selfTile.isConnected(facing);
        }
        if (selfTile.getPipeWorld()
                        .getBlockState(selfTile.getPipePos().offset(facing))
                        .getBlock()
                == Blocks.AIR) return false;
        Cover cover = selfTile.getCoverableImplementation().getCoverAtSide(facing);
        if (cover != null && !cover.canPipePassThrough()) {
            return false;
        }
        TileEntity other = selfTile.getNeighbor(facing);
        if (other instanceof IPipeTile<?, ?> otherPipe) {
            cover = otherPipe.getCoverableImplementation().getCoverAtSide(facing.getOpposite());
            if (cover != null && !cover.canPipePassThrough()) return false;
            return canJoinPipe(selfTile, facing, otherPipe);
        }
        return canPipeConnectToBlock(selfTile, facing, other);
    }

    /**
     * Whether two pipes that stand side by side can open the faces between them, covers aside: pipes of one family
     * by {@link #canPipesConnect}, pipes of two families if each
     * {@link IPipeTile#joinsOtherFamily(EnumFacing, IPipeTile) takes the other}.
     */
    @SuppressWarnings("unchecked")
    public boolean canJoinPipe(IPipeTile<PipeType, NodeDataType> selfTile, EnumFacing side, IPipeTile<?, ?> sideTile) {
        if (!IPipeTile.sameFamily(selfTile, sideTile)) return IPipeTile.joinAcrossFamilies(selfTile, side, sideTile);
        return canPipesConnect(selfTile, side, (IPipeTile<PipeType, NodeDataType>) sideTile);
    }

    public abstract boolean canPipesConnect(
            IPipeTile<PipeType, NodeDataType> selfTile, EnumFacing side, IPipeTile<PipeType, NodeDataType> sideTile);

    public abstract boolean canPipeConnectToBlock(
            IPipeTile<PipeType, NodeDataType> selfTile, EnumFacing side, @Nullable TileEntity tile);

    /**
     * A pipe's middle without and with the grid, then its arms in the order of the faces, for each thickness: values of
     * the thickness alone.
     */
    private static final ByThickness PIPE_SHAPES = new ByThickness(thickness -> {
        float pipe = (float) thickness;
        HitShape[] shapes = new HitShape[2 + EnumFacing.VALUES.length];
        shapes[0] = new HitShape(getSideBounds(null, pipe), new HitPart.PipeMiddle(false));
        shapes[1] = new HitShape(getSideBounds(null, pipe), new HitPart.PipeMiddle(true));
        for (EnumFacing side : EnumFacing.VALUES) {
            shapes[2 + side.getIndex()] = new HitShape(getSideBounds(side, pipe), new HitPart.PipeArm(side));
        }
        return shapes;
    });

    /**
     * A pipe's shapes, in the block's own coordinates, in their written order (see {@link HitShapes}): the whole block
     * while the entity holds what shows the pipe's grid, then the pipe's middle, its arms in the order of the faces,
     * the plates of its covers and what {@link #addPipeShapes} adds. A framed pipe is the whole block; an entity
     * collides with the frame's box instead. An entity collides with every shape, and a click is traced against them.
     */
    private List<HitShape> getShapes(IBlockAccess world, BlockPos pos, @Nullable Entity entityIn) {
        IPipeTile<PipeType, NodeDataType> pipeTile = getPipeTileEntity(world, pos);
        if (pipeTile == null) {
            return Collections.emptyList();
        }
        if (pipeTile.getFrameMaterial() != null) {
            return Collections.singletonList(MetaTileEntity.FULL_CUBE);
        }
        PipeType pipeType = pipeTile.getPipeType();
        if (pipeType == null) {
            return Collections.emptyList();
        }
        int actualConnections = pipeTile.getVisualConnections();
        float thickness = pipeType.getThickness();
        List<HitShape> result = new ArrayList<>();

        // the whole block while the pipe's placement grid shows
        boolean usingGrid = hasPipeCollisionChangingItem(world, pos, entityIn);
        if (usingGrid) {
            result.add(MetaTileEntity.FULL_CUBE);
        }
        // the middle is always there, so that an entity standing on the pipe does not fall through it when the
        // grid shows
        HitShape[] pipeShapes = PIPE_SHAPES.get(thickness);
        result.add(pipeShapes[usingGrid ? 1 : 0]);
        for (EnumFacing side : EnumFacing.VALUES) {
            if ((actualConnections & 1 << side.getIndex()) > 0) {
                result.add(pipeShapes[2 + side.getIndex()]);
            }
        }
        pipeTile.getCoverableImplementation().addCoverShapes(result);
        addPipeShapes(pipeTile, result);
        return result;
    }

    /**
     * Append pipe-specific shapes, in the block's own coordinates: an entity collides with them and a click is traced
     * against them. Framed pipes use their frame without invoking this hook. The list belongs to this query.
     */
    protected void addPipeShapes(IPipeTile<PipeType, NodeDataType> pipeTile, List<HitShape> shapes) {}

    public boolean hasPipeCollisionChangingItem(IBlockAccess world, BlockPos pos, Entity entity) {
        if (entity instanceof EntityPlayer) {
            return hasPipeCollisionChangingItem(world, pos, ((EntityPlayer) entity).getHeldItem(EnumHand.MAIN_HAND))
                    || hasPipeCollisionChangingItem(world, pos, ((EntityPlayer) entity).getHeldItem(EnumHand.OFF_HAND))
                    || entity.isSneaking() && isHoldingPipe((EntityPlayer) entity);
        }
        return false;
    }

    public abstract boolean isHoldingPipe(EntityPlayer player);

    public boolean hasPipeCollisionChangingItem(IBlockAccess world, BlockPos pos, ItemStack stack) {
        if (isPipeTool(stack)) return true;

        IPipeTile<PipeType, NodeDataType> pipeTile = getPipeTileEntity(world, pos);
        if (pipeTile == null) return false;

        PipeCoverableImplementation coverable = pipeTile.getCoverableImplementation();
        final boolean hasAnyCover = coverable.hasAnyCover();

        if (hasAnyCover && ToolHelper.isTool(stack, ToolClasses.SCREWDRIVER)) return true;
        final boolean acceptsCovers = coverable.acceptsCovers();

        return GTUtility.isCoverBehaviorItem(stack, () -> hasAnyCover, coverDef -> acceptsCovers);
    }

    @Override
    public boolean canRenderInLayer(@NotNull IBlockState state, @NotNull BlockRenderLayer layer) {
        return true;
    }

    /**
     * Any pipe's covers may draw emissive overlays, and some pipes draw emissive textures of their own.
     */
    @Override
    public boolean isInEmissiveLayer(@NotNull IBlockState state) {
        return true;
    }

    @NotNull
    @Override
    public IBlockState getFacade(
            @NotNull IBlockAccess world, @NotNull BlockPos pos, @Nullable EnumFacing side, @NotNull BlockPos otherPos) {
        return getFacade(world, pos, side);
    }

    @NotNull
    @Override
    public IBlockState getFacade(@NotNull IBlockAccess world, @NotNull BlockPos pos, EnumFacing side) {
        IPipeTile<?, ?> pipeTileEntity = getPipeTileEntity(world, pos);
        if (pipeTileEntity != null && side != null) {
            Cover cover = pipeTileEntity.getCoverableImplementation().getCoverAtSide(side);
            if (cover instanceof IFacadeCover) {
                return ((IFacadeCover) cover).getVisualState();
            }
        }
        return world.getBlockState(pos);
    }

    @NotNull
    @Override
    public IBlockState getVisualState(@NotNull IBlockAccess world, @NotNull BlockPos pos, @NotNull EnumFacing side) {
        return getFacade(world, pos, side);
    }

    /** The facade's state on a side with a facade, for connected textures; any thread, so only from what is published. */
    @NotNull
    @Override
    public IBlockState appearance(
            @NotNull IBlockAccess world,
            @NotNull BlockPos pos,
            @NotNull IBlockState state,
            @NotNull EnumFacing face,
            @Nullable BlockPos queryPos,
            @Nullable IBlockState queryState) {
        return world.getTileEntity(pos) instanceof TileEntityPipeBase<?, ?> tile
                ? tile.getShownFaces().on(face, state)
                : state;
    }

    @Override
    public boolean supportsVisualConnections() {
        return true;
    }
}
