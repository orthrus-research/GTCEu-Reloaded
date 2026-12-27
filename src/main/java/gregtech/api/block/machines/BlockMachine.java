package gregtech.api.block.machines;

import static gregtech.api.util.GTUtility.getMetaTileEntity;

import dev.orthlib.minecraft.appearance.BlockAppearance;
import gregtech.api.GregTechAPI;
import gregtech.api.block.BlockCustomParticle;
import gregtech.api.block.IEmissiveLayerBlock;
import gregtech.api.block.UnlistedIntegerProperty;
import gregtech.api.block.UnlistedStringProperty;
import gregtech.api.block.hit.BlockHit;
import gregtech.api.block.hit.HitShape;
import gregtech.api.block.hit.HitShapes;
import gregtech.api.capability.GregtechDataCodes;
import gregtech.api.cover.Cover;
import gregtech.api.cover.IFacadeCover;
import gregtech.api.items.toolitem.ToolClasses;
import gregtech.api.items.toolitem.ToolHelper;
import gregtech.api.look.MachineLook;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.metatileentity.multiblock.MultiblockControllerBase;
import gregtech.api.metatileentity.registry.MTERegistry;
import gregtech.api.pipenet.IBlockAppearance;
import gregtech.api.util.GTUtility;
import gregtech.api.util.HitProbe;
import gregtech.api.util.Mods;
import gregtech.client.renderer.handler.MetaTileEntityRenderer;
import gregtech.common.creativetab.GTCreativeTabs;
import gregtech.common.items.MetaItems;
import gregtech.integration.ctm.IFacadeWrapper;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.block.ITileEntityProvider;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.state.BlockFaceShape;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving.SpawnPlacementType;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.boss.EntityWither;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityWitherSkull;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.NonNullList;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Explosion;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.common.property.ExtendedBlockState;
import net.minecraftforge.common.property.IExtendedBlockState;
import net.minecraftforge.common.property.IUnlistedProperty;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

