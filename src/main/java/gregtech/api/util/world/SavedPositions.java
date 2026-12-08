package gregtech.api.util.world;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagLong;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.common.util.Constants;
import org.jetbrains.annotations.NotNull;

/**
 * Positions as they are saved. The game packs a position into one number that keeps twelve bits of its height,
 * which holds the heights of a world of whole columns and not those of a taller one: a position more than 2047
 * blocks above or below zero is read back at another height. Here a position is saved as its three numbers, and
 * one that an older save packed into a single number under the same name is still read.
 */
public final class SavedPositions {

    private SavedPositions() {}

    public static void write(@NotNull NBTTagCompound tag, @NotNull String name, @NotNull BlockPos pos) {
        tag.setIntArray(name, new int[] {pos.getX(), pos.getY(), pos.getZ()});
    }

    /**
     * @return whether a position is saved under the name, in either form
     */
    public static boolean has(@NotNull NBTTagCompound tag, @NotNull String name) {
        return tag.hasKey(name, Constants.NBT.TAG_INT_ARRAY) || tag.hasKey(name, Constants.NBT.TAG_LONG);
    }

    /**
     * @return the position saved under the name; the origin if there is none, as the game reads a missing number
     */
    @NotNull
    public static BlockPos read(@NotNull NBTTagCompound tag, @NotNull String name) {
        if (tag.hasKey(name, Constants.NBT.TAG_INT_ARRAY)) {
            int[] xyz = tag.getIntArray(name);
            if (xyz.length >= 3) return new BlockPos(xyz[0], xyz[1], xyz[2]);
        }
        return BlockPos.fromLong(tag.getLong(name));
    }

    public static void writeAll(
            @NotNull NBTTagCompound tag, @NotNull String name, @NotNull Collection<BlockPos> positions) {
        int[] xyz = new int[positions.size() * 3];
        int i = 0;
        for (BlockPos pos : positions) {
            xyz[i++] = pos.getX();
            xyz[i++] = pos.getY();
            xyz[i++] = pos.getZ();
        }
        tag.setIntArray(name, xyz);
    }

    /**
     * @return the positions saved under the name by {@link #writeAll}, or by an older save as a list of packed
     *     numbers
     */
    @NotNull
    public static List<BlockPos> readAll(@NotNull NBTTagCompound tag, @NotNull String name) {
        List<BlockPos> positions = new ArrayList<>();
        if (tag.hasKey(name, Constants.NBT.TAG_INT_ARRAY)) {
            int[] xyz = tag.getIntArray(name);
            for (int i = 0; i + 2 < xyz.length; i += 3) {
                positions.add(new BlockPos(xyz[i], xyz[i + 1], xyz[i + 2]));
            }
            return positions;
        }
        for (NBTBase packed : tag.getTagList(name, Constants.NBT.TAG_LONG)) {
            positions.add(BlockPos.fromLong(((NBTTagLong) packed).getLong()));
        }
        return positions;
    }
}
