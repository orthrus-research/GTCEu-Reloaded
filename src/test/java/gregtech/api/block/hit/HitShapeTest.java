package gregtech.api.block.hit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import dev.orthlib.api.geometry.IndexedShape;
import dev.orthlib.api.geometry.ShapeSet;
import gregtech.api.cover.CoverUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import org.junit.jupiter.api.Test;

/**
 * A hit shape is a value that brings what OrthLib traces it as, and a shape set is made from the shapes a trace is
 * given, in their order, every time but for a block of one shape.
 */
class HitShapeTest {

    private static final AxisAlignedBB MIDDLE = new AxisAlignedBB(0.25, 0.25, 0.25, 0.75, 0.75, 0.75);

    private static List<HitShape> values(ShapeSet<HitShape> set) {
        return set.shapes().stream().map(IndexedShape::value).toList();
    }

    @Test
    void shapesAreValues() {
        HitShape one = new HitShape(MIDDLE, new HitPart.PipeMiddle(false));
        HitShape two =
                new HitShape(new AxisAlignedBB(0.25, 0.25, 0.25, 0.75, 0.75, 0.75), new HitPart.PipeMiddle(false));
        assertEquals(one, two);
        assertEquals(one.hashCode(), two.hashCode());
        assertNotEquals(one, new HitShape(MIDDLE, new HitPart.PipeMiddle(true)));
        assertNotEquals(one, new HitShape(MIDDLE.grow(0.01), new HitPart.PipeMiddle(false)));
    }

    @Test
    void aShapeTracesAsItsOwnBox() {
        HitShape shape = new HitShape(MIDDLE, HitPart.BODY);
        assertSame(shape, shape.indexed().value());
        assertEquals(0.25, shape.indexed().bounds().minimum().x());
        assertEquals(0.75, shape.indexed().bounds().maximum().z());
        assertNull(new HitShape(new AxisAlignedBB(0, 0.25, 0.25, 0, 0.75, 0.75), HitPart.BODY).indexed());
    }

    @Test
    void theSetIsTheShapesGivenInTheirOrder() {
        HitShape plate = CoverUtil.getCoverPlateShape(EnumFacing.NORTH, 1 / 16.0);
        HitShape middle = new HitShape(MIDDLE, new HitPart.PipeMiddle(false));
        HitShape flat =
                new HitShape(new AxisAlignedBB(0, 0.25, 0.25, 0, 0.75, 0.75), new HitPart.PipeArm(EnumFacing.WEST));
        assertEquals(List.of(middle, plate), values(HitShapes.pickable(List.of(middle, flat, plate))));
        assertEquals(List.of(plate, middle), values(HitShapes.pickable(List.of(plate, middle))));
        List<HitShape> changing = new ArrayList<>(List.of(middle, plate));
        ShapeSet<HitShape> before = HitShapes.pickable(changing);
        changing.remove(plate);
        changing.add(CoverUtil.getCoverPlateShape(EnumFacing.SOUTH, 1 / 16.0));
        assertEquals(List.of(middle, plate), values(before));
        assertEquals(changing, values(HitShapes.pickable(changing)));
    }

    @Test
    void aBlockOfOneShapeHasThatShapesSet() {
        HitShape body = new HitShape(MIDDLE, HitPart.BODY);
        assertSame(HitShapes.pickable(List.of(body)), HitShapes.pickable(List.of(body)));
        assertEquals(List.of(body), values(HitShapes.pickable(List.of(body))));
        HitShape flat = new HitShape(new AxisAlignedBB(0, 0, 0, 1, 0, 1), HitPart.BODY);
        assertEquals(List.of(), values(HitShapes.pickable(List.of(flat))));
    }

    @Test
    void coverPlatesAreSharedByThicknessAndFace() {
        for (EnumFacing side : EnumFacing.VALUES) {
            HitShape plate = CoverUtil.getCoverPlateShape(side, 1 / 16.0);
            assertSame(plate, CoverUtil.getCoverPlateShape(side, 1 / 16.0));
            assertEquals(CoverUtil.getCoverPlateBounds(side, 1 / 16.0), plate.box());
            assertEquals(new HitPart.Cover(side), plate.part());
            assertEquals(
                    CoverUtil.getCoverPlateBounds(side, 1 / 8.0),
                    CoverUtil.getCoverPlateShape(side, 1 / 8.0).box());
        }
    }

    @Test
    void thicknessesAreKeptApart() {
        ByThickness table =
                new ByThickness(t -> new HitShape[] {new HitShape(new AxisAlignedBB(0, 0, 0, t, t, t), HitPart.BODY)});
        for (int i = 1; i <= 20; i++) {
            double t = i / 32.0;
            assertEquals(t, table.get(t)[0].box().maxX);
            assertSame(table.get(t), table.get(t));
        }
        assertEquals(0.5, table.get(0.5)[0].box().maxX);
    }
}
