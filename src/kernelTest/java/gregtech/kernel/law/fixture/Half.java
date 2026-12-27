package gregtech.kernel.law.fixture;

/** Halves a number that is even and refuses an odd one. */
final class Half {
    private Half() {}

    static long of(long number) {
        if (number % 2 != 0) throw new IllegalArgumentException("Odd number " + number);
        return number / 2;
    }
}
