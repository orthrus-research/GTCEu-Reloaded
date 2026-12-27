package gregtech.api.quantity;

import static gregtech.api.quantity.DisplayContext.CONTAINER;
import static gregtech.api.quantity.DisplayContext.ITEM;
import static gregtech.api.quantity.DisplayContext.PIPE;
import static gregtech.api.quantity.UnitProfile.CHEMISTRY;
import static gregtech.api.quantity.UnitProfile.INDUSTRIAL_GAS;
import static gregtech.api.quantity.UnitProfile.METRIC;
import static gregtech.api.quantity.UnitProfile.US_CUSTOMARY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.Bootstrap;
import gregtech.api.util.LocalizationUtils;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.util.text.translation.LanguageMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class QuantityTextTest {

    private static final Substance WATER = new Substance(Substance.Phase.LIQUID, 997_050, 18_015);
    private static final Substance STEAM = new Substance(Substance.Phase.GAS, 590, 18_015);
    private static final Substance MIXTURE = new Substance(Substance.Phase.GAS, 1_200, 0);
    private static final Substance IRON = new Substance(Substance.Phase.SOLID, 7_874_000, 55_845);

    /** 19.941 kg in µg: exactly 20 L of the water above. */
    private static final long BUCKETS = 19_941_000_000L;

    private static Map<String, String> languageBefore;

    @BeforeAll
    static void loadEnglish() throws Exception {
        Bootstrap.perform();
        languageBefore = new HashMap<>(language());
        try (InputStream lang = QuantityTextTest.class.getResourceAsStream("/assets/gregtech/lang/en_us.lang")) {
            assertNotNull(lang);
            LanguageMap.inject(lang);
        }
    }

    @AfterAll
    static void unloadEnglish() throws Exception {
        language().clear();
        language().putAll(languageBefore);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> language() throws ReflectiveOperationException {
        Field instance = LanguageMap.class.getDeclaredField("instance");
        instance.setAccessible(true);
        Field entries = LanguageMap.class.getDeclaredField("languageList");
        entries.setAccessible(true);
        return (Map<String, String>) entries.get(instance.get(null));
    }

    @Test
    void waterByVolumeAndMass() {
        assertEquals("20 L", QuantityText.mass(BUCKETS, WATER, CONTAINER, METRIC));
        assertEquals("19.9 kg", QuantityText.mass(BUCKETS, WATER, ITEM, METRIC));
        assertEquals("5.28 gal", QuantityText.mass(BUCKETS, WATER, CONTAINER, US_CUSTOMARY));
        assertEquals("44.0 lb", QuantityText.mass(BUCKETS, WATER, ITEM, US_CUSTOMARY));
        assertEquals("20,000 mL", QuantityText.mass(BUCKETS, WATER, CONTAINER, CHEMISTRY));
        assertEquals("0.02 m³", QuantityText.mass(BUCKETS, WATER, CONTAINER, INDUSTRIAL_GAS));
        assertEquals("20 L/s", QuantityText.mass(BUCKETS, WATER, PIPE, METRIC));
        assertEquals("19.941 kg", QuantityText.exactMass(BUCKETS));
    }

    @Test
    void gasByAmount() {
        assertEquals("1,110 mol", QuantityText.mass(BUCKETS, STEAM, CONTAINER, METRIC));
        assertEquals("24.8 Nm³", QuantityText.mass(BUCKETS, STEAM, CONTAINER, INDUSTRIAL_GAS));
        assertEquals("19.9 kg", QuantityText.mass(BUCKETS, STEAM, ITEM, METRIC));
        // 18.015 g/s is 1 mol/s, and 1 / 0.00074358 = 1344.8...
        assertEquals("1 mol/s", QuantityText.mass(18_015_000, STEAM, PIPE, METRIC));
        assertEquals("1,340 SLPM", QuantityText.mass(18_015_000, STEAM, PIPE, INDUSTRIAL_GAS));
        assertEquals("1 mmol", QuantityText.mass(18_015, STEAM, CONTAINER, CHEMISTRY));
    }

    @Test
    void usCustomaryGasAndFlows() {
        assertEquals("926 SCF", QuantityText.mass(BUCKETS, STEAM, CONTAINER, US_CUSTOMARY));
        assertEquals("926 SCF/s", QuantityText.mass(BUCKETS, STEAM, PIPE, US_CUSTOMARY));
        assertEquals("5.28 gal/s", QuantityText.mass(BUCKETS, WATER, PIPE, US_CUSTOMARY));
    }

    @Test
    void metricFlowsBelowAndAboveTheMiddleUnit() {
        // half a litre of the water above is 498.525 g
        assertEquals("500 mL/s", QuantityText.mass(498_525_000, WATER, PIPE, METRIC));
        assertEquals("5 g/s", QuantityText.mass(5_000_000, MIXTURE, PIPE, METRIC));
        assertEquals("2.5 t/s", QuantityText.mass(2_500_000_000_000L, MIXTURE, PIPE, METRIC));
    }

    @Test
    void chemistryAmountsMassesFlowsAndEnergy() {
        // 18.015 g of steam is 1 mol
        assertEquals("1 mol", QuantityText.mass(18_015_000, STEAM, CONTAINER, CHEMISTRY));
        assertEquals("1 mmol/s", QuantityText.mass(18_015, STEAM, PIPE, CHEMISTRY));
        assertEquals("2 mol/s", QuantityText.mass(36_030_000, STEAM, PIPE, CHEMISTRY));
        assertEquals("20,000 mL/s", QuantityText.mass(BUCKETS, WATER, PIPE, CHEMISTRY));
        assertEquals("19,900 g", QuantityText.mass(BUCKETS, IRON, ITEM, CHEMISTRY));
        assertEquals("19,900 g/s", QuantityText.mass(BUCKETS, MIXTURE, PIPE, CHEMISTRY));
        assertEquals("51,300 kJ", QuantityText.energy(51_260_000_000L, CHEMISTRY));
    }

    @Test
    void industrialGasMassesAndLiquidFlow() {
        assertEquals("0.02 m³/s", QuantityText.mass(BUCKETS, WATER, PIPE, INDUSTRIAL_GAS));
        assertEquals("0.5 kg", QuantityText.mass(500_000_000, IRON, ITEM, INDUSTRIAL_GAS));
        assertEquals("2.5 t", QuantityText.mass(2_500_000_000_000L, IRON, ITEM, INDUSTRIAL_GAS));
        assertEquals("19.9 kg/s", QuantityText.mass(BUCKETS, MIXTURE, PIPE, INDUSTRIAL_GAS));
        assertEquals("2.5 t/s", QuantityText.mass(2_500_000_000_000L, MIXTURE, PIPE, INDUSTRIAL_GAS));
    }

    @Test
    void usCustomaryMassFlow() {
        // 19,941 g / 453.59237 g = 43.96
        assertEquals("44.0 lb/s", QuantityText.mass(BUCKETS, MIXTURE, PIPE, US_CUSTOMARY));
    }

    @Test
    void exactMassInTheLargestUnitReached() {
        assertEquals("999.6 g", QuantityText.exactMass(999_600_000));
        assertEquals("1 kg", QuantityText.exactMass(1_000_000_000));
    }

    @Test
    void massWhereThereIsNoVolumeOrAmount() {
        assertEquals("19.9 kg", QuantityText.mass(BUCKETS, MIXTURE, CONTAINER, METRIC));
        assertEquals("19.9 kg/s", QuantityText.mass(BUCKETS, MIXTURE, PIPE, METRIC));
        assertEquals("19.9 kg", QuantityText.mass(BUCKETS, IRON, CONTAINER, METRIC));
        assertEquals("19.9 kg/s", QuantityText.mass(BUCKETS, IRON, PIPE, METRIC));
    }

    @Test
    void roundingAndUnitChoice() {
        assertEquals("1.00 kg", item(999_600_000));
        assertEquals("999 g", item(999_000_000));
        assertEquals("1 kg", item(1_000_000_000));
        assertEquals("20.0 kg", item(20_001_000_000L));
        assertEquals("0.400 g", item(400_100));
        assertEquals("0.000001 g", item(1));
        assertEquals("1.01 g", item(1_005_000));
        assertEquals("\u22121.01 g", item(-1_005_000));
    }

    @Test
    void zeroAndNegative() {
        assertEquals("0 g", item(0));
        assertEquals("0 mL", QuantityText.mass(0, WATER, CONTAINER, METRIC));
        assertEquals("0 kJ", QuantityText.energy(0, METRIC));
        assertEquals("\u221220 L", QuantityText.mass(-BUCKETS, WATER, CONTAINER, METRIC));
        assertEquals("\u221219.9 kg", item(-BUCKETS));
        assertEquals("\u221219.941 kg", QuantityText.exactMass(-BUCKETS));
    }

    @Test
    void longLimits() {
        assertEquals("9,220,000 t", item(Long.MAX_VALUE));
        assertEquals("\u22129,220,000 t", item(Long.MIN_VALUE));
        assertEquals("9,223,372.036854775807 t", QuantityText.exactMass(Long.MAX_VALUE));
        assertEquals("\u22129,223,372.036854775808 t", QuantityText.exactMass(Long.MIN_VALUE));
        assertEquals("9,220,000,000,000 kJ", QuantityText.energy(Long.MAX_VALUE, METRIC));
        assertEquals("\u22129,223,372,036,854.775808 kJ", QuantityText.exactEnergy(Long.MIN_VALUE));
        assertEquals("92,200,000,000,000 bar", QuantityText.pressure(Long.MAX_VALUE, METRIC));
        assertEquals("\u221292,200,000,000,000 bar(g)", QuantityText.pressure(Long.MIN_VALUE, INDUSTRIAL_GAS));
        Substance thinnest = new Substance(Substance.Phase.LIQUID, 1, 0);
        // MAX µg at 1 mg/L is MAX / 1000 L
        assertEquals("9,220,000,000,000,000 L", QuantityText.mass(Long.MAX_VALUE, thinnest, CONTAINER, METRIC));
        Substance densest = new Substance(Substance.Phase.LIQUID, Long.MAX_VALUE, 0);
        assertEquals("1 mL", QuantityText.mass(Long.MAX_VALUE, densest, CONTAINER, METRIC));
    }

    @Test
    void pressure() {
        assertEquals("0 bar(g)", QuantityText.pressure(101_300, INDUSTRIAL_GAS));
        assertEquals("1.01 bar", QuantityText.pressure(101_300, METRIC));
        assertEquals("\u22121.01 bar(g)", QuantityText.pressure(0, INDUSTRIAL_GAS));
        assertEquals("101 kPa", QuantityText.pressure(101_300, CHEMISTRY));
        assertEquals("14.7 psi", QuantityText.pressure(101_300, US_CUSTOMARY));
    }

    @Test
    void energy() {
        long millijoules = 51_260_000_000L;
        assertEquals("51,300 kJ", QuantityText.energy(millijoules, METRIC));
        assertEquals("14.2 kWh", QuantityText.energy(millijoules, INDUSTRIAL_GAS));
        assertEquals("48,600 BTU", QuantityText.energy(millijoules, US_CUSTOMARY));
        assertEquals("51,260 kJ", QuantityText.exactEnergy(millijoules));
    }

    @Test
    void withReplacesOneMeasureOfACopy() {
        UnitProfile changed = METRIC.with(DisplayUnit.POUND);
        assertEquals("44.0 lb", QuantityText.mass(BUCKETS, WATER, ITEM, changed));
        assertEquals("19.9 kg", QuantityText.mass(BUCKETS, WATER, ITEM, METRIC));
        for (Measure measure : Measure.values()) {
            List<DisplayUnit> expected = measure == Measure.MASS ? List.of(DisplayUnit.POUND) : METRIC.units(measure);
            assertEquals(expected, changed.units(measure));
        }
        assertThrows(
                UnsupportedOperationException.class,
                () -> METRIC.units(Measure.MASS).clear());
    }

    @Test
    void invalidSubstances() {
        for (long density : new long[] {0, -1}) {
            assertThrows(IllegalArgumentException.class, () -> new Substance(Substance.Phase.SOLID, density, 0));
        }
        assertThrows(IllegalArgumentException.class, () -> new Substance(Substance.Phase.GAS, 1, -1));
        assertFalse(MIXTURE.hasMolarMass());
        assertTrue(WATER.hasMolarMass());
    }

    @Test
    void theDefaultLocaleChangesNothing() {
        Locale before = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            assertEquals("1,110 mol", QuantityText.mass(BUCKETS, STEAM, CONTAINER, METRIC));
            assertEquals("5.28 gal", QuantityText.mass(BUCKETS, WATER, CONTAINER, US_CUSTOMARY));
            assertEquals("19.941 kg", QuantityText.exactMass(BUCKETS));
        } finally {
            Locale.setDefault(before);
        }
    }

    @Test
    void everyUnitHasItsSizeAndOffset() {
        // in base units: L, mol, µg, Pa and mJ, and the same per second for flows
        Map<DisplayUnit, String> sizes = new EnumMap<>(DisplayUnit.class);
        sizes.put(DisplayUnit.MILLILITER, "0.001");
        sizes.put(DisplayUnit.LITER, "1");
        sizes.put(DisplayUnit.CUBIC_METER, "1000");
        sizes.put(DisplayUnit.GALLON, "3.7854");
        sizes.put(DisplayUnit.MILLILITER_PER_SECOND, "0.001");
        sizes.put(DisplayUnit.LITER_PER_SECOND, "1");
        sizes.put(DisplayUnit.CUBIC_METER_PER_SECOND, "1000");
        sizes.put(DisplayUnit.GALLON_PER_SECOND, "3.7854");
        sizes.put(DisplayUnit.MILLIMOLE, "0.001");
        sizes.put(DisplayUnit.MOLE, "1");
        sizes.put(DisplayUnit.NORMAL_CUBIC_METER, "44.615");
        sizes.put(DisplayUnit.STANDARD_CUBIC_FOOT, "1.1953");
        sizes.put(DisplayUnit.MILLIMOLE_PER_SECOND, "0.001");
        sizes.put(DisplayUnit.MOLE_PER_SECOND, "1");
        sizes.put(DisplayUnit.STANDARD_LITER_PER_MINUTE, "0.00074358");
        sizes.put(DisplayUnit.STANDARD_CUBIC_FOOT_PER_SECOND, "1.1953");
        sizes.put(DisplayUnit.GRAM, "1e6");
        sizes.put(DisplayUnit.KILOGRAM, "1e9");
        sizes.put(DisplayUnit.TONNE, "1e12");
        sizes.put(DisplayUnit.POUND, "453.59e6");
        sizes.put(DisplayUnit.GRAM_PER_SECOND, "1e6");
        sizes.put(DisplayUnit.KILOGRAM_PER_SECOND, "1e9");
        sizes.put(DisplayUnit.TONNE_PER_SECOND, "1e12");
        sizes.put(DisplayUnit.POUND_PER_SECOND, "453.59e6");
        sizes.put(DisplayUnit.BAR, "100000");
        sizes.put(DisplayUnit.BAR_GAUGE, "100000");
        sizes.put(DisplayUnit.KILOPASCAL, "1000");
        sizes.put(DisplayUnit.POUND_PER_SQUARE_INCH, "6894.8");
        sizes.put(DisplayUnit.KILOJOULE, "1e6");
        sizes.put(DisplayUnit.KILOWATT_HOUR, "3.6e9");
        sizes.put(DisplayUnit.BRITISH_THERMAL_UNIT, "1055100");
        assertEquals(EnumSet.allOf(DisplayUnit.class), sizes.keySet());
        for (DisplayUnit unit : DisplayUnit.values()) {
            String offset = unit == DisplayUnit.BAR_GAUGE ? "101300" : "0";
            assertEquals(0, new BigDecimal(sizes.get(unit)).compareTo(unit.size()), unit + " size");
            assertEquals(0, new BigDecimal(offset).compareTo(unit.offset()), unit + " offset");
        }
    }

    @Test
    void everyUnitHasItsEnglishText() {
        String[] symbols = {
            "mL", "L", "m³", "gal", "mL/s", "L/s", "m³/s", "gal/s", "mmol", "mol", "Nm³", "SCF", "mmol/s", "mol/s",
            "SLPM", "SCF/s", "g", "kg", "t", "lb", "g/s", "kg/s", "t/s", "lb/s", "bar", "bar(g)", "kPa", "psi", "kJ",
            "kWh", "BTU"
        };
        DisplayUnit[] units = DisplayUnit.values();
        assertEquals(symbols.length, units.length);
        for (int i = 0; i < units.length; i++) {
            assertEquals("7 " + symbols[i], LocalizationUtils.format(units[i].translationKey(), "7"));
        }
    }

    @Test
    void everyProfileCoversEveryMeasure() {
        for (UnitProfile profile : List.of(METRIC, CHEMISTRY, INDUSTRIAL_GAS, US_CUSTOMARY)) {
            for (Measure measure : Measure.values()) {
                List<DisplayUnit> units = profile.units(measure);
                assertFalse(units.isEmpty());
                for (int i = 0; i < units.size(); i++) {
                    assertEquals(measure, units.get(i).measure());
                    if (i > 0)
                        assertTrue(
                                units.get(i - 1).size().compareTo(units.get(i).size()) < 0);
                }
            }
        }
    }

    private static String item(long micrograms) {
        return QuantityText.mass(micrograms, IRON, ITEM, METRIC);
    }
}
