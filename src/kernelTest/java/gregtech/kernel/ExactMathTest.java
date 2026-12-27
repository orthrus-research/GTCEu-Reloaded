package gregtech.kernel;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** What the methods refuse, and that the changes are only read. Their results are tested by the laws. */
class ExactMathTest {
    @Test
    void aRemainderIsSmallerThanItsDivisor() {
        assertEquals(new Division(0, 2), ExactMath.divide(0, 1, 3, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> ExactMath.divide(0, 1, 3, 3));
        assertThrows(IndexOutOfBoundsException.class, () -> ExactMath.divide(0, 1, 3, -1));
    }

    @Test
    void aDivisorIsPositive() {
        assertThrows(IndexOutOfBoundsException.class, () -> ExactMath.divide(1, 1, 0, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> ExactMath.divide(1, 1, -1, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> ExactMath.divide(1, 1, Long.MIN_VALUE, 0));
    }

    @Test
    void everyCountHasOneChange() {
        long[] counts = {1, 2};
        assertThrows(IllegalArgumentException.class, () -> ExactMath.addAll(counts, new long[] {1}));
        assertThrows(IllegalArgumentException.class, () -> ExactMath.addAll(counts, new long[] {1, 1, 1}));
        assertThrows(IllegalArgumentException.class, () -> ExactMath.addAll(counts, new long[0]));
        assertThrows(IllegalArgumentException.class, () -> ExactMath.addAll(new long[0], counts));
        assertArrayEquals(new long[] {1, 2}, counts);
    }

    @Test
    void anOverflowChangesNoCount() {
        long[] counts = {1, Long.MAX_VALUE};
        assertThrows(ArithmeticException.class, () -> ExactMath.addAll(counts, new long[] {1, 1}));
        assertArrayEquals(new long[] {1, Long.MAX_VALUE}, counts);
    }

    @Test
    void theChangesStayAsTheyWere() {
        long[] counts = {1, 2};
        long[] changes = {10, -20};
        ExactMath.addAll(counts, changes);

        assertArrayEquals(new long[] {11, -18}, counts);
        assertArrayEquals(new long[] {10, -20}, changes);
    }
}
