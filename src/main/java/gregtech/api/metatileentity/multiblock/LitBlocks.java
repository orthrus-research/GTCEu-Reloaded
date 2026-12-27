package gregtech.api.metatileentity.multiblock;

import gregtech.api.block.VariantActiveBlock;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * Which controllers of a world light which blocks. A block that several structures share is lit while any of their
 * controllers lights it, and a controller that goes lets go of its own blocks only. The server and a client count
 * separately, each in its own world.
 */
final class LitBlocks {

    private static final Map<World, LitBlocks> WORLDS = new WeakHashMap<>();

    /** By the position of the controller: a machine that is read or sent again takes the place of the one before it. */
    private final Map<BlockPos, Hold> holds = new HashMap<>();

    private final Object2IntOpenHashMap<BlockPos> holders = new Object2IntOpenHashMap<>();

    private LitBlocks() {}

    /** The blocks one controller lights. It refers to nothing of the world, which would keep the world in memory. */
    record Hold(List<BlockPos> blocks) {}

    /**
     * Makes {@code blocks} all that the controller at {@code controller} lights.
     *
     * @return what the controller has to {@link #release} when it goes
     */
    static Hold light(World world, BlockPos controller, Collection<BlockPos> blocks) {
        Hold hold = new Hold(List.copyOf(blocks));
        synchronized (WORLDS) {
            LitBlocks lit = WORLDS.computeIfAbsent(world, w -> new LitBlocks());
            Hold before = lit.holds.put(controller.toImmutable(), hold);
            hold.blocks.forEach(pos -> lit.holders.addTo(pos, 1));
            if (before != null) lit.letGo(world, before);
            lit.show(world, hold.blocks);
        }
        return hold;
    }

    /** The controller at {@code controller} lights nothing, and {@code blocks} show what the others make of them. */
    static void darken(World world, BlockPos controller, Collection<BlockPos> blocks) {
        synchronized (WORLDS) {
            LitBlocks lit = WORLDS.computeIfAbsent(world, w -> new LitBlocks());
            Hold before = lit.holds.remove(controller);
            if (before != null) lit.letGo(world, before);
            lit.show(world, blocks);
        }
    }

    /**
     * Lets go of what a controller lit. Does nothing when a later machine at its position has taken its place: a
     * client hears that a tile unloaded only after it may have been sent again.
     */
    static void release(World world, BlockPos controller, @Nullable Hold hold) {
        if (hold == null) return;
        synchronized (WORLDS) {
            LitBlocks lit = WORLDS.get(world);
            if (lit == null || lit.holds.get(controller) != hold) return;
            lit.holds.remove(controller);
            lit.letGo(world, hold);
        }
    }

    private void letGo(World world, Hold hold) {
        for (BlockPos pos : hold.blocks) {
            if (holders.addTo(pos, -1) <= 1) holders.removeInt(pos);
        }
        show(world, hold.blocks);
    }

    private void show(World world, Collection<BlockPos> blocks) {
        if (blocks.isEmpty()) return;
        int dimension = world.provider.getDimension();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos pos : blocks) {
            VariantActiveBlock.setBlockActive(dimension, pos, holders.containsKey(pos));
            minX = Math.min(minX, pos.getX());
            minY = Math.min(minY, pos.getY());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxY = Math.max(maxY, pos.getY());
            maxZ = Math.max(maxZ, pos.getZ());
        }
        if (world.isRemote) world.markBlockRangeForRenderUpdate(minX, minY, minZ, maxX, maxY, maxZ);
    }
}
