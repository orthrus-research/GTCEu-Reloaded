package gregtech.client.renderer.look;

import gregtech.api.metatileentity.multiblock.MultimeshShown;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * What must hold between the parts of a multimesh whose words are right: names and sizes, then the faces, the machine at
 * every count ({@link MultimeshAssembly}) and the limits.
 */
@SideOnly(Side.CLIENT)
final class MultimeshChecks {

    private static final int BLOCK = 1024;

    private static final int MAX_IN_CELL = 128;
    private static final int MAX_IN_BODY = 5000;
    private static final int MAX_IN_PART = 1000;
    private static final int MAX_MOVING = 3000;
    private static final int MAX_GROUPS_IN_CELL = 16;
    private static final int MAX_PARTS = 64;
    private static final int MAX_POINTS = 64;

    private static final int MAX_VALUES = 32;
    private static final int MAX_PLACES = 32;
    private static final int MAX_CLASSES = 64;

    /** Parts from a part to its last parent, both counted. */
    private static final int MAX_CHAIN = 8;

    /** A part that stands before another in its piece: the length of its chain and how it moves. */
    private record Chain(int length, MultimeshMotion.Kind kind) {}

    /** Stand for no class in {@link #mostDrawn}: no name is written so. */
    private static final String ANY_CLASS = "*";

    private static final String NONE = "";

    /** A group drawn so many times. Listed and never a key: crafted faces give thousands of groups one hash. */
    private record Drawn(MultimeshGroup group, int times) {}

    private MultimeshChecks() {}

    static void check(MultimeshFile file) {
        references(file);
        sizes(file.sizes());
        file.pieces().forEach((name, piece) -> parents(piece, "pieces." + name));

        Map<String, Set<BlockPos>> relief = new LinkedHashMap<>();
        file.pieces().forEach((name, piece) -> relief.put(name, faces(piece, "pieces." + name)));
        new MultimeshAssembly(file, relief).check();
        budget(file);
    }

    /** Every name used is declared, and every name declared is used. */
    private static void references(MultimeshFile file) {
        Set<String> materials = new HashSet<>();
        Set<String> values = new HashSet<>();
        Set<String> places = new HashSet<>();
        Set<String> classes = new HashSet<>();
        Set<String> tanks = new HashSet<>();
        Set<String> points = new HashSet<>();
        for (MultimeshMaterial material : file.materials().values()) {
            if (material.tank() != null) tanks.add(material.tank());
        }
        for (MultimeshPiece piece : file.pieces().values()) {
            for (MultimeshPoint point : piece.points()) points.add(point.name());
            for (MultimeshPart part : piece.moving()) {
                String value = part.motion().driver().name();
                if (value != null) values.add(value);
                for (MultimeshGroup group : part.groups()) use(group, materials, places, classes);
            }
            for (MultimeshGroup group : piece.body()) {
                use(group, materials, places, classes);
                for (String name : group.faces().keySet()) {
                    MultimeshMaterial material = file.materials().get(name);
                    if (material != null && material.fluid()) {
                        throw bad("fluid", "materials." + name, "the body draws a fluid");
                    }
                }
            }
        }
        Set<String> pieces = new HashSet<>();
        for (MultimeshSize size : file.sizes()) pieces.addAll(size.pieces());
        declared("materials", file.materials().keySet(), materials);
        declared("pieces", file.pieces().keySet(), pieces);
        declared("names.values", new HashSet<>(file.values()), values);
        declared("names.places", new HashSet<>(file.places()), places);
        declared("names.classes", new HashSet<>(file.classes()), classes);
        declared("names.tanks", new HashSet<>(file.tanks()), tanks);
        declared("names.points", new HashSet<>(file.points()), points);
        atMost("names.values", file.values(), MAX_VALUES);
        atMost("names.places", file.places(), MAX_PLACES);
        atMost("names.classes", file.classes(), MAX_CLASSES);
        atMost("names.tanks", file.tanks(), MultimeshShown.TANKS);
    }

    private static void atMost(String where, List<String> names, int most) {
        if (names.size() > most) throw bad("budget", where, names.size() + " names, over " + most);
    }

    private static void use(MultimeshGroup group, Set<String> materials, Set<String> places, Set<String> classes) {
        materials.addAll(group.faces().keySet());
        MultimeshCondition when = group.when();
        if (when == null) return;
        if (when.place() != null) places.add(when.place());
        if (when.empty() != null) places.add(when.empty());
        if (when.type() != null) classes.add(when.type());
    }

    private static void declared(String where, Set<String> declared, Set<String> used) {
        for (String name : used) {
            if (!declared.contains(name)) throw bad("declared", where, name + " is used and not declared");
        }
        for (String name : declared) {
            if (!used.contains(name)) throw bad("declared", where, name + " is declared and not used");
        }
    }

