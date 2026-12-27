package gregtech.api.quantity;

import java.math.BigDecimal;
import java.util.Locale;
import org.jetbrains.annotations.ApiStatus;

/**
 * A unit a quantity is shown in. Sizes and offsets are exact decimals in the base unit of the measure: L for liquid
 * volume, mol for gas amount, µg for mass, Pa for pressure and mJ for energy; a flow has the same per second.
 */
@ApiStatus.Experimental
public enum DisplayUnit {
    MILLILITER(Measure.LIQUID_VOLUME, "0.001"),
    LITER(Measure.LIQUID_VOLUME, "1"),
    CUBIC_METER(Measure.LIQUID_VOLUME, "1000"),
    GALLON(Measure.LIQUID_VOLUME, "3.7854"),
    MILLILITER_PER_SECOND(Measure.LIQUID_FLOW, "0.001"),
    LITER_PER_SECOND(Measure.LIQUID_FLOW, "1"),
    CUBIC_METER_PER_SECOND(Measure.LIQUID_FLOW, "1000"),
    GALLON_PER_SECOND(Measure.LIQUID_FLOW, "3.7854"),
    MILLIMOLE(Measure.GAS_AMOUNT, "0.001"),
    MOLE(Measure.GAS_AMOUNT, "1"),
    NORMAL_CUBIC_METER(Measure.GAS_AMOUNT, "44.615"),
    STANDARD_CUBIC_FOOT(Measure.GAS_AMOUNT, "1.1953"),
    MILLIMOLE_PER_SECOND(Measure.GAS_FLOW, "0.001"),
    MOLE_PER_SECOND(Measure.GAS_FLOW, "1"),
    STANDARD_LITER_PER_MINUTE(Measure.GAS_FLOW, "0.00074358"),
    STANDARD_CUBIC_FOOT_PER_SECOND(Measure.GAS_FLOW, "1.1953"),
    GRAM(Measure.MASS, "1000000"),
    KILOGRAM(Measure.MASS, "1000000000"),
    TONNE(Measure.MASS, "1000000000000"),
    POUND(Measure.MASS, "453590000"),
    GRAM_PER_SECOND(Measure.MASS_FLOW, "1000000"),
    KILOGRAM_PER_SECOND(Measure.MASS_FLOW, "1000000000"),
    TONNE_PER_SECOND(Measure.MASS_FLOW, "1000000000000"),
    POUND_PER_SECOND(Measure.MASS_FLOW, "453590000"),
    BAR(Measure.PRESSURE, "100000"),
    BAR_GAUGE(Measure.PRESSURE, "100000", "101300"),
    KILOPASCAL(Measure.PRESSURE, "1000"),
    POUND_PER_SQUARE_INCH(Measure.PRESSURE, "6894.8"),
    KILOJOULE(Measure.ENERGY, "1000000"),
    KILOWATT_HOUR(Measure.ENERGY, "3600000000"),
    BRITISH_THERMAL_UNIT(Measure.ENERGY, "1055100");

    private final Measure measure;
    private final BigDecimal size;
    private final BigDecimal offset;
    private final String translationKey;

    DisplayUnit(Measure measure, String size) {
        this(measure, size, "0");
    }

    DisplayUnit(Measure measure, String size, String offset) {
        this.measure = measure;
        this.size = new BigDecimal(size);
        this.offset = new BigDecimal(offset);
        this.translationKey = "gregtech.unit." + name().toLowerCase(Locale.ROOT);
    }

    public Measure measure() {
        return measure;
    }

    /** @return how many base units of the measure one of this unit is */
    public BigDecimal size() {
        return size;
    }

    /** @return the base units taken off a value before it is divided by the size; zero except for bar(g) */
    public BigDecimal offset() {
        return offset;
    }

    /** @return the language key of the text for this unit, which takes the number as its argument */
    public String translationKey() {
        return translationKey;
    }
}
