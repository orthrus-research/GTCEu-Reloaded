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
import java.util.List;
import java.util.Map;
import java.util.Random;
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

        Spec copy() {
            Spec copy = new Spec();
            copy.open = open;
            copy.blocked = blocked;
            copy.endpoints = endpoints;
            copy.mark = mark;
            copy.weight = weight;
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
        }
        List<Found> expected = slowRoutes(pipes, source);
        expected.sort(ANY_FIXED_ORDER);
        got.sort(ANY_FIXED_ORDER);
        assertEquals(expected, got, when + ": routes from " + source);
        return routes;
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
        return spec;
    }

    @Test
    void routesMatchTheSlowSearchOnRandomNetworks() {
        Random random = new Random(20261207);
        for (int round = 0; round < 300; round++) {
            Map<At, Spec> pipes = random(random, 5, 3, 5, 0.3 + random.nextDouble() * 0.6);
            if (pipes.isEmpty()) continue;
            List<At> order = new ArrayList<>(pipes.keySet());
            order.sort(Comparator.comparingInt(At::x).thenComparingInt(At::y).thenComparingInt(At::z));
            PipeGraph graph = build(pipes, order);
            List<At> shuffled = new ArrayList<>(order);
            Collections.shuffle(shuffled, random);
            PipeGraph other = build(pipes, shuffled);
            for (int i = 0; i < 6; i++) {
                At source = order.get(random.nextInt(order.size()));
                List<Route> routes = checkRoutes(pipes, graph, source, "round " + round);
                List<Route> again = allRoutes(other, source);
                assertEquals(routes.size(), again.size());
                for (int r = 0; r < routes.size(); r++) {
                    assertEquals(
                            found(routes.get(r)), found(again.get(r)), "the order pipes were added in changes nothing");
                    assertEquals(pathOf(routes.get(r)), pathOf(again.get(r)), "nor does it change the way taken");
                }
            }
        }
    }

    @Test
    void aGraphThatIsEditedAnswersAsOneBuiltFromNothing() {
        Random random = new Random(7);
        for (int round = 0; round < 40; round++) {
            Map<At, Spec> pipes = random(random, 4, 3, 4, 0.5);
            List<At> order = new ArrayList<>(pipes.keySet());
            PipeGraph graph = build(pipes, order);
            for (int step = 0; step < 120; step++) {
                At at = new At(random.nextInt(4), random.nextInt(3), random.nextInt(4));
                Spec spec = pipes.get(at);
                PipeNode node = graph.at(at.x(), at.y(), at.z());
                assertEquals(spec == null, node == null);
                if (spec == null) {
                    spec = randomSpec(random);
                    spec.endpoints = 0;
                    pipes.put(at, spec);
                    graph.add(at.x(), at.y(), at.z(), spec.open, spec.blocked, spec.mark, spec.weight);
                } else {
                    switch (random.nextInt(7)) {
                        case 0 -> {
                            pipes.remove(at);
                            graph.remove(node);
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
                if (pipes.isEmpty()) continue;
                List<At> now = new ArrayList<>(pipes.keySet());
                Collections.shuffle(now, random);
                PipeGraph fresh = build(pipes, now);
                assertEquals(pipes.size(), graph.size());
                for (int i = 0; i < 3; i++) {
                    At source = now.get(random.nextInt(now.size()));
                    String when = "round " + round + " step " + step;
                    List<Route> routes = checkRoutes(pipes, graph, source, when);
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
        assertEquals(10, search.explored(), "the first route is found after ten pipes");
        assertNull(search.get(1, 20), "the second route costs 20, which is not under 20");
        assertTrue(search.explored() <= 20, "a bound stops the search: " + search.explored());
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
    void anEndpointThatAppearsMakesSearchesStaleWithoutAnyPipeChanging() {
        PipeGraph graph = line(10, 1);
        PipeNode source = graph.at(0, 0, 0);
        RouteSearch search = graph.routes(source);
        assertEquals(10, search.get(0, NO_BOUND).cost);
        PipeNode middle = graph.at(5, 0, 0);
        graph.setOpen(middle, middle.open() | 0b000010);
        RouteSearch afterOpening = graph.routes(source);
        graph.setEndpoint(middle, 1, true);
        assertTrue(afterOpening.stale());
        assertEquals(6, graph.routes(source).get(0, NO_BOUND).cost, "the nearer endpoint now comes first");
        graph.setEndpoint(middle, 1, true);
        assertFalse(graph.routes(source).stale(), "saying the same again changes nothing");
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
}
