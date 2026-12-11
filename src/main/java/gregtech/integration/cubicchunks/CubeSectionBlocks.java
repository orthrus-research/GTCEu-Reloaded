package gregtech.integration.cubicchunks;

import io.github.opencubicchunks.cubicchunks.api.world.storage.CubeBlockData;
import net.minecraft.nbt.NBTTagCompound;
import org.jetbrains.annotations.NotNull;

/**
 * The blocks of a saved cube's section as block state ids, for data fixers. A cube saved in the cubic world's second
 * cube format keeps its blocks as the game holds them (a palette and packed values) instead of in the column format's
 * {@code Blocks}, {@code Data} and {@code Add}. Nothing may name this class except for a section that
 * {@link #isPaletted(NBTTagCompound)} would accept, which only the mod that makes worlds cubic writes.
 */
public final class CubeSectionBlocks {

    /** The section key that only the second cube format writes; tested without loading this class. */
    public static final String PALETTED_KEY = "BlockStates";

    private CubeSectionBlocks() {}

    public static boolean isPaletted(@NotNull NBTTagCompound section) {
        return CubeBlockData.isPaletted(section);
    }

    /** The block state id of each of the section's 4,096 blocks, at {@code y << 8 | z << 4 | x}. */
    public static int @NotNull [] readIds(@NotNull NBTTagCompound section) {
        return CubeBlockData.readIds(section);
    }

    /** Replaces the section's blocks with these block state ids; its light and the rest stay as they were. */
    public static void writeIds(@NotNull NBTTagCompound section, int @NotNull [] ids) {
        CubeBlockData.writeIds(section, ids);
    }
}
