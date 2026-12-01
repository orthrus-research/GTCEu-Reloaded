package gregtech.api.recipes.chance.output;

import gregtech.api.recipes.chance.ChanceEntry;
import gregtech.api.recipes.chance.boost.ChanceBoostFunction;

import com.google.common.collect.ImmutableList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

public class ChancedOutputLogicTest {

    private static class TestChancedOutput extends ChancedOutput<String> {

        public TestChancedOutput(@NotNull String ingredient, int chance) {
            super(ingredient, chance);
        }

        @Override
        public @NotNull ChanceEntry<String> copy() {
            return new TestChancedOutput(getIngredient(), getChance());
        }
    }

    private static <I, T extends ChancedOutput<I>> void listsMatch(@NotNull List<T> original,
                                                                   @Nullable List<T> rolled) {
        assertNotNull(rolled);
        assertEquals(original.size(), rolled.size());
        for (int i = 0; i < original.size(); i++) {
            assertEquals(original.get(i).getIngredient(), rolled.get(i).getIngredient());
        }
    }

    @Test
    public void testORLogic() {
        List<TestChancedOutput> chanceEntries = ImmutableList.of(
                new TestChancedOutput("a", ChancedOutputLogic.getMaxChancedValue()),
                new TestChancedOutput("b", ChancedOutputLogic.getMaxChancedValue()),
                new TestChancedOutput("c", ChancedOutputLogic.getMaxChancedValue()));

        List<TestChancedOutput> list = ChancedOutputLogic.OR.roll(chanceEntries, ChanceBoostFunction.NONE, 0, 0);
        listsMatch(chanceEntries, list);
    }

    @Test
    public void testANDLogic() {
        List<TestChancedOutput> chanceEntries = ImmutableList.of(
                new TestChancedOutput("a", ChancedOutputLogic.getMaxChancedValue()),
                new TestChancedOutput("b", ChancedOutputLogic.getMaxChancedValue()),
                new TestChancedOutput("c", 0));

        List<TestChancedOutput> list = ChancedOutputLogic.AND.roll(chanceEntries, ChanceBoostFunction.NONE, 0, 0);
        assertNull(list);

        chanceEntries = ImmutableList.of(
                new TestChancedOutput("a", ChancedOutputLogic.getMaxChancedValue()),
                new TestChancedOutput("b", ChancedOutputLogic.getMaxChancedValue()),
                new TestChancedOutput("c", ChancedOutputLogic.getMaxChancedValue()));

        list = ChancedOutputLogic.AND.roll(chanceEntries, ChanceBoostFunction.NONE, 0, 0);
        listsMatch(chanceEntries, list);
    }

    @Test
    public void testXORLogic() {
        List<TestChancedOutput> chanceEntries = ImmutableList.of(
                new TestChancedOutput("a", ChancedOutputLogic.getMaxChancedValue()),
                new TestChancedOutput("b", ChancedOutputLogic.getMaxChancedValue()),
                new TestChancedOutput("c", ChancedOutputLogic.getMaxChancedValue()));

        List<TestChancedOutput> list = ChancedOutputLogic.XOR.roll(chanceEntries, ChanceBoostFunction.NONE, 0, 0);
        assertNotNull(list);
        assertEquals(1, list.size());
        assertEquals(chanceEntries.get(0).getIngredient(), list.get(0).getIngredient());
    }

    @Test
    public void testNONELogic() {
        List<TestChancedOutput> chanceEntries = ImmutableList.of(
                new TestChancedOutput("a", ChancedOutputLogic.getMaxChancedValue()),
                new TestChancedOutput("b", ChancedOutputLogic.getMaxChancedValue()),
                new TestChancedOutput("c", ChancedOutputLogic.getMaxChancedValue()));

        List<TestChancedOutput> list = ChancedOutputLogic.NONE.roll(chanceEntries, ChanceBoostFunction.NONE, 0, 0);
        assertNull(list);
    }
}
