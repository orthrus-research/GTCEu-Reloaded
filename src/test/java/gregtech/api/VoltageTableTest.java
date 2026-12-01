package gregtech.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

public class VoltageTableTest {

    @Test
    public void Test_VAOC_Is_Fifteen_Sixteenths_Of_VOC() {
        assertEquals(GTValues.VOC.length, GTValues.VAOC.length);
        for (int i = 0; i < GTValues.VOC.length; i++) {
            long expected = BigInteger.valueOf(GTValues.VOC[i])
                    .multiply(BigInteger.valueOf(15))
                    .divide(BigInteger.valueOf(16))
                    .longValueExact();
            assertEquals(expected, GTValues.VAOC[i], "tier " + i);
        }
    }

    @Test
    public void Test_VAOC_Keeps_The_Correct_Low_Tiers() {
        assertEquals(7L, GTValues.VAOC[0]);
        assertEquals(30L, GTValues.VAOC[1]);
        assertEquals(122880L, GTValues.VAOC[7]);
    }
}
