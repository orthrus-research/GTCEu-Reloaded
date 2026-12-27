package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.api.block.IMultimeshBlock;
import gregtech.api.block.machines.BlockMachine;
import gregtech.api.metatileentity.multiblock.MultiblockControllerBase;
import gregtech.api.pattern.BlockPattern;
import gregtech.api.pattern.TraceabilityPredicate;
import gregtech.api.util.BlockInfo;
import gregtech.api.util.RelativeDirection;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;

/**
 * Compares the block map of a machine's model with the machine's pattern, at the smallest and largest count of the
 * model and in a mirrored turn: every cell of the model is a position of the pattern of its kind, every position the
 * machine owns is a cell, and the blocks a pattern takes for a sliced or open cell can be drawn as one. A machine
 * with a model tests it with one line:
 *
 * <pre>
 * MultimeshPatterns.assertMatches(new SomeMachine(id), MultimeshSamples.bytes("accepted/some.json"));
 * </pre>
 *
 * {@link #assertMatchesAtEveryCount} compares every count in between as well.
 *
 * <p>It reads machines with at most one repeatable aisle.
 */
public final class MultimeshPatterns {

    private MultimeshPatterns() {}

    static void assertMatches(MultiblockControllerBase machine, byte[] model) {
        assertMatches(machine, model, false);
    }

    public static void assertMatchesAtEveryCount(MultiblockControllerBase machine, byte[] model) {
        assertMatches(machine, model, true);
    }

    private static void assertMatches(MultiblockControllerBase machine, byte[] model, boolean everyCount) {
        MultimeshFile file = MultimeshReader.parse(model);
        BlockPattern pattern = pattern(machine);
        int repeating = -1;
        for (int aisle = 0; aisle < pattern.aisleRepetitions.length; aisle++) {
            if (pattern.aisleRepetitions[aisle][0] == pattern.aisleRepetitions[aisle][1]) continue;
            assertEquals(-1, repeating, "more than one aisle repeats");
            repeating = aisle;
        }

        int low = file.sizes().stream().mapToInt(MultimeshSize::low).min().orElseThrow();
        int high = file.sizes().stream().mapToInt(MultimeshSize::high).max().orElseThrow();
        for (int count = low; count <= high; count += everyCount || low == high ? 1 : high - low) {
            int[] repetitions = repetitions(machine, pattern, repeating, count);
            compare(file, pattern, repetitions, count, EnumFacing.NORTH, EnumFacing.NORTH, false);
            compare(file, pattern, repetitions, count, EnumFacing.EAST, EnumFacing.WEST, true);
        }
    }

    /** @return how often each aisle stands where the machine gives this count */
    private static int[] repetitions(MultiblockControllerBase machine, BlockPattern pattern, int repeating, int count) {
        int[] repetitions = new int[pattern.aisleRepetitions.length];
        for (int aisle = 0; aisle < repetitions.length; aisle++) {
            repetitions[aisle] = pattern.aisleRepetitions[aisle][0];
        }
        if (repeating < 0) {
            assertEquals(count, machine.getMultimeshCount(), "the count of a machine of one size");
            return repetitions;
        }
        for (int i = pattern.aisleRepetitions[repeating][0]; i <= pattern.aisleRepetitions[repeating][1]; i++) {
            repetitions[repeating] = i;
            System.arraycopy(repetitions, 0, pattern.formedRepetitionCount, 0, repetitions.length);
            if (machine.getMultimeshCount() == count) return repetitions;
        }
        return fail("no number of repeats gives the count " + count);
    }

    private static void compare(
            MultimeshFile file,
            BlockPattern pattern,
            int[] repetitions,
            int count,
            EnumFacing front,
            EnumFacing up,
            boolean mirrored) {
        String stand = "at count " + count + " facing " + front + (mirrored ? ", mirrored" : "");
        MultimeshMachine drawn = file.at(count);
        assertNotNull(drawn, "the model has no size " + stand);
        MultimeshTurn turn = MultimeshTurn.of(front, up, mirrored);
        Map<BlockPos, MultimeshPiece.CellKind> cells = new HashMap<>();
        drawn.cells().forEach((cell, kind) -> cells.put(turn.vector(cell), kind));

        TraceabilityPredicate[][][] matches = get(BlockPattern.class, pattern, "blockMatches");
        int[] center = get(BlockPattern.class, pattern, "centerOffset");
        int before = 0;
        for (int aisle = 0; aisle < center[2]; aisle++) before += repetitions[aisle];

        List<String> wrong = new ArrayList<>();
        int z = -before;
        for (int aisle = 0; aisle < matches.length; aisle++) {
            for (int repeat = 0; repeat < repetitions[aisle]; repeat++, z++) {
                for (int b = 0; b < matches[aisle].length; b++) {
                    for (int a = 0; a < matches[aisle][b].length; a++) {
                        BlockPos pos = RelativeDirection.setActualRelativeOffset(
                                a - center[0],
                                b - center[1],
                                z,
                                front.getOpposite(),
                                up,
                                mirrored,
                                pattern.structureDir);
                        String fault = fault(matches[aisle][b][a], pos, cells.remove(pos));
                        if (fault != null) wrong.add(pos.getX() + " " + pos.getY() + " " + pos.getZ() + ": " + fault);
                    }
                }
            }
        }
        cells.forEach((pos, kind) -> {
            if (kind != MultimeshPiece.CellKind.AIR) wrong.add("the pattern has nothing for the " + kind + " " + pos);
        });
        assertEquals(List.of(), wrong, stand);
    }

    /** @return what is wrong with a cell for the pattern's predicate at its place, or null */
    private static String fault(TraceabilityPredicate predicate, BlockPos pos, MultimeshPiece.CellKind kind) {
        if (pos.equals(BlockPos.ORIGIN)) {
            return kind == MultimeshPiece.CellKind.OWN ? null : "the controller is " + kind;
        }
        if (predicate.common.equals(TraceabilityPredicate.AIR.common) && predicate.limited.isEmpty()) {
            return kind == MultimeshPiece.CellKind.AIR ? null : "an empty place is " + kind;
        }
        if (predicate.isUnowned()) {
            return kind == null || kind == MultimeshPiece.CellKind.AIR ? null : "a place of anything is " + kind;
        }
        if (kind == null || kind == MultimeshPiece.CellKind.AIR || kind == MultimeshPiece.CellKind.OWN) {
            return "a block of the machine is " + kind;
        }
        if (!kind.drawn()) return null;
        for (TraceabilityPredicate.SimplePredicate simple : predicate.common) {
            if (simple.candidates == null) continue;
            for (BlockInfo candidate : simple.candidates.get()) {
                Block block = candidate.getBlockState().getBlock();
                // a part among the casings draws itself
                if (block instanceof BlockMachine) continue;
                if (!(block instanceof IMultimeshBlock)) return block + " draws no " + kind + " cell";
                if (candidate.getBlockState().isOpaqueCube() != (kind == MultimeshPiece.CellKind.SLICE)) {
                    return block + " is the wrong kind of block for a " + kind + " cell";
                }
            }
        }
        return null;
    }

    private static BlockPattern pattern(MultiblockControllerBase machine) {
        try {
            Method method = MultiblockControllerBase.class.getDeclaredMethod("reinitializeStructurePattern");
            method.setAccessible(true);
            method.invoke(machine);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        return get(MultiblockControllerBase.class, machine, "structurePattern");
    }

    @SuppressWarnings("unchecked")
    private static <T> T get(Class<?> owner, Object of, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return (T) field.get(of);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
