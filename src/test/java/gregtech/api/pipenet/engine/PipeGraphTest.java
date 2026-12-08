package gregtech.api.pipenet.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The graph is checked against a second, slow way of getting the same answers: a plain description of the pipes, from
 * which joins and cheapest routes are worked out from nothing every time.
 */
class PipeGraphTest {

    private static final int[] DX = {0, 0, 0, 0, -1, 1};
    private static final int[] DY = {-1, 1, 0, 0, 0, 0};
    private static final int[] DZ = {0, 0, -1, 1, 0, 0};
    private static final long NO_BOUND = Long.MAX_VALUE;

    private record At(int x, int y, int z) {
        At to(int face) {
            return new At(x + DX[face], y + DY[face], z + DZ[face]);
        }
    }

    /** What is known of one pipe, kept apart from the graph. */
    private static final class Spec {
        int open;
        int blocked;
        int endpoints;
        int mark;
        long weight;
        int kind;

        Spec copy() {
            Spec copy = new Spec();
            copy.open = open;
            copy.blocked = blocked;
            copy.endpoints = endpoints;
            copy.mark = mark;
            copy.weight = weight;
            copy.kind = kind;
            return copy;
        }
    }

    /** A route as the tests compare it. */
    private record Found(At target, int face, long cost, int pipes) {}

    private static boolean joined(Map<At, Spec> pipes, At at, int face) {
        Spec self = pipes.get(at);
        Spec other = pipes.get(at.to(face));
        return other != null
                && (self.open & (1 << face)) != 0
                && (other.open & (1 << (face ^ 1))) != 0
                && (self.mark == other.mark || self.mark == 0 || other.mark == 0);
    }

    /** Every route from {@code source}, by relaxing every join until nothing gets cheaper. */
    private static List<Found> slowRoutes(Map<At, Spec> pipes, At source) {
        Map<At, long[]> best = new HashMap<>();
        best.put(source, new long[] {pipes.get(source).weight, 1});
        boolean improved = true;
        while (improved) {
            improved = false;
            for (At at : new ArrayList<>(best.keySet())) {
                long[] here = best.get(at);
                for (int face = 0; face < 6; face++) {
                    if (!joined(pipes, at, face)) continue;
                    At next = at.to(face);
                    Spec other = pipes.get(next);
                    if ((other.blocked & (1 << (face ^ 1))) != 0) continue;
                    long cost = here[0] + other.weight;
                    long count = here[1] + 1;
                    long[] known = best.get(next);
                    if (known == null || cost < known[0] || (cost == known[0] && count < known[1])) {
                        best.put(next, new long[] {cost, count});
                        improved = true;
                    }
                }
            }
        }
        List<Found> routes = new ArrayList<>();
        for (Map.Entry<At, long[]> reached : best.entrySet()) {
            Spec spec = pipes.get(reached.getKey());
            for (int face = 0; face < 6; face++) {
                int bit = 1 << face;
                if ((spec.endpoints & bit) == 0 || (spec.open & bit) == 0 || joined(pipes, reached.getKey(), face)) {
                    continue;
                }
                routes.add(new Found(reached.getKey(), face, reached.getValue()[0], (int) reached.getValue()[1]));
            }
        }
        return routes;
    }

    private static final Comparator<Found> ANY_FIXED_ORDER = Comparator.comparingLong(Found::cost)
            .thenComparingInt(Found::pipes)
            .thenComparingInt((Found found) -> found.target().x())
            .thenComparingInt(found -> found.target().y())
            .thenComparingInt(found -> found.target().z())
            .thenComparingInt(Found::face);

    private static PipeGraph build(Map<At, Spec> pipes, List<At> order) {
        PipeGraph graph = new PipeGraph();
        for (At at : order) {
            Spec spec = pipes.get(at);
            PipeNode node = graph.add(at.x(), at.y(), at.z(), spec.open, spec.blocked, spec.mark, spec.weight);
            graph.setKind(node, kindOf(spec));
            for (int face = 0; face < 6; face++) {
                if ((spec.endpoints & (1 << face)) != 0) graph.setEndpoint(node, face, true);
            }
        }
        return graph;
    }

    private static List<Route> allRoutes(PipeGraph graph, At source) {
        RouteSearch search = graph.routes(graph.at(source.x(), source.y(), source.z()));
        List<Route> routes = new ArrayList<>();
        for (Route route = search.get(0, NO_BOUND); route != null; route = search.get(routes.size(), NO_BOUND)) {
            routes.add(route);
        }
        return routes;
    }

    private static Found found(Route route) {
        return new Found(new At(route.target.x, route.target.y, route.target.z), route.face, route.cost, route.pipes);
    }

    private static List<At> pathOf(Route route) {
        List<At> path = new ArrayList<>();
        for (PipeNode node : route.path()) path.add(new At(node.x, node.y, node.z));
        return path;
    }

    /** Checks the graph's routes from one pipe against the slow ones, and that every path is a real way there. */
    private static List<Route> checkRoutes(Map<At, Spec> pipes, PipeGraph graph, At source, String when) {
        List<Route> routes = allRoutes(graph, source);
        List<Found> got = new ArrayList<>();
        Found before = null;
        for (Route route : routes) {
            Found found = found(route);
            if (before != null) {
                assertTrue(
                        before.cost() < found.cost()
                                || (before.cost() == found.cost() && before.pipes() <= found.pipes()),
                        when + ": routes come cheapest first, then shortest: " + before + " then " + found);
            }
            before = found;
            got.add(found);
            List<At> path = pathOf(route);
            assertEquals(found.pipes(), path.size(), when + ": the path has as many pipes as the route says");
            assertEquals(source, path.get(0), when + ": the path starts at the source");
            assertEquals(found.target(), path.get(path.size() - 1), when + ": the path ends at the target");
            long cost = 0;
            for (int i = 0; i < path.size(); i++) {
                cost += pipes.get(path.get(i)).weight;
                if (i == 0) continue;
                int face = -1;
                for (int f = 0; f < 6; f++) if (path.get(i - 1).to(f).equals(path.get(i))) face = f;
                assertTrue(face >= 0, when + ": the path moves one pipe at a time");
                assertTrue(joined(pipes, path.get(i - 1), face), when + ": the path crosses only joins");
                assertEquals(
                        0, pipes.get(path.get(i)).blocked & (1 << (face ^ 1)), when + ": no blocked face is entered");
            }
            assertEquals(found.cost(), cost, when + ": the path's weights add up to the route's cost");
            checkJunctionFaces(route, path, when);
        }
        List<Found> expected = slowRoutes(pipes, source);
        expected.sort(ANY_FIXED_ORDER);
        assertEquals(expected, got, when + ": routes from " + source + ", in the order that is promised");

        // with every pipe made a junction there are no runs: the routes, their order and their ways must be the same
        List<At> all = new ArrayList<>(pipes.keySet());
        PipeGraph withoutRuns = build(pipes, all);
        withoutRuns.forEach(withoutRuns::pin);
        List<Route> plain = allRoutes(withoutRuns, source);
        assertEquals(plain.size(), routes.size(), when);
        for (int r = 0; r < routes.size(); r++) {
            assertEquals(found(plain.get(r)), found(routes.get(r)), when + ": runs change no route");
            assertEquals(pathOf(plain.get(r)), pathOf(routes.get(r)), when + ": runs change no route's way");
        }
        return routes;
    }

