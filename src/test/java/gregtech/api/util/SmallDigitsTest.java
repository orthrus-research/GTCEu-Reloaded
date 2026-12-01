package gregtech.api.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

public class SmallDigitsTest {

    @Test
    public void testNoNumbers() {
        String formula = "ZnS";
        assertEquals(formula, SmallDigits.toSmallDownNumbers(formula));
    }

    @Test
    public void testNoNesting() {
        assertEquals("Cu₃Sn", SmallDigits.toSmallDownNumbers("Cu3Sn"));
    }

    @Test
    public void testNested() {
        assertEquals(
                "(CuAu₄)(ZnCu₃)Fe₂(Ni(AuAgCu₃)Fe₃)₄",
                SmallDigits.toSmallDownNumbers("(CuAu4)(ZnCu3)Fe2(Ni(AuAgCu3)Fe3)4"));
    }

    @Test
    public void testDashes() {
        String formula = "U-238";
        assertEquals(formula, SmallDigits.toSmallDownNumbers(formula));

        assertEquals("(U-238)₂", SmallDigits.toSmallDownNumbers("(U-238)2"));
    }

    @Test
    public void testSuperscript() {
        assertEquals("x⁰¹²³⁴⁵⁶⁷⁸⁹", SmallDigits.toSmallUpNumbers("x0123456789"));
        assertEquals("m²", SmallDigits.toSmallUpNumbers("m2"));
    }
}
