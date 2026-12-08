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
    }
}