    /**
     * Checks, junction by junction from the far end of a route back, that the face each is said to be entered by and
     * the face the one before it is said to be left by are the faces the route's way really crosses there, whichever
     * way a run between the two is crossed.
     */
    private static void checkJunctionFaces(Route route, List<At> path, String when) {
        RouteSearch search = route.search();
        int index = path.size() - 1;
        for (int place = route.end(); search.before(place) >= 0; place = search.before(place)) {
            assertEquals(path.get(index), at(search.pipe(place)), when + ": the junctions lie on the path in order");
            At entered = path.get(index);
            assertEquals(
                    path.get(index - 1),
                    entered.to(search.enteredBy(place)),
                    when + ": a junction is entered by the face towards the pipe before it");
            int back = index
                    - 1
                    - (search.run(place) == null ? 0 : search.run(place).length());
            At left = path.get(back);
            assertEquals(left, at(search.pipe(search.before(place))), when + ": a run lies between two junctions");
            assertEquals(
                    path.get(back + 1),
                    left.to(search.leftBy(place)),
                    when + ": a junction is left by the face towards the pipe after it");
            index = back;
        }
        assertEquals(0, index, when + ": the junctions end at the source");
    }

    /** The kind as the graph is told it: nothing said for the usual kind, as an owner with one kind of pipe would. */
    private static Object kindOf(Spec spec) {
        return spec.kind == 0 ? null : "kind " + spec.kind;
    }

    private static At at(PipeNode node) {
        return new At(node.x, node.y, node.z);
    }

    private static int joins(Map<At, Spec> pipes, At at) {
        int joins = 0;
        for (int face = 0; face < 6; face++) if (joined(pipes, at, face)) joins |= 1 << face;
        return joins;
    }

    /** The pipes made junctions for good and those held as junctions for now, together. */
    private static Set<At> junctions(Set<At> pinned, Set<At> held) {
        Set<At> all = new HashSet<>(pinned);
        all.addAll(held);
        return all;
    }

    /** Whether a pipe may be inside a run, worked out from what is known of the pipes and not from the graph. */
    private static boolean inside(Map<At, Spec> pipes, Set<At> pinned, At at) {
        Spec spec = pipes.get(at);
        int joins = joins(pipes, at);
        if (pinned.contains(at) || spec.blocked != 0 || spec.open != joins || Integer.bitCount(joins) != 2) {
            return false;
        }
        for (int face = 0; face < 6; face++) {
            if ((joins & (1 << face)) != 0 && pipes.get(at.to(face)).kind != spec.kind) return false;
        }
        return true;
    }

    /** Checks every run that stands: its pipes may all be inside a run, follow one another, and end at junctions. */
    private static int checkRuns(Map<At, Spec> pipes, PipeGraph graph, Set<At> pinned, String when) {
        Set<Run> runs = new HashSet<>();
        graph.forEach(node -> {
            Run run = node.run();
            if (run != null) {
                assertSame(node, run.pipe(node.placeInRun()), when + ": a pipe knows its place in its run");
                runs.add(run);
            }
        });
        for (Run run : runs) {
            if (run.payload == null) run.payload = "kept for " + run;
            long cost = 0;
            for (int place = 0; place < run.length(); place++) {
                At here = at(run.pipe(place));
                assertTrue(inside(pipes, pinned, here), when + ": " + here + " may not be inside a run");
                cost += pipes.get(here).weight;
                int beyond = 0;
                for (int face = 0; face < 6; face++) {
                    if (!joined(pipes, here, face)) continue;
                    At next = here.to(face);
                    boolean inRun = (place > 0 && next.equals(at(run.pipe(place - 1))))
                            || (place < run.length() - 1 && next.equals(at(run.pipe(place + 1))));
                    if (inRun) continue;
                    beyond++;
                    assertFalse(inside(pipes, pinned, next), when + ": " + run + " stops short of " + next);
                }
                int ends = (place == 0 ? 1 : 0) + (place == run.length() - 1 ? 1 : 0);
                assertEquals(ends, beyond, when + ": the pipes of " + run + " follow one another");
            }
            assertEquals(cost, run.cost(), when + ": the cost of " + run);
        }
        return runs.size();
    }

    private static Map<At, Spec> random(Random random, int sx, int sy, int sz, double fill) {
        Map<At, Spec> pipes = new HashMap<>();
        for (int x = 0; x < sx; x++) {
            for (int y = 0; y < sy; y++) {
                for (int z = 0; z < sz; z++) {
                    if (random.nextDouble() < fill) pipes.put(new At(x, y, z), randomSpec(random));
                }
            }
        }
        return pipes;
    }

    private static Spec randomSpec(Random random) {
        Spec spec = new Spec();
        // mostly open faces, so that groups are large enough to have rings and many ways round
        spec.open = random.nextInt(64) | random.nextInt(64);
        spec.blocked = random.nextInt(8) == 0 ? 1 << random.nextInt(6) : 0;
        spec.endpoints = random.nextInt(3) == 0 ? random.nextInt(64) : 0;
        spec.mark = random.nextInt(6) == 0 ? 1 + random.nextInt(2) : 0;
        spec.weight = random.nextInt(4);
        spec.kind = random.nextInt(8) == 0 ? 1 : 0;
        return spec;
    }

    /** Closes, on some pipes, the faces no pipe is joined at, so that long plain stretches form. */
    private static void tidy(Map<At, Spec> pipes, Random random, double share) {
        for (At at : new ArrayList<>(pipes.keySet())) {
            if (random.nextDouble() < share) pipes.get(at).open = joins(pipes, at);
        }
    }

    @Test
    void routesMatchTheSlowSearchOnRandomNetworks() {
        Random random = new Random(20261207);
        int runsSeen = 0;
        for (int round = 0; round < 300; round++) {
            Map<At, Spec> pipes = random(random, 5, 3, 5, 0.3 + random.nextDouble() * 0.6);
            if (pipes.isEmpty()) continue;
            if (round % 3 != 0) tidy(pipes, random, round % 3 == 1 ? 0.6 : 0.95);
            List<At> order = new ArrayList<>(pipes.keySet());
            order.sort(Comparator.comparingInt(At::x).thenComparingInt(At::y).thenComparingInt(At::z));
            PipeGraph graph = build(pipes, order);
            Set<At> pinned = new HashSet<>();
            List<At> shuffled = new ArrayList<>(order);
            Collections.shuffle(shuffled, random);
            PipeGraph other = build(pipes, shuffled);
            for (int i = 0; i < 6; i++) {
                At source = order.get(random.nextInt(order.size()));
                pinned.add(source);
                List<Route> routes = checkRoutes(pipes, graph, source, "round " + round);
                runsSeen += checkRuns(pipes, graph, pinned, "round " + round);
                List<Route> again = allRoutes(other, source);
                assertEquals(routes.size(), again.size());
                for (int r = 0; r < routes.size(); r++) {
                    assertEquals(
                            found(routes.get(r)), found(again.get(r)), "the order pipes were added in changes nothing");
                    assertEquals(pathOf(routes.get(r)), pathOf(again.get(r)), "nor does it change the way taken");
                }
            }
        }
        assertTrue(runsSeen > 500, "the networks have runs to check: " + runsSeen);
    }

