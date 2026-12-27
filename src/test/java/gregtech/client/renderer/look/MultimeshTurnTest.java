package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import gregtech.Bootstrap;
import gregtech.api.pattern.BlockPattern;
import gregtech.api.pattern.FactoryBlockPattern;
import gregtech.api.pattern.TraceabilityPredicate;
import gregtech.api.util.RelativeDirection;
import gregtech.api.util.world.DummyWorld;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A read model turned and mirrored, against the format's table and against where the game's patterns look. */
class MultimeshTurnTest {

    private static final Map<Character, EnumFacing> FACINGS = Map.of(
            'N', EnumFacing.NORTH,
            'S', EnumFacing.SOUTH,
            'E', EnumFacing.EAST,
            'W', EnumFacing.WEST,
            'U', EnumFacing.UP,
            'D', EnumFacing.DOWN);

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
    }

    private static EnumFacing facing(JsonObject row, String key, int at) {
        return FACINGS.get(row.get(key).getAsString().charAt(at));
    }

    private static List<JsonObject> turns() {
        return MultimeshSamples.json("turns.json").getAsJsonArray("turns").asList().stream()
                .map(JsonElement::getAsJsonObject)
                .toList();
    }

    @Test
    void theStandsAreThoseOfTheTable() {
        assertEquals(24, turns().size());
        for (JsonObject row : turns()) {
            for (boolean flipped : new boolean[] {false, true}) {
                String key = flipped ? "mirrored" : "plain";
                MultimeshTurn turn = MultimeshTurn.of(facing(row, "front", 0), facing(row, "up", 0), flipped);
                assertEquals(
                        new MultimeshTurn(facing(row, key, 0), facing(row, key, 1), facing(row, key, 2)),
                        turn,
                        row.toString());
                assertEquals(flipped, turn.mirrors(), row.toString());
            }
        }
    }

    /** The format's four steps for a mirrored machine give what turning by the mirrored letters gives. */
    @Test
    void mirroringFollowsTheFourSteps() {
        for (JsonElement verdict : MultimeshSamples.verdicts("accepted")) {
            String sample = verdict.getAsJsonObject().get("file").getAsString();
            MultimeshFile model = MultimeshReader.parse(MultimeshSamples.bytes(sample));
            for (JsonObject row : turns()) {
                EnumFacing front = facing(row, "front", 0);
                EnumFacing up = facing(row, "up", 0);
                MultimeshTurn plain = MultimeshTurn.of(front, up, false);
                assertEquals(
                        mirrored(model).turned(plain),
                        model.turned(MultimeshTurn.of(front, up, true)),
                        sample + " " + row);
            }
            assertEquals(model, mirrored(mirrored(model)), sample);
        }
    }

    @Test
    void theFileAsItStandsIsNotTurned() {
        MultimeshFile model = MultimeshReader.parse(MultimeshSamples.bytes("accepted/drum.json"));
        assertEquals(model, model.turned(MultimeshTurn.of(EnumFacing.NORTH, EnumFacing.NORTH, false)));
    }

    /**
     * Worked out by hand. The part "hand" of the lopsided machine turns about [512, 2560, 1024] and its first corner is
     * [448, 2560, 1024]: from the middle of the controller's cell, [0, 2048, 512] and [-64, 2048, 512].
     */
    @Test
    void aPivotAndACornerLandWhereTheFormatPutsThem() {
        MultimeshFile model = MultimeshReader.parse(MultimeshSamples.bytes("accepted/lopsided.json"));
        // as it stands
        assertHand(model, "[512, 2560, 1024]", "[448, 2560, 1024]");
        // facing up, +x points west, +y north and +z down
        assertHand(
                model.turned(MultimeshTurn.of(EnumFacing.UP, EnumFacing.NORTH, false)),
                "[512, 0, -1536]",
                "[576, 0, -1536]");
        // facing down, +x points east, +y north and +z up
        assertHand(
                model.turned(MultimeshTurn.of(EnumFacing.DOWN, EnumFacing.NORTH, false)),
                "[512, 1024, -1536]",
                "[448, 1024, -1536]");
        // facing east with up to the west, +x points down, +y south and +z west
        assertHand(
                model.turned(MultimeshTurn.of(EnumFacing.EAST, EnumFacing.WEST, false)),
                "[0, 512, 2560]",
                "[0, 576, 2560]");
        // the same mirrored: x turns about first, so the corner starts from [64, 2048, 512]
        assertHand(
                model.turned(MultimeshTurn.of(EnumFacing.EAST, EnumFacing.WEST, true)),
                "[0, 512, 2560]",
                "[0, 448, 2560]");
    }

    private static void assertHand(MultimeshFile model, String pivot, String corner) {
        MultimeshPart hand = model.pieces().get("arms").moving().stream()
                .filter(part -> part.name().equals("hand"))
                .findFirst()
                .orElseThrow();
        BlockPos at = hand.motion().pivot();
        MultimeshFace.Corner first = hand.groups()
                .get(0)
                .faces()
                .values()
                .iterator()
                .next()
                .get(0)
                .corners()
                .get(0);
        assertEquals(pivot, List.of(at.getX(), at.getY(), at.getZ()).toString());
        assertEquals(corner, List.of(first.x(), first.y(), first.z()).toString());
    }

    /** The table's point, stretch and handed face, read from a file and turned every one of the 48 ways. */
    @Test
    void aPointAStretchAndAHandedFaceTurnAsTheTableSays() {
        JsonObject table = MultimeshSamples.json("turns.json");
        JsonObject point = table.getAsJsonObject("point");
        JsonObject stretch = table.getAsJsonObject("stretch");
        JsonObject handed = table.getAsJsonObject("handed");
        assertEquals(List.of(1, 3, 2), numbers(handed.get("cell")));
        assertEquals("E", handed.get("side").getAsString());

        // a point needs an open cell and a handed face a kept one, so they stand in two files
        MultimeshFile pointed = MultimeshReader.parse(file(
                "",
                "",
                "",
                "{\"name\": \"mark\", \"cell\": " + point.get("cell") + ", \"place\": " + point.get("place")
                        + ", \"toward\": " + point.get("toward") + "}"));
        List<Integer> corner = numbers(stretch.get("corner"));
        String part = "{\"name\": \"arm\", \"light\": [0,1,0], \"motion\": {\"kind\": \"stretch\", \"pivot\": "
                + stretch.get("pivot") + ", \"axis\": " + stretch.get("axis")
                + ", \"driver\": {\"kind\": \"progress\", \"times\": 1}}, \"groups\": [{\"faces\": {\"m\": [["
                + uv(corner.get(0), corner.get(1), corner.get(2)) + "," + uv(576, corner.get(1), corner.get(2)) + ","
                + uv(576, 1728, corner.get(2)) + "," + uv(corner.get(0), 1728, corner.get(2)) + "]]}}]}";
        List<String> corners = handed.getAsJsonArray("corners").asList().stream()
                .map(JsonElement::getAsJsonArray)
                .map(at ->
                        uv(at.get(0).getAsInt(), at.get(1).getAsInt(), at.get(2).getAsInt()))
                .toList();
        MultimeshFile model = MultimeshReader.parse(file(
                "\"slice\": [" + handed.get("cell") + "]",
                "{\"cell\": " + handed.get("cell") + ", \"faces\": {\"m\": [[" + String.join(",", corners) + "]]}}",
                part,
                ""));

        assertEquals(48, table.getAsJsonArray("cases").size());
        for (JsonElement one : table.getAsJsonArray("cases")) {
            JsonObject row = one.getAsJsonObject();
            MultimeshTurn turn = MultimeshTurn.of(
                    facing(row, "front", 0),
                    facing(row, "up", 0),
                    row.get("mirrored").getAsBoolean());
            String where = row.toString();

            // and in the world, around a controller
            BlockPos controller = new BlockPos(100, 64, -100);
            MultimeshRenderer.PointAt ticked = MultimeshRenderer.points(pointed.at(1), turn, controller)[0];
            JsonObject marked = row.getAsJsonObject("point");
            List<Integer> in = numbers(marked.get("cell")), of = numbers(marked.get("place"));
            assertEquals(
                    new Vec3d(
                            100 + in.get(0) + of.get(0) / 1024.0,
                            64 + in.get(1) + of.get(1) / 1024.0,
                            -100 + in.get(2) + of.get(2) / 1024.0),
                    ticked.place(),
                    where);
            List<Integer> toward = numbers(marked.get("toward"));
            assertEquals(new Vec3d(toward.get(0), toward.get(1), toward.get(2)).normalize(), ticked.direction(), where);
            MultimeshPoint mark = pointed.turned(turn).at(1).points().get(0);
            assertEquals(numbers(marked.get("cell")), numbers(mark.cell()), where);
            assertEquals(numbers(marked.get("place")), numbers(mark.place()), where);
            assertEquals(numbers(marked.get("toward")), numbers(mark.toward()), where);

            MultimeshFile turned = model.turned(turn);
            JsonObject squeezed = row.getAsJsonObject("stretch");
            MultimeshPart arm = turned.pieces().get("p").moving().get(0);
            BlockPos pivot = arm.motion().pivot();
            List<Integer> axis = numbers(arm.motion().axis());
            assertEquals(numbers(squeezed.get("pivot")), numbers(pivot), where);
            assertEquals(
                    numbers(squeezed.get("axis")), axis.stream().map(Math::abs).toList(), where);
            // a mirror keeps the first corner first
            MultimeshFace.Corner first =
                    arm.groups().get(0).faces().get("m").get(0).corners().get(0);
            List<Integer> at = new ArrayList<>(List.of(first.x(), first.y(), first.z()));
            for (int k = 0; k < 3; k++) {
                int from = numbers(pivot).get(k);
                if (axis.get(k) != 0) {
                    at.set(
                            k,
                            from + (at.get(k) - from) * stretch.get("fraction").getAsInt() / 1024);
                }
            }
            assertEquals(numbers(squeezed.get("corner")), at, where);

            JsonObject side = row.getAsJsonObject("handed");
            MultimeshHanded drawn = turned.at(1).handed().get(0);
            MultimeshFace face =
                    turned.pieces().get("p").body().get(0).faces().get("m").get(0);
            assertEquals(numbers(side.get("cell")), numbers(drawn.cell()), where);
            assertEquals(FACINGS.get(side.get("side").getAsString().charAt(0)), drawn.side(), where);
            assertEquals(drawn.side(), face.side(), where);
            assertEquals(
                    side.getAsJsonArray("corners").asList().stream()
                            .map(MultimeshTurnTest::numbers)
                            .toList(),
                    face.corners().stream()
                            .map(each -> List.of(each.x(), each.y(), each.z()))
                            .toList(),
                    where);
        }
    }

    private static byte[] file(String cells, String body, String part, String point) {
        String text = "{\"format\": \"orthrus:multimesh/1\", \"front\": \"north\", \"names\": {\"values\": [],"
                + " \"places\": [], \"classes\": [], \"tanks\": [], \"points\": ["
                + (point.isEmpty() ? "" : "\"mark\"") + "]},"
                + " \"materials\": {"
                + (body.isEmpty() && part.isEmpty() ? "" : "\"m\": {\"sprite\": \"@casing\", \"role\": \"plain\"}")
                + "}, \"pieces\": {\"p\": {\"cells\": {\"own\": [[0,0,0]]" + (cells.isEmpty() ? "" : ", " + cells)
                + "}, \"body\": [" + body + "], \"moving\": [" + part + "], \"points\": [" + point + "]}},"
                + " \"sizes\": [{\"count\": [1,1], \"pieces\": [\"p\"]}]}";
        return text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String uv(int x, int y, int z) {
        return "[" + x + "," + y + "," + z + ",0,0]";
    }

    private static List<Integer> numbers(JsonElement list) {
        return list.getAsJsonArray().asList().stream()
                .map(JsonElement::getAsInt)
                .toList();
    }

    private static List<Integer> numbers(BlockPos pos) {
        return List.of(pos.getX(), pos.getY(), pos.getZ());
    }

    /** Steps 1 to 3: the mirror about the middle of the controller's cell, the corners' order and the axis. */
    private static MultimeshFile mirrored(MultimeshFile model) {
        Map<String, MultimeshPiece> pieces = new java.util.LinkedHashMap<>();
        model.pieces().forEach((name, piece) -> {
            Map<MultimeshPiece.CellKind, List<BlockPos>> cells = new java.util.EnumMap<>(MultimeshPiece.CellKind.class);
            piece.cells()
                    .forEach((kind, list) -> cells.put(
                            kind, list.stream().map(cell -> negate(cell)).toList()));
            List<MultimeshPart> moving = piece.moving().stream()
                    .map(part -> {
                        MultimeshMotion motion = part.motion();
                        BlockPos pivot = motion.pivot();
                        BlockPos axis = motion.axis();
                        return new MultimeshPart(
                                part.name(),
                                part.parent(),
                                negate(part.light()),
                                new MultimeshMotion(
                                        motion.kind(),
                                        pivot == null
                                                ? null
                                                : new BlockPos(1024 - pivot.getX(), pivot.getY(), pivot.getZ()),
                                        axis == null ? null : new BlockPos(axis.getX(), -axis.getY(), -axis.getZ()),
                                        motion.degrees(),
                                        motion.amount() == null ? null : negate(motion.amount()),
                                        motion.each() == null ? null : negate(motion.each()),
                                        motion.driver()),
                                part.groups().stream()
                                        .map(MultimeshTurnTest::mirrored)
                                        .toList());
                    })
                    .toList();
            pieces.put(
                    name,
                    new MultimeshPiece(
                            cells,
                            piece.body().stream()
                                    .map(MultimeshTurnTest::mirrored)
                                    .toList(),
                            moving,
                            piece.points().stream()
                                    .map(point -> new MultimeshPoint(
                                            point.name(),
                                            negate(point.cell()),
                                            new BlockPos(
                                                    1024 - point.place().getX(),
                                                    point.place().getY(),
                                                    point.place().getZ()),
                                            negate(point.toward())))
                                    .toList()));
        });
        return new MultimeshFile(
                model.values(),
                model.places(),
                model.classes(),
                model.tanks(),
                model.points(),
                model.materials(),
                pieces,
                model.sizes().stream()
                        .map(size -> new MultimeshSize(
                                size.low(),
                                size.high(),
                                size.pieces(),
                                size.repeat(),
                                size.step() == null ? null : negate(size.step())))
                        .toList());
    }

    private static BlockPos negate(BlockPos pos) {
        return new BlockPos(-pos.getX(), pos.getY(), pos.getZ());
    }

    private static MultimeshGroup mirrored(MultimeshGroup group) {
        Map<String, List<MultimeshFace>> faces = new java.util.LinkedHashMap<>();
        group.faces()
                .forEach((material, list) -> faces.put(
                        material,
                        list.stream()
                                .map(face -> {
                                    List<MultimeshFace.Corner> corners = new ArrayList<>();
                                    for (int i : new int[] {0, 3, 2, 1}) {
                                        MultimeshFace.Corner c = face.corners().get(i);
                                        corners.add(new MultimeshFace.Corner(1024 - c.x(), c.y(), c.z(), c.u(), c.v()));
                                    }
                                    return new MultimeshFace(
                                            corners, face.light() == null ? null : negate(face.light()));
                                })
                                .toList()));
        return new MultimeshGroup(group.cell() == null ? null : negate(group.cell()), group.when(), faces);
    }

    /**
     * Builds the lopsided sample's pattern with the game's own classes and lets it look at every block: where it looks
     * for each character must be where the turned model has a cell of that kind, in all 24 stands and mirrored.
     */
    @Test
    void theGamesPatternLooksWhereTheModelStands() throws Exception {
        JsonObject verdict = MultimeshSamples.verdicts("accepted").asList().stream()
                .map(JsonElement::getAsJsonObject)
                .filter(one -> one.has("pattern"))
                .findFirst()
                .orElseThrow();
        JsonObject written = verdict.getAsJsonObject("pattern");
        MultimeshFile model =
                MultimeshReader.parse(MultimeshSamples.bytes(verdict.get("file").getAsString()));
        Map<BlockPos, MultimeshPiece.CellKind> cells = model.at(1).cells();

        Map<BlockPos, Character> looked = new HashMap<>();
        BlockPattern pattern = pattern(written, looked);
        Method check = BlockPattern.class.getDeclaredMethod(
                "checkPatternAt", World.class, BlockPos.class, EnumFacing.class, EnumFacing.class, boolean.class);
        check.setAccessible(true);
        World world = new LoadedDummyWorld();
        BlockPos controller = new BlockPos(100, 100, 100);

        for (JsonObject row : turns()) {
            EnumFacing front = facing(row, "front", 0);
            EnumFacing up = facing(row, "up", 0);
            for (boolean flipped : new boolean[] {false, true}) {
                looked.clear();
                // the controller hands the pattern the way opposite to its front
                assertNotNull(check.invoke(pattern, world, controller, front.getOpposite(), up, flipped));
                Map<BlockPos, String> game = new HashMap<>();
                looked.forEach((pos, letter) -> game.put(
                        pos.subtract(controller),
                        written.getAsJsonObject("legend").get(letter.toString()).getAsString()));

                MultimeshTurn turn = MultimeshTurn.of(front, up, flipped);
                Map<BlockPos, String> drawn = new HashMap<>();
                cells.forEach((cell, kind) -> {
                    if (kind != MultimeshPiece.CellKind.AIR) {
                        drawn.put(turn.vector(cell), kind.name().toLowerCase(java.util.Locale.ROOT));
                    }
                });
                assertEquals(drawn, game, row + (flipped ? " mirrored" : ""));
            }
        }
    }

    private static BlockPattern pattern(JsonObject written, Map<BlockPos, Character> looked) {
        List<RelativeDirection> directions = written.getAsJsonArray("start").asList().stream()
                .map(name -> RelativeDirection.valueOf(name.getAsString().toUpperCase(java.util.Locale.ROOT)))
                .toList();
        FactoryBlockPattern factory =
                FactoryBlockPattern.start(directions.get(0), directions.get(1), directions.get(2));
        for (JsonElement aisle : written.getAsJsonArray("aisles")) {
            factory.aisle(aisle.getAsJsonArray().asList().stream()
                    .map(JsonElement::getAsString)
                    .toArray(String[]::new));
        }
        for (String letter : written.getAsJsonObject("legend").keySet()) {
            char c = letter.charAt(0);
            TraceabilityPredicate predicate = new TraceabilityPredicate(state -> {
                looked.put(state.getPos(), c);
                return true;
            });
            if (written.getAsJsonObject("legend").get(letter).getAsString().equals("own")) predicate.setCenter();
            factory.where(c, predicate);
        }
        factory.where('?', TraceabilityPredicate.ANY);
        return factory.build();
    }

    private static final class LoadedDummyWorld extends DummyWorld {

        @Override
        public boolean isBlockLoaded(BlockPos pos) {
            return true;
        }

        @Override
        public net.minecraft.block.state.IBlockState getBlockState(BlockPos pos) {
            return net.minecraft.init.Blocks.AIR.getDefaultState();
        }

        @Override
        public net.minecraft.tileentity.TileEntity getTileEntity(BlockPos pos) {
            return null;
        }
    }
}
