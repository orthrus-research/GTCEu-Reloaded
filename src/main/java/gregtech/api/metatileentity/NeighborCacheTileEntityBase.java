package gregtech.api.metatileentity;

import gregtech.api.metatileentity.interfaces.INeighborCache;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.List;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.MustBeInvokedByOverriders;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public abstract class NeighborCacheTileEntityBase extends SyncedTileEntityBase implements INeighborCache {

    private static final WeakReference<TileEntity> NULL = new WeakReference<>(null);
    private static final WeakReference<TileEntity> INVALID = new WeakReference<>(null);

    private final List<WeakReference<TileEntity>> neighbors =
            Arrays.asList(INVALID, INVALID, INVALID, INVALID, INVALID, INVALID);
    private boolean neighborsInvalidated = false;
    /**
     * Set when this tile's chunk unloads. The game neither invalidates such a tile nor tells its neighbours, and the
     * tile that loads at its position later is another object, so whoever still holds this one asks here.
     */
    private boolean chunkUnloaded;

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
    public void validate() {
        super.validate();
        chunkUnloaded = false;
    }

    @MustBeInvokedByOverriders
    @Override
    public void onLoad() {
        super.onLoad();
        // a chunk the game kept after unloading it comes back with the tiles it had, and those are not validated again
        chunkUnloaded = false;
    }

    @MustBeInvokedByOverriders
    @Override
    public void onChunkUnload() {
        super.onChunkUnload();
        chunkUnloaded = true;
        invalidateNeighbors();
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
        // a tile that has been collected was unloaded: the world holds every tile that stands in it
        if (te == null || te.isInvalid()) return true;
        // a neighbour in this tile's own chunk unloads with it, and this tile is told of that
        if (!looksIntoAnotherChunk(facing)) return false;
        // a chunk unload neither invalidates its tiles nor notifies neighbours, so check it here
        return (te instanceof NeighborCacheTileEntityBase own && own.chunkUnloaded)
                || !te.getWorld().isBlockLoaded(te.getPos());
    }

    private boolean looksIntoAnotherChunk(EnumFacing facing) {
        return switch (facing) {
            case WEST -> (pos.getX() & 15) == 0;
            case EAST -> (pos.getX() & 15) == 15;
            case NORTH -> (pos.getZ() & 15) == 0;
            case SOUTH -> (pos.getZ() & 15) == 15;
            default -> false;
        };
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
}
