package gregtech.kernel;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** What a split refuses, and that weights and shares belong to the caller. The shares are tested by the laws. */
class SharesTest {
    @Test
    void theWeightsStayAsTheyWere() {
        long[] weights = {84042, 31998, 0};

        assertArrayEquals(new long[] {21010500, 7999500, 0}, Shares.split(29010000, weights));
        assertArrayEquals(new long[] {84042, 31998, 0}, weights);
    }

    @Test
    void nothingIsDividedWithoutAPositiveWeight() {
        assertThrows(IllegalArgumentException.class, () -> Shares.split(10, new long[0]));
        assertThrows(IllegalArgumentException.class, () -> Shares.split(10, new long[] {0, 0}));
        assertThrows(IllegalArgumentException.class, () -> Shares.split(-1, new long[] {1}));
    }

    @Test
    void aNegativeWeightIsRefusedInAnyPlace() {
        assertThrows(IllegalArgumentException.class, () -> Shares.split(10, new long[] {-1, 2}));
        assertThrows(IllegalArgumentException.class, () -> Shares.split(10, new long[] {2, -1}));
        assertThrows(IllegalArgumentException.class, () -> Shares.split(10, new long[] {Long.MAX_VALUE, 1, -1}));
    }

    @Test
    void theSumOfTheWeightsHasToFit() {
        assertThrows(ArithmeticException.class, () -> Shares.split(10, new long[] {Long.MAX_VALUE, 1}));
    }

    @Test
    void theSharesBelongToTheCaller() {
        long[] first = Shares.split(3, new long[] {1, 2});
        long[] second = Shares.split(30, new long[] {1, 2});

        assertArrayEquals(new long[] {1, 2}, first);
        assertArrayEquals(new long[] {10, 20}, second);
    }
}
