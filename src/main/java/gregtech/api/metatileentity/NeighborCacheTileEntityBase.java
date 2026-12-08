package gregtech.api.metatileentity;

import gregtech.api.metatileentity.interfaces.INeighborCache;
import gregtech.api.util.TaskScheduler;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.event.ForgeEventFactory;
import org.jetbrains.annotations.MustBeInvokedByOverriders;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public abstract class NeighborCacheTileEntityBase extends SyncedTileEntityBase implements INeighborCache {

    private static final WeakReference<TileEntity> NULL = new WeakReference<>(null);
    private static final WeakReference<TileEntity> INVALID = new WeakReference<>(null);

    private final List<WeakReference<TileEntity>> neighbors =
            Arrays.asList(INVALID, INVALID, INVALID, INVALID, INVALID, INVALID);
    private boolean neighborsInvalidated = false;

    /** The order in which the world tells the blocks around one that changed. */
    private static final EnumFacing[] TOLD_IN_ORDER = {
        EnumFacing.WEST, EnumFacing.EAST, EnumFacing.DOWN, EnumFacing.UP, EnumFacing.NORTH, EnumFacing.SOUTH
    };

    /** The faces whose neighbour was not told that this block changed, because it was not loaded; a bit a face. */
    private int untoldFaces;
    /** Those of {@link #untoldFaces} where whatever observes this block is owed the word as well. */
    private int untoldObservers;
    /** Whether the telling of {@link #untoldFaces} is already set for the world's next tick. */
    private boolean tellingUntold;
    /** Set from when this tile's own part of the world unloads until the tile loads again. */
    private boolean ownPartUnloading;

    public NeighborCacheTileEntityBase() {
        invalidateNeighbors();
    }

    protected void invalidateNeighbors() {
        if (!this.neighborsInvalidated) {
            for (EnumFacing value : EnumFacing.VALUES) {
                this.neighbors.set(value.getIndex(), INVALID);
            }
            this.neighborsInvalidated = true;
        }
    }

    @MustBeInvokedByOverriders
    @Override
    public void setWorld(@NotNull World worldIn) {
        super.setWorld(worldIn);
        invalidateNeighbors();
    }

    @MustBeInvokedByOverriders
    @Override
    public void setPos(@NotNull BlockPos posIn) {
        super.setPos(posIn);
        invalidateNeighbors();
    }

    @MustBeInvokedByOverriders
    @Override
    public void invalidate() {
        super.invalidate();
        invalidateNeighbors();
    }

    @MustBeInvokedByOverriders
    @Override
    public void onChunkUnload() {
        super.onChunkUnload();
        invalidateNeighbors();
    }

    @MustBeInvokedByOverriders
    @Override
    public void onLoad() {
        super.onLoad();
        // a chunk the game kept after unloading it brings back the tiles it had
        this.ownPartUnloading = false;
    }

    @Override
    public @Nullable TileEntity getNeighbor(@NotNull EnumFacing facing) {
        if (world == null || pos == null) return null;
        // if the ref is INVALID, compute neighbor, otherwise, return TE or null
        WeakReference<TileEntity> ref = invalidRef(facing) ? computeNeighbor(facing) : getRef(facing);
        return ref.get();
    }

    private boolean invalidRef(EnumFacing facing) {
        WeakReference<TileEntity> ref = getRef(facing);
        if (ref == INVALID) return true;
        if (ref == NULL) return false;
        TileEntity te = ref.get();
        // a tile that has been collected left the world: the world holds every tile that stands in it. One that
        // left with the unloading of its part of the world is not invalidated, and is let go in
        // onNeighborLoadChanged
        return te == null || te.isInvalid();
    }

    @NotNull
    private WeakReference<TileEntity> computeNeighbor(EnumFacing facing) {
        // an unloaded neighbour is neither loaded for this nor cached as absent: look again once it loads. The tile
        // kept from before is let go, since the one that loads there is another object
        if (!world.isBlockLoaded(pos.offset(facing))) {
            this.neighbors.set(facing.getIndex(), INVALID);
            return NULL;
        }
        TileEntity te = super.getNeighbor(facing);
        // avoid making new references to null TEs
        WeakReference<TileEntity> ref = te == null ? NULL : new WeakReference<>(te);
        this.neighbors.set(facing.getIndex(), ref);
        this.neighborsInvalidated = false;
        return ref;
    }

    @NotNull
    private WeakReference<TileEntity> getRef(EnumFacing facing) {
        return this.neighbors.get(facing.getIndex());
    }

    public void onNeighborChanged(@NotNull EnumFacing facing) {
        this.neighbors.set(facing.getIndex(), INVALID);
    }

    /**
     * Told when the part of the world this tile looks into at a face has loaded or is unloading while this tile
     * stays: the cube beside this tile's own, or the column beside it in a world of whole columns. The game neither
     * invalidates the tiles of a part that unloads nor tells the blocks beside it, and the tile that loads at a
     * position later is another object, so what was kept of that face is let go here.
     * <p>
     * A part that is unloading can still be read from the world while this is called. Whoever overrides this is
     * not to look at the neighbour when {@code loaded} is false: it would find what is about to be gone.
     *
     * @param facing the face that looks into that part
     * @param loaded true once the part has loaded, false as it unloads
     */
    @MustBeInvokedByOverriders
    public void onNeighborLoadChanged(@NotNull EnumFacing facing, boolean loaded) {
        this.neighbors.set(facing.getIndex(), INVALID);
        if (loaded && (untoldFaces & 1 << facing.getIndex()) != 0 && !tellingUntold && !getWorld().isRemote) {
            // not from here: a part of the world tells of its loading from the middle of whatever loaded it
            tellingUntold = true;
            TaskScheduler.scheduleTask(getWorld(), this::tellUntold);
        }
    }

    /**
     * Told as the part of the world this tile stands in unloads: its cube, or its column in a world of whole
     * columns. The tile is saved after this, and the game tells it so itself ({@link #onChunkUnload()}) only at its
     * next update of tiles; whatever runs before that still finds a tile here, where nothing is loaded any more.
     */
    @MustBeInvokedByOverriders
    public void onOwnPartUnloading() {
        this.ownPartUnloading = true;
    }

    /** Whether this tile's own part of the world has unloaded, or is unloading, and the tile has not loaded again. */
    protected final boolean isOwnPartUnloading() {
        return this.ownPartUnloading;
    }

    /**
     * Tells the blocks around this one that it changed, as the world does, but leaves out a side that is not
     * loaded: the world answers a word to such a side by loading it, and by generating it if it never was. A side
     * that was left out is told once it loads, if this tile is still loaded then.
     *
     * @param updateObservers whether whatever observes this block is told as well
     */
    protected final void notifyLoadedNeighbors(boolean updateObservers) {
        World world = getWorld();
        BlockPos pos = getPos();
        Block block = getBlockType();
        int unloaded = world.isRemote ? 0 : unloadedFaces();
        if (unloaded == 0) {
            world.notifyNeighborsOfStateChange(pos, block, updateObservers);
            return;
        }
        EnumSet<EnumFacing> told = EnumSet.noneOf(EnumFacing.class);
        for (EnumFacing side : EnumFacing.VALUES) {
            if ((unloaded & 1 << side.getIndex()) == 0) told.add(side);
        }
        if (ForgeEventFactory.onNeighborNotify(world, pos, world.getBlockState(pos), told, updateObservers)
                .isCanceled()) return;
        untoldFaces |= unloaded;
        if (updateObservers) untoldObservers |= unloaded;
        for (EnumFacing side : TOLD_IN_ORDER) {
            if (told.contains(side)) world.neighborChanged(pos.offset(side), block, pos);
        }
        if (!updateObservers) return;
        for (EnumFacing side : TOLD_IN_ORDER) {
            if (told.contains(side)) world.observedNeighborChanged(pos.offset(side), block, pos);
        }
    }

    /** The faces at which this block has a neighbour that is not loaded; a bit a face. */
    private int unloadedFaces() {
        int unloaded = 0;
        for (EnumFacing side : EnumFacing.VALUES) {
            // only a face that looks into another cube, or another column, can have what is loaded apart from this
            if (LoadedBorders.looksOut(pos, side) && !world.isBlockLoaded(pos.offset(side))) {
                unloaded |= 1 << side.getIndex();
            }
        }
        return unloaded;
    }

    /** Tells the sides that were left out of a telling and have loaded since; run once, at the world's next tick. */
    private boolean tellUntold() {
        tellingUntold = false;
        if (isInvalid() || ownPartUnloading || getWorld().getTileEntity(getPos()) != this) {
            untoldFaces = untoldObservers = 0;
            return false;
        }
        Block block = getBlockType();
        for (EnumFacing side : TOLD_IN_ORDER) {
            int bit = 1 << side.getIndex();
            BlockPos beside = pos.offset(side);
            if ((untoldFaces & bit) == 0 || !world.isBlockLoaded(beside)) continue;
            boolean observers = (untoldObservers & bit) != 0;
            untoldFaces &= ~bit;
            untoldObservers &= ~bit;
            world.neighborChanged(beside, block, pos);
            if (observers) world.observedNeighborChanged(beside, block, pos);
        }
        return false;
    }
}
