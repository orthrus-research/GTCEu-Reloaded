package gregtech.common.pipelike.expectations;

import gregtech.api.metatileentity.LoadedBorders;
import gregtech.api.metatileentity.NeighborCacheTileEntityBase;
import gregtech.api.util.world.DummyWorld;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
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
    /** The cubes that are unloaded, each by its coordinates: a block's coordinates shifted right by four. */
    private final Set<BlockPos> unloaded = new HashSet<>();
    /** Tile lookups made through the world since the bed was made. */
    long tileReads;
    /** How often the world was asked whether a block is loaded since the bed was made. */
    long loadedQueries;
    /**
     * How many times the block or the tile of a place in an unloaded cube was read. The game answers such a read by
     * loading the cube, and generating it if it never was.
     */
    long unloadedReads;
    /** Where the first such read was made from; null if there was none. */
    Throwable firstUnloadedRead;
    /** The tiles of cubes that unloaded, which the game has not yet told that their cube did. */
    private final List<TileEntity> leaving = new ArrayList<>();
    /** The places told, since the bed was made, that a block beside them changed; one entry a telling. */
    final List<BlockPos> told = new ArrayList<>();

    /**
     * Set while the bed reads a tile of a cube from what it saved. The bed's pipe blocks have no name to save, so a
     * pipe finds its block by its place; in the game it is saved by name and the world is not asked.
     */
    boolean readingSaved;

    private void readUnloaded(BlockPos pos) {
        if (readingSaved) return;
        if (unloadedReads++ == 0) firstUnloadedRead = new Throwable("read " + pos + ", which is not loaded");
    }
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

    /** The cube a block stands in, by the cube's coordinates. */
    static BlockPos cubeOf(BlockPos pos) {
        return new BlockPos(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
    }

    /** The tiles of a cube as they stand, or null if the cube is unloaded: what the game answers its listeners. */
    private List<TileEntity> tilesOfCube(int cubeX, int cubeY, int cubeZ) {
        BlockPos cube = new BlockPos(cubeX, cubeY, cubeZ);
        if (unloaded.contains(cube)) return null;
        List<TileEntity> found = new ArrayList<>();
        for (Map.Entry<BlockPos, TileEntity> tile : tiles.entrySet()) {
            if (cubeOf(tile.getKey()).equals(cube)) found.add(tile.getValue());
        }
        return found;
    }

    /**
     * Unloads a cube as the game does. Its tiles and the tiles around it hear of it first, while the world still
     * holds what unloads; then each tile of the cube is saved and taken out of the world. The game tells a tile
     * that its cube unloaded only at its next update of tiles: {@link #tilesLeft()}. None is invalidated, the
     * blocks stay, and no block beside the cube is told.
     *
     * @param save what a tile saves, or null for one the bed keeps as the object it is
     * @return the tiles that stood in the cube with what each saved, by position
     */
    Map<BlockPos, Map.Entry<TileEntity, NBTTagCompound>> unloadCube(
            BlockPos cube, Function<TileEntity, NBTTagCompound> save) {
        if (unloaded.contains(cube)) throw new IllegalStateException("the cube " + cube + " is unloaded already");
        List<TileEntity> own = tilesOfCube(cube.getX(), cube.getY(), cube.getZ());
        LoadedBorders.unloading(own);
        LoadedBorders.cubeChanged(this::tilesOfCube, cube.getX(), cube.getY(), cube.getZ(), false);
        Map<BlockPos, Map.Entry<TileEntity, NBTTagCompound>> gone = new LinkedHashMap<>();
        for (TileEntity tile : own) {
            gone.put(tile.getPos(), new AbstractMap.SimpleImmutableEntry<>(tile, save.apply(tile)));
        }
        unloaded.add(cube);
        gone.keySet().forEach(tiles::remove);
        leaving.addAll(own);
        return gone;
    }

    /**
     * The game's update of tiles begins: the tiles of the cubes that unloaded since the last one are told that their
     * cube unloaded, also one whose cube has loaded again in between.
     */
    void tilesLeft() {
        if (leaving.isEmpty()) return;
        List<TileEntity> left = new ArrayList<>(leaving);
        leaving.clear();
        left.forEach(TileEntity::onChunkUnload);
    }

    /**
     * Loads a cube with these tiles, as the game does: they are put into the world, each is told it loaded, and
     * then the tiles around the cube hear of it; no block beside the cube is told. A tile read from what one saved
     * is to be given here already read; the game validates such a tile and leaves alone one that a kept chunk
     * brings back.
     *
     * @param fresh the tiles that were read from what was saved, which the game validates
     * @param toldFirst whether the tiles around hear of the cube before its own tiles are told they loaded, as
     *     happens when a cube loads while the world is ticking its tiles
     */
    void loadCube(BlockPos cube, Map<BlockPos, TileEntity> standing, Set<TileEntity> fresh, boolean toldFirst) {
        if (!unloaded.remove(cube)) throw new IllegalStateException("the cube " + cube + " is not unloaded");
        standing.forEach((pos, tile) -> {
            tile.setWorld(this);
            tile.setPos(pos);
            tiles.put(pos, tile);
            if (fresh.contains(tile)) tile.validate();
        });
        if (!toldFirst) standing.values().forEach(TileEntity::onLoad);
        LoadedBorders.cubeChanged(this::tilesOfCube, cube.getX(), cube.getY(), cube.getZ(), true);
        if (toldFirst) standing.values().forEach(TileEntity::onLoad);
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
    public void notifyNeighborsOfStateChange(BlockPos pos, Block block, boolean updateObservers) {
        for (EnumFacing side : EnumFacing.VALUES) neighborChanged(pos.offset(side), block, pos);
    }

    @Override
    public void neighborChanged(BlockPos pos, Block block, BlockPos from) {
        if (told == null) return; // the World constructor runs before the field exists
        // the game reads the block it tells
        if (unloaded.contains(cubeOf(pos))) readUnloaded(pos);
        told.add(pos);
    }

    /** A cubic world is built far below zero and far above the height a column world ends at. */
    @Override
    public boolean isOutsideBuildHeight(BlockPos pos) {
        return pos.getY() < -4096 || pos.getY() >= 4096;
    }

    @Override
    public boolean isBlockLoaded(BlockPos pos) {
        if (unloaded == null) return true; // the World constructor runs before the field exists
        loadedQueries++;
        return !unloaded.contains(cubeOf(pos));
    }

    @Override
    public TileEntity getTileEntity(BlockPos pos) {
        if (tiles == null) return null; // the World constructor runs before this class's fields exist
        tileReads++;
        if (unloaded.contains(cubeOf(pos))) readUnloaded(pos);
        return tiles.get(pos);
    }

    @Override
    public IBlockState getBlockState(BlockPos pos) {
        if (states == null) return Blocks.AIR.getDefaultState();
        if (unloaded.contains(cubeOf(pos))) readUnloaded(pos);
        return states.getOrDefault(pos, Blocks.AIR.getDefaultState());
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
