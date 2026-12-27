package gregtech.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** What the meter refuses, that it stays as it was then, and what {@code take} hands out. The laws test the totals. */
class RateMeterTest {
    @Test
    void anOverflowChangesNothing() {
        RateMeter meter = new RateMeter();
        meter.setRate(0, Long.MAX_VALUE, 2);
        meter.book(1);

        assertThrows(ArithmeticException.class, () -> meter.total(4));
        assertThrows(ArithmeticException.class, () -> meter.book(4));
        assertThrows(ArithmeticException.class, () -> meter.setRate(4, 1, 1));
        assertEquals(Long.MAX_VALUE, meter.total(2)); // two odd halves make one more unit
    }

    @Test
    void anOverflowOfTheSumChangesNothing() {
        RateMeter meter = new RateMeter();
        meter.setRate(0, Long.MAX_VALUE, 3);
        meter.book(2);

        assertThrows(ArithmeticException.class, () -> meter.total(4));
        assertThrows(ArithmeticException.class, () -> meter.book(4));
        assertThrows(ArithmeticException.class, () -> meter.setRate(4, 1, 1));
        assertEquals(Long.MAX_VALUE, meter.total(3));
    }

    @Test
    void theSumOfWholeUnitsIsChecked() {
        RateMeter meter = new RateMeter();
        meter.setRate(0, 5_000_000_000_000_000_000L, 1);
        meter.book(1);

        assertThrows(ArithmeticException.class, () -> meter.total(2)); // each tick alone would fit
        assertEquals(5_000_000_000_000_000_000L, meter.total(1));
    }

    @Test
    void onlyTheTotalHasToFit() {
        RateMeter meter = new RateMeter();
        meter.setRate(0, -5_000_000_000_000_000_000L, 1);
        meter.setRate(1, 5_000_000_000_000_000_000L, 1);

        assertEquals(5_000_000_000_000_000_000L, meter.total(3)); // the last two ticks alone would not fit
    }

    @Test
    void theLowestRateIsARateToo() {
        RateMeter meter = new RateMeter();
        meter.setRate(0, Long.MIN_VALUE, 2);

        assertEquals(Long.MIN_VALUE / 2, meter.total(1));
    }

    @Test
    void aTickIsNotNegative() {
        assertThrows(IllegalArgumentException.class, () -> new RateMeter().total(-1));
    }

    @Test
    void takingHandsOutWhatWasBookedBefore() {
        RateMeter meter = new RateMeter();
        meter.setRate(0, 10, 1);
        meter.book(5);

        assertEquals(70, meter.take(7));
        meter.book(8);
        assertEquals(10, meter.take(8));
        assertEquals(0, meter.take(8));
    }

    @Test
    void theClockDoesNotGoBack() {
        RateMeter meter = new RateMeter();
        meter.setRate(10, 1, 1);

        assertEquals(0, meter.total(10));
        assertThrows(IllegalArgumentException.class, () -> meter.total(9));

        meter.book(20);
        assertThrows(IllegalArgumentException.class, () -> meter.book(19));
        assertThrows(IllegalArgumentException.class, () -> meter.setRate(19, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> meter.take(19));
        assertThrows(IllegalArgumentException.class, () -> meter.total(Long.MIN_VALUE));
        assertEquals(10, meter.total(20));

        meter.setRate(30, 1, 1); // the same rate again is a booking too
        assertThrows(IllegalArgumentException.class, () -> meter.total(29));
    }

    @Test
    void takingLosesNoFraction() {
        RateMeter meter = new RateMeter();
        meter.setRate(0, 10, 3);

        assertEquals(3, meter.take(1));
        assertEquals(3, meter.take(2));
        assertEquals(4, meter.take(3));
        assertEquals(0, meter.take(3));
    }

    @Test
    void aRefusedTakeChangesNothing() {
        RateMeter meter = new RateMeter();
        meter.setRate(0, Long.MAX_VALUE, 1);

        assertThrows(ArithmeticException.class, () -> meter.take(2));
        assertEquals(Long.MAX_VALUE, meter.take(1));
    }

    @Test
    void aDivisorIsPositive() {
        RateMeter meter = new RateMeter();
        meter.setRate(0, 1, 1);

        assertThrows(IndexOutOfBoundsException.class, () -> meter.setRate(5, 1, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> meter.setRate(5, 1, -1));
        assertEquals(7, meter.total(7));
        assertEquals(3, meter.total(3)); // the refused calls at tick 5 booked nothing
    }

    @Test
    void aRefusedTakeKeepsWhatWasBooked() {
        RateMeter meter = new RateMeter();
        meter.setRate(0, Long.MAX_VALUE, 1);
        meter.book(1);

        assertThrows(ArithmeticException.class, () -> meter.take(2));
        assertEquals(Long.MAX_VALUE, meter.total(1));
    }

    @Test
    void takingHandsOutANegativeTotal() {
        RateMeter meter = new RateMeter();
        meter.setRate(0, -4, 3);

        assertEquals(-2, meter.take(1)); // -4/3, rounded down
        assertEquals(-1, meter.take(2)); // -8/3 in all
        assertEquals(-1, meter.take(3)); // -4 in all
        assertEquals(0, meter.total(3));
    }

    @Test
    void takingKeepsTheFractionsOfOtherDivisors() {
        RateMeter meter = new RateMeter();
        meter.setRate(0, 1, 3);
        meter.setRate(1, 1, 5);

        assertEquals(0, meter.take(2));
        assertThrows(IllegalArgumentException.class, () -> meter.total(1)); // a take of nothing books too
        meter.setRate(2, 1, 3);
        assertEquals(1, meter.total(4)); // one third from the first tick, two from the last two
    }

    @Test
    void aTotalIsGoneOnceItIsTaken() {
        RateMeter meter = new RateMeter();
        meter.setRate(0, 10, 1);

        assertEquals(30, meter.total(3));
        assertEquals(30, meter.take(3));
        assertEquals(0, meter.total(3));
    }

    @Test
    void theClockOfAnIdleMeterDoesNotGoBack() {
        RateMeter meter = new RateMeter();
        meter.book(5);

        assertThrows(IllegalArgumentException.class, () -> meter.book(4));
        assertThrows(IllegalArgumentException.class, () -> meter.take(4));
        assertThrows(IllegalArgumentException.class, () -> meter.setRate(4, 1, 1));
    }
}