@SuppressWarnings("deprecation")
public class BlockMachine extends BlockCustomParticle
        implements ITileEntityProvider, IFacadeWrapper, IBlockAppearance, BlockAppearance, IEmissiveLayerBlock {

    // used for rendering purposes of non-opaque machines like chests and tanks
    public static final PropertyBool OPAQUE = PropertyBool.create("opaque");

    /** A machine's look now, in the extended state the client meshes it from. */
    public static final IUnlistedProperty<MachineLook> LOOK = new IUnlistedProperty<>() {

        @Override
        public String getName() {
            return "look";
        }

        @Override
        public boolean isValid(MachineLook value) {
            return true;
        }

        @Override
        public Class<MachineLook> getType() {
            return MachineLook.class;
        }

        @Override
        public String valueToString(MachineLook value) {
            return value.toString();
        }
    };

    // The machine's harvest tool and level, only in the state canHarvestBlock asks the held item about.
    private static final IUnlistedProperty<String> HARVEST_TOOL = new UnlistedStringProperty("harvest_tool");
    private static final IUnlistedProperty<Integer> HARVEST_LEVEL = new UnlistedIntegerProperty("harvest_level");

    public BlockMachine() {
        super(Material.IRON);
        setCreativeTab(GTCreativeTabs.TAB_GREGTECH_MACHINES);
        setSoundType(SoundType.METAL);
        setHardness(6.0f);
        setResistance(6.0f);
        setTranslationKey("unnamed");
        setDefaultState(getDefaultState().withProperty(OPAQUE, true));
    }

    /**
     * The wrench, as for most machines. A state does not say which machine it is, and the actual state stays one of
     * the block's own states so that the game finds its model; whether a player can harvest a machine is answered
     * from its tile in {@link #canHarvestBlock(IBlockAccess, BlockPos, EntityPlayer)}.
     */
    @Nullable
    @Override
    public String getHarvestTool(@NotNull IBlockState state) {
        String tool = state instanceof IExtendedBlockState extended ? extended.getValue(HARVEST_TOOL) : null;
        return tool == null ? ToolClasses.WRENCH : tool;
    }

    @Override
    public int getHarvestLevel(@NotNull IBlockState state) {
        Integer level = state instanceof IExtendedBlockState extended ? extended.getValue(HARVEST_LEVEL) : null;
        return level == null ? 1 : level;
    }

    /** Whether a player can harvest the machine here, by its own harvest tool and level, as Forge would decide. */
    @Override
    public boolean canHarvestBlock(@NotNull IBlockAccess world, @NotNull BlockPos pos, @NotNull EntityPlayer player) {
        MetaTileEntity metaTileEntity = getMetaTileEntity(world, pos);
        if (metaTileEntity == null) return super.canHarvestBlock(world, pos, player);
        IBlockState state = world.getBlockState(pos);
        if (state.getMaterial().isToolNotRequired()) return true;
        ItemStack stack = player.getHeldItemMainhand();
        String tool = metaTileEntity.getHarvestTool();
        // the held item is asked with the machine's own tool in the state, not the wrench most machines take
        if (state instanceof IExtendedBlockState extended) {
            state = extended.withProperty(HARVEST_TOOL, tool)
                    .withProperty(HARVEST_LEVEL, metaTileEntity.getHarvestLevel());
        }
        if (stack.isEmpty() || tool == null) return player.canHarvestBlock(state);
        int toolLevel = stack.getItem().getHarvestLevel(stack, tool, player, state);
        if (toolLevel < 0) return player.canHarvestBlock(state);
        return toolLevel >= metaTileEntity.getHarvestLevel();
    }

    @Override
    public boolean causesSuffocation(IBlockState state) {
        return state.getValue(OPAQUE);
    }

    /**
     * Adds the machine's look, made from its state now, as its drawing read that state: the client meshes the machine
     * from it, on the meshing thread.
     */
    @NotNull
    @Override
    @SideOnly(Side.CLIENT)
    public IBlockState getExtendedState(
            @NotNull IBlockState state, @NotNull IBlockAccess world, @NotNull BlockPos pos) {
        MetaTileEntity metaTileEntity = getMetaTileEntity(world, pos);
        if (!(state instanceof IExtendedBlockState extended) || metaTileEntity == null || !metaTileEntity.isValid()) {
            return state;
        }
        MachineLook.Builder look = new MachineLook.Builder()
                .at(world, pos)
                .colour(MachineLook.PAINT, metaTileEntity.getPaintingColorForRendering());
        metaTileEntity.describeOwnLook(look);
        int shown = 0;
        for (EnumFacing side : EnumFacing.VALUES) {
            if (state.shouldSideBeRendered(world, pos, side)) shown |= 1 << side.getIndex();
        }
        int layers = 0;
        if (look.capturesBody()) {
            for (BlockRenderLayer layer : BlockRenderLayer.values()) {
                if (metaTileEntity.canRenderInLayer(layer)) layers |= 1 << layer.ordinal();
            }
        }
        return extended.withProperty(LOOK, look.build(metaTileEntity, metaTileEntity.hasAnyCover(), shown, layers));
    }

    @NotNull
    @Override
    protected BlockStateContainer createBlockState() {
        return new ExtendedBlockState(
                this, new IProperty[] {OPAQUE}, new IUnlistedProperty[] {LOOK, HARVEST_TOOL, HARVEST_LEVEL});
    }

    @Override
    public float getPlayerRelativeBlockHardness(
            @NotNull IBlockState state, @NotNull EntityPlayer player, @NotNull World worldIn, @NotNull BlockPos pos) {
        // As Forge's blockStrength, with the harvest answered from the machine's tile.
        float hardness = state.getBlockHardness(worldIn, pos);
        if (hardness < 0.0F) return 0.0F;
        float speed = player.getDigSpeed(state, pos) / hardness;
        return canHarvestBlock(worldIn, pos, player) ? speed / 30F : speed / 100F;
    }

    @NotNull
    @Override
    public IBlockState getStateFromMeta(int meta) {
        return getDefaultState().withProperty(OPAQUE, meta % 2 == 0);
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        return state.getValue(OPAQUE) ? 0 : 1;
    }

    @Override
    public boolean canCreatureSpawn(
            @NotNull IBlockState state,
            @NotNull IBlockAccess world,
            @NotNull BlockPos pos,
            @NotNull SpawnPlacementType type) {
        return false;
    }

    @Override
    public float getBlockHardness(@NotNull IBlockState blockState, @NotNull World worldIn, @NotNull BlockPos pos) {
        MetaTileEntity metaTileEntity = getMetaTileEntity(worldIn, pos);
        return metaTileEntity == null ? 1.0f : metaTileEntity.getBlockHardness();
    }

    @Override
    public float getExplosionResistance(
            @NotNull World world, @NotNull BlockPos pos, @Nullable Entity exploder, @NotNull Explosion explosion) {
        MetaTileEntity metaTileEntity = getMetaTileEntity(world, pos);
        return metaTileEntity == null ? 1.0f : metaTileEntity.getBlockResistance();
    }

    /**
     * A machine's shapes, in the block's own coordinates: its own, then its cover plates. An entity collides with
     * them and a click is traced against them; see {@link HitShapes}.
     */
    private static List<HitShape> getShapes(IBlockAccess blockAccess, BlockPos pos) {
        MetaTileEntity metaTileEntity = getMetaTileEntity(blockAccess, pos);
        if (metaTileEntity == null) return Collections.emptyList();
        List<HitShape> shapes = new ArrayList<>();
        metaTileEntity.addShapes(shapes);
        metaTileEntity.addCoverShapes(shapes);
        return shapes;
    }

    @Override
    public boolean doesSideBlockRendering(
            @NotNull IBlockState state, @NotNull IBlockAccess world, @NotNull BlockPos pos, @NotNull EnumFacing face) {
        return state.isOpaqueCube() && getMetaTileEntity(world, pos) != null;
    }

    @NotNull
    @Override
    public ItemStack getPickBlock(
            @NotNull IBlockState state,
            @NotNull RayTraceResult target,
            @NotNull World world,
            @NotNull BlockPos pos,
            @NotNull EntityPlayer player) {
        MetaTileEntity metaTileEntity = getMetaTileEntity(world, pos);
        if (metaTileEntity == null) return ItemStack.EMPTY;
        BlockHit hit = BlockHit.of(target);
        return hit == null ? ItemStack.EMPTY : metaTileEntity.getPickItem(hit, player);
    }

    @NotNull
    @Override
    public ItemStack getItem(@NotNull World world, @NotNull BlockPos pos, @NotNull IBlockState state) {
        MetaTileEntity metaTileEntity = getMetaTileEntity(world, pos);
        if (metaTileEntity == null) return ItemStack.EMPTY;
        return metaTileEntity.getStackForm();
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
        HitShapes.addCollisionBoxes(getShapes(worldIn, pos), pos, entityBox, collidingBoxes);
    }

    @Nullable
    @Override
    public RayTraceResult collisionRayTrace(
            @NotNull IBlockState blockState,
            @NotNull World worldIn,
            @NotNull BlockPos pos,
            @NotNull Vec3d start,
            @NotNull Vec3d end) {
        if (!HitProbe.ON) return HitShapes.trace(getShapes(worldIn, pos), pos, start, end);
        long nanos = System.nanoTime(), bytes = HitProbe.bytes();
        RayTraceResult result = HitShapes.trace(getShapes(worldIn, pos), pos, start, end);
        HitProbe.traced(worldIn.isRemote, HitProbe.LOOK_MACHINE, nanos, bytes);
        return result;
    }

    @Override
    public boolean rotateBlock(@NotNull World world, @NotNull BlockPos pos, @NotNull EnumFacing axis) {
        MetaTileEntity metaTileEntity = getMetaTileEntity(world, pos);
        if (metaTileEntity == null) return false;
        if (metaTileEntity.hasFrontFacing() && metaTileEntity.isValidFrontFacing(axis)) {
            metaTileEntity.setFrontFacing(axis);
            return true;
        }
        return false;
    }

    @Nullable
    @Override
    public EnumFacing[] getValidRotations(@NotNull World world, @NotNull BlockPos pos) {
        MetaTileEntity metaTileEntity = getMetaTileEntity(world, pos);
        if (metaTileEntity == null || !metaTileEntity.hasFrontFacing()) return null;
        return Arrays.stream(EnumFacing.VALUES)
                .filter(metaTileEntity::isValidFrontFacing)
                .toArray(EnumFacing[]::new);
    }

    @Override
    public boolean recolorBlock(
            @NotNull World world, @NotNull BlockPos pos, @NotNull EnumFacing side, @NotNull EnumDyeColor color) {
        MetaTileEntity metaTileEntity = getMetaTileEntity(world, pos);
        if (metaTileEntity == null || metaTileEntity.getPaintingColor() == color.colorValue) return false;
        metaTileEntity.setPaintingColor(color.colorValue);
        return true;
    }

    @Override
    public void onBlockPlacedBy(
            World worldIn,
            @NotNull BlockPos pos,
            @NotNull IBlockState state,
            @NotNull EntityLivingBase placer,
            ItemStack stack) {
        if (!(worldIn.getTileEntity(pos) instanceof IGregTechTileEntity holder)) return;
        MTERegistry registry = GregTechAPI.mteManager.getRegistry(
                Objects.requireNonNull(stack.getItem().getRegistryName()).getNamespace());

        MetaTileEntity sampleMetaTileEntity = registry.getObjectById(stack.getItemDamage());
        if (sampleMetaTileEntity == null) return;

        // TODO Fix this
        if (stack.hasDisplayName() && holder instanceof MetaTileEntityHolder) {
            ((MetaTileEntityHolder) holder).setCustomName(stack.getDisplayName());
        }
        var stackTag = stack.getTagCompound();
        NBTTagCompound mteTag = null;
        if (stackTag != null && !stackTag.isEmpty()) {
            if (stackTag.hasKey(GregtechDataCodes.BLOCK_ENTITY_TAG)) {
                var blockTag = stackTag.getCompoundTag(GregtechDataCodes.BLOCK_ENTITY_TAG);
                String customName = blockTag.getString(GregtechDataCodes.CUSTOM_NAME);
                if (!customName.isEmpty() && holder instanceof MetaTileEntityHolder mteHolder)
                    mteHolder.setCustomName(customName);

                // a copy: getCompoundTag returns the stack's own tag, and a creative stack keeps its data
                mteTag = blockTag.getCompoundTag(GregtechDataCodes.TAG_KEY_MTE).copy();
                List<String> removed = new ArrayList<>();
                for (var key : mteTag.getKeySet()) {
                    var trait = sampleMetaTileEntity.getMTETrait(key);
                    if (trait == null) continue;

                    removed.add(key);
                }
                removed.forEach(mteTag::removeTag);
            }
        }
        MetaTileEntity metaTileEntity = holder.setMetaTileEntity(sampleMetaTileEntity, mteTag);
        if (mteTag == null) {
            if (stackTag != null && !stackTag.isEmpty()) metaTileEntity.initFromItemStackData(stackTag);

            if (metaTileEntity.isValidFrontFacing(EnumFacing.UP)) {
                metaTileEntity.setFrontFacing(EnumFacing.getDirectionFromEntityLiving(pos, placer));
            } else {
                metaTileEntity.setFrontFacing(placer.getHorizontalFacing().getOpposite());
            }
            if (metaTileEntity instanceof MultiblockControllerBase multi) {
                if (multi.allowsExtendedFacing()) {
                    EnumFacing frontFacing = multi.getFrontFacing();
                    if (frontFacing == EnumFacing.UP) {
                        multi.setUpwardsFacing(placer.getHorizontalFacing());
                    } else if (frontFacing == EnumFacing.DOWN) {
                        multi.setUpwardsFacing(placer.getHorizontalFacing().getOpposite());
                    }
                }
            }
        }
        if (Mods.AppliedEnergistics2.isModLoaded()) {
            if (metaTileEntity.getProxy() != null) {
                metaTileEntity.getProxy().setOwner((EntityPlayer) placer);
            }
        }

        // Color machines on place if holding spray can in off-hand
        if (placer instanceof EntityPlayer) {
            ItemStack offhand = placer.getHeldItemOffhand();
            for (int i = 0; i < EnumDyeColor.values().length; i++) {
                if (offhand.isItemEqual(MetaItems.SPRAY_CAN_DYES[i].getStackForm())) {
                    MetaItems.SPRAY_CAN_DYES[i]
                            .getBehaviours()
                            .get(0)
                            .onItemUse((EntityPlayer) placer, worldIn, pos, EnumHand.OFF_HAND, EnumFacing.UP, 0, 0, 0);
                    break;
                }
            }
        }

        metaTileEntity.onPlacement(placer);
    }

    @Override
    public void breakBlock(@NotNull World worldIn, @NotNull BlockPos pos, @NotNull IBlockState state) {
        MetaTileEntity metaTileEntity = getMetaTileEntity(worldIn, pos);
        if (metaTileEntity != null) {
            if (!metaTileEntity.keepsInventory()) {
                List<ItemStack> inventoryContents = new ArrayList<>();
                metaTileEntity.clearMachineInventory(inventoryContents);
                for (ItemStack itemStack : inventoryContents) {
                    Block.spawnAsEntity(worldIn, pos, itemStack);
                }
            }
            metaTileEntity.dropAllCovers();
            metaTileEntity.onRemoval();

            tileEntities.set(metaTileEntity);
        }
        super.breakBlock(worldIn, pos, state);
    }

    @Override
    public void getDrops(
            @NotNull NonNullList<ItemStack> drops,
            @NotNull IBlockAccess world,
            @NotNull BlockPos pos,
            @NotNull IBlockState state,
            int fortune) {
        // breakBlock parks the removed machine for harvestBlock; a break without a harvest (an explosion,
        // world.destroyBlock) leaves it behind, so use it only for this position and clear it once read
        MetaTileEntity metaTileEntity = tileEntities.get();
        tileEntities.remove();
        if (metaTileEntity == null || !pos.equals(metaTileEntity.getPos()))
            metaTileEntity = getMetaTileEntity(world, pos);
        if (metaTileEntity == null) return;
        if (!metaTileEntity.shouldDropWhenDestroyed()) return;
        ItemStack itemStack = metaTileEntity.getStackForm();
        NBTTagCompound tagCompound = new NBTTagCompound();
        metaTileEntity.writeItemStackData(tagCompound);
        // only set item tag if it's not empty, so newly created items will stack with dismantled
        if (!tagCompound.isEmpty()) itemStack.setTagCompound(tagCompound);
        // TODO Clean this up
        if (metaTileEntity.getHolder() instanceof MetaTileEntityHolder) {
            MetaTileEntityHolder holder = (MetaTileEntityHolder) metaTileEntity.getHolder();
            if (holder.hasCustomName()) {
                itemStack.setStackDisplayName(holder.getName());
            }
        }
        drops.add(itemStack);
        metaTileEntity.getDrops(drops, harvesters.get());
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
        MetaTileEntity metaTileEntity = getMetaTileEntity(worldIn, pos);
        BlockHit rayTraceResult = retrace(worldIn, playerIn, pos, "use");
        ItemStack itemStack = playerIn.getHeldItem(hand);
        if (metaTileEntity == null || rayTraceResult == null) {
            return false;
        }

        // try to click with a tool first
        Set<String> toolClasses = itemStack.getItem().getToolClasses(itemStack);
        if (!toolClasses.isEmpty() && metaTileEntity.onToolClick(playerIn, toolClasses, hand, rayTraceResult)) {
            ToolHelper.damageItem(itemStack, playerIn);
            ToolHelper.playToolSound(itemStack, playerIn);
            return true;
        }

        // then try to click with normal right hand
        return metaTileEntity.onRightClick(playerIn, hand, facing, rayTraceResult);
    }

    @Override
    public void onBlockClicked(@NotNull World worldIn, @NotNull BlockPos pos, @NotNull EntityPlayer playerIn) {
        MetaTileEntity metaTileEntity = getMetaTileEntity(worldIn, pos);
        if (metaTileEntity == null) return;
        BlockHit rayTraceResult = retrace(worldIn, playerIn, pos, "attack");
        if (rayTraceResult != null) {
            metaTileEntity.onCoverLeftClick(playerIn, rayTraceResult);
        }
    }

    /** The hit of a click of the kind {@code action} by {@code player} on the machine at {@code pos}. */
    private static @Nullable BlockHit retrace(World world, EntityPlayer player, BlockPos pos, String action) {
        if (!HitProbe.ON) return HitShapes.retrace(world, player, pos);
        long nanos = System.nanoTime(), bytes = HitProbe.bytes();
        BlockHit hit = HitShapes.retrace(world, player, pos);
        HitProbe.traced(world.isRemote, HitProbe.CLICK_MACHINE, nanos, bytes);
        HitProbe.clicked(world.isRemote, action, pos, hit);
        return hit;
    }

    @Override
    public boolean canConnectRedstone(
            @NotNull IBlockState state, @NotNull IBlockAccess world, @NotNull BlockPos pos, @Nullable EnumFacing side) {
        MetaTileEntity metaTileEntity = getMetaTileEntity(world, pos);
        return metaTileEntity != null && metaTileEntity.canConnectRedstone(side == null ? null : side.getOpposite());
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
        MetaTileEntity metaTileEntity = getMetaTileEntity(blockAccess, pos);
        return metaTileEntity == null
                ? 0
                : metaTileEntity.getOutputRedstoneSignal(side == null ? null : side.getOpposite());
    }

    @Override
    public void neighborChanged(
            @NotNull IBlockState state,
            @NotNull World worldIn,
            @NotNull BlockPos pos,
            @NotNull Block blockIn,
            @NotNull BlockPos fromPos) {
        TileEntity holder = worldIn.getTileEntity(pos);
        if (holder instanceof IGregTechTileEntity gregTechTile) {
            EnumFacing facing = GTUtility.getFacingToNeighbor(pos, fromPos);
            if (facing != null) gregTechTile.onNeighborChanged(facing);
            MetaTileEntity metaTileEntity = gregTechTile.getMetaTileEntity();
            if (metaTileEntity != null) {
                metaTileEntity.updateInputRedstoneSignals();
                metaTileEntity.onNeighborChanged();
            }
        }
    }

    @Override
    public void onNeighborChange(IBlockAccess world, @NotNull BlockPos pos, @NotNull BlockPos neighbor) {
        TileEntity holder = world.getTileEntity(pos);
        if (holder instanceof IGregTechTileEntity gregTechTile) {
            EnumFacing facing = GTUtility.getFacingToNeighbor(pos, neighbor);
            if (facing != null) gregTechTile.onNeighborChanged(facing);
        }
    }

    /**
     * Replace a retained machine without harvesting it. The caller supplies complete native machine state.
     * Covers must be removed first, since normal block removal would drop them. This is a server-thread
     * operation, not a transaction over arbitrary world callbacks.
     */
    public static boolean replaceRetainedMachine(
            MetaTileEntity source, MetaTileEntity target, NBTTagCompound machineData) {
        World world = source.getWorld();
        if (world == null || world.isRemote || !source.keepsInventory()) return false;
        BlockPos pos = source.getPos();
        if (!(world.getTileEntity(pos) instanceof MetaTileEntityHolder oldHolder)
                || oldHolder.getMetaTileEntity() != source) return false;
        for (EnumFacing side : EnumFacing.VALUES) {
            if (source.getCoverAtSide(side) != null) return false;
        }
        if (target.getRegistry().getObject(target.metaTileEntityId) != target) {
            throw new IllegalArgumentException("Replacement is not the registered machine " + target.metaTileEntityId);
        }
        if (!(world.getBlockState(pos).getBlock() instanceof BlockMachine oldBlock)) return false;
        NBTTagCompound preparedData = machineData.copy();
        String customName = oldHolder.getName();
        BlockMachine targetBlock = target.getBlock();
        MetaTileEntity previousDrop = oldBlock.tileEntities.get();
        try {
            if (oldBlock != targetBlock && !world.setBlockState(pos, targetBlock.getDefaultState(), 3)) return false;
            if (!(world.getTileEntity(pos) instanceof MetaTileEntityHolder holder)) {
                throw new IllegalStateException("Replacement block did not create a machine holder");
            }
            holder.setCustomName(customName);
            holder.setMetaTileEntity(target, preparedData);
            return true;
        } finally {
            // breakBlock caches the removed machine for harvesting; this replacement does not harvest it.
            if (previousDrop == null) oldBlock.tileEntities.remove();
            else oldBlock.tileEntities.set(previousDrop);
        }
    }

    protected final ThreadLocal<MetaTileEntity> tileEntities = new ThreadLocal<>();

    @Override
    public void harvestBlock(
            @NotNull World worldIn,
            @NotNull EntityPlayer player,
            @NotNull BlockPos pos,
            @NotNull IBlockState state,
            @Nullable TileEntity te,
            @NotNull ItemStack stack) {
        tileEntities.set(te == null ? tileEntities.get() : ((IGregTechTileEntity) te).getMetaTileEntity());
        super.harvestBlock(worldIn, player, pos, state, te, stack);
        tileEntities.remove();
    }

    @Nullable
    @Override
    public TileEntity createNewTileEntity(@Nullable World worldIn, int meta) {
        return new MetaTileEntityHolder();
    }

    @NotNull
    @Override
    @SideOnly(Side.CLIENT)
    public EnumBlockRenderType getRenderType(@NotNull IBlockState state) {
        return EnumBlockRenderType.MODEL;
    }

    @Override
    public boolean canRenderInLayer(@NotNull IBlockState state, @NotNull BlockRenderLayer layer) {
        return true;
    }

    /**
     * Any machine may draw emissive overlays, and its covers too; which it draws is the machine's, not the state's.
     */
    @Override
    public boolean isInEmissiveLayer(@NotNull IBlockState state) {
        return true;
    }

    @Override
    public boolean isOpaqueCube(IBlockState state) {
        return state.getValue(OPAQUE);
    }

    @Override
    public boolean isFullCube(IBlockState state) {
        return state.getValue(OPAQUE);
    }

    @NotNull
    @Override
    public BlockFaceShape getBlockFaceShape(
            @NotNull IBlockAccess worldIn,
            @NotNull IBlockState state,
            @NotNull BlockPos pos,
            @NotNull EnumFacing face) {
        MetaTileEntity metaTileEntity = getMetaTileEntity(worldIn, pos);
        return metaTileEntity == null ? BlockFaceShape.SOLID : metaTileEntity.getCoverFaceShape(face);
    }

    @Override
    public int getLightValue(@NotNull IBlockState state, @NotNull IBlockAccess world, @NotNull BlockPos pos) {
        // since it is called on neighbor blocks
        MetaTileEntity metaTileEntity = getMetaTileEntity(world, pos);
        return metaTileEntity == null ? 0 : metaTileEntity.getLightValue();
    }

    @Override
    public int getLightOpacity(@NotNull IBlockState state, @NotNull IBlockAccess world, @NotNull BlockPos pos) {
        // since it is called on neighbor blocks
        MetaTileEntity metaTileEntity = getMetaTileEntity(world, pos);
        return metaTileEntity == null ? 255 : metaTileEntity.getLightOpacity();
    }

    @Override
    public void getSubBlocks(@NotNull CreativeTabs tab, @NotNull NonNullList<ItemStack> items) {
        MTERegistry registry = GregTechAPI.mteManager.getRegistry(
                Objects.requireNonNull(getRegistryName()).getNamespace());

        for (MetaTileEntity metaTileEntity : registry) {
            if (metaTileEntity.isInCreativeTab(tab)) {
                metaTileEntity.getSubItems(tab, items);
            }
        }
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
        MetaTileEntity metaTileEntity = getMetaTileEntity(world, pos);
        if (metaTileEntity != null && side != null) {
            Cover cover = metaTileEntity.getCoverAtSide(side);
            if (cover instanceof IFacadeCover facadeCover) {
                return facadeCover.getVisualState();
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
        return world.getTileEntity(pos) instanceof MetaTileEntityHolder tile
                ? tile.getShownFaces().on(face, state)
                : state;
    }

    @Override
    public boolean supportsVisualConnections() {
        return true;
    }

    @Override
    @SideOnly(Side.CLIENT)
    protected Pair<TextureAtlasSprite, Integer> getParticleTexture(World world, BlockPos blockPos) {
        return MetaTileEntityRenderer.getParticleTexture(world, blockPos);
    }

    @Override
    public boolean canEntityDestroy(
            @NotNull IBlockState state, @NotNull IBlockAccess world, @NotNull BlockPos pos, @NotNull Entity entity) {
        MetaTileEntity metaTileEntity = getMetaTileEntity(world, pos);
        if (metaTileEntity == null) {
            return super.canEntityDestroy(state, world, pos, entity);
        }
        return !((entity instanceof EntityWither || entity instanceof EntityWitherSkull)
                && metaTileEntity.getWitherProof());
    }

    @SideOnly(Side.CLIENT)
    @Override
    public void randomDisplayTick(
            @NotNull IBlockState stateIn, @NotNull World worldIn, @NotNull BlockPos pos, @NotNull Random rand) {
        super.randomDisplayTick(stateIn, worldIn, pos, rand);
        MetaTileEntity metaTileEntity = getMetaTileEntity(worldIn, pos);
        if (metaTileEntity != null) metaTileEntity.randomDisplayTick();
    }

    @NotNull
    @Override
    public SoundType getSoundType(
            @NotNull IBlockState state, @NotNull World world, @NotNull BlockPos pos, @Nullable Entity entity) {
        MetaTileEntity metaTileEntity = getMetaTileEntity(world, pos);
        if (metaTileEntity == null) return getSoundType();
        return metaTileEntity.getSoundType();
    }
}
