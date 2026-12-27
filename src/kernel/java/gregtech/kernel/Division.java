package gregtech.kernel;

/**
 * The result of a division rounded down.
 *
 * @param quotient  the whole part
 * @param remainder what is left over, from 0 to one less than the divisor
 */
public record Division(long quotient, long remainder) {}
