package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import dev.orthlib.api.geometry.BoxFace;
import dev.orthlib.api.geometry.Point3;
import dev.orthlib.api.mesh.LightFloor;
import dev.orthlib.api.mesh.MeshPart;
import dev.orthlib.api.mesh.MeshQuad;
import dev.orthlib.api.mesh.MeshVertex;
import dev.orthlib.api.mesh.PartLayer;
import dev.orthlib.api.render.GameLayer;
import java.util.List;
import java.util.Optional;
import net.minecraft.util.EnumFacing;
import org.junit.jupiter.api.Test;

/** The faces a look sink makes: their turns, their lift, their culling, and where emissive faces go. */
class LookSinkTest {

    private static final String SPRITE = "gregtech:blocks/test/face";

    /**
     * A turn moves a face as the old renderers' rotations did: a rotation about the axis through the origin followed by
     * a translation back into the block. The expected points are those maps, written out for one quarter turn.
     */
    @Test
    void aQuarterTurnIsTheRenderersRotationAboutTheCentre() {
        double[][] points = {{0, 0, 0}, {1, 0, 0}, {0.25, 0.5, 0.75}, {1, 1, 0}, {0.125, 1, 0.875}};
        for (double[] p : points) {
            Point3 point = new Point3(p[0], p[1], p[2]);
            // Y: a front to the east turns the top by a half pi about Y, then moves it by (0, 0, 1).
            assertEquals(new Point3(p[2], p[1], 1 - p[0]), LookSink.turn(point, EnumFacing.Axis.Y, 1));
            // X: an aligned east side with a front up turns by minus a half pi about X, then moves by (0, 0, 1).
            assertEquals(new Point3(p[0], p[2], 1 - p[1]), LookSink.turn(point, EnumFacing.Axis.X, 3));
            // Z: an aligned north side with a front up turns by a half pi about Z, then moves by (1, 0, 0).
            assertEquals(new Point3(1 - p[1], p[0], p[2]), LookSink.turn(point, EnumFacing.Axis.Z, 1));
            // A half turn about Y with a front to the north, then (1, 0, 1).
            assertEquals(new Point3(1 - p[0], p[1], 1 - p[2]), LookSink.turn(point, EnumFacing.Axis.Y, 2));
        }
    }

    @Test
    void aTurnKeepsTheFaceInItsPlaneAndItsTextureOnItsCorners() {
        for (EnumFacing side : EnumFacing.VALUES) {
            MeshQuad flat = LookSink.quad(side, 0, 0, 0);
            for (int turns = 0; turns < 4; turns++) {
                MeshQuad turned = LookSink.quad(side, 0, 0, turns);
                assertEquals(Optional.of(LookSink.boxFace(side)), turned.cullFace(), "culled by its own side");
                assertEquals(flat.normal(), turned.normal(), side + " keeps its normal");
                for (int corner = 0; corner < 4; corner++) {
                    MeshVertex before = flat.vertices().get(corner);
                    MeshVertex after = turned.vertices().get(corner);
                    assertEquals(before.u(), after.u());
                    assertEquals(before.v(), after.v());
                    Point3 expected = LookSink.turn(before.position(), side.getAxis(), turns);
                    assertEquals(expected, after.position());
                }
            }
        }
    }

    @Test
    void aLiftedFaceStandsOutAlongItsSide() {
        for (MeshVertex vertex : LookSink.quad(EnumFacing.UP, 0, 1, 0).vertices()) {
            assertEquals(1 + LookSink.LIFT, vertex.position().y());
        }
        for (MeshVertex vertex : LookSink.quad(EnumFacing.WEST, 0, 1, 2).vertices()) {
            assertEquals(-LookSink.LIFT, vertex.position().x());
        }
        assertEquals(
                Optional.of(BoxFace.MIN_X),
                LookSink.quad(EnumFacing.WEST, 0, 1, 2).cullFace());
    }

    @Test
    void theBottomMirrorsItsV() {
        assertEquals(
                MeshQuad.cuboidFace(dev.orthlib.api.geometry.Bounds3.of(0, 0, 0, 1, 1, 1), BoxFace.MIN_Y, 0, true)
                        .vertices(),
                LookSink.quad(EnumFacing.DOWN, 0, 0, 0).vertices());
    }

    @Test
    void emissiveFacesGoWhereThePolicyPutsThem() {
        assertEmissive(EmissivePolicy.DECLARED, false, PartLayer.declared(LookSink.BLOOM), LightFloor.full());
        assertEmissive(EmissivePolicy.FALLBACK, false, PartLayer.game(GameLayer.CUTOUT), LightFloor.full());
        assertEmissive(EmissivePolicy.PLAIN, false, PartLayer.game(GameLayer.CUTOUT_MIPPED), LightFloor.none());
        assertEmissive(EmissivePolicy.PLAIN, true, PartLayer.game(GameLayer.CUTOUT_MIPPED), LightFloor.full());
    }

    @Test
    void partsComeByLayerAndShareMaterials() {
        LookSink sink = new LookSink(EmissivePolicy.DECLARED);
        sink.emissiveFace(EnumFacing.NORTH, SPRITE + "_emissive", 0, 0, false);
        sink.tint(LookSink.PAINT_TINT).face(EnumFacing.NORTH, SPRITE, 0, 0);
        sink.face(EnumFacing.SOUTH, SPRITE, 0, 0);
        List<MeshPart> parts = sink.parts();
        assertEquals(2, parts.size());
        assertEquals(PartLayer.game(GameLayer.CUTOUT_MIPPED), parts.get(0).layer(), "game layers first");
        assertEquals(PartLayer.declared(LookSink.BLOOM), parts.get(1).layer());
        assertEquals(2, parts.get(0).mesh().quadCount());
        assertEquals(1, parts.get(0).mesh().materialCount(), "one material for equal faces");
        assertEquals(
                LookSink.PAINT_TINT, parts.get(0).mesh().materials().getFirst().tintIndex());
        assertEquals(-1, parts.get(1).mesh().materials().getFirst().tintIndex());
    }

    private static void assertEmissive(EmissivePolicy policy, boolean litWhenPlain, PartLayer layer, LightFloor floor) {
        LookSink sink = new LookSink(policy);
        sink.emissiveFace(EnumFacing.EAST, SPRITE, 0, 0, litWhenPlain);
        List<MeshPart> parts = sink.parts();
        assertEquals(1, parts.size());
        assertEquals(layer, parts.getFirst().layer(), policy.name());
        assertEquals(floor, parts.getFirst().mesh().materials().getFirst().lightFloor(), policy.name());
    }
}