    /**
     * Routes that cost the same and cross as many pipes come in the order of where they end, and that order is of
     * the numbers as they are: below nought before above it, on every axis, out to the least and the greatest.
     */
    @Test
    void equalRoutesAreOrderedByWhereTheyEndBelowNoughtAndAtTheEndsOfTheNumbersToo() {
        Random random = new Random(26);
        int[][] shifts = {
            {-2, -1, -2},
            {Integer.MIN_VALUE + 1, Integer.MIN_VALUE + 1, Integer.MIN_VALUE + 1},
            {Integer.MAX_VALUE - 6, Integer.MAX_VALUE - 4, Integer.MAX_VALUE - 6},
            {-3, Integer.MAX_VALUE - 4, Integer.MIN_VALUE + 1},
        };
        int tied = 0;
        for (int round = 0; round < 120; round++) {
            Map<At, Spec> unmoved = random(random, 5, 3, 5, 0.4 + random.nextDouble() * 0.5);
            if (unmoved.isEmpty()) continue;
            int[] shift = shifts[round % shifts.length];
            Map<At, Spec> pipes = new HashMap<>();
            for (Map.Entry<At, Spec> pipe : unmoved.entrySet()) {
                At at = pipe.getKey();
                Spec spec = pipe.getValue();
                // nothing weighs anything, so that many routes tie and where they end decides
                spec.weight = 0;
                pipes.put(new At(at.x() + shift[0], at.y() + shift[1], at.z() + shift[2]), spec);
            }
            List<At> order = new ArrayList<>(pipes.keySet());
            Collections.shuffle(order, random);
            PipeGraph graph = build(pipes, order);
            for (int i = 0; i < 4; i++) {
                List<Route> routes =
                        checkRoutes(pipes, graph, order.get(random.nextInt(order.size())), "round " + round);
                for (int r = 1; r < routes.size(); r++) {
                    if (routes.get(r).pipes == routes.get(r - 1).pipes) tied++;
                }
            }
        }
        assertTrue(tied > 500, "there are ties for where a route ends to decide: " + tied);
    }

    @Test
    void aGraphThatIsEditedAnswersAsOneBuiltFromNothing() {
        Random random = new Random(7);
        Set<Run> ended = new HashSet<>();
        int runsSeen = 0;
        for (int round = 0; round < 40; round++) {
            // every other round in a world two pipes wide, where lines are long and often cut and mended
            int sx = round % 2 == 0 ? 4 : 10;
            int sy = round % 2 == 0 ? 3 : 1;
            int sz = round % 2 == 0 ? 4 : 2;
            Map<At, Spec> pipes = random(random, sx, sy, sz, round % 2 == 0 ? 0.5 : 0.8);
            tidy(pipes, random, 0.8);
            List<At> order = new ArrayList<>(pipes.keySet());
            PipeGraph graph = build(pipes, order);
            Set<At> pinned = new HashSet<>();
            Set<At> held = new HashSet<>();
            graph.onRunEnded(run -> {
                assertTrue(run.ended(), "the owner is told of a run that has ended");
                assertNotNull(run.payload, "and only of one it kept something for");
                assertTrue(ended.add(run), "once");
            });
            for (int step = 0; step < 120; step++) {
                At at = new At(random.nextInt(sx), random.nextInt(sy), random.nextInt(sz));
                edit(random, pipes, graph, pinned, held, at);
                if (pipes.isEmpty()) continue;
                List<At> now = new ArrayList<>(pipes.keySet());
                Collections.shuffle(now, random);
                PipeGraph fresh = build(pipes, now);
                assertEquals(pipes.size(), graph.size());
                assertEquals(openToOthers(pipes), openToOthers(graph), "round " + round + " step " + step);
                for (int i = 0; i < 3; i++) {
                    // a search makes the pipe it starts at a junction for good, so mostly start at what is one already
                    At source = now.get(random.nextInt(now.size()));
                    for (int tries = 0; tries < 8 && inside(pipes, junctions(pinned, held), source); tries++) {
                        source = now.get(random.nextInt(now.size()));
                    }
                    String when = "round " + round + " step " + step;
                    checkRuns(pipes, graph, junctions(pinned, held), when + ", before asking");
                    pinned.add(source);
                    List<Route> routes = checkRoutes(pipes, graph, source, when);
                    runsSeen += checkRuns(pipes, graph, junctions(pinned, held), when);
                    List<Route> expected = allRoutes(fresh, source);
                    assertEquals(expected.size(), routes.size(), when);
                    for (int r = 0; r < routes.size(); r++) {
                        assertEquals(
                                found(expected.get(r)),
                                found(routes.get(r)),
                                when + ": the same routes in the same order");
                        assertEquals(pathOf(expected.get(r)), pathOf(routes.get(r)), when + ": by the same way");
                    }
                    PipeNode sourceNode = graph.at(source.x(), source.y(), source.z());
                    assertEquals(
                            fresh.groupSize(fresh.at(source.x(), source.y(), source.z())),
                            graph.groupSize(sourceNode),
                            when);
                }
            }
        }
        assertTrue(runsSeen > 500, "the edited networks have runs to check: " + runsSeen);
        assertTrue(ended.size() > 100, "and edits that end them: " + ended.size());
    }

    /** The pipes with a face that is open and that no pipe is joined at, as the test knows them. */
    private static Set<At> openToOthers(Map<At, Spec> pipes) {
        Set<At> open = new HashSet<>();
        for (Map.Entry<At, Spec> pipe : pipes.entrySet()) {
            if ((pipe.getValue().open & ~joins(pipes, pipe.getKey())) != 0) open.add(pipe.getKey());
        }
        return open;
    }

    /** The pipes the graph passes as open to others, each of which it must pass once. */
    private static Set<At> openToOthers(PipeGraph graph) {
        Set<At> open = new HashSet<>();
        graph.forEachOpenToOthers(node -> assertTrue(open.add(at(node)), node + " is passed once"));
        return open;
    }

    /** Makes one random change at a position, to the pipes as the test knows them and to the graph alike. */
    private static void edit(Random random, Map<At, Spec> pipes, PipeGraph graph, Set<At> pinned, Set<At> held, At at) {
        Spec spec = pipes.get(at);
        PipeNode node = graph.at(at.x(), at.y(), at.z());
        assertEquals(spec == null, node == null);
        if (spec == null) {
            spec = randomSpec(random);
            spec.endpoints = 0;
            if (random.nextBoolean()) {
                // a pipe put in to carry a line on: open only where another pipe looks at it
                int towards = 0;
                for (int face = 0; face < 6; face++) {
                    Spec other = pipes.get(at.to(face));
                    if (other != null && (other.open & (1 << (face ^ 1))) != 0) towards |= 1 << face;
                }
                spec.open = towards;
                spec.blocked = 0;
            }
            pipes.put(at, spec);
            node = graph.add(at.x(), at.y(), at.z(), spec.open, spec.blocked, spec.mark, spec.weight);
            graph.setKind(node, kindOf(spec));
        } else {
            switch (random.nextInt(13)) {
                case 0 -> {
                    pipes.remove(at);
                    pinned.remove(at);
                    held.remove(at);
                    graph.remove(node);
                }
                case 7 -> {
                    spec.kind = random.nextInt(2);
                    graph.setKind(node, kindOf(spec));
                }
                case 8 -> {
                    if (random.nextInt(4) == 0) {
                        pinned.add(at);
                        graph.pin(node);
                    } else if (held.contains(at)) {
                        held.remove(at);
                        graph.hold(node, false);
                    } else {
                        held.add(at);
                        graph.hold(node, true);
                    }
                }
                case 9, 10, 11, 12 -> {
                    spec.open = joins(pipes, at);
                    spec.blocked = 0;
                    graph.setOpen(node, spec.open);
                    graph.setBlocked(node, 0);
                }
                case 1 -> {
                    spec.open ^= 1 << random.nextInt(6);
                    graph.setOpen(node, spec.open);
                }
                case 2 -> {
                    spec.blocked ^= 1 << random.nextInt(6);
                    graph.setBlocked(node, spec.blocked);
                }
                case 3 -> {
                    spec.mark = random.nextInt(3);
                    graph.setMark(node, spec.mark);
                }
                case 4 -> {
                    spec.weight = random.nextInt(4);
                    graph.setWeight(node, spec.weight);
                }
                default -> {
                    int face = random.nextInt(6);
                    spec.endpoints ^= 1 << face;
                    graph.setEndpoint(node, face, (spec.endpoints & (1 << face)) != 0);
                }
            }
        }
    }

