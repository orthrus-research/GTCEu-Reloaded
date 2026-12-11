package gregtech.api.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

public class RedstoneValueTest {

    @Test
    public void Test_Ordinary_Ratio() {
        assertEquals(7, RedstoneUtil.computeRedstoneValue(500, 1000, false));
        assertEquals(15, RedstoneUtil.computeRedstoneValue(1000, 1000, false));
        assertEquals(15, RedstoneUtil.computeRedstoneValue(0, 1000, true));
    }

    @Test
    public void Test_Full_Long_Capacity_Reads_Full() {
        assertEquals(15, RedstoneUtil.computeRedstoneValue(Long.MAX_VALUE, Long.MAX_VALUE, false));
    }

    @Test
    public void Test_Half_Long_Capacity_Reads_Seven() {
        assertEquals(7, RedstoneUtil.computeRedstoneValue(Long.MAX_VALUE / 2, Long.MAX_VALUE, false));
    }
}
