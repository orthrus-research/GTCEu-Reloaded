package gregtech.client.renderer.look;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * Puts the machine of each size together at every count, on a grid of cells, and refuses what must not stand together.
 * Each copy of the repeated piece is put down once, for all counts above it; the pieces after the copies are put down at
 * each count and taken up again. A size that starts with the same pieces, repeat and step as the one before it keeps the
 * grid and adds only the copies above. The grid is made of pages made as they are used, so that no file costs more memory than
 * the whole range of cells, some 18 MB.
 */
@SideOnly(Side.CLIENT)
final class MultimeshAssembly {

    private static final int BLOCK = 1024;

    /** The grid runs this far beyond the cells, for faces that stand beside the outermost and the cells next to them. */
    private static final int MARGIN = 2;

    private static final int LOW = MultimeshReader.LOW_CELL - MARGIN;
    private static final int WIDTH = MultimeshReader.HIGH_CELL + MARGIN - LOW + 1;
    private static final int PAGE = 4096;

    /** What a cell holds: the kind of block, as one above its ordinal, and three flags. */
    private static final int KIND = 7;

    private static final int RELIEF = 8;
    private static final int BESIDE_RELIEF = 16;
    private static final int LIGHT = 32;

    /**
     * A piece as this reads it, listed once.
     *
     * @param low  the lowest corner and pivot of its moving parts, or {@code null} without any
     * @param high the highest
     */
    private record Ground(
            List<Map.Entry<BlockPos, MultimeshPiece.CellKind>> cells,
            Set<BlockPos> relief,
            List<BlockPos> lights,
            int[] low,
            int[] high) {}

    private final MultimeshFile file;
    private final Map<String, Ground> grounds = new HashMap<>();

    private final byte[][] pages = new byte[(WIDTH * WIDTH * WIDTH + PAGE - 1) / PAGE][];

    /** The cells written while taking a note of them, with what they held, to be taken up again. */
    private int[] noted = new int[64];

    private byte[] held = new byte[64];
    private int notes;
    private boolean noting;

    private String where = "";

    /** What the grid was laid with: the pieces before the copies, the repeated piece, its step and how many copies. */
    private List<String> before;

    private String repeat;
    private BlockPos by;
    private int copies;

    MultimeshAssembly(MultimeshFile file, Map<String, Set<BlockPos>> relief) {
        this.file = file;
        file.pieces().forEach((name, piece) -> grounds.put(name, ground(piece, relief.get(name))));
    }