    /**
     * A search stands through a change that touched nothing it had looked at, and goes on from where it was. Searches
     * from the same pipes are kept in hand here through many changes, each asked for some of its routes after every
     * change, and what they answer is what a graph built from nothing answers: the same routes, in the same order,
     * by the same ways.
     */
    @Test
    void aSearchKeptThroughChangesAnswersAsOneMadeAfterThem() {
        Random random = new Random(11);
        int kept = 0;
        int keptAndWentOn = 0;
        int remade = 0;
        for (int round = 0; round < 36; round++) {
            // flat and wide, so that most changes are far from most searches
            int sx = round % 3 == 0 ? 40 : 14;
            int sy = round % 3 == 2 ? 2 : 1;
            int sz = round % 3 == 0 ? 2 : 14;
            Map<At, Spec> pipes = random(random, sx, sy, sz, 0.8);
            // most pipes open towards every pipe beside them and unmarked, so that nearly all are one group
            for (Map.Entry<At, Spec> pipe : pipes.entrySet()) {
                if (random.nextInt(8) == 0) continue;
                pipe.getValue().mark = 0;
                for (int face = 0; face < 6; face++) {
                    if (pipes.containsKey(pipe.getKey().to(face))) pipe.getValue().open |= 1 << face;
                }
            }
            tidy(pipes, random, 0.9);
            if (pipes.size() < 20) continue;
            PipeGraph graph = build(pipes, new ArrayList<>(pipes.keySet()));
            Set<At> pinned = new HashSet<>();
            Set<At> held = new HashSet<>();
            List<At> sources = new ArrayList<>(pipes.keySet());
            Collections.shuffle(sources, random);
            sources = new ArrayList<>(sources.subList(0, 10));
            Map<At, RouteSearch> inHand = new HashMap<>();
            Map<RouteSearch, Integer> asked = new HashMap<>();
            for (int step = 0; step < 100; step++) {
                At at = new At(random.nextInt(sx), random.nextInt(sy), random.nextInt(sz));
                // sources stay: a search whose pipe is gone has nothing to be compared with
                if (sources.contains(at) && step % 7 != 0) continue;
                edit(random, pipes, graph, pinned, held, at);
                sources.removeIf(source -> !pipes.containsKey(source));
                if (sources.isEmpty()) break;
                List<At> now = new ArrayList<>(pipes.keySet());
                Collections.shuffle(now, random);
                PipeGraph fresh = build(pipes, now);
                String when = "round " + round + " step " + step;
                for (At source : sources) {
                    if (random.nextInt(3) == 0) continue; // not every search is asked after every change
                    pinned.add(source);
                    RouteSearch search = graph.routes(graph.at(source.x(), source.y(), source.z()));
                    boolean same = inHand.put(source, search) == search;
                    List<Route> expected = allRoutes(fresh, source);
                    int before = asked.getOrDefault(search, 0);
                    // some of its routes, sometimes all and one past the last, and never fewer than it gave before
                    int want = Math.max(before, random.nextInt(expected.size() + 2));
                    for (int index = 0; index < want; index++) {
                        Route route = search.get(index, NO_BOUND);
                        if (index >= expected.size()) {
                            assertNull(route, when + ": no route past the last, from " + source);
                            continue;
                        }
                        assertNotNull(route, when + ": route " + index + " from " + source);
                        assertEquals(found(expected.get(index)), found(route), when + ": from " + source);
                        assertEquals(pathOf(expected.get(index)), pathOf(route), when + ": the way from " + source);
                    }
                    asked.put(search, Math.min(want, expected.size() + 1));
                    if (same) {
                        kept++;
                        if (want > before) keptAndWentOn++;
                    } else {
                        remade++;
                    }
                    assertFalse(search.stale(), when);
                }
                checkRuns(pipes, graph, junctions(pinned, held), when);
            }
        }
        assertTrue(remade > 5000, "changes near a search make it anew: " + remade);
        assertTrue(kept > remade * 3 / 2, "most changes leave a search standing: " + kept + " to " + remade);
        assertTrue(keptAndWentOn > 3500, "and it goes on finding routes afterwards: " + keptAndWentOn);
    }

    /** A line of pipes along x from 0, each open to both sides, the last one with an endpoint on its east face. */
    private static PipeGraph line(int length, long weight) {
        PipeGraph graph = new PipeGraph();
        for (int x = 0; x < length; x++) graph.add(x, 0, 0, 0b110000, 0, 0, weight);
        graph.setEndpoint(graph.at(length - 1, 0, 0), 5, true);
        return graph;
    }

    @Test
    void aSearchGoesNoFurtherThanItIsAskedTo() {
        PipeGraph graph = line(1000, 1);
        for (int x = 9; x < 1000; x += 10) {
            PipeNode node = graph.at(x, 0, 0);
            graph.setOpen(node, node.open() | 0b000010);
            graph.setEndpoint(node, 1, true);
        }
        RouteSearch search = graph.routes(graph.at(0, 0, 0));
        Route first = search.get(0, NO_BOUND);
        assertEquals(10, first.cost);
        assertEquals(2, search.explored(), "the first route is found at the first junction after the source");
        assertNull(search.get(1, 20), "the second route costs 20, which is not under 20");
        assertEquals(2, search.explored(), "a bound stops the search");
        assertEquals(20, search.get(1, 21).cost);
        assertSame(first, search.get(0, NO_BOUND), "a route found stays the route at its place");
        assertSame(search, graph.routes(graph.at(0, 0, 0)), "nothing changed, so the search is kept");
    }

    @Test
    void aSearchInHandGoesStaleAndKeepsWhatItFound() {
        PipeGraph graph = line(30, 1);
        PipeNode near = graph.at(4, 0, 0);
        graph.setOpen(near, near.open() | 0b000010);
        graph.setEndpoint(near, 1, true);
        PipeNode source = graph.at(0, 0, 0);
        RouteSearch search = graph.routes(source);
        Route first = search.get(0, NO_BOUND);
        assertSame(near, first.target);
        assertFalse(search.stale());

        graph.remove(graph.at(10, 0, 0));
        assertTrue(search.stale(), "a pipe was taken out of the group");
        assertSame(first, search.get(0, NO_BOUND), "what was found is still there to read");
        assertEquals(5, first.path().length);
        assertNull(search.get(1, NO_BOUND), "a stale search finds nothing more");

        RouteSearch fresh = graph.routes(source);
        assertNotSame(search, fresh);
        assertNotNull(fresh.get(0, NO_BOUND));
        assertNull(fresh.get(1, NO_BOUND), "the far endpoint is cut off");
        assertEquals(10, graph.groupSize(source));
        assertEquals(19, graph.groupSize(graph.at(11, 0, 0)));
    }

