package gregtech.kernel.law.fixture;

import java.math.BigInteger;
import java.util.function.LongUnaryOperator;

/** A count, with a place for each kind of fault that the harness seeds. */
final class Sample {
    private long count;

    long count() {
        return count;
    }

    void add(long amount, long factor) {
        set(Math.addExact(count, Math.multiplyExact(amount, factor)));
    }

    void take(long amount) {
        set(Math.subtractExact(count, amount));
    }

    /** Sets the count to {@code (count * factor + 1) / divisor}, rounded down. */
    void scale(long factor, long divisor) {
        BigInteger by = BigInteger.valueOf(divisor);
        BigInteger product =
                BigInteger.valueOf(count).multiply(BigInteger.valueOf(factor)).add(BigInteger.ONE);
        set(product.subtract(product.mod(by)).divide(by).longValueExact());
    }

    /** Sets the count to the number of pairs that so many things make. */
    void pair() {
        set(count * (count - 1) / 2);
    }

    /** Parts of the count that differ by 1 at most, the larger ones first. */
    long[] split(int parts) {
        long[] shares = new long[parts];
        for (int i = 0; i < parts; i++) {
            shares[i] = Math.floorDiv(count, parts) + (i < Math.floorMod(count, parts) ? 1 : 0);
        }
        return shares;
    }

    /** The sum of the decimal digits of the count, or -1 if the count is negative. */
    long digits() {
        if (count < 0) return -1;
        LongUnaryOperator last = number -> number % 10;
        long sum = 0;
        for (long rest = count; rest > 0; rest /= 10) {
            sum += last.applyAsLong(rest);
        }
        return sum;
    }

    private void set(long count) {
        this.count = count;
    }
}
