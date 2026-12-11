package gregtech.api.util;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

public class PositionedRectTest {

    private static final PositionedRect BOX = new PositionedRect(10, 10, 20, 20);

    @Test
    public void Test_Contained_Rect_Intersects_Both_Ways() {
        PositionedRect inner = new PositionedRect(15, 15, 5, 5);
        assertTrue(BOX.intersects(inner));
        assertTrue(inner.intersects(BOX));
    }

    @Test
    public void Test_Cross_Shaped_Overlap_Intersects() {
        PositionedRect bar = new PositionedRect(0, 15, 50, 5);
        assertTrue(BOX.intersects(bar));
        assertTrue(bar.intersects(BOX));
    }

    @Test
    public void Test_Separate_Rects_Do_Not_Intersect() {
        assertFalse(BOX.intersects(new PositionedRect(40, 10, 5, 5)));
        assertFalse(BOX.intersects(new PositionedRect(10, 40, 5, 5)));
    }

    @Test
    public void Test_Corner_Overlap_Intersects() {
        assertTrue(BOX.intersects(new PositionedRect(25, 25, 10, 10)));
    }
}