    @Test
    void anEndpointThatAppearsMakesTheSearchesThatHadComeByItStaleWithoutAnyPipeChanging() {
        PipeGraph graph = line(10, 1);
        PipeNode source = graph.at(0, 0, 0);
        RouteSearch search = graph.routes(source);
        assertEquals(10, search.get(0, NO_BOUND).cost);
        PipeNode middle = graph.at(5, 0, 0);
        graph.setOpen(middle, middle.open() | 0b000010);
        assertTrue(search.stale(), "a face opened on a stretch the search had crossed");
        RouteSearch afterOpening = graph.routes(source);
        assertEquals(10, afterOpening.get(0, NO_BOUND).cost, "past the open face, where nothing takes anything yet");
        graph.setEndpoint(middle, 1, true);
        assertTrue(afterOpening.stale(), "it had come by the pipe where the endpoint appeared");
        assertEquals(6, graph.routes(source).get(0, NO_BOUND).cost, "the nearer endpoint now comes first");
        graph.setEndpoint(middle, 1, true);
        assertFalse(graph.routes(source).stale(), "saying the same again changes nothing");
    }

    /**
     * A search goes only as far as it is asked to, and a change beyond that is nothing to it: it stands, keeps what
     * its owner worked out, and when it comes to where the change was it finds things as they are now.
     */
    @Test
    void aChangeBeyondWhatASearchHasReachedLeavesItStanding() {
        PipeGraph graph = line(60, 1);
        for (int x = 9; x < 50; x += 10) {
            PipeNode node = graph.at(x, 0, 0);
            graph.setOpen(node, node.open() | 0b000010);
            graph.setEndpoint(node, 1, true);
        }
        PipeNode source = graph.at(0, 0, 0);
        RouteSearch search = graph.routes(source);
        assertEquals(10, search.get(0, NO_BOUND).cost);
        search.memo = "worked out";
        int explored = search.explored();

        // the search has looked as far as the second tap, at 19. Beyond it: the tap at 39 stops taking, a pipe
        // between 39 and 49 gets heavier, and one past 49 is taken out
        graph.setEndpoint(graph.at(39, 0, 0), 1, false);
        graph.setWeight(graph.at(45, 0, 0), 5);
        graph.remove(graph.at(55, 0, 0));
        assertFalse(search.stale(), "none of it was anything the search had reached");
        assertSame(search, graph.routes(source));
        assertEquals("worked out", search.memo);
        assertEquals(explored, search.explored(), "and making sure of that explored nothing");
        assertEquals(20, search.get(1, NO_BOUND).cost);
        assertEquals(30, search.get(2, NO_BOUND).cost);
        Route beyond = search.get(3, NO_BOUND);
        assertSame(graph.at(49, 0, 0), beyond.target, "the tap at 39 takes nothing now");
        assertEquals(54, beyond.cost, "and the way to the next is over the heavier pipe");
        assertNull(search.get(4, NO_BOUND), "the end of the line is cut off");
        assertEquals(55, graph.groupSize(source));

        // a stretch counts as looked at from the junctions at its ends: the search has been to 49, so a change
        // between 49 and the gap is one to it, though no route of its goes there
        graph.setWeight(graph.at(52, 0, 0), 2);
        assertTrue(search.stale());
        assertEquals(10, search.get(0, NO_BOUND).cost, "what it had found is still there to read");
        RouteSearch fresh = graph.routes(source);
        assertNotSame(search, fresh);
        assertNull(fresh.memo);
        assertEquals(10, fresh.get(0, NO_BOUND).cost);

        // and a change at a junction it has reached
        graph.setEndpoint(graph.at(9, 0, 0), 1, false);
        assertTrue(fresh.stale());
        assertEquals(20, graph.routes(source).get(0, NO_BOUND).cost);
    }

    /**
     * What an owner works out from a search hangs on which pipes the search has as junctions. So a search is made
     * anew when a pipe it has reached is held or let go, or when the owner says the pipe changed, though the routes
     * through the pipe are the same before and after; one that has not come that far stands.
     */
    @Test
    void aSearchIsMadeAnewWhenAJunctionItHasReachedIsLetGoOrSaidToHaveChanged() {
        PipeGraph graph = line(30, 1);
        // taps at 4, 10 and 15: the search for the first looks as far as the second and no further
        for (int x : new int[] {4, 10, 15}) {
            PipeNode node = graph.at(x, 0, 0);
            graph.setOpen(node, node.open() | 0b000010);
            graph.setEndpoint(node, 1, true);
        }
        PipeNode tap = graph.at(4, 0, 0);
        PipeNode near = graph.at(2, 0, 0);
        PipeNode far = graph.at(20, 0, 0);
        // the pipes beside the near one are held too, so that it stands between junctions and no stretch ends at it
        graph.hold(graph.at(1, 0, 0), true);
        graph.hold(near, true);
        graph.hold(graph.at(3, 0, 0), true);
        graph.hold(far, true);
        PipeNode source = graph.at(0, 0, 0);
        RouteSearch search = graph.routes(source);
        assertSame(tap, search.get(0, NO_BOUND).target);

        graph.renew(far);
        graph.hold(far, false);
        graph.hold(far, true);
        assertFalse(search.stale(), "the search has not come as far as the pipe at 20");
        graph.renew(near);
        assertTrue(search.stale(), "the pipe at 2 is a junction on its way");

        search = graph.routes(source);
        assertSame(tap, search.get(0, NO_BOUND).target);
        graph.hold(near, false);
        assertTrue(search.stale(), "let go, the pipe at 2 is a junction no longer");

        search = graph.routes(source);
        assertEquals(5, search.get(0, NO_BOUND).pipes);
        graph.hold(near, true);
        assertTrue(search.stale(), "held again, it splits the stretch the search crossed");
    }

    /** A search that keeps a table of the pipes it has reached goes on into pipes added after the table was made. */
    @Test
    void aSearchGoesOnIntoPipesAddedSinceItBegan() {
        PipeGraph graph = line(16, 1);
        for (int x = 3; x < 16; x += 3) {
            PipeNode node = graph.at(x, 0, 0);
            graph.setOpen(node, node.open() | 0b000010);
            graph.setEndpoint(node, 1, true);
        }
        PipeNode source = graph.at(0, 0, 0);
        RouteSearch search = graph.routes(source);
        assertSame(graph.at(3, 0, 0), search.get(0, NO_BOUND).target);
        assertEquals(16, graph.idLimit());

        // the line goes on from a new pipe east of its end, with two more taps; the end's own endpoint goes
        graph.setEndpoint(graph.at(15, 0, 0), 5, false);
        for (int x = 16; x < 22; x++) graph.add(x, 0, 0, 0b110000, 0, 0, 1);
        for (int x = 17; x < 22; x += 2) {
            PipeNode node = graph.at(x, 0, 0);
            graph.setOpen(node, node.open() | 0b000010);
            graph.setEndpoint(node, 1, true);
        }
        assertFalse(search.stale(), "all of it beyond what the search had reached");
        List<Integer> targets = new ArrayList<>();
        for (Route route = search.get(1, NO_BOUND); route != null; route = search.get(targets.size() + 1, NO_BOUND)) {
            targets.add(route.target.x);
        }
        assertEquals(List.of(6, 9, 12, 15, 17, 19, 21), targets);
    }

