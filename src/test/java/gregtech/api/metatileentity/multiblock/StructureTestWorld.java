package gregtech.api.metatileentity.multiblock;

import gregtech.api.util.world.DummySaveHandler;
import gregtech.api.util.world.DummyWorld;
import java.io.File;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.storage.ISaveHandler;
import net.minecraft.world.storage.MapStorage;
import org.jetbrains.annotations.NotNull;

/** A world that keeps its data in a directory, with cubes that can be taken out. */
public final class StructureTestWorld extends DummyWorld {

    final Map<BlockPos, TileEntity> tiles = new HashMap<>();
    private final Map<BlockPos, IBlockState> states = new HashMap<>();
    /** The positions, in cubes, of the cubes that are not loaded. */
    final Set<BlockPos> unloaded = new HashSet<>();

    private final ISaveHandler saves;
    /** Thrown by any attempt to copy a data file, where set. */
    Error copyFailure;

    public StructureTestWorld(Path directory) {
        this(directory, 0);
    }

    public StructureTestWorld(Path directory, int dimension) {
        this.saves = new DummySaveHandler() {

            @Override
            public File getMapFileFromName(@NotNull String name) {
                File file = directory.resolve(name + ".dat").toFile();
                if (copyFailure == null) return file;
                // reading and writing go by the name, copying by the path
                return new File(file.getPath()) {

                    @Override
                    public @NotNull Path toPath() {
                        throw copyFailure;
                    }
                };
            }
        };
        this.provider.setDimension(dimension);
        this.mapStorage = new MapStorage(this.saves);
    }

    /** Saves what is dirty and reads the files anew, as a server that starts again does. */
    void restart() {
        this.mapStorage.saveAllData();
        this.mapStorage = new MapStorage(this.saves);
    }

    public void put(BlockPos pos, IBlockState state) {
        this.tiles.remove(pos);
        this.states.put(pos.toImmutable(), state);
    }

    @Override
    public @NotNull ISaveHandler getSaveHandler() {
        return this.saves == null ? super.getSaveHandler() : this.saves;
    }

    @Override
    public boolean isBlockLoaded(@NotNull BlockPos pos) {
        return this.unloaded == null || !this.unloaded.contains(StructureRecord.cubeOf(pos));
    }

    @Override
    public boolean setBlockState(@NotNull BlockPos pos, @NotNull IBlockState state, int flags) {
        this.states.put(pos.toImmutable(), state);
        return true;
    }

    @Override
    public void setTileEntity(@NotNull BlockPos pos, TileEntity tile) {
        tile.setWorld(this);
        tile.setPos(pos);
        this.tiles.put(pos.toImmutable(), tile);
    }

    @Override
    public TileEntity getTileEntity(@NotNull BlockPos pos) {
        if (!isBlockLoaded(pos)) throw new AssertionError("an unloaded tile was asked for: " + pos);
        return this.tiles.get(pos);
    }

    @Override
    public @NotNull IBlockState getBlockState(@NotNull BlockPos pos) {
        if (!isBlockLoaded(pos)) throw new AssertionError("an unloaded block was asked for: " + pos);
        return this.states == null
                ? Blocks.AIR.getDefaultState()
                : this.states.getOrDefault(pos, Blocks.AIR.getDefaultState());
    }

    @Override
    public void markChunkDirty(@NotNull BlockPos pos, @NotNull TileEntity tile) {}
}