    private static Ground ground(MultimeshPiece piece, Set<BlockPos> relief) {
        List<Map.Entry<BlockPos, MultimeshPiece.CellKind>> cells = new ArrayList<>();
        piece.cells().forEach((kind, list) -> {
            for (BlockPos cell : list) cells.add(Map.entry(cell, kind));
        });
        int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] high = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (MultimeshPart part : piece.moving()) {
            BlockPos pivot = part.motion().pivot();
            if (pivot != null) widen(low, high, pivot.getX(), pivot.getY(), pivot.getZ());
            for (MultimeshGroup group : part.groups()) {
                for (List<MultimeshFace> faces : group.faces().values()) {
                    for (MultimeshFace face : faces) {
                        for (MultimeshFace.Corner corner : face.corners()) {
                            widen(low, high, corner.x(), corner.y(), corner.z());
                        }
                    }
                }
            }
        }
        boolean none = low[0] > high[0];
        // the cells that parts take their light from and those of points must all let the light in
        List<BlockPos> lights = new ArrayList<>();
        for (MultimeshPart part : piece.moving()) lights.add(part.light());
        for (MultimeshPoint point : piece.points()) lights.add(point.cell());
        return new Ground(cells, relief, lights, none ? null : low, none ? null : high);
    }

    private static void widen(int[] low, int[] high, int x, int y, int z) {
        int[] at = {x, y, z};
        for (int k = 0; k < 3; k++) {
            low[k] = Math.min(low[k], at[k]);
            high[k] = Math.max(high[k], at[k]);
        }
    }

    void check() {
        for (int i = 0; i < file.sizes().size(); i++) size(file.sizes().get(i), "sizes[" + i + "]");
    }

    private void size(MultimeshSize size, String name) {
        List<String> pieces = size.pieces();
        int repeated = size.repeat() == null ? pieces.size() : pieces.indexOf(size.repeat());
        BlockPos step = size.step() == null ? BlockPos.ORIGIN : size.step();

        List<String> front = pieces.subList(0, repeated);
        boolean kept = front.equals(before) && Objects.equals(size.repeat(), repeat) && step.equals(by);
        where = name;
        noting = false;
        if (!kept) {
            Arrays.fill(pages, null);
            for (String piece : front) put(grounds.get(piece), 0, 0, 0);
            before = front;
            repeat = size.repeat();
            by = step;
        }
        if ((get(0, 0, 0) & KIND) != MultimeshPiece.CellKind.OWN.ordinal() + 1) {
            throw bad("controller", "no piece before the repeat keeps the look of the cell [0, 0, 0]");
        }
        List<String> tail = pieces.subList(Math.min(repeated + 1, pieces.size()), pieces.size());
        for (int count = kept ? copies + 1 : 0; count <= size.high(); count++) {
            where = name + " at count " + Math.max(count, size.low());
            noting = false;
            if (count > 0 && repeated < pieces.size()) {
                put(grounds.get(pieces.get(repeated)), step, count - 1);
            }
            if (count >= size.low() && !tail.isEmpty()) {
                noting = true;
                for (String piece : tail) put(grounds.get(piece), step, count);
                takeUp();
            }
        }
        copies = size.high();
    }

    private void put(Ground ground, BlockPos step, int times) {
        put(ground, step.getX() * times, step.getY() * times, step.getZ() * times);
    }

    /** Puts a piece down shifted by so many cells, checking it against what lies there. */
    private void put(Ground ground, int dx, int dy, int dz) {
        for (Map.Entry<BlockPos, MultimeshPiece.CellKind> entry : ground.cells()) {
            int x = entry.getKey().getX() + dx;
            int y = entry.getKey().getY() + dy;
            int z = entry.getKey().getZ() + dz;
            if (!isCell(x, y, z)) throw bad("range", "a cell is out of range");
            MultimeshPiece.CellKind kind = entry.getValue();
            int there = get(x, y, z);
            if ((there & KIND) != 0) throw bad("overlap", "the cell " + text(x, y, z) + " is named twice");
            if (kind != MultimeshPiece.CellKind.AIR && (there & RELIEF) != 0
                    || kind == MultimeshPiece.CellKind.HATCH && (there & BESIDE_RELIEF) != 0) {
                throw bad("relief", "faces stand in or before the cell " + text(x, y, z));
            }
            if (kind.closed() && (there & LIGHT) != 0) {
                throw bad("light", "a part or point needs light in the closed cell " + text(x, y, z));
            }
            set(x, y, z, there | kind.ordinal() + 1);
        }
        for (BlockPos cell : ground.relief()) relief(cell.getX() + dx, cell.getY() + dy, cell.getZ() + dz);
        for (BlockPos light : ground.lights()) {
            int x = light.getX() + dx;
            int y = light.getY() + dy;
            int z = light.getZ() + dz;
            if (!isCell(x, y, z)) throw bad("range", "a light cell or the cell of a point is out of range");
            int there = get(x, y, z);
            MultimeshPiece.CellKind kind = kind(there);
            if (kind != null && kind.closed()) {
                throw bad("light", "a part or point needs light in the closed cell " + text(x, y, z));
            }
            set(x, y, z, there | LIGHT);
        }
        if (ground.low() != null) {
            int[] shift = {dx, dy, dz};
            for (int k = 0; k < 3; k++) {
                if (ground.low()[k] + (long) shift[k] * BLOCK < MultimeshReader.LOW_FAR
                        || ground.high()[k] + (long) shift[k] * BLOCK > MultimeshReader.HIGH_FAR) {
                    throw bad("range", "a moving part reaches too far");
                }
            }
        }
    }

    /** Faces of a body stand in this cell, outside the block that draws them. */
    private void relief(int x, int y, int z) {
        MultimeshPiece.CellKind kind = kind(get(x, y, z));
        if (kind != null && kind != MultimeshPiece.CellKind.AIR) {
            throw bad("relief", "faces stand in the cell " + text(x, y, z));
        }
        set(x, y, z, get(x, y, z) | RELIEF);
        for (int side = 0; side < 6; side++) {
            int by = side % 2 == 0 ? 1 : -1;
            int a = x + (side / 2 == 0 ? by : 0);
            int b = y + (side / 2 == 1 ? by : 0);
            int c = z + (side / 2 == 2 ? by : 0);
            int there = get(a, b, c);
            if (kind(there) == MultimeshPiece.CellKind.HATCH || a == 0 && b == 0 && c == 0) {
                throw bad("relief", "faces stand before the cell " + text(a, b, c));
            }
            set(a, b, c, there | BESIDE_RELIEF);
        }
    }

    private static MultimeshPiece.CellKind kind(int there) {
        return (there & KIND) == 0 ? null : MultimeshPiece.CellKind.values()[(there & KIND) - 1];
    }

    private static boolean isCell(int x, int y, int z) {
        return Math.min(x, Math.min(y, z)) >= MultimeshReader.LOW_CELL
                && Math.max(x, Math.max(y, z)) <= MultimeshReader.HIGH_CELL;
    }

    private static int index(int x, int y, int z) {
        return ((x - LOW) * WIDTH + y - LOW) * WIDTH + z - LOW;
    }

    private int get(int x, int y, int z) {
        int index = index(x, y, z);
        byte[] page = pages[index / PAGE];
        return page == null ? 0 : page[index % PAGE];
    }

    private void set(int x, int y, int z, int value) {
        int index = index(x, y, z);
        byte[] page = pages[index / PAGE];
        if (page == null) page = pages[index / PAGE] = new byte[PAGE];
        if (noting) {
            if (notes == noted.length) {
                noted = Arrays.copyOf(noted, notes * 2);
                held = Arrays.copyOf(held, notes * 2);
            }
            noted[notes] = index;
            held[notes++] = page[index % PAGE];
        }
        page[index % PAGE] = (byte) value;
    }

    private void takeUp() {
        while (notes > 0) {
            int index = noted[--notes];
            pages[index / PAGE][index % PAGE] = held[notes];
        }
    }

    private static String text(int x, int y, int z) {
        return "[" + x + ", " + y + ", " + z + "]";
    }

    private MultimeshRefusal bad(String rule, String problem) {
        return new MultimeshRefusal(rule, where, problem);
    }
}