    /** A pipe taken out gives its number up to the next one added, so the numbers stay as few as the pipes were. */
    @Test
    void thePipesOfAGraphThatComeAndGoKeepTheirNumbersFew() {
        PipeGraph graph = line(20, 1);
        for (int round = 0; round < 50; round++) {
            for (int x = 5; x < 15; x++) graph.remove(graph.at(x, 0, 0));
            for (int x = 5; x < 15; x++) graph.add(x, 0, 0, 0b110000, 0, 0, 1);
        }
        assertEquals(20, graph.size());
        assertEquals(20, graph.idLimit());
        assertEquals(20, graph.routes(graph.at(0, 0, 0)).get(0, NO_BOUND).pipes);
    }

    @Test
    void anEndpointOnTheSourcePipeIsARouteOfOnePipe() {
        PipeGraph graph = new PipeGraph();
        PipeNode only = graph.add(0, 0, 0, 0b000011, 0, 0, 3);
        graph.setEndpoint(only, 0, true);
        graph.setEndpoint(only, 1, true);
        RouteSearch search = graph.routes(only);
        assertEquals(0, search.get(0, NO_BOUND).face);
        assertEquals(1, search.get(1, NO_BOUND).face);
        assertEquals(3, search.get(1, NO_BOUND).cost);
        assertEquals(1, search.get(1, NO_BOUND).pipes);
        assertNull(search.get(2, NO_BOUND));
    }

    @Test
    void aRingWithOneTapIsWalkedOnceTheShortWayRound() {
        PipeGraph graph = new PipeGraph();
        int[][] ring = {{0, 0}, {1, 0}, {2, 0}, {2, 1}, {2, 2}, {1, 2}, {0, 2}, {0, 1}};
        for (int[] at : ring) graph.add(at[0], 0, at[1], 0b111100, 0, 0, 1);
        PipeNode tap = graph.at(2, 0, 1);
        graph.setEndpoint(tap, 5, true);
        RouteSearch search = graph.routes(graph.at(0, 0, 0));
        Route route = search.get(0, NO_BOUND);
        assertEquals(4, route.pipes);
        assertNull(search.get(1, NO_BOUND), "one endpoint, one route");
        assertEquals(8, search.explored());
    }

    @Test
    void aLargeMeshIsSearchedWithoutRunningOutOfStack() {
        PipeGraph graph = new PipeGraph();
        int side = 192;
        for (int x = 0; x < side; x++) {
            for (int z = 0; z < side; z++) graph.add(x, 0, z, 0b111110, 0, 0, 1);
        }
        graph.setEndpoint(graph.at(side - 1, 0, side - 1), 1, true);
        Route route = graph.routes(graph.at(0, 0, 0)).get(0, NO_BOUND);
        assertEquals(2 * side - 1, route.pipes, "corner to corner by a shortest way");
        assertEquals(side * side, graph.groupSize(graph.at(0, 0, 0)));
    }

    @Test
    void aLongPlainStretchIsCrossedInOneStep() {
        PipeGraph graph = line(1000, 1);
        RouteSearch search = graph.routes(graph.at(0, 0, 0));
        Route route = search.get(0, NO_BOUND);
        assertEquals(1000, route.cost);
        assertEquals(1000, route.pipes);
        assertEquals(2, search.explored(), "only the two ends are junctions");
        Run run = search.run(route.end());
        assertEquals(998, run.length());
        assertEquals(998, run.cost());
        assertTrue(search.forwards(route.end()));
        assertEquals(0, search.before(route.end()));
        assertEquals(-1, search.before(0));
        assertSame(run, graph.at(500, 0, 0).run());
        assertEquals(499, graph.at(500, 0, 0).placeInRun());
        assertNull(graph.at(0, 0, 0).run(), "a junction is in no run");
        PipeNode[] path = route.path();
        for (int x = 0; x < 1000; x++) assertSame(graph.at(x, 0, 0), path[x]);

        // from the other end the same run is crossed backwards
        graph.setEndpoint(graph.at(0, 0, 0), 4, true);
        RouteSearch back = graph.routes(graph.at(999, 0, 0));
        Route home = back.get(1, NO_BOUND);
        assertSame(graph.at(0, 0, 0), home.target);
        assertSame(run, back.run(home.end()), "an endpoint that appears at a junction leaves the run standing");
        assertFalse(back.forwards(home.end()));
        path = home.path();
        for (int x = 0; x < 1000; x++) assertSame(graph.at(999 - x, 0, 0), path[x]);
    }

    @Test
    void aRunEndsWhenSomethingAtItChangesAndItsOwnerIsToldOnce() {
        PipeGraph graph = line(100, 1);
        List<Run> told = new ArrayList<>();
        graph.onRunEnded(told::add);
        PipeNode source = graph.at(0, 0, 0);
        RouteSearch search = graph.routes(source);
        Route route = search.get(0, NO_BOUND);
        Run run = search.run(route.end());
        run.payload = "kept";

        PipeNode tapped = graph.at(40, 0, 0);
        graph.setOpen(tapped, tapped.open() | 0b000010);
        assertTrue(run.ended(), "a pipe of the run opened a face");
        assertEquals(List.of(run), told);
        assertTrue(search.stale());
        assertEquals(98, run.length(), "an ended run keeps the pipes it had");
        assertNull(graph.at(20, 0, 0).run(), "and none of them is in a run until one is worked out again");

        search = graph.routes(source);
        route = search.get(0, NO_BOUND);
        assertEquals(100, route.pipes);
        Run far = search.run(route.end());
        Run near = search.run(search.before(route.end()));
        assertEquals(58, far.length());
        assertEquals(39, near.length());
        assertSame(tapped, search.pipe(search.before(route.end())));
        assertSame(near, graph.at(20, 0, 0).run());

        // closing the face again makes the two one, and neither of them had anything kept for it
        graph.setOpen(tapped, tapped.open() & ~0b000010);
        assertTrue(far.ended() && near.ended());
        assertEquals(List.of(run), told, "nothing was kept for the two, so nothing is told");
        assertEquals(
                98,
                graph.routes(source)
                        .run(graph.routes(source).get(0, NO_BOUND).end())
                        .length());
    }

    @Test
    void aSearchFromInsideARunMakesItsPipeAJunction() {
        PipeGraph graph = line(21, 1);
        graph.setEndpoint(graph.at(0, 0, 0), 4, true);
        RouteSearch fromAnEnd = graph.routes(graph.at(0, 0, 0));
        assertEquals(19, fromAnEnd.run(fromAnEnd.get(1, NO_BOUND).end()).length());
        RouteSearch search = graph.routes(graph.at(10, 0, 0));
        assertTrue(fromAnEnd.stale(), "the run the other search crossed is two runs now");
        Route west = search.get(0, NO_BOUND);
        Route east = search.get(1, NO_BOUND);
        assertSame(graph.at(0, 0, 0), west.target, "of two routes of one cost, the one that ends at the lesser x");
        assertEquals(11, west.pipes);
        assertEquals(11, east.pipes);
        assertEquals(9, search.run(west.end()).length());
        assertEquals(9, search.run(east.end()).length());
    }