    /** The counts follow each other without a gap, and only a size that repeats covers several. */
    private static void sizes(List<MultimeshSize> sizes) {
        for (int i = 0; i < sizes.size(); i++) {
            MultimeshSize size = sizes.get(i);
            String where = "sizes[" + i + "]";
            if (size.low() > size.high()) throw bad("sizes", where, "the count runs backwards");
            if (i > 0 && size.low() != sizes.get(i - 1).high() + 1) {
                throw bad("sizes", where, "does not start one above the size before it");
            }
            Map<String, Integer> times = new HashMap<>();
            for (String piece : size.pieces()) times.merge(piece, 1, Integer::sum);
            if (size.repeat() == null) {
                if (size.low() != size.high()) throw bad("sizes", where, "covers several counts and repeats nothing");
            } else {
                if (times.getOrDefault(size.repeat(), 0) != 1) {
                    throw bad("sizes", where, size.repeat() + " does not stand once in its pieces");
                }
                if (size.step().equals(BlockPos.ORIGIN)) throw bad("still", where, "the step goes nowhere");
            }
            times.forEach((piece, count) -> {
                if (count > 1) throw bad("twice", where, "the piece " + piece + " stands twice");
            });
        }
    }

    private static void parents(MultimeshPiece piece, String where) {
        Map<String, Chain> seen = new HashMap<>();
        for (int i = 0; i < piece.moving().size(); i++) {
            MultimeshPart part = piece.moving().get(i);
            String at = where + ".moving[" + i + "]";
            int length = 1;
            if (part.parent() != null) {
                Chain above = seen.get(part.parent());
                if (above == null) {
                    throw bad("parent", at, "no part " + part.parent() + " stands before it in the piece");
                }
                if (above.kind() == MultimeshMotion.Kind.STRETCH) {
                    throw bad("parent", at, "the part " + part.parent() + " stretches and carries nothing");
                }
                length += above.length();
                if (length > MAX_CHAIN) throw bad("parent", at, "a chain of over " + MAX_CHAIN + " parts");
            }
            if (seen.put(part.name(), new Chain(length, part.motion().kind())) != null) {
                throw bad("twice", at, "a second part " + part.name());
            }
        }
    }

    /**
     * Checks the faces of a piece.
     *
     * @return the cells outside their blocks that the faces of its body stand in
     */
    private static Set<BlockPos> faces(MultimeshPiece piece, String where) {
        Set<BlockPos> drawn = new HashSet<>();
        piece.cells().forEach((kind, cells) -> {
            if (kind.drawn()) drawn.addAll(cells);
        });
        Set<BlockPos> relief = new HashSet<>();
        for (int i = 0; i < piece.body().size(); i++) {
            MultimeshGroup group = piece.body().get(i);
            String at = where + ".body[" + i + "]";
            if (!drawn.contains(group.cell())) throw bad("owner", at, "the piece draws no slice in the cell");
            group.faces().forEach((material, list) -> {
                for (int k = 0; k < list.size(); k++) {
                    String face = at + ".faces." + material + "[" + k + "]";
                    flatAndConvex(list.get(k), face);
                    BlockPos aside = list.get(k).standsIn();
                    if (aside == null) throw bad("cut", face, "crosses a border of its cell");
                    if (!aside.equals(BlockPos.ORIGIN)) relief.add(group.cell().add(aside));
                }
            });
        }
        for (int i = 0; i < piece.moving().size(); i++) {
            List<MultimeshGroup> groups = piece.moving().get(i).groups();
            for (int k = 0; k < groups.size(); k++) {
                String at = where + ".moving[" + i + "].groups[" + k + "]";
                groups.get(k).faces().forEach((material, list) -> {
                    for (int n = 0; n < list.size(); n++) {
                        flatAndConvex(list.get(n), at + ".faces." + material + "[" + n + "]");
                    }
                });
            }
        }
        return relief;
    }

    /** Exact, in whole numbers: no product leaves 64 bits within the ranges of the format. */
    private static void flatAndConvex(MultimeshFace face, String where) {
        List<MultimeshFace.Corner> p = face.corners();
        long[] normal = cross(edge(p.get(0), p.get(2)), edge(p.get(1), p.get(3)));
        if (normal[0] == 0 && normal[1] == 0 && normal[2] == 0) throw bad("convex", where, "has no area");
        long[] side = edge(p.get(0), p.get(1));
        if (normal[0] * side[0] + normal[1] * side[1] + normal[2] * side[2] != 0) {
            throw bad("flat", where, "is not flat");
        }
        int axis = 0;
        for (int k = 1; k < 3; k++) {
            if (Math.abs(normal[k]) > Math.abs(normal[axis])) axis = k;
        }
        for (int k = 0; k < 4; k++) {
            long turn = cross(edge(p.get(k), p.get((k + 1) % 4)), edge(p.get((k + 1) % 4), p.get((k + 2) % 4)))[axis];
            if (Long.signum(turn) != Long.signum(normal[axis])) throw bad("convex", where, "is not strictly convex");
        }
    }

