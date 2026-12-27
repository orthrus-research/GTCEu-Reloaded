package gregtech.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** What is refused, that the remainders stay as they were then, and that each is kept. The laws test the divisions. */
class RemaindersTest {
    @Test
    void aDivisorIsPositive() {
        Remainders remainders = new Remainders();
        remainders.divide(5, 3);

        assertThrows(IndexOutOfBoundsException.class, () -> remainders.divide(1, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> remainders.divide(1, -3));
        assertThrows(IndexOutOfBoundsException.class, () -> remainders.divide(0, 0));
        assertEquals(2, remainders.of(3));
        assertEquals(0, remainders.of(-3));
    }

    /** The heat of 33 t of water: the product is larger than a long, and the quotient is not. */
    @Test
    void anAmountCanBeAProductBeyondALong() {
        Remainders remainders = new Remainders();
        assertEquals(15_866_222, remainders.divide(1_000_000, 285_830, 18_015));
        assertEquals(10_670, remainders.of(18_015));

        assertEquals(523_585_345_545_379L, remainders.divide(33_000_000_000_000L, 285_830, 18_015));
        assertEquals(7_985, remainders.of(18_015));

        assertEquals(366_503_875_925L, remainders.divide(1, 1L << 40, 3));
        assertEquals(1, remainders.of(3));
    }

    @Test
    void aFactorCanBeNegative() {
        Remainders remainders = new Remainders();
        assertEquals(-2, remainders.divide(5, -1, 3)); // -5/3, rounded down
        assertEquals(1, remainders.of(3));
    }

    @Test
    void aWholePartBeyondALongChangesNothing() {
        Remainders remainders = new Remainders();
        remainders.divide(5, 3);

        assertThrows(ArithmeticException.class, () -> remainders.divide(Long.MAX_VALUE, 4, 3));
        assertEquals(2, remainders.of(3));
    }

    @Test
    void noDivisorIsForgotten() {
        Remainders remainders = new Remainders();
        for (long divisor = 2; divisor <= 1000; divisor++) assertEquals(0, remainders.divide(1, divisor));
        for (long divisor = 2; divisor <= 1000; divisor++) assertEquals(1, remainders.of(divisor));
    }
}