    @Test
    void ofTwoRunsBetweenTwoJunctionsTheCheaperIsTakenAndOfEqualOnesTheSameEachTime() {
        // two junctions at x 0 and x 4 on the line z 0, joined along z 0 and also round by z 1
        for (long detour : new long[] {0, 1, 5}) {
            PipeGraph graph = new PipeGraph();
            graph.add(0, 0, 0, 0b101010, 0, 0, 1);
            graph.add(4, 0, 0, 0b011010, 0, 0, 1);
            for (int x = 1; x < 4; x++) graph.add(x, 0, 0, 0b110000, 0, 0, 2);
            for (int x = 0; x <= 4; x++) {
                graph.add(x, 0, 1, x == 0 ? 0b100100 : x == 4 ? 0b010100 : 0b110000, 0, 0, detour);
            }
            graph.setEndpoint(graph.at(4, 0, 0), 1, true);
            RouteSearch search = graph.routes(graph.at(0, 0, 0));
            Route route = search.get(0, NO_BOUND);
            assertNull(search.get(1, NO_BOUND));
            Run taken = search.run(route.end());
            if (detour < 2) {
                assertEquals(2 + 5 * detour, route.cost, "round by z 1 is cheaper");
                assertEquals(7, route.pipes);
                assertEquals(5, taken.length());
            } else {
                assertEquals(8, route.cost, "straight along z 0 is cheaper");
                assertEquals(5, route.pipes);
                assertEquals(3, taken.length());
            }
        }
    }

    @Test
    void aRingOfPlainPipesWithOneJunctionIsARunBackToItAndCarriesNoRoute() {
        PipeGraph graph = new PipeGraph();
        // a junction at 0,0,0 with a tail to the west, and a ring hanging off it: east, south, west, north back
        graph.add(0, 0, 0, 0b111000, 0, 0, 1);
        graph.add(1, 0, 0, 0b011000, 0, 0, 1);
        graph.add(1, 0, 1, 0b010100, 0, 0, 1);
        graph.add(0, 0, 1, 0b100100, 0, 0, 1);
        graph.add(-1, 0, 0, 0b110000, 0, 0, 1);
        graph.setEndpoint(graph.at(-1, 0, 0), 4, true);
        RouteSearch search = graph.routes(graph.at(0, 0, 0));
        Route route = search.get(0, NO_BOUND);
        assertEquals(2, route.pipes);
        assertNull(search.get(1, NO_BOUND));
        assertEquals(3, graph.at(1, 0, 1).run().length(), "the ring is one run from the junction back to it");
        assertEquals(5, graph.groupSize(graph.at(1, 0, 1)));
        // a search from a pipe of the ring finds its way out
        assertEquals(4, graph.routes(graph.at(1, 0, 1)).get(0, NO_BOUND).pipes);
    }

    @Test
    void aRingOfNothingButPlainPipesHasNoRunAndNoRoute() {
        PipeGraph graph = new PipeGraph();
        graph.add(0, 0, 0, 0b101000, 0, 0, 1);
        graph.add(1, 0, 0, 0b011000, 0, 0, 1);
        graph.add(1, 0, 1, 0b010100, 0, 0, 1);
        graph.add(0, 0, 1, 0b100100, 0, 0, 1);
        RouteSearch search = graph.routes(graph.at(0, 0, 0));
        assertNull(search.get(0, NO_BOUND));
        assertEquals(1, search.explored());
        assertEquals(3, graph.at(1, 0, 1).run().length(), "once a pipe is searched from, the rest is a run back to it");
    }

    @Test
    void pipesOfDifferentKindsAreNeverInOneRun() {
        PipeGraph graph = line(30, 1);
        for (int x = 10; x < 20; x++) graph.setKind(graph.at(x, 0, 0), "thick");
        RouteSearch search = graph.routes(graph.at(0, 0, 0));
        Route route = search.get(0, NO_BOUND);
        assertEquals(30, route.pipes);
        // the pipes where the kind changes are junctions: 9 and 10, 19 and 20
        List<Integer> lengths = new ArrayList<>();
        for (int place = route.end(); place > 0; place = search.before(place)) {
            Run run = search.run(place);
            lengths.add(run == null ? 0 : run.length());
        }
        assertEquals(List.of(8, 0, 8, 0, 8), lengths);
        assertEquals("thick", graph.at(15, 0, 0).run().pipe(0).kind());
        graph.setKind(graph.at(15, 0, 0), null);
        assertNull(graph.at(12, 0, 0).run(), "a pipe of another kind in the middle ends the run");
        assertEquals(30, graph.routes(graph.at(0, 0, 0)).get(0, NO_BOUND).pipes);
        assertEquals(3, graph.at(12, 0, 0).run().length(), "11 to 13, with 14, 15 and 16 junctions");
    }

    /** The length of the run crossed last on the way to the first route from the pipe at x 0. */
    private static int lastRunFromOrigin(PipeGraph graph) {
        RouteSearch search = graph.routes(graph.at(0, 0, 0));
        Route route = search.get(0, NO_BOUND);
        return search.run(route.end()).length();
    }

    @Test
    void aRunGrowsAndShrinksAsTheJunctionAtItsEndStopsAndStartsBeingOne() {
        PipeGraph graph = line(10, 1);
        PipeNode end = graph.at(9, 0, 0);
        assertEquals(8, lastRunFromOrigin(graph));
        Run first = graph.at(5, 0, 0).run();

        // a pipe put beyond the end joins it: the old end is plain now, and the run reaches one pipe further
        PipeNode beyond = graph.add(10, 0, 0, 0b010010, 0, 0, 1);
        graph.setEndpoint(beyond, 1, true);
        assertTrue(first.ended(), "the junction the run ended at is one no more");
        assertEquals(9, lastRunFromOrigin(graph));
        Run longer = graph.at(5, 0, 0).run();
        assertSame(longer, end.run());

        // the new pipe turns its face away: the old end has a face open to nothing again
        graph.setOpen(beyond, 0b000010);
        assertTrue(longer.ended());
        graph.setEndpoint(end, 5, true);
        assertEquals(8, lastRunFromOrigin(graph));
        Run shorter = graph.at(5, 0, 0).run();
        graph.setOpen(beyond, 0b010010);
        assertTrue(shorter.ended(), "and looks back");
        assertEquals(9, lastRunFromOrigin(graph));

        // painted another colour than the old end, it is not joined to it
        Run again = graph.at(5, 0, 0).run();
        graph.setMark(end, 1);
        assertFalse(again.ended() && end.run() != null);
        graph.setMark(beyond, 2);
        assertTrue(again.ended(), "the join at the run's last pipe is gone");
        assertEquals(8, lastRunFromOrigin(graph));
        Run parted = graph.at(5, 0, 0).run();
        graph.setMark(beyond, 1);
        assertTrue(parted.ended(), "and is back");
        assertEquals(9, lastRunFromOrigin(graph));

        // taken away again
        Run last = graph.at(5, 0, 0).run();
        graph.remove(beyond);
        assertTrue(last.ended());
        assertEquals(8, lastRunFromOrigin(graph));
    }

