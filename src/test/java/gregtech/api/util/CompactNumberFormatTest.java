package gregtech.api.util;

import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class CompactNumberFormatTest {

    private static String compact(long value, int precision) {
        return TextFormattingUtil.formatBigIntToCompactString(BigInteger.valueOf(value), precision);
    }

    @Test
    public void belowThePrecisionThresholdPrintsTheWholeNumber() {
        assertEquals("0", compact(0, 7));
        assertEquals("9999999", compact(9_999_999, 7));
    }

    @Test
    public void fractionFollowsTheIntegerPart() {
        assertEquals("12.3456M", compact(12_345_678, 7));
        assertEquals("123.4567M", compact(123_456_789, 7));
        assertEquals("1.2345G", compact(1_234_567_890, 7));
        assertEquals("-12.3456M", compact(-12_345_678, 7));
    }

    @Test
    public void leadingZerosOfTheFractionAreKept() {
        assertEquals("10.0500M", compact(10_050_000, 7));
        assertEquals("1.0000G", compact(1_000_000_123L, 7));
    }

    @Test
    public void valuesAboveTheLongRangeKeepTheirSuffix() {
        BigInteger value = new BigInteger("123456789012345678901234");
        assertEquals("123.4567Z", TextFormattingUtil.formatBigIntToCompactString(value, 7));
    }
}
