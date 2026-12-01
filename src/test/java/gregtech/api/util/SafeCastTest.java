package gregtech.api.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class SafeCastTest {

    @Test
    public void Test_Safe_Cast_Clamps_Both_Ends() {
        assertEquals(Integer.MAX_VALUE, GTUtility.safeCastLongToInt(Long.MAX_VALUE));
        assertEquals(Integer.MIN_VALUE, GTUtility.safeCastLongToInt(Long.MIN_VALUE));
        assertEquals(-5, GTUtility.safeCastLongToInt(-5L));
    }

    @Test
    public void Test_Generator_Tank_Size_At_Tier_Zero_Is_Not_Empty() {
        assertEquals(16000, GTUtility.steamGeneratorTankSizeFunction.apply(0));
        assertEquals(4000, GTUtility.genericGeneratorTankSizeFunction.apply(0));
        assertEquals(8000, GTUtility.genericGeneratorTankSizeFunction.apply(2));
    }
}