    @Test
    void aRunEndsWhenAPipeBesideTheJunctionAtItsEndChangesWhatThatJunctionIs() {
        // 0 to 9 along x; the pipe at 5 is of another kind, so 4, 5 and 6 are junctions and 1-3 and 7-8 are runs
        PipeGraph graph = line(10, 1);
        graph.setKind(graph.at(5, 0, 0), "other");
        assertEquals(2, lastRunFromOrigin(graph));
        Run near = graph.at(2, 0, 0).run();
        Run far = graph.at(7, 0, 0).run();
        assertEquals(3, near.length());
        // made the same kind as the rest, the pipe at 5 is plain, and so are 4 and 6: one run from 1 to 8
        graph.setKind(graph.at(5, 0, 0), null);
        assertTrue(near.ended() && far.ended(), "the runs two pipes away from the change end too");
        assertEquals(8, lastRunFromOrigin(graph));
    }

    @Test
    void aPipeHeldAsAJunctionSplitsItsRunUntilItIsLetGo() {
        PipeGraph graph = line(20, 1);
        assertEquals(18, lastRunFromOrigin(graph));
        Run whole = graph.at(5, 0, 0).run();
        PipeNode fitted = graph.at(8, 0, 0);
        graph.hold(fitted, true);
        assertTrue(whole.ended());
        RouteSearch search = graph.routes(graph.at(0, 0, 0));
        Route route = search.get(0, NO_BOUND);
        assertEquals(20, route.pipes);
        assertEquals(10, search.run(route.end()).length());
        int middle = search.before(route.end());
        assertSame(fitted, search.pipe(middle));
        assertEquals(4, search.enteredBy(route.end()), "the far end is entered by its west face");
        assertEquals(5, search.leftBy(route.end()), "and the held pipe left by its east face");
        assertEquals(4, search.enteredBy(middle));
        assertEquals(5, search.leftBy(middle), "the source is left by its east face");
        assertEquals(7, search.run(middle).length());

        graph.hold(fitted, false);
        assertEquals(18, lastRunFromOrigin(graph));
        graph.hold(graph.at(0, 0, 0), true);
        assertNotNull(graph.at(5, 0, 0).run(), "holding what is a junction anyway ends no run");
    }

    @Test
    void aSearchIsMadeAnewWhenItsOwnerSaysAPipeChanged() {
        PipeGraph graph = line(10, 1);
        RouteSearch search = graph.routes(graph.at(0, 0, 0));
        assertEquals(10, search.get(0, NO_BOUND).pipes);
        search.memo = "worked out";
        assertSame(search, graph.routes(graph.at(0, 0, 0)));
        Run run = graph.at(5, 0, 0).run();
        graph.renew(graph.at(5, 0, 0));
        assertTrue(search.stale());
        RouteSearch fresh = graph.routes(graph.at(0, 0, 0));
        assertNull(fresh.memo);
        assertFalse(run.ended(), "the pipes are as they were");
        assertEquals(10, fresh.get(0, NO_BOUND).pipes);
    }

    /**
     * A pipe can be a junction only for being of another kind than one beside it. When that one changes kind, the
     * junction may stop being one, though nothing about it changed and the search never entered its neighbour:
     * whoever keeps something for the junctions of a route is told by the search going stale.
     */
    @Test
    void aSearchIsMadeAnewWhenAPipeBesideAJunctionItHasReachedChangesKind() {
        PipeGraph graph = new PipeGraph();
        int along = (1 << 4) | (1 << 5);
        PipeNode source = graph.add(0, 0, 0, 1 << 5, 0, PipeGraph.DEFAULT_MARK, 1);
        PipeNode middle = graph.add(1, 0, 0, along, 0, PipeGraph.DEFAULT_MARK, 1);
        // the far pipe lets nothing in from the west, so a search from the source never reaches it
        PipeNode far = graph.add(2, 0, 0, along, 1 << 4, PipeGraph.DEFAULT_MARK, 1);
        graph.add(3, 0, 0, 1 << 4, 0, PipeGraph.DEFAULT_MARK, 1);
        graph.setKind(far, "other");
        RouteSearch search = graph.routes(source);
        assertNull(search.get(0, NO_BOUND), "there is nothing to reach");
        assertEquals(2, search.explored(), "the source and the pipe beside it, a junction for its neighbour's kind");
        assertFalse(search.stale());
        graph.setKind(far, null);
        assertTrue(search.stale(), "the junction it had reached may be one no longer");
    }

    @Test
    void searchesNobodyAsksForAreDroppedAndMadeAgainWhenAsked() {
        PipeGraph graph = line(10, 1);
        RouteSearch used = graph.routes(graph.at(0, 0, 0));
        used.lastUsed = 50;
        RouteSearch idle = graph.routes(graph.at(9, 0, 0));
        idle.lastUsed = 20;
        assertEquals(0, graph.forgetSearchesUnusedSince(20), "one used at the tick named is kept");
        assertEquals(1, graph.forgetSearchesUnusedSince(21));
        assertSame(used, graph.routes(graph.at(0, 0, 0)));
        RouteSearch again = graph.routes(graph.at(9, 0, 0));
        assertNotSame(idle, again);
        assertEquals(1, again.get(0, NO_BOUND).pipes, "and finds what the dropped one found");

        // a search a change has made stale is dropped however lately it was used
        again.lastUsed = 50;
        graph.renew(graph.at(5, 0, 0));
        assertEquals(2, graph.forgetSearchesUnusedSince(0));
        assertEquals(0, graph.forgetSearchesUnusedSince(Long.MAX_VALUE), "nothing is left to drop");
    }

    @Test
    void theSearchOfAPipeTakenOutOrLetGoIsNotCountedAmongThoseDropped() {
        PipeGraph graph = line(10, 1);
        graph.routes(graph.at(0, 0, 0));
        graph.routes(graph.at(9, 0, 0));
        RouteSearch middle = graph.routes(graph.at(5, 0, 0));
        graph.remove(graph.at(0, 0, 0));
        graph.forget(graph.at(5, 0, 0));
        assertNotSame(middle, graph.routes(graph.at(5, 0, 0)), "a search let go is made again when asked for");
        // the search of the pipe taken out went with it: two are left to drop, not three
        assertEquals(2, graph.forgetSearchesUnusedSince(Long.MAX_VALUE));
        assertEquals(0, graph.forgetSearchesUnusedSince(Long.MAX_VALUE));
        assertEquals(5, graph.routes(graph.at(5, 0, 0)).get(0, NO_BOUND).pipes, "and the graph goes on answering");
    }

    @Test
    void onlyPipesWithAFaceOpenToSomethingThatIsNoPipeAreAskedToLookForEndpoints() {
        // a line open along itself only, with one pipe open upwards as well
        PipeGraph graph = new PipeGraph();
        for (int x = 0; x < 10; x++) {
            int along = (x > 0 ? 1 << 4 : 0) | (x < 9 ? 1 << 5 : 0);
            graph.add(x, 0, 0, x == 3 ? along | 2 : along, 0, PipeGraph.DEFAULT_MARK, 1);
        }
        assertEquals(Set.of(new At(3, 0, 0)), openToOthers(graph));
        graph.remove(graph.at(6, 0, 0));
        assertEquals(
                Set.of(new At(3, 0, 0), new At(5, 0, 0), new At(7, 0, 0)),
                openToOthers(graph),
                "the pipes beside a gap look into it");
        graph.add(6, 0, 0, (1 << 4) | (1 << 5), 0, PipeGraph.DEFAULT_MARK, 1);
        graph.setOpen(graph.at(3, 0, 0), (1 << 4) | (1 << 5));
        assertEquals(Set.of(), openToOthers(graph), "mended and closed, none looks anywhere");
    }
}
