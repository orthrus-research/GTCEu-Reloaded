package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import gregtech.Bootstrap;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Where the moving parts of a machine are at given times. */
class MultimeshAnimationTest {

    private static final MultimeshCondition.State IDLE = MultimeshCondition.State.IDLE;
    private static final MultimeshCondition.State ACTIVE = MultimeshCondition.State.ACTIVE;
    private static final MultimeshCondition.State PAUSED = MultimeshCondition.State.PAUSED;
    private static final MultimeshTurn UNTURNED = MultimeshTurn.of(EnumFacing.NORTH, EnumFacing.NORTH, false);
    private static final double CLOSE = 1e-9;

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
    }

    @Test
    void aClockTurnsRightHanded() {
        MultimeshAnimation animation = of(part("a", null, turn(clock(40, ""))));
        assertAt(animation, 0, new double[] {1, 0.5, 0.5}, 1, 0.5, 0.5);
        run(animation, ACTIVE, 10);
        // a quarter about +y takes +x to -z
        assertAt(animation, 0, new double[] {1, 0.5, 0.5}, 0.5, 0.5, 0);
        run(animation, ACTIVE, 30);
        assertAt(animation, 0, new double[] {1, 0.5, 0.5}, 1, 0.5, 0.5);
    }

    @Test
    void aSwingAndASlideGoThereAndBack() {
        MultimeshAnimation animation = of(
                part(
                        "swing",
                        null,
                        "{\"kind\": \"swing\", \"pivot\": [512,512,512], \"axis\": [0,7,0], \"degrees\": 90,"
                                + " \"driver\": " + clock(40, "") + "}"),
                part(
                        "slide",
                        null,
                        "{\"kind\": \"slide\", \"amount\": [1024,0,0], \"each\": [0,1024,0], \"driver\": "
                                + clock(40, "") + "}"));
        run(animation, ACTIVE, 10);
        // a quarter of the period is half the way: (1 - cos 90) / 2
        double half = Math.sqrt(0.5) / 2;
        assertAt(animation, 0, new double[] {1, 0.5, 0.5}, 0.5 + half, 0.5, 0.5 - half);
        // the count is one, so the slide goes a block along and a block up
        assertAt(animation, 1, new double[] {0, 0, 0}, 0.5, 0.5, 0);
        run(animation, ACTIVE, 10);
        assertAt(animation, 0, new double[] {1, 0.5, 0.5}, 0.5, 0.5, 0);
        assertAt(animation, 1, new double[] {0, 0, 0}, 1, 1, 0);
        run(animation, ACTIVE, 20);
        assertAt(animation, 1, new double[] {0, 0, 0}, 0, 0, 0);
    }

    @Test
    void aStretchDrawsNothingAtNoughtAndStandsAsWrittenAtOne() {
        MultimeshAnimation animation = of(part(
                "a",
                null,
                "{\"kind\": \"stretch\", \"pivot\": [0,1024,0], \"axis\": [0,-3,0], \"driver\": " + clock(40, "")
                        + "}"));
        animation.pose(1);
        assertFalse(animation.parts()[0].drawn());
        run(animation, ACTIVE, 10);
        animation.pose(1);
        assertTrue(animation.parts()[0].drawn());
        assertAt(animation, 0, new double[] {0.25, 2, 0.75}, 0.25, 1.5, 0.75);
        run(animation, ACTIVE, 10);
        assertAt(animation, 0, new double[] {0.25, 2, 0.75}, 0.25, 2, 0.75);
    }

    @Test
    void aPartIsMovedByItsOwnMotionAndThenItsParents() {
        String slide = "{\"kind\": \"slide\", \"amount\": [1024,0,0], \"driver\": " + clock(40, "") + "}";
        MultimeshAnimation animation = of(part("base", null, turn(clock(80, ""))), part("child", "base", slide));
        run(animation, ACTIVE, 20);
        // the child is a block along x before the parent turns it a quarter about the middle
        assertAt(animation, 1, new double[] {0.5, 0.5, 0.5}, 0.5, 0.5, -0.5);
        MultimeshAnimation.Part child = animation.parts()[1];
        // the light follows the slide, not the parent's turn
        assertEquals(1.5, child.lightX, CLOSE);
        assertEquals(1.5, child.lightY, CLOSE);
        assertEquals(0.5, child.lightZ, CLOSE);
    }

    @Test
    void aClockStandsStillInOtherStatesAndGoesOn() {
        MultimeshAnimation animation = of(part("a", null, turn(clock(100, ", \"phase\": 512"))));
        MultimeshAnimation.Part part = animation.parts()[0];
        assertEquals(0.5, part.fraction(1), CLOSE);
        run(animation, ACTIVE, 10);
        assertEquals(0.6, part.fraction(1), CLOSE);
        assertEquals(0.595, part.fraction(0.5F), CLOSE);
        run(animation, IDLE, 7);
        run(animation, PAUSED, 7);
        for (int i = 0; i < 7; i++) animation.tick(ACTIVE, true);
        assertEquals(0.6, part.fraction(0), CLOSE);
        assertEquals(0.6, part.fraction(1), CLOSE);
        run(animation, ACTIVE, 10);
        assertEquals(0.7, part.fraction(1), CLOSE);
    }

    @Test
    void aPoseStandsWhereItsStatePutsItAndMovesByItsTravel() {
        MultimeshAnimation animation = of(part(
                "a",
                null,
                "{\"kind\": \"slide\", \"amount\": [1024,0,0], \"driver\": {\"kind\": \"pose\", \"at\":"
                        + " {\"idle\": 0, \"active\": 1024, \"paused\": 512}, \"travel\": 10}}"));
        MultimeshAnimation.Part part = animation.parts()[0];
        assertEquals(0, part.fraction(1), CLOSE);
        // in the first ticks the state may still be on its way
        run(animation, ACTIVE, 2);
        assertEquals(1, part.fraction(0), CLOSE);
        run(animation, ACTIVE, 10);
        run(animation, IDLE, 3);
        assertEquals(0.7, part.fraction(1), CLOSE);
        assertEquals(0.75, part.fraction(0.5F), CLOSE);
        for (int i = 0; i < 5; i++) animation.tick(IDLE, true);
        assertEquals(0.7, part.fraction(1), CLOSE);
        run(animation, PAUSED, 5);
        assertEquals(0.5, part.fraction(1), CLOSE);
    }

    @Test
    void copiesStandAStepApartAndAreInStepUnlessOffset() {
        String text = "{\"format\": \"orthrus:multimesh/1\", \"front\": \"north\", \"names\": {\"values\": [],"
                + " \"places\": [], \"classes\": [], \"tanks\": [], \"points\": []}, \"materials\": {\"m\":"
                + " {\"sprite\": \"@casing\", \"role\": \"plain\"}}, \"pieces\": {\"base\": {\"cells\": {\"own\":"
                + " [[0,0,0]]}, \"body\": [], \"moving\": [], \"points\": []}, \"p\": {\"cells\": {}, \"body\": [],"
                + " \"moving\": [" + part("a", null, turn(clock(100, ", \"phase\": 256, \"offset\": 512"))) + ","
                + part("b", null, turn(clock(100, ""))) + "], \"points\": []}},"
                + " \"sizes\": [{\"count\": [1,3], \"pieces\": [\"base\", \"p\"], \"repeat\": \"p\","
                + " \"step\": [2,0,0]}]}";
        MultimeshFile model = MultimeshReader.parse(text.getBytes(StandardCharsets.UTF_8));
        MultimeshAnimation animation = new MultimeshAnimation(model.at(3), UNTURNED, IDLE);
        MultimeshAnimation.Part[] parts = animation.parts();
        assertEquals(6, parts.length);
        double[] offset = {0.25, 0.75, 1.25};
        for (int copy = 0; copy < 3; copy++) {
            assertEquals(2 * copy, parts[2 * copy].shiftX);
            assertEquals(offset[copy], parts[2 * copy].fraction(1), CLOSE);
            assertEquals(0, parts[2 * copy + 1].fraction(1), CLOSE);
        }
        run(animation, ACTIVE, 25);
        // the pivot of a copy is its own
        assertAt(animation, 3, new double[] {3, 0.5, 0.5}, 2.5, 0.5, 0);

        // the machine grows: the parts it had go on, and a new one starts
        MultimeshAnimation shorter = new MultimeshAnimation(model.at(2), UNTURNED, IDLE);
        run(shorter, ACTIVE, 10);
        animation = new MultimeshAnimation(model.at(3), UNTURNED, IDLE);
        animation.takeOver(shorter);
        assertEquals(0.1, animation.parts()[3].fraction(1), CLOSE);
        assertEquals(0, animation.parts()[5].fraction(1), CLOSE);
    }

    @Test
    void theSampleDrumsAndPistonsAreParsedAndOnlySomeMove() {
        assertTrue(MultimeshRenderer.moves(sample("accepted/drum.json").at(1)));
        MultimeshMachine still = sample("accepted/lamp.json")
                .at(sample("accepted/lamp.json").sizes().get(0).low());
        assertFalse(MultimeshRenderer.moves(still));
        MultimeshAnimation animation = new MultimeshAnimation(still, UNTURNED, ACTIVE);
        assertEquals(0, animation.parts().length);
        assertNull(animation.box());
    }

    /** The turned model's parts are where turning the unturned model's parts puts them, in every stand of the table. */
    @Test
    void turnedAndMirroredMachinesMoveAlike() throws IOException {
        for (MultimeshFile model : models()) {
            int count = model.sizes().get(model.sizes().size() - 1).high();
            for (JsonElement one : MultimeshSamples.json("turns.json").getAsJsonArray("turns")) {
                JsonObject row = one.getAsJsonObject();
                for (boolean mirrored : new boolean[] {false, true}) {
                    MultimeshTurn turn = MultimeshTurn.of(facing(row, "front"), facing(row, "up"), mirrored);
                    MultimeshAnimation turned = new MultimeshAnimation(model.at(count), turn, ACTIVE);
                    MultimeshAnimation plain = new MultimeshAnimation(model.at(count), UNTURNED, ACTIVE);
                    run(plain, ACTIVE, 17);
                    run(turned, ACTIVE, 17);
                    plain.pose(1);
                    turned.pose(1);
                    for (int i = 0; i < plain.parts().length; i++) {
                        MultimeshAnimation.Part from = plain.parts()[i];
                        MultimeshAnimation.Part to = turned.parts()[i];
                        assertEquals(from.drawn(), to.drawn());
                        if (!from.drawn()) continue;
                        // any point serves, as a part's transform is affine
                        for (int[] point : new int[][] {{0, 0, 0}, {1024, 0, 0}, {0, 2048, 0}, {0, 0, 3072}}) {
                            double[] expected = turn(turn, at(from, new double[] {
                                point[0] / 1024.0 + from.shiftX,
                                point[1] / 1024.0 + from.shiftY,
                                point[2] / 1024.0 + from.shiftZ
                            }));
                            BlockPos there = turn.point(point[0], point[1], point[2]);
                            double[] actual = at(to, new double[] {
                                there.getX() / 1024.0 + to.shiftX,
                                there.getY() / 1024.0 + to.shiftY,
                                there.getZ() / 1024.0 + to.shiftZ
                            });
                            assertArrayEquals(expected, actual, 1e-9, row + " " + from.part.name());
                        }
                        assertArrayEquals(
                                turn(turn, new double[] {from.lightX, from.lightY, from.lightZ}),
                                new double[] {to.lightX, to.lightY, to.lightZ},
                                1e-9);
                    }
                }
            }
        }
    }

    @Test
    void theBoxHoldsEveryPose() throws IOException {
        MultimeshTurn[] stands = {
            UNTURNED,
            MultimeshTurn.of(EnumFacing.EAST, EnumFacing.NORTH, false),
            MultimeshTurn.of(EnumFacing.UP, EnumFacing.WEST, true)
        };
        for (MultimeshFile model : models()) {
            int count = model.sizes().get(model.sizes().size() - 1).high();
            for (MultimeshTurn stand : stands) {
                MultimeshAnimation animation = new MultimeshAnimation(model.at(count), stand, IDLE);
                double[] box = animation.box();
                assertNotNull(box);
                for (int tick = 0; tick < 1200; tick++) {
                    animation.tick(tick / 100 % 3 == 0 ? IDLE : ACTIVE, false);
                    for (float partial : new float[] {0.3F, 1}) {
                        animation.pose(partial);
                        for (MultimeshAnimation.Part part : animation.parts()) {
                            if (part.drawn()) assertHolds(box, part);
                        }
                    }
                }
            }
        }
    }

    private static void assertHolds(double[] box, MultimeshAnimation.Part part) {
        for (MultimeshGroup group : part.part.groups()) {
            for (List<MultimeshFace> faces : group.faces().values()) {
                for (MultimeshFace face : faces) {
                    for (MultimeshFace.Corner corner : face.corners()) {
                        double[] at = at(part, new double[] {
                            corner.x() / 1024.0 + part.shiftX,
                            corner.y() / 1024.0 + part.shiftY,
                            corner.z() / 1024.0 + part.shiftZ
                        });
                        for (int k = 0; k < 3; k++) {
                            assertTrue(
                                    at[k] >= box[k] - 1e-9 && at[k] <= box[k + 3] + 1e-9,
                                    part.part.name() + " leaves the box");
                        }
                    }
                }
            }
        }
    }

    /** The samples with moving parts, and the fixture's machine with all four motions and a chain. */
    private static List<MultimeshFile> models() throws IOException {
        List<MultimeshFile> models = new ArrayList<>();
        for (String name : new String[] {"deck", "basin", "vessel", "drum", "pistons"}) {
            models.add(sample("accepted/" + name + ".json"));
        }
        models.add(MultimeshReader.parse(
                Files.readAllBytes(Path.of("src/consumer/resources/assets/example/multimeshes/movers.json"))));
        return models;
    }

    private static MultimeshFile sample(String file) {
        return MultimeshReader.parse(MultimeshSamples.bytes(file));
    }

    private static EnumFacing facing(JsonObject row, String key) {
        String letter = row.get(key).getAsString().substring(0, 1);
        for (EnumFacing side : EnumFacing.VALUES) {
            if (side.getName().substring(0, 1).equalsIgnoreCase(letter)) return side;
        }
        throw new IllegalArgumentException(letter);
    }

    private static double[] turn(MultimeshTurn turn, double[] at) {
        EnumFacing[] ways = {turn.x(), turn.y(), turn.z()};
        double[] turned = {0.5, 0.5, 0.5};
        for (int k = 0; k < 3; k++) {
            turned[0] += (at[k] - 0.5) * ways[k].getXOffset();
            turned[1] += (at[k] - 0.5) * ways[k].getYOffset();
            turned[2] += (at[k] - 0.5) * ways[k].getZOffset();
        }
        return turned;
    }

    private static String clock(int period, String more) {
        return "{\"kind\": \"clock\", \"period\": " + period + ", \"in\": [\"active\"]" + more + "}";
    }

    /** About the middle of the cell, +y. */
    private static String turn(String driver) {
        return "{\"kind\": \"turn\", \"pivot\": [512,512,512], \"axis\": [0,1,0], \"driver\": " + driver + "}";
    }

    private static String part(String name, String parent, String motion) {
        return "{\"name\": \"" + name + "\", " + (parent == null ? "" : "\"parent\": \"" + parent + "\", ")
                + "\"light\": [0,1,0], \"motion\": " + motion + ", \"groups\": [{\"faces\": {\"m\": [["
                + "[0,0,0,0,0],[1024,0,0,0,0],[1024,1024,0,0,0],[0,1024,0,0,0]]]}}]}";
    }

    private static MultimeshAnimation of(String... parts) {
        String text = "{\"format\": \"orthrus:multimesh/1\", \"front\": \"north\", \"names\": {\"values\": [],"
                + " \"places\": [], \"classes\": [], \"tanks\": [], \"points\": []}, \"materials\": {\"m\":"
                + " {\"sprite\": \"@casing\", \"role\": \"plain\"}}, \"pieces\": {\"p\": {\"cells\": {\"own\":"
                + " [[0,0,0]]}, \"body\": [], \"moving\": [" + String.join(",", parts) + "], \"points\": []}},"
                + " \"sizes\": [{\"count\": [1,1], \"pieces\": [\"p\"]}]}";
        MultimeshFile model = MultimeshReader.parse(text.getBytes(StandardCharsets.UTF_8));
        return new MultimeshAnimation(model.at(1), UNTURNED, IDLE);
    }

    private static void run(MultimeshAnimation animation, MultimeshCondition.State state, int ticks) {
        for (int i = 0; i < ticks; i++) animation.tick(state, false);
    }

    private static double[] at(MultimeshAnimation.Part part, double[] from) {
        double[] m = part.matrix;
        double[] at = new double[3];
        for (int row = 0; row < 3; row++) {
            at[row] = m[row * 4] * from[0] + m[row * 4 + 1] * from[1] + m[row * 4 + 2] * from[2] + m[row * 4 + 3];
        }
        return at;
    }

    private static void assertAt(MultimeshAnimation animation, int part, double[] from, double... to) {
        animation.pose(1);
        assertArrayEquals(to, at(animation.parts()[part], from), CLOSE);
    }
}