    private static long[] edge(MultimeshFace.Corner from, MultimeshFace.Corner to) {
        return new long[] {to.x() - from.x(), to.y() - from.y(), to.z() - from.z()};
    }

    private static long[] cross(long[] a, long[] b) {
        return new long[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static void budget(MultimeshFile file) {
        file.pieces().forEach((name, piece) -> {
            // groups that read the same are still drawn one over the other
            Map<BlockPos, List<MultimeshGroup>> cells = new HashMap<>();
            for (MultimeshGroup group : piece.body()) {
                cells.computeIfAbsent(group.cell(), cell -> new ArrayList<>()).add(group);
            }
            cells.values().forEach(groups -> {
                if (groups.size() > MAX_GROUPS_IN_CELL) {
                    throw bad(
                            "budget",
                            "pieces." + name,
                            groups.size() + " groups for one cell, over " + MAX_GROUPS_IN_CELL);
                }
                List<Drawn> still = groups.stream()
                        .filter(group -> !group.stateGroup())
                        .map(group -> new Drawn(group, 1))
                        .toList();
                limit(mostDrawn(still), MAX_IN_CELL, "pieces." + name, "faces in one cell");
            });
            for (MultimeshPart part : piece.moving()) {
                List<Drawn> groups =
                        part.groups().stream().map(group -> new Drawn(group, 1)).toList();
                limit(mostDrawn(groups), MAX_IN_PART, "pieces." + name, "faces in the part " + part.name());
            }
        });
        for (int i = 0; i < file.sizes().size(); i++) budget(file, file.sizes().get(i), "sizes[" + i + "]");
    }

    /** The limits of a whole machine, at the largest count of a size. */
    private static void budget(MultimeshFile file, MultimeshSize size, String where) {
        long parts = 0;
        long points = 0;
        List<Drawn> still = new ArrayList<>();
        List<Drawn> moving = new ArrayList<>();
        for (String name : size.pieces()) {
            int times = name.equals(size.repeat()) ? size.high() : 1;
            MultimeshPiece piece = file.pieces().get(name);
            parts += (long) times * piece.moving().size();
            points += (long) times * piece.points().size();
            for (MultimeshGroup group : piece.body()) {
                (group.stateGroup() ? moving : still).add(new Drawn(group, times));
            }
            for (MultimeshPart part : piece.moving()) {
                for (MultimeshGroup group : part.groups()) moving.add(new Drawn(group, times));
            }
        }
        limit(parts, MAX_PARTS, where, "moving parts at its largest count");
        limit(points, MAX_POINTS, where, "points at its largest count");
        limit(mostDrawn(still), MAX_IN_BODY, where, "faces in the body at its largest count");
        limit(mostDrawn(moving), MAX_MOVING, where, "moving faces at its largest count");
    }

    private static void limit(long found, int limit, String where, String what) {
        if (found > limit) throw bad("budget", where, found + " " + what + ", over " + limit);
    }

    /** @return the most faces drawn at once, over every state and every fitting, of groups drawn so many times */
    private static long mostDrawn(List<Drawn> groups) {
        long best = 0;
        for (MultimeshCondition.State state : MultimeshCondition.State.values()) {
            long total = 0;
            Map<String, Map<String, Long>> places = new HashMap<>();
            for (Drawn drawn : groups) {
                MultimeshCondition when = drawn.group().when();
                if (when != null && when.states() != null && !when.states().contains(state)) continue;
                long faces = (long) drawn.times() * drawn.group().size();
                if (when != null && when.place() != null) {
                    String type = when.type() == null ? ANY_CLASS : when.type();
                    places.computeIfAbsent(when.place(), place -> new HashMap<>())
                            .merge(type, faces, Long::sum);
                } else if (when != null && when.empty() != null) {
                    places.computeIfAbsent(when.empty(), place -> new HashMap<>())
                            .merge(NONE, faces, Long::sum);
                } else {
                    total += faces;
                }
            }
            for (Map<String, Long> place : places.values()) {
                long any = place.getOrDefault(ANY_CLASS, 0L);
                long most = Math.max(place.getOrDefault(NONE, 0L), any);
                for (Map.Entry<String, Long> type : place.entrySet()) {
                    if (!type.getKey().equals(NONE) && !type.getKey().equals(ANY_CLASS)) {
                        most = Math.max(most, any + type.getValue());
                    }
                }
                total += most;
            }
            best = Math.max(best, total);
        }
        return best;
    }

    private static MultimeshRefusal bad(String rule, String where, String problem) {
        return new MultimeshRefusal(rule, where, problem);
    }
}
