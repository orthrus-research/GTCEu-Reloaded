package gregtech.kernel;

import java.util.Objects;

/**
 * The whole units that a constant rate has delivered. Between two changes of the rate nothing has to run: the total at
 * any later tick is calculated from the tick of the last booking. It is the same however often it is read or booked.
 *
 * <p>The fraction of a unit left at a change of the rate belongs to its divisor and waits until a rate with the same
 * divisor is set; 1/2 and 2/4 have different ones. So what was taken and the total together lie below the exact amount
 * by less than one unit for each divisor used, and the meter keeps an entry for each fraction that waits. Give all
 * rates of a meter one common divisor, or a few fixed ones.
 */
public final class RateMeter {
    private final Remainders remainders = new Remainders();
    private long divisor = 1;
    private long amount;
    private long bookedAt;
    private long booked;

    /**
     * The units delivered up to this tick, counted from the last {@link #take} or from the start. It changes nothing.
     *
     * @throws IllegalArgumentException if the tick is before the last booking, or negative
     * @throws ArithmeticException      if the total does not fit a {@code long}
     */
    public long total(long now) {
        return settled(now).quotient();
    }

    /**
     * Books the units delivered up to this tick.
     *
     * @throws IllegalArgumentException if the tick is before the last booking, or negative
     * @throws ArithmeticException      if the total does not fit a {@code long}; nothing changes then
     */
    public void book(long now) {
        Division total = settled(now);
        this.booked = total.quotient();
        remainders.keep(divisor, total.remainder());
        this.bookedAt = now;
    }

    /**
     * Books the units delivered up to this tick, takes them out and counts from zero again. The remainders stay, so no
     * fraction is lost.
     *
     * <p>The units taken are one change of a count, and the caller adds them up with its other changes of that count.
     * An operation that can still fail reads {@link #total}, checks and writes its sums, and calls this method last.
     *
     * @throws IllegalArgumentException if the tick is before the last booking, or negative
     * @throws ArithmeticException      if the total does not fit a {@code long}; nothing changes then
     */
    public long take(long now) {
        book(now);

        long taken = booked;
        this.booked = 0;
        return taken;
    }

    /**
     * Books the units delivered so far and works at {@code amount / divisor} units per tick from this tick on.
     * A refused call changes nothing.
     *
     * @param amount  negative for a rate that takes units away; the total is rounded down and can be negative too
     * @param divisor one of the few that this meter uses, because a fraction waits for its own divisor
     * @throws IndexOutOfBoundsException if the divisor is not positive
     * @throws IllegalArgumentException  if the tick is before the last booking, or negative
     * @throws ArithmeticException       if the total does not fit a {@code long}
     */
    public void setRate(long now, long amount, long divisor) {
        Objects.checkIndex(0, divisor); // a divisor is positive

        book(now);
        this.amount = amount;
        this.divisor = divisor;
    }

    /** The total at this tick with the remainder of its division. */
    private Division settled(long now) {
        if (now < bookedAt) {
            throw new IllegalArgumentException("Tick " + now + " is before the last booking at " + bookedAt);
        }

        return ExactMath.addDivided(booked, now - bookedAt, amount, divisor, remainders.of(divisor));
    }
}
