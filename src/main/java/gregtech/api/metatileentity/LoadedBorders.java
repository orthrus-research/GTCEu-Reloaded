package gregtech.api.metatileentity;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Tells the tiles that stand against a part of the world when that part loads or unloads without them. The world
 * loads and unloads in cubes of sixteen blocks a side where it is cubic, and in whole columns of that footprint
 * where it is not; either way the game tells no block beside the part, so whoever hears of the part from the game
 * hands it on here.
 */
public final class LoadedBorders {

    private LoadedBorders() {}

    /** The tiles of a cube, by the cube's coordinates: a block's coordinates shifted right by four. */
    @FunctionalInterface
    public interface CubeTiles {

        /** @return the tiles of that cube as they stand, or null if it is not loaded */
        @Nullable
        Iterable<TileEntity> of(int cubeX, int cubeY, int cubeZ);
    }

    /** The tiles of a column, by the column's coordinates. */
    @FunctionalInterface
    public interface ColumnTiles {

        /** @return the tiles of that column as they stand, or null if it is not loaded */
        @Nullable
        Iterable<TileEntity> of(int columnX, int columnZ);
    }

    /**
     * Tells the tiles of the six cubes around a cube that it loaded or is unloading.
     *
     * @param loaded true once the cube has loaded, false as it unloads
     */
    public static void cubeChanged(@NotNull CubeTiles tiles, int cubeX, int cubeY, int cubeZ, boolean loaded) {
        for (EnumFacing side : EnumFacing.VALUES) {
            tell(
                    tiles.of(cubeX + side.getXOffset(), cubeY + side.getYOffset(), cubeZ + side.getZOffset()),
                    side.getOpposite(),
                    loaded);
        }
    }

    /**
     * Tells the tiles of the four columns around a column that it loaded or is unloading.
     *
     * @param loaded true once the column has loaded, false as it unloads
     */
    public static void columnChanged(@NotNull ColumnTiles tiles, int columnX, int columnZ, boolean loaded) {
        for (EnumFacing side : EnumFacing.HORIZONTALS) {
            tell(tiles.of(columnX + side.getXOffset(), columnZ + side.getZOffset()), side.getOpposite(), loaded);
        }
    }

    /**
     * Tells the tiles of a cube, or of a column, that it is unloading. To be called before they are saved, and before
     * the tiles around are told.
     */
    public static void unloading(@Nullable Iterable<TileEntity> tiles) {
        if (tiles == null) return;
        for (TileEntity tile : tiles) {
            if (tile instanceof NeighborCacheTileEntityBase own) own.onOwnPartUnloading();
        }
    }

    private static void tell(@Nullable Iterable<TileEntity> tiles, EnumFacing towards, boolean loaded) {
        if (tiles == null) return;
        for (TileEntity tile : tiles) {
            if (tile instanceof NeighborCacheTileEntityBase own && looksOut(tile.getPos(), towards)) {
                own.onNeighborLoadChanged(towards, loaded);
            }
        }
    }

    /** Whether the block at a position has, at a face, a block of another cube: of another column for a side face. */
    public static boolean looksOut(@NotNull BlockPos pos, @NotNull EnumFacing face) {
        return switch (face) {
            case DOWN -> (pos.getY() & 15) == 0;
            case UP -> (pos.getY() & 15) == 15;
            case NORTH -> (pos.getZ() & 15) == 0;
            case SOUTH -> (pos.getZ() & 15) == 15;
            case WEST -> (pos.getX() & 15) == 0;
            case EAST -> (pos.getX() & 15) == 15;
        };
    }
}
