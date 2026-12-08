package gregtech.common.pipelike.expectations;

import gregtech.api.metatileentity.NeighborCacheTileEntityBase;
import gregtech.api.util.world.DummyWorld;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;

/**
 * The in-memory world a bed stands in: tiles and block states in maps, saved data kept in memory. A tile lookup here is
 * a map read and marking a chunk dirty does nothing, so times taken in this world describe the pipes' own work, not
 * what a server pays for the same calls.
 */
final class PipeBedWorld extends DummyWorld {

    private final Map<BlockPos, TileEntity> tiles = new HashMap<>();
    private final Map<BlockPos, IBlockState> states = new HashMap<>();
    private final Map<String, WorldSavedData> savedData = new HashMap<>();
    /** Tile lookups made through the world since the bed was made. */
    long tileReads;
    /**
     * Told when the game replaces the block at a position, as a melting wire does with fire. The new block gets no tile
     * here, so a cable that the game strips to its bare wire is gone from the bed where in the game it conducts on.
     */
    Consumer<BlockPos> replaced = pos -> {};

    /** A world that keeps data, as a server's does, so that its pipes run on graphs. */
    PipeBedWorld() {
        this(true);
    }

    /**
     * @param keepsData whether the world keeps data as a server's does; a world that keeps none, like the one a
     *     preview is drawn from, has no pipe graphs
     */
    PipeBedWorld(boolean keepsData) {
        if (keepsData) this.mapStorage = new MapStorage(null);
    }

    void put(BlockPos pos, TileEntity tile, IBlockState state) {
        tiles.put(pos, tile);
        states.put(pos, state);
        tile.setWorld(this);
        tile.setPos(pos);
        tile.validate();
        notifyNeighbours(pos);
    }

    void take(BlockPos pos) {
        TileEntity tile = tiles.remove(pos);
        states.remove(pos);
        if (tile != null) tile.invalidate();
        notifyNeighbours(pos);
    }

    private void notifyNeighbours(BlockPos pos) {
        for (EnumFacing side : EnumFacing.VALUES) {
            TileEntity neighbour = tiles.get(pos.offset(side));
            if (neighbour instanceof NeighborCacheTileEntityBase cached) cached.onNeighborChanged(side.getOpposite());
        }
    }

    @Override
    public boolean setBlockState(BlockPos pos, IBlockState state, int flags) {
        if (states.get(pos) == state) return false;
        replaced.accept(pos);
        TileEntity old = tiles.remove(pos);
        if (old != null) old.invalidate();
        states.put(pos, state);
        notifyNeighbours(pos);
        return true;
    }

    @Override
    public void setTileEntity(BlockPos pos, TileEntity tile) {
        // a tile given a position that has one takes its place, and the one it replaces is told it is gone
        TileEntity old = tiles.get(pos);
        if (old != null && old != tile) old.invalidate();
        put(pos, tile, getBlockState(pos));
    }

    @Override
    public void removeTileEntity(BlockPos pos) {
        tiles.remove(pos);
    }

    @Override
    public boolean isBlockLoaded(BlockPos pos) {
        return true;
    }

    @Override
    public TileEntity getTileEntity(BlockPos pos) {
        if (tiles == null) return null; // the World constructor runs before this class's fields exist
        tileReads++;
        return tiles.get(pos);
    }

    @Override
    public IBlockState getBlockState(BlockPos pos) {
        return states == null ? Blocks.AIR.getDefaultState() : states.getOrDefault(pos, Blocks.AIR.getDefaultState());
    }

    @Override
    public void markChunkDirty(BlockPos pos, TileEntity tile) {}

    @Override
    public WorldSavedData loadData(Class<? extends WorldSavedData> type, String name) {
        return savedData.get(name);
    }

    @Override
    public void setData(String name, WorldSavedData value) {
        savedData.put(name, value);
    }
}
