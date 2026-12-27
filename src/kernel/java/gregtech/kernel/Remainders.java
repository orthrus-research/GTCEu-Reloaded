package gregtech.kernel;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What the divisions of one quantity left over, so that no fraction is lost between operations. A remainder counts
 * parts of its own divisor, so there is one for each divisor, and an operation uses and replaces only that one. An
 * entry that is not 0 stays until its divisor is used again, so the divisors must come from a small, fixed set.
 *
 * <p>Each counted quantity needs an instance of its own. Two quantities that shared one would pass fractions to each
 * other, and whole units would appear that neither of them has.
 */
public final class Remainders {
    private final Map<Long, Long> byDivisor = new LinkedHashMap<>();

    /** The remainder kept for this divisor, 0 if there is none. */
    public long of(long divisor) {
        return byDivisor.getOrDefault(divisor, 0L);
    }

    /**
     * Divides an amount together with the remainder kept for the divisor, and keeps the new remainder.
     *
     * <p>The new remainder is kept at once. An operation that can still fail takes the quotient from {@link
     * ExactMath#divide} with the remainder of {@link #of}, checks and writes its sums, and calls this method last. It
     * adds up its amounts with the same divisor before it divides them, because a remainder counts only once.
     *
     * @return the whole part, which always fits because it is never larger in size than the amount
     * @throws IndexOutOfBoundsException if the divisor is not positive
     */
    public long divide(long amount, long divisor) {
        return divide(amount, 1, divisor);
    }

    /**
     * The same for the amount {@code a * w}, which itself need not fit a {@code long}.
     *
     * @throws ArithmeticException if the whole part does not fit a {@code long}; nothing changes then
     * @throws IndexOutOfBoundsException if the divisor is not positive
     */
    public long divide(long a, long w, long divisor) {
        Division division = ExactMath.divide(a, w, divisor, of(divisor));
        keep(divisor, division.remainder());
        return division.quotient();
    }

    void keep(long divisor, long remainder) {
        if (remainder == 0) {
            byDivisor.remove(divisor);
        } else {
            byDivisor.put(divisor, remainder);
        }
    }
}
