package gregtech.kernel;

import java.math.BigInteger;
import java.util.Objects;

/** Arithmetic on counts. Every result is exact, and a result that does not fit a {@code long} is an error. */
public final class ExactMath {
    private ExactMath() {}

    /**
     * Divides {@code a * w + r} by {@code d} and rounds down, as if the numbers had no limit in size.
     *
     * @param r the remainder of an earlier division by {@code d}, or 0
     * @throws IndexOutOfBoundsException if {@code r} is not from 0 to {@code d - 1}, or {@code d} is not positive
     * @throws ArithmeticException       if the quotient does not fit a {@code long}
     */
    public static Division divide(long a, long w, long d, long r) {
        return addDivided(0, a, w, d, r);
    }

    /** The same division with its quotient added to {@code base}. Only the sum has to fit a {@code long}. */
    static Division addDivided(long base, long a, long w, long d, long r) {
        Objects.checkIndex(r, d);
        try {
            // Dividing before multiplying keeps the products small enough for almost every call.
            long first = Math.multiplyExact(Math.floorDiv(a, d), w);
            long last = Math.addExact(Math.multiplyExact(Math.floorMod(a, d), w), r);
            long quotient = Math.addExact(first, Math.floorDiv(last, d));
            return new Division(Math.addExact(base, quotient), Math.floorMod(last, d));
        } catch (ArithmeticException tooLarge) {
            return divideWide(base, a, w, d, r);
        }
    }

    /**
     * Adds each change to the count at the same index; the changes are only read. All sums are checked before the first
     * count is written, so an overflow changes nothing.
     *
     * <p>Each count stands in the array once, with one change. A caller that changes a count several times adds these
     * changes up first, with checked additions, and what it takes before what it adds.
     *
     * @throws IllegalArgumentException if the arrays differ in length
     * @throws ArithmeticException      if a sum does not fit a {@code long}
     */
    public static void addAll(long[] counts, long[] changes) {
        if (counts.length != changes.length) {
            throw new IllegalArgumentException(changes.length + " changes for " + counts.length + " counts");
        }

        for (int i = 0; i < counts.length; i++) {
            Math.addExact(counts[i], changes[i]);
        }

        for (int i = 0; i < counts.length; i++) {
            counts[i] += changes[i];
        }
    }

    private static Division divideWide(long base, long a, long w, long d, long r) {
        BigInteger divisor = BigInteger.valueOf(d);
        BigInteger dividend =
                BigInteger.valueOf(a).multiply(BigInteger.valueOf(w)).add(BigInteger.valueOf(r));
        BigInteger remainder = dividend.mod(divisor);
        BigInteger quotient = dividend.subtract(remainder).divide(divisor);
        return new Division(quotient.add(BigInteger.valueOf(base)).longValueExact(), remainder.longValue());
    }
}
