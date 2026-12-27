package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import dev.orthlib.api.mesh.PartLayer;
import dev.orthlib.api.render.GameLayer;
import gregtech.Bootstrap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A part of a casing's side shows what the loose casing shows there, and every other casing face what its file says. */
class MultimeshBorderFacesTest {

    private static final PartLayer SOLID = PartLayer.game(GameLayer.SOLID);
    private static final BlockPos CELL = new BlockPos(1, 0, 0);

    /** Faces on a side, by the two directions along it: a strip, a middle, a corner, and one with no right angle. */
    private static final int[][][] SHAPES = {
        {{0, 0}, {1024, 0}, {1024, 128}, {0, 128}},
        {{256, 384}, {640, 384}, {640, 896}, {256, 896}},
        {{768, 512}, {1024, 512}, {1024, 1024}, {768, 1024}},
        {{64, 128}, {960, 32}, {832, 992}, {320, 704}}
    };

    /** Places on the sprite that have nothing to do with where a face lies. */
    private static final int[][] PLACES = {{1024, 0}, {0, 0}, {100, 900}, {7, 333}};

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
    }

    private static TextureAtlasSprite sprite(EnumFacing side) {
        return new MultimeshCatalogTest.Sprite("side_" + side, 32 + 32 * side.getIndex());
    }

    /** Casings whose sides are turned, mirrored and cropped in the ways a model can, a different one on each side. */
    private static List<Map<EnumFacing, List<BakedQuad>>> looseCasings() {
        float[][] places = {{0, 0, 16, 16}, {16, 0, 0, 16}, {0, 16, 16, 0}, {2, 3, 13, 15}};
        List<Map<EnumFacing, List<BakedQuad>>> casings = new ArrayList<>();
        for (int way = 0; way < 16; way++) {
            Map<EnumFacing, List<BakedQuad>> casing = new HashMap<>();
            for (EnumFacing side : EnumFacing.VALUES) {
                int own = (way + side.getIndex() * 5) % 16;
                casing.put(
                        side,
                        List.of(MultimeshTestCube.quad(sprite(side), side, 0, 16, places[own / 4], own % 4 * 90, -1)));
            }
            casings.add(casing);
        }
        return casings;
    }

    private static MultimeshCatalog.Casing casing(Map<EnumFacing, List<BakedQuad>> loose) {
        return MultimeshCatalog.Casing.of(side -> loose.get(side).stream()
                .map(quad -> new MultimeshCatalog.Shown(
                        new MultimeshCatalog.Look(quad.getSprite(), SOLID, quad.getTintIndex(), 0, true),
                        MultimeshSpot.of(quad, side)))
                .toList());
    }

    /** A face on a side of the cell, {@code in} within it. */
    private static MultimeshFace face(EnumFacing side, int[][] shape, int in) {
        int axis = side.getAxis().ordinal();
        boolean out = side.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE;
        List<MultimeshFace.Corner> corners = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            int[] on = shape[out ? i : 3 - i];
            int[] at = new int[3];
            at[axis] = out ? 1024 - in : in;
            at[(axis + 1) % 3] = on[0];
            at[(axis + 2) % 3] = on[1];
            corners.add(new MultimeshFace.Corner(at[0], at[1], at[2], PLACES[i][0], PLACES[i][1]));
        }
        return new MultimeshFace(corners, null);
    }

    private static MultimeshCatalog bake(List<MultimeshFace> faces) {
        return MultimeshCatalogTest.bake(
                new MultimeshFile(
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        Map.of(
                                "m",
                                MultimeshCatalogTest.material(
                                        "@casing", LookSink.Surface.PLAIN, null, MultimeshMaterial.Layer.SOLID)),
                        Map.of(
                                "p",
                                new MultimeshPiece(
                                        Map.of(MultimeshPiece.CellKind.SLICE, List.of(CELL)),
                                        List.of(new MultimeshGroup(CELL, null, Map.of("m", faces))),
                                        List.of(),
                                        List.of())),
                        List.of()),
                EmissivePolicy.PLAIN);
    }

    private static List<BakedQuad> quads(
            MultimeshCatalog catalog, MultimeshTurn turn, Map<EnumFacing, List<BakedQuad>> loose) {
        return catalog.quads(MultimeshCatalogTest.parts(catalog).getFirst(), turn, casing(loose), SOLID);
    }

    @Test
    void partsOfASideShowTheLooseCasingInEveryStand() {
        List<Map<EnumFacing, List<BakedQuad>>> casings = looseCasings();
        List<MultimeshFace> faces = new ArrayList<>();
        for (EnumFacing side : EnumFacing.VALUES) {
            for (int[][] shape : SHAPES) faces.add(face(side, shape, 0));
        }
        MultimeshCatalog catalog = bake(faces);
        List<MultimeshCatalogTest.Stand> stands = MultimeshCatalogTest.turns();
        assertEquals(48, stands.size());
        for (MultimeshCatalogTest.Stand stand : stands) {
            for (Map<EnumFacing, List<BakedQuad>> loose : casings) {
                List<BakedQuad> quads = quads(catalog, stand.turn(), loose);
                assertEquals(faces.size(), quads.size());
                int[] seen = new int[6];
                for (int i = 0; i < quads.size(); i++) {
                    BakedQuad quad = quads.get(i);
                    String what = stand + " face " + i + " on " + quad.getFace();
                    float[][] at = MultimeshCatalogTest.positions(quad);
                    List<MultimeshFace.Corner> corners =
                            faces.get(i).turned(stand.turn()).corners();
                    for (int k = 0; k < 4; k++) {
                        assertEquals(corners.get(k).x() / 1024F, at[k][0], what);
                        assertEquals(corners.get(k).y() / 1024F, at[k][1], what);
                        assertEquals(corners.get(k).z() / 1024F, at[k][2], what);
                    }
                    MultimeshCatalogTest.assertOutward(quad, what);
                    assertShows(loose.get(quad.getFace()), quad, what);
                    seen[quad.getFace().getIndex()]++;
                }
                assertArrayEquals(new int[] {4, 4, 4, 4, 4, 4}, seen, stand.toString());
            }
        }
    }

    /** Two quads with textures of their own way round, which leave a strip of the side bare. */
    @Test
    void aSideOfSeveralQuadsIsCutAtTheirEdges() {
        Map<EnumFacing, List<BakedQuad>> loose = new HashMap<>();
        for (EnumFacing side : EnumFacing.VALUES) {
            loose.put(
                    side,
                    List.of(
                            MultimeshTestCube.quad(sprite(side), side, 0, 7, new float[] {0, 0, 16, 9}, 90, -1),
                            MultimeshTestCube.quad(sprite(side), side, 7, 13, new float[] {16, 4, 0, 16}, 180, -1)));
        }
        for (EnumFacing side : EnumFacing.VALUES) {
            for (int[][] shape : SHAPES) {
                MultimeshFace face = face(side, shape, 0);
                MultimeshCatalog catalog = bake(List.of(face));
                for (MultimeshCatalogTest.Stand stand : MultimeshCatalogTest.turns()) {
                    String what = stand + " " + side;
                    MultimeshFace turned = face.turned(stand.turn());
                    double area = 0;
                    for (BakedQuad quad : quads(catalog, stand.turn(), loose)) {
                        MultimeshCatalogTest.assertOutward(quad, what);
                        assertShows(loose.get(quad.getFace()), quad, what);
                        area += area(MultimeshCatalogTest.positions(quad));
                    }
                    assertEquals(shownArea(turned), area, 1e-4, what);
                }
            }
        }
    }

    /** The part of a face that lies below 13 of 16, counted finely in strips. */
    private static double shownArea(MultimeshFace face) {
        int along = face.border().getAxis() == EnumFacing.Axis.Z ? 1 : 2;
        int across = face.border().getAxis() == EnumFacing.Axis.X ? 1 : 0;
        int steps = 13 * 1024;
        double area = 0;
        for (int step = 0; step < steps; step++) {
            double level = (step + 0.5) / 16;
            double low = Double.MAX_VALUE, high = -Double.MAX_VALUE;
            for (int i = 0; i < 4; i++) {
                int[] a = point(face, i), b = point(face, (i + 1) % 4);
                if (Math.min(a[along], b[along]) > level || Math.max(a[along], b[along]) < level) continue;
                double at = a[across] + (level - a[along]) * (b[across] - a[across]) / (double) (b[along] - a[along]);
                low = Math.min(low, at);
                high = Math.max(high, at);
            }
            if (high > low) area += (high - low) / 1024 / 16384;
        }
        return area;
    }

    private static int[] point(MultimeshFace face, int corner) {
        MultimeshFace.Corner at = face.corners().get(corner);
        return new int[] {at.x(), at.y(), at.z()};
    }

    private static double area(float[][] at) {
        double[] cross = new double[3];
        for (int k = 0; k < 3; k++) {
            int a = (k + 1) % 3, b = (k + 2) % 3;
            cross[k] = (double) (at[2][a] - at[0][a]) * (at[3][b] - at[1][b])
                    - (double) (at[2][b] - at[0][b]) * (at[3][a] - at[1][a]);
        }
        return Math.sqrt(cross[0] * cross[0] + cross[1] * cross[1] + cross[2] * cross[2]) / 2;
    }

    @Test
    void insetSlantedAndReliefFacesStayAsTheFileSays() {
        List<MultimeshFace> faces = new ArrayList<>();
        for (EnumFacing side : EnumFacing.VALUES) {
            faces.add(face(side, SHAPES[1], 1));
            faces.add(face(side, SHAPES[1], -64));
            // on the plane of the side, but beyond the cell
            faces.add(face(side, new int[][] {{1024, 0}, {1200, 0}, {1200, 512}, {1024, 512}}, 0));
            // one edge drawn in
            List<MultimeshFace.Corner> corners =
                    new ArrayList<>(face(side, SHAPES[0], 0).corners());
            for (int i = 0; i < 2; i++) {
                MultimeshFace.Corner corner = corners.get(i);
                corners.set(
                        i,
                        new MultimeshFace.Corner(
                                corner.x() - side.getXOffset() * 32,
                                corner.y() - side.getYOffset() * 32,
                                corner.z() - side.getZOffset() * 32,
                                corner.u(),
                                corner.v()));
            }
            faces.add(new MultimeshFace(List.copyOf(corners), null));
        }
        MultimeshCatalog catalog = bake(faces);
        for (MultimeshCatalogTest.Stand stand : MultimeshCatalogTest.turns()) {
            for (Map<EnumFacing, List<BakedQuad>> loose : looseCasings()) {
                List<BakedQuad> quads = quads(catalog, stand.turn(), loose);
                assertEquals(faces.size(), quads.size());
                for (int i = 0; i < quads.size(); i++) {
                    List<MultimeshFace.Corner> corners =
                            faces.get(i).turned(stand.turn()).corners();
                    BakedQuad quad = quads.get(i);
                    for (int k = 0; k < 4; k++) {
                        float[] place = place(quad, k);
                        assertEquals(
                                quad.getSprite().getInterpolatedU(corners.get(k).u() / 64.0), place[0], 1e-6F);
                        assertEquals(
                                quad.getSprite().getInterpolatedV(corners.get(k).v() / 64.0), place[1], 1e-6F);
                    }
                }
            }
        }
    }

    /**
     * Holds a quad on a side of a block against the block's own quads there: at points all over it, both show the same
     * place in the atlas.
     */
    static void assertShows(List<BakedQuad> loose, BakedQuad quad, String what) {
        float[][] at = MultimeshCatalogTest.positions(quad);
        for (int[] corners : new int[][] {{0, 1, 2}, {0, 2, 3}}) {
            for (int i = 0; i <= 4; i++) {
                for (int j = 0; i + j <= 4; j++) {
                    double[] share = {(4 - i - j) / 4.0, i / 4.0, j / 4.0};
                    double[] point = new double[3], place = new double[2];
                    for (int k = 0; k < 3; k++) {
                        for (int n = 0; n < 3; n++) point[n] += share[k] * at[corners[k]][n];
                        for (int n = 0; n < 2; n++) place[n] += share[k] * place(quad, corners[k])[n];
                    }
                    boolean same = false;
                    StringBuilder seen = new StringBuilder();
                    for (BakedQuad own : loose) {
                        double[] there = shownAt(own, point);
                        if (there == null) continue;
                        seen.append(there[0]).append(' ').append(there[1]).append("; ");
                        same |= Math.abs(there[0] - place[0]) < 2e-6 && Math.abs(there[1] - place[1]) < 2e-6;
                    }
                    assertTrue(same, () -> what + ": shows " + place[0] + " " + place[1] + ", the casing " + seen);
                }
            }
        }
    }

    /** What a quad shows at a point, from the triangle of its corners the point lies in, or {@code null} beside it. */
    private static double[] shownAt(BakedQuad quad, double[] point) {
        float[][] at = MultimeshCatalogTest.positions(quad);
        int axis = quad.getFace().getAxis().ordinal();
        int a = axis == 0 ? 1 : 0, b = axis == 2 ? 1 : 2;
        for (int[] corners : new int[][] {{0, 1, 2}, {0, 2, 3}}) {
            float[] p = at[corners[0]], q = at[corners[1]], r = at[corners[2]];
            assertEquals(p[axis], point[axis], 1e-6, "not on the side");
            double whole = (double) (q[a] - p[a]) * (r[b] - p[b]) - (double) (q[b] - p[b]) * (r[a] - p[a]);
            double toQ = ((point[a] - p[a]) * (r[b] - p[b]) - (point[b] - p[b]) * (r[a] - p[a])) / whole;
            double toR = ((q[a] - p[a]) * (point[b] - p[b]) - (q[b] - p[b]) * (point[a] - p[a])) / whole;
            if (toQ < -1e-5 || toR < -1e-5 || toQ + toR > 1 + 1e-5) continue;
            double[] place = new double[2];
            for (int n = 0; n < 2; n++) {
                place[n] = place(quad, corners[0])[n] * (1 - toQ - toR)
                        + place(quad, corners[1])[n] * toQ
                        + place(quad, corners[2])[n] * toR;
            }
            return place;
        }
        return null;
    }

    private static float[] place(BakedQuad quad, int corner) {
        int at = corner * quad.getFormat().getIntegerSize() + quad.getFormat().getUvOffsetById(0) / 4;
        return new float[] {
            Float.intBitsToFloat(quad.getVertexData()[at]), Float.intBitsToFloat(quad.getVertexData()[at + 1])
        };
    }
}
