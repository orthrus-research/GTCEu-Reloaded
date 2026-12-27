package gregtech.api.quantity;

import static gregtech.api.quantity.DisplayUnit.*;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.ApiStatus;

/** The units each measure is shown in, the smallest first. Profiles are immutable. */
@ApiStatus.Experimental
public final class UnitProfile {

    /** The default profile. */
    public static final UnitProfile METRIC = profile(
            List.of(MILLILITER, LITER),
            List.of(MILLILITER_PER_SECOND, LITER_PER_SECOND),
            List.of(MOLE),
            List.of(MOLE_PER_SECOND),
            List.of(GRAM, KILOGRAM, TONNE),
            List.of(GRAM_PER_SECOND, KILOGRAM_PER_SECOND, TONNE_PER_SECOND),
            List.of(BAR),
            List.of(KILOJOULE));

    /** Energy is in kJ, not kJ/mol: an energy with no amount of substance cannot be given per mole. */
    public static final UnitProfile CHEMISTRY = profile(
            List.of(MILLILITER),
            List.of(MILLILITER_PER_SECOND),
            List.of(MILLIMOLE, MOLE),
            List.of(MILLIMOLE_PER_SECOND, MOLE_PER_SECOND),
            List.of(GRAM),
            List.of(GRAM_PER_SECOND),
            List.of(KILOPASCAL),
            List.of(KILOJOULE));

    public static final UnitProfile INDUSTRIAL_GAS = profile(
            List.of(CUBIC_METER),
            List.of(CUBIC_METER_PER_SECOND),
            List.of(NORMAL_CUBIC_METER),
            List.of(STANDARD_LITER_PER_MINUTE),
            List.of(KILOGRAM, TONNE),
            List.of(KILOGRAM_PER_SECOND, TONNE_PER_SECOND),
            List.of(BAR_GAUGE),
            List.of(KILOWATT_HOUR));

    public static final UnitProfile US_CUSTOMARY = profile(
            List.of(GALLON),
            List.of(GALLON_PER_SECOND),
            List.of(STANDARD_CUBIC_FOOT),
            List.of(STANDARD_CUBIC_FOOT_PER_SECOND),
            List.of(POUND),
            List.of(POUND_PER_SECOND),
            List.of(POUND_PER_SQUARE_INCH),
            List.of(BRITISH_THERMAL_UNIT));

    private final Map<Measure, List<DisplayUnit>> units;

    private UnitProfile(Map<Measure, List<DisplayUnit>> units) {
        this.units = units;
    }

    @SafeVarargs
    private static UnitProfile profile(List<DisplayUnit>... lists) {
        Map<Measure, List<DisplayUnit>> units = new EnumMap<>(Measure.class);
        for (List<DisplayUnit> list : lists) {
            units.put(list.get(0).measure(), list);
        }
        return new UnitProfile(Collections.unmodifiableMap(units));
    }

    /** @return a copy of this profile that always shows the measure of {@code unit} in that unit */
    public UnitProfile with(DisplayUnit unit) {
        Map<Measure, List<DisplayUnit>> copy = new EnumMap<>(units);
        copy.put(unit.measure(), List.of(unit));
        return new UnitProfile(Collections.unmodifiableMap(copy));
    }

    /** @return the units of the measure, the smallest first; never empty and not modifiable */
    public List<DisplayUnit> units(Measure measure) {
        return units.get(measure);
    }
}
