package gregtech.client.renderer.look;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * Where a block's own quad lies on a side of the block, and which place in the atlas it shows at each point there. It
 * is read from the quad's corners, so a model may turn, mirror, crop or split the texture of a side as it likes.
 *
 * <p>Points on a side are given by the two coordinates that follow the side's axis in the order x, y, z, x, y.
 *
 * @param outline the corners of a convex shape on the side, each two coordinates, with the first towards the second
 * @param map     the place in the atlas: u at (0, 0), its steps along both coordinates, and the same for v
 */
@SideOnly(Side.CLIENT)
record MultimeshSpot(List<Double> outline, List<Double> map) {

    /** Well below 1/1024 of a block, and above what baking a model rounds a corner by. */
    private static final double NEAR = 1e-4;
    /** Well below the smallest face, and above what is left of one that only touches a spot. */
    private static final double NO_AREA = 1e-7;
    /** A hundredth of a pixel in an atlas of 16384. */
    private static final double SAME_PLACE = 1e-6;

    /**
     * @return the spots of a quad that a block shows on {@code side}: one, or the two triangles that the game draws where
     *         one map does not fit all four corners, or none if the quad has no area on the side
     */
    static List<MultimeshSpot> of(BakedQuad quad, EnumFacing side) {
        VertexFormat format = quad.getFormat();
        int stride = format.getIntegerSize();
        int uv = format.getUvOffsetById(0) / Integer.BYTES;
        int[] data = quad.getVertexData();
        double[][] at = new double[4][];
        double[][] places = new double[4][];
        for (int i = 0; i < 4; i++) {
            at[i] = new double[] {
                Float.intBitsToFloat(data[i * stride + first(side)]),
                Float.intBitsToFloat(data[i * stride + second(side)])
            };
            places[i] = new double[] {
                Float.intBitsToFloat(data[i * stride + uv]), Float.intBitsToFloat(data[i * stride + uv + 1])
            };
        }
        double[] map = map(at, places, 0, 1, 2);
        if (map != null && convex(at)) {
            double[] last = place(map, at[3][0], at[3][1]);
            if (Math.abs(last[0] - places[3][0]) < SAME_PLACE && Math.abs(last[1] - places[3][1]) < SAME_PLACE) {
                return List.of(spot(map, at[0], at[1], at[2], at[3]));
            }
        }
        List<MultimeshSpot> spots = new ArrayList<>(2);
        if (map != null) spots.add(spot(map, at[0], at[1], at[2]));
        double[] other = map(at, places, 0, 2, 3);
        if (other != null) spots.add(spot(other, at[0], at[2], at[3]));
        return List.copyOf(spots);
    }

    /** @return which coordinate of a point is its first on a side: 0 for x, 1 for y and 2 for z */
    static int first(EnumFacing side) {
        return (side.getAxis().ordinal() + 1) % 3;
    }

    /** @return which coordinate of a point is its second on a side */
    static int second(EnumFacing side) {
        return (side.getAxis().ordinal() + 2) % 3;
    }

    /** @return the place in the atlas, u and v, that the block shows at a point */
    double[] place(double a, double b) {
        double[] places = new double[6];
        for (int i = 0; i < 6; i++) places[i] = map.get(i);
        return place(places, a, b);
    }

    /**
     * @param face the corners of a face on the side
     * @return the part of the face that lies in this spot, its corners in the face's order: {@code face} itself if all of
     *         it does, and an empty list if none does
     */
    List<double[]> cut(List<double[]> face) {
        List<double[]> left = face;
        int corners = outline.size() / 2;
        for (int i = 0; i < corners && !left.isEmpty(); i++) {
            int next = (i + 1) % corners;
            left = cut(
                    left, outline.get(i * 2), outline.get(i * 2 + 1), outline.get(next * 2), outline.get(next * 2 + 1));
        }
        return left != face && Math.abs(area(left)) < NO_AREA ? List.of() : left;
    }

    /** Keeps what lies to the left of an edge. */
    private static List<double[]> cut(List<double[]> face, double a, double b, double toA, double toB) {
        double length = Math.hypot(toA - a, toB - b);
        if (length < NEAR) return face;
        double[] inside = new double[face.size()];
        boolean whole = true;
        for (int i = 0; i < inside.length; i++) {
            double[] at = face.get(i);
            inside[i] = ((toA - a) * (at[1] - b) - (toB - b) * (at[0] - a)) / length;
            whole &= inside[i] >= -NEAR;
        }
        if (whole) return face;
        List<double[]> left = new ArrayList<>();
        for (int i = 0; i < inside.length; i++) {
            int next = (i + 1) % inside.length;
            double[] at = face.get(i), to = face.get(next);
            if (inside[i] >= 0) left.add(at);
            if (inside[i] > 0 && inside[next] < 0 || inside[i] < 0 && inside[next] > 0) {
                double way = inside[i] / (inside[i] - inside[next]);
                left.add(new double[] {at[0] + (to[0] - at[0]) * way, at[1] + (to[1] - at[1]) * way});
            }
        }
        return left;
    }

    private static MultimeshSpot spot(double[] map, double[]... corners) {
        List<double[]> outline = List.of(corners);
        if (area(outline) < 0) outline = outline.reversed();
        return new MultimeshSpot(
                outline.stream().flatMap(at -> List.of(at[0], at[1]).stream()).toList(),
                List.of(map[0], map[1], map[2], map[3], map[4], map[5]));
    }

    private static double area(List<double[]> corners) {
        double twice = 0;
        for (int i = 0; i < corners.size(); i++) {
            double[] at = corners.get(i), next = corners.get((i + 1) % corners.size());
            twice += at[0] * next[1] - at[1] * next[0];
        }
        return twice / 2;
    }

    private static boolean convex(double[][] at) {
        int left = 0, right = 0;
        for (int i = 0; i < 4; i++) {
            double turn = cross(at[i], at[(i + 1) % 4], at[(i + 2) % 4]);
            if (turn > NO_AREA) left++;
            if (turn < -NO_AREA) right++;
        }
        return left == 4 || right == 4;
    }

    private static double cross(double[] a, double[] b, double[] c) {
        return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
    }

    /** @return the map that fits three corners, or {@code null} if they lie in a line */
    private static double[] map(double[][] at, double[][] places, int i, int j, int k) {
        double twice = cross(at[i], at[j], at[k]);
        if (Math.abs(twice) < NO_AREA) return null;
        double[] map = new double[6];
        for (int way = 0; way < 2; way++) {
            double toJ = places[j][way] - places[i][way], toK = places[k][way] - places[i][way];
            double alongA = (toJ * (at[k][1] - at[i][1]) - toK * (at[j][1] - at[i][1])) / twice;
            double alongB = (toK * (at[j][0] - at[i][0]) - toJ * (at[k][0] - at[i][0])) / twice;
            map[way * 3] = places[i][way] - alongA * at[i][0] - alongB * at[i][1];
            map[way * 3 + 1] = alongA;
            map[way * 3 + 2] = alongB;
        }
        return map;
    }

    private static double[] place(double[] map, double a, double b) {
        return new double[] {map[0] + map[1] * a + map[2] * b, map[3] + map[4] * a + map[5] * b};
    }
}
