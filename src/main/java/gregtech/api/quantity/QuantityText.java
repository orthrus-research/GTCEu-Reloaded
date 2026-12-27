package gregtech.api.quantity;

import gregtech.api.util.LocalizationUtils;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.List;
import org.jetbrains.annotations.ApiStatus;

/**
 * Turns counts of mass and energy, and pressures, into display text.
 * <p>
 * A rounded value has three significant figures, halves rounded away from zero; a value that needs no rounding has no
 * trailing zeros. The unit is the largest of the profile's units in which the rounded value is at least 1 in
 * magnitude, or else the smallest one. The text of a unit comes from its language entry.
 */
@ApiStatus.Experimental
public final class QuantityText {

    private static final MathContext THREE_FIGURES = new MathContext(3, RoundingMode.HALF_UP);
    /** µg in a mg, which densities and molar masses are counted in. */
    private static final BigDecimal THOUSAND = BigDecimal.valueOf(1000);

    private static final List<DisplayUnit> EXACT_MASS_UNITS =
            List.of(DisplayUnit.GRAM, DisplayUnit.KILOGRAM, DisplayUnit.TONNE);

    private QuantityText() {}

    /**
     * Shows a mass as what the context and the substance call for: a mass, a volume or an amount.
     *
     * @param micrograms the mass in µg; for {@link DisplayContext#PIPE} the mass passing in one second, in µg
     */
    public static String mass(long micrograms, Substance substance, DisplayContext context, UnitProfile profile) {
        Measure measure = context.measure(substance);
        BigDecimal divisor = switch (measure) {
            case LIQUID_VOLUME, LIQUID_FLOW ->
                BigDecimal.valueOf(substance.density()).multiply(THOUSAND);
            case GAS_AMOUNT, GAS_FLOW ->
                BigDecimal.valueOf(substance.molarMass()).multiply(THOUSAND);
            default -> BigDecimal.ONE;
        };
        return rounded(micrograms, divisor, profile.units(measure));
    }

    /** @param millijoules the energy in mJ */
    public static String energy(long millijoules, UnitProfile profile) {
        return rounded(millijoules, BigDecimal.ONE, profile.units(Measure.ENERGY));
    }

    /** @param pascals the absolute pressure in Pa */
    public static String pressure(long pascals, UnitProfile profile) {
        return rounded(pascals, BigDecimal.ONE, profile.units(Measure.PRESSURE));
    }

    /**
     * Shows a mass in full, in the largest of g, kg and t that it reaches.
     *
     * @param micrograms the mass in µg
     */
    public static String exactMass(long micrograms) {
        BigDecimal count = BigDecimal.valueOf(micrograms);
        DisplayUnit unit = EXACT_MASS_UNITS.get(0);
        for (DisplayUnit larger : EXACT_MASS_UNITS) {
            if (count.abs().compareTo(larger.size()) >= 0) {
                unit = larger;
            }
        }
        return exact(count, unit);
    }

    /**
     * Shows an energy in full, in kJ.
     *
     * @param millijoules the energy in mJ
     */
    public static String exactEnergy(long millijoules) {
        return exact(BigDecimal.valueOf(millijoules), DisplayUnit.KILOJOULE);
    }

    private static String exact(BigDecimal count, DisplayUnit unit) {
        // every size used here is a power of ten, so the quotient ends
        return text(count.divide(unit.size()).stripTrailingZeros(), unit);
    }

    /** Shows {@code count / (divisor * unit size)}, rounded once, in the unit that suits it. */
    private static String rounded(long count, BigDecimal divisor, List<DisplayUnit> units) {
        for (int i = units.size() - 1; ; i--) {
            DisplayUnit unit = units.get(i);
            BigDecimal numerator =
                    BigDecimal.valueOf(count).subtract(unit.offset().multiply(divisor));
            BigDecimal denominator = divisor.multiply(unit.size());
            BigDecimal value = numerator.divide(denominator, THREE_FIGURES);
            if (i == 0 || value.abs().compareTo(BigDecimal.ONE) >= 0) {
                if (value.multiply(denominator).compareTo(numerator) == 0) {
                    value = value.stripTrailingZeros();
                } else {
                    value = value.setScale(value.scale() + THREE_FIGURES.getPrecision() - value.precision());
                }
                return text(value, unit);
            }
        }
    }

    private static String text(BigDecimal value, DisplayUnit unit) {
        return LocalizationUtils.format(unit.translationKey(), number(value));
    }

    /**
     * Writes a number in full with the decimals its scale gives, a decimal point, commas between thousands and a
     * minus sign (U+2212), whatever the locale.
     */
    private static String number(BigDecimal value) {
        String digits = value.abs().toPlainString();
        int point = digits.indexOf('.');
        int whole = point < 0 ? digits.length() : point;
        StringBuilder text = new StringBuilder(digits);
        for (int comma = whole - 3; comma > 0; comma -= 3) {
            text.insert(comma, ',');
        }
        if (value.signum() < 0) {
            text.insert(0, '\u2212');
        }
        return text.toString();
    }
}
