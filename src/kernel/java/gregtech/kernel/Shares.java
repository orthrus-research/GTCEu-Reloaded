package gregtech.kernel;

/** Divides a total among parts so that the shares add up to it. */
public final class Shares {
    private static final int SERVED = -1;

    private Shares() {}

    /**
     * Divides a total in proportion to weights by largest remainder: each share is rounded down, and the units still
     * missing go one each to the parts with the largest remainders. Between equal remainders the earlier part comes
     * first, so the caller passes consumers in the order of their positions and the parts of a mixture in that of their
     * identifiers, never in that of a hash map.
     *
     * <p>A parcel of a mixture is split in one call, because the shares of two portions of it can add up to other
     * numbers than the shares of the whole.
     *
     * @throws IllegalArgumentException if the total or a weight is negative, or no weight is positive
     * @throws ArithmeticException      if the sum of the weights does not fit a {@code long}
     */
    public static long[] split(long total, long[] weights) {
        if (total < 0) throw new IllegalArgumentException("Negative total " + total);

        long sum = sum(weights);
        long[] shares = new long[weights.length];
        long[] remainders = new long[weights.length];
        long missing = total;
        for (int i = 0; i < weights.length; i++) {
            Division share = ExactMath.divide(total, weights[i], sum, 0);
            shares[i] = share.quotient();
            remainders[i] = share.remainder();
            missing -= share.quotient();
        }

        while (missing > 0) {
            int next = firstLargest(remainders);
            shares[next]++;
            remainders[next] = SERVED;
            missing--;
        }
        return shares;
    }

    private static long sum(long[] weights) {
        for (long weight : weights) {
            if (weight < 0) throw new IllegalArgumentException("Negative weight " + weight);
        }

        long sum = 0;
        for (long weight : weights) {
            sum = Math.addExact(sum, weight);
        }
        if (sum == 0) throw new IllegalArgumentException("No weight is positive");
        return sum;
    }

    private static int firstLargest(long[] remainders) {
        int first = 0;
        long largest = SERVED;
        for (int i = 0; i < remainders.length; i++) {
            if (remainders[i] > largest) {
                first = i;
                largest = remainders[i];
            }
        }
        return first;
    }
}
