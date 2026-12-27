package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The state groups a controller draws: which of them, where, and lit from where. */
class MultimeshStillsTest {

    private static final MultimeshTurn UNTURNED = MultimeshTurn.of(EnumFacing.NORTH, EnumFacing.NORTH, false);

    /** A box from low to high, in 1/1024 from the low corner of a cell. */
    private static String box(int x0, int y0, int z0, int x1, int y1, int z1) {
        int[][][] faces = {
            {{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}},
            {{x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}},
            {{x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}},
            {{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}},
            {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}},
            {{x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}, {x0, y1, z0}}
        };
        int[][] uv = {{0, 1024}, {1024, 1024}, {1024, 0}, {0, 0}};
        StringBuilder out = new StringBuilder("{\"steel\":[");
        for (int f = 0; f < 6; f++) {
            out.append(f == 0 ? "[" : ",[");
            for (int c = 0; c < 4; c++) {
                int[] p = faces[f][c];
                out.append(c == 0 ? "" : ",").append(List.of(p[0], p[1], p[2], uv[c][0], uv[c][1]));
            }
            out.append("]");
        }
        return out.append("]}").toString();
    }

    private static String group(String cell, String when, String faces) {
        return "{\"cell\":" + cell + ",\"when\":" + when + ",\"faces\":" + faces + "}";
    }

    private static final String SLANT =
            "{\"steel\":[[[0,512,0,0,0],[0,1024,512,0,1024],[1024,1024,512,1024,1024],[1024,512,0,1024,0]]]}";

    private static MultimeshCatalog catalog() {
        String model = "{\"format\":\"orthrus:multimesh/1\",\"front\":\"north\","
                + "\"names\":{\"values\":[],\"places\":[\"core\"],\"classes\":[\"coil\"],\"tanks\":[],\"points\":[]},"
                + "\"materials\":{\"steel\":{\"sprite\":\"example:blocks/steel\",\"role\":\"plain\"}},"
                + "\"pieces\":{\"all\":{\"cells\":{\"own\":[[0,0,0]],\"slice\":[[1,0,0]],\"open\":[[0,1,0]]},"
                + "\"moving\":[],\"points\":[],\"body\":["
                // relief before the front of a slice
                + group("[1,0,0]", "{\"state\":[\"active\"]}", box(256, 256, -128, 768, 768, -16)) + ","
                // a slanted face, as much up as to the front: y goes before z
                + group("[1,0,0]", "{\"state\":[\"idle\"]}", SLANT) + ","
                // inside an open cell
                + group("[0,1,0]", "{\"state\":[\"paused\"]}", box(256, 256, 256, 768, 768, 768)) + ","
                + group(
                        "[1,0,0]",
                        "{\"state\":[\"active\"],\"fitted\":{\"place\":\"core\",\"class\":\"coil\"}}",
                        box(0, 1040, 0, 256, 1152, 256))
                + "]}},\"sizes\":[{\"count\":[1,1],\"pieces\":[\"all\"]}]}";
        return MultimeshCatalog.bake(
                MultimeshReader.parse(model.getBytes(StandardCharsets.UTF_8)),
                EmissivePolicy.PLAIN,
                MultimeshTestSprite::new,
                new MultimeshTestSprite("stand_in"),
                new Object(),
                Map.of(),
                () -> {});
    }

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
        TestMeshes.turnOn();
    }

    private static MultimeshRenderer.Still[] stills(MultimeshTurn turn, Map<String, String> fitted) {
        MultimeshCatalog catalog = catalog();
        return MultimeshRenderer.stills(catalog, catalog.model().at(1), turn, fitted, offset -> {
            throw new AssertionError("no face asks for a casing");
        });
    }

    /** @return the cells the faces in one state take their light from */
    private static Set<BlockPos> lights(MultimeshRenderer.Still[] stills, MultimeshCondition.State state) {
        List<BlockPos> lights = new ArrayList<>();
        for (MultimeshRenderer.Still still : stills) {
            if (still.mesh().states().contains(state)) lights.add(still.light());
        }
        return Set.copyOf(lights);
    }

    @Test
    void eachFaceTakesTheLightOfItsOwnCell() {
        MultimeshRenderer.Still[] stills = stills(UNTURNED, Map.of());
        // the relief stands in the cell before the slice
        assertEquals(Set.of(new BlockPos(1, 0, -1)), lights(stills, MultimeshCondition.State.ACTIVE));
        assertEquals(Set.of(new BlockPos(1, 1, 0)), lights(stills, MultimeshCondition.State.IDLE));
        assertEquals(Set.of(new BlockPos(0, 1, 0)), lights(stills, MultimeshCondition.State.PAUSED));
    }

    @Test
    void lightAndPlaceTurnAndMirrorWithTheMachine() {
        for (EnumFacing front : EnumFacing.HORIZONTALS) {
            for (boolean flipped : new boolean[] {false, true}) {
                MultimeshTurn turn = MultimeshTurn.of(front, EnumFacing.NORTH, flipped);
                MultimeshRenderer.Still[] stills = stills(turn, Map.of());
                assertEquals(
                        Set.of(turn.vector(new BlockPos(1, 0, -1))),
                        lights(stills, MultimeshCondition.State.ACTIVE),
                        front + " " + flipped);
                for (MultimeshRenderer.Still still : stills) {
                    if (!still.mesh().states().contains(MultimeshCondition.State.PAUSED)) continue;
                    assertEquals(turn.vector(new BlockPos(0, 1, 0)), new BlockPos(still.x(), still.y(), still.z()));
                }
            }
        }
    }

    @Test
    void aStateGroupThatAsksForAFittingNeedsBoth() {
        Set<BlockPos> relief = Set.of(new BlockPos(1, 0, -1));
        assertEquals(relief, lights(stills(UNTURNED, Map.of()), MultimeshCondition.State.ACTIVE));
        assertEquals(relief, lights(stills(UNTURNED, Map.of("core", "other")), MultimeshCondition.State.ACTIVE));
        assertEquals(
                Set.of(new BlockPos(1, 0, -1), new BlockPos(1, 1, 0)),
                lights(stills(UNTURNED, Map.of("core", "coil")), MultimeshCondition.State.ACTIVE));
    }

    @Test
    void aConditionOnAPlaceAsksWhatIsFitted() {
        MultimeshCondition coil = new MultimeshCondition(null, "core", "coil", null);
        MultimeshCondition any = new MultimeshCondition(null, "core", null, null);
        MultimeshCondition empty = new MultimeshCondition(null, null, null, "core");
        assertTrue(coil.fits(Map.of("core", "coil")));
        assertFalse(coil.fits(Map.of("core", "other")));
        assertFalse(coil.fits(Map.of()));
        assertTrue(any.fits(Map.of("core", "other")));
        assertTrue(empty.fits(Map.of()));
        assertFalse(empty.fits(Map.of("core", "coil")));
    }

    @Test
    void aMachineWithOnlyStateGroupsIsDrawn() {
        assertTrue(MultimeshRenderer.draws(catalog().model().at(1)));
        assertFalse(MultimeshRenderer.moves(catalog().model().at(1)));
    }
}
