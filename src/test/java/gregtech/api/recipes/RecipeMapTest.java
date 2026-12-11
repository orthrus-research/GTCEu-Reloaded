package gregtech.api.recipes;

import static gregtech.api.unification.material.Materials.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.Bootstrap;
import gregtech.api.GTValues;
import gregtech.api.recipes.builders.SimpleRecipeBuilder;
import gregtech.api.recipes.ingredients.GTRecipeInput;
import gregtech.api.recipes.ingredients.GTRecipeItemInput;
import gregtech.api.recipes.ingredients.nbtmatch.NBTCondition;
import gregtech.api.recipes.ingredients.nbtmatch.NBTMatcher;
import gregtech.api.recipes.ingredients.nbtmatch.NBTTagType;
import gregtech.api.recipes.map.AbstractMapIngredient;
import gregtech.api.recipes.map.MapFluidIngredient;
import gregtech.api.recipes.map.MapItemStackIngredient;
import gregtech.api.recipes.map.MapItemStackNBTIngredient;
import gregtech.api.recipes.map.MapOreDictIngredient;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class RecipeMapTest {

    @BeforeAll
    public static void bootstrap() {
        Bootstrap.perform();
    }

    RecipeMap<SimpleRecipeBuilder> map;
    private static int mapId = 0;

    @BeforeEach
    public void setupRecipes() {
        map = new RecipeMapBuilder<>("test_reactor_" + mapId++, new SimpleRecipeBuilder().EUt(30))
                .itemInputs(2)
                .itemOutputs(2)
                .fluidInputs(3)
                .fluidOutputs(2)
                .build();

        map.recipeBuilder()
                .notConsumable(new ItemStack(Blocks.COBBLESTONE))
                .outputs(new ItemStack(Blocks.STONE))
                .EUt(1)
                .duration(1)
                .buildAndRegister();

        map.recipeBuilder()
                .notConsumable(new ItemStack(Blocks.COBBLESTONE))
                .outputs(new ItemStack(Blocks.STONE))
                .EUt(1)
                .duration(1)
                .buildAndRegister();

        map.recipeBuilder()
                .notConsumable(new ItemStack(Blocks.COBBLESTONE))
                .outputs(new ItemStack(Blocks.STONE))
                .EUt(2)
                .duration(1)
                .buildAndRegister();

        map.recipeBuilder()
                .inputs(new ItemStack(Blocks.STONE))
                .notConsumable(FluidRegistry.WATER)
                .outputs(new ItemStack(Blocks.STONE))
                .EUt(1)
                .duration(1)
                .buildAndRegister();

        map.recipeBuilder()
                .fluidInputs(Epichlorohydrin.getFluid(144))
                .fluidInputs(Naphtha.getFluid(3000))
                .fluidInputs(NitrogenDioxide.getFluid(1000))
                .fluidOutputs(Epoxy.getFluid(288))
                .duration(240)
                .EUt(30)
                .buildAndRegister();
    }

    @Test
    public void findRecipe() {
        assertEquals(3, map.getRecipeList().size());

        Recipe r = map.findRecipe(
                1, Collections.singletonList(new ItemStack(Blocks.COBBLESTONE)), Collections.singletonList(null));
        assertNotNull(r);

        // This test is failing for me locally -dan
        Recipe r2 = map.findRecipe(
                1,
                Collections.singletonList(new ItemStack(Blocks.STONE)),
                Collections.singletonList(new FluidStack(FluidRegistry.WATER, 1)));
        assertNotNull(r2);
    }

    // This test fails
    @Test
    public void findRecipeFluidOnly() {
        Recipe r = map.findRecipe(
                30,
                Collections.singletonList(ItemStack.EMPTY),
                Arrays.asList(Epichlorohydrin.getFluid(144), Naphtha.getFluid(3000), NitrogenDioxide.getFluid(1000)));
        assertNotNull(r);
    }

    @Test
    public void removeRecipe() {
        Recipe r = map.findRecipe(
                30,
                Collections.singletonList(ItemStack.EMPTY),
                Arrays.asList(Epichlorohydrin.getFluid(144), Naphtha.getFluid(3000), NitrogenDioxide.getFluid(1000)));
        assertNotNull(r);
        assert map.removeRecipe(r);
        assertNull(map.findRecipe(
                30,
                Collections.singletonList(ItemStack.EMPTY),
                Arrays.asList(Epichlorohydrin.getFluid(144), Naphtha.getFluid(3000), NitrogenDioxide.getFluid(1000))));
        assertEquals(2, map.getRecipeList().size());
    }

    @Test
    public void recipeLookupIgnoresStackAmount() {
        MapItemStackIngredient ingFromStack = new MapItemStackIngredient(new ItemStack(Blocks.COBBLESTONE), 0, null);

        RecipeBuilder r = new RecipeBuilder<>()
                .inputs(new ItemStack(Blocks.COBBLESTONE))
                .inputs(new ItemStack(Blocks.COBBLESTONE, 2))
                .outputs(new ItemStack(Blocks.STONE))
                .EUt(1)
                .duration(1);
        Recipe rec = (Recipe) r.build().getResult();

        MapItemStackIngredient ing0FromGTRecipeInput = new MapItemStackIngredient(
                rec.getInputs().get(0).getInputStacks()[0], rec.getInputs().get(0));
        MapItemStackIngredient ing1FromGTRecipeInput = new MapItemStackIngredient(
                rec.getInputs().get(1).getInputStacks()[0], rec.getInputs().get(1));

        assertEqualBothWays(ingFromStack, ing0FromGTRecipeInput);
        assertEqualBothWays(ingFromStack, ing1FromGTRecipeInput);

        assertEqualBothWays(ing0FromGTRecipeInput, ing1FromGTRecipeInput);
    }

    @Test
    public void mapItemStackIngredientEqualsIsSymmetric() {
        Recipe rec = (Recipe) new RecipeBuilder<>()
                .inputs(new ItemStack(Blocks.COBBLESTONE))
                .inputs(new ItemStack(Blocks.STONE))
                .outputs(new ItemStack(Blocks.STONE))
                .EUt(1)
                .duration(1)
                .build()
                .getResult();
        GTRecipeInput cobbleInput = rec.getInputs().get(0);
        GTRecipeInput stoneInput = rec.getInputs().get(1);
        MapItemStackIngredient cobble = new MapItemStackIngredient(cobbleInput.getInputStacks()[0], cobbleInput);
        MapItemStackIngredient stone = new MapItemStackIngredient(stoneInput.getInputStacks()[0], stoneInput);
        MapItemStackIngredient lookedUp = new MapItemStackIngredient(new ItemStack(Blocks.COBBLESTONE), 0, null);

        // a recipe's ingredient and a looked-up stack are equal whichever side is asked
        assertEqualBothWays(cobble, lookedUp);
        assertNotEqualBothWays(stone, lookedUp);
        assertNotEqualBothWays(cobble, stone);

        // two looked-up stacks of one item, meta and tag are equal, as their hashes already say
        assertEqualBothWays(lookedUp, new MapItemStackIngredient(new ItemStack(Blocks.COBBLESTONE), 0, null));
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("charge", 5);
        assertNotEqualBothWays(lookedUp, new MapItemStackIngredient(new ItemStack(Blocks.COBBLESTONE), 0, tag));
    }

    @Test
    public void mapItemStackNBTIngredientEqualsIsSymmetric() {
        GTRecipeInput charged = new GTRecipeItemInput(new ItemStack(Blocks.COBBLESTONE))
                .setNBTMatchingCondition(NBTMatcher.EQUAL_TO, NBTCondition.create(NBTTagType.INT, "charge", 5));
        MapItemStackNBTIngredient recipeSide = new MapItemStackNBTIngredient(charged.getInputStacks()[0], charged);
        MapItemStackNBTIngredient matching = nbtLookup(5);
        MapItemStackNBTIngredient other = nbtLookup(6);

        // the side with the recipe input judges the other's tag, whichever side is asked
        assertEqualBothWays(recipeSide, matching);
        assertNotEqualBothWays(recipeSide, other);

        // two looked-up stacks are equal when their tags are
        assertEqualBothWays(matching, nbtLookup(5));
        assertNotEqualBothWays(matching, other);
    }

    private static MapItemStackNBTIngredient nbtLookup(int charge) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("charge", charge);
        ItemStack stack = new ItemStack(Blocks.COBBLESTONE);
        stack.setTagCompound(tag);
        return new MapItemStackNBTIngredient(stack, stack.getMetadata(), stack.getTagCompound());
    }

    /** Equal in both directions, with equal hashes: what a hash map needs whichever key it holds. */
    private static void assertEqualBothWays(AbstractMapIngredient a, AbstractMapIngredient b) {
        assertEquals(a, b);
        assertEquals(b, a);
        assertEquals(a.hashCode(), b.hashCode());
    }

    private static void assertNotEqualBothWays(AbstractMapIngredient a, AbstractMapIngredient b) {
        assertNotEquals(a, b);
        assertNotEquals(b, a);
    }

    @Test
    public void recipeLookupIgnoresFluidStackAmount() {
        MapFluidIngredient ingFromStack = new MapFluidIngredient(new FluidStack(FluidRegistry.getFluid("water"), 1000));

        RecipeBuilder r = new RecipeBuilder<>()
                .fluidInputs(new FluidStack(FluidRegistry.getFluid("water"), 1000))
                .fluidInputs(new FluidStack(FluidRegistry.getFluid("water"), 1001))
                .outputs(new ItemStack(Blocks.STONE))
                .EUt(1)
                .duration(1);
        Recipe rec = (Recipe) r.build().getResult();

        MapFluidIngredient ing0FromGTRecipeInput =
                new MapFluidIngredient(rec.getFluidInputs().get(0));
        MapFluidIngredient ing1FromGTRecipeInput =
                new MapFluidIngredient(rec.getFluidInputs().get(1));

        assertEquals(ing0FromGTRecipeInput, ingFromStack);
        assertEquals(ing1FromGTRecipeInput, ingFromStack);

        assertEquals(ing1FromGTRecipeInput, ing0FromGTRecipeInput);
    }

    @Test
    public void GTRecipeInputEquals() {
        RecipeBuilder r = new RecipeBuilder<>()
                .inputs(new ItemStack(Blocks.COBBLESTONE))
                .inputs(new ItemStack(Blocks.COBBLESTONE, 2))
                .input("cobblestone", 2)
                .outputs(new ItemStack(Blocks.STONE))
                .EUt(1)
                .duration(1);

        assertNotEquals(r.inputs.get(1), r.inputs.get(0));
        assertNotEquals(r.inputs.get(2), r.inputs.get(1));
    }

    @Test
    public void MapIngredientEquals() {
        RecipeBuilder r = new RecipeBuilder<>()
                .inputs(new ItemStack(Blocks.COBBLESTONE))
                .inputs(new ItemStack(Blocks.COBBLESTONE, 2))
                .input("cobblestone", 2)
                .outputs(new ItemStack(Blocks.STONE))
                .EUt(1)
                .duration(1);
        Recipe rec = (Recipe) r.build().getResult();

        MapItemStackIngredient ing0FromGTRecipeInput = new MapItemStackIngredient(
                rec.getInputs().get(0).getInputStacks()[0], rec.getInputs().get(0));
        MapOreDictIngredient ing1FromGTRecipeInput = new MapOreDictIngredient(OreDictionary.getOreID("cobblestone"));

        assertNotEquals(ing1FromGTRecipeInput, ing0FromGTRecipeInput);
        assertNotEquals(ing0FromGTRecipeInput, ing1FromGTRecipeInput);

        assertTrue(rec.getInputs().get(0).acceptsStack(new ItemStack(Blocks.COBBLESTONE)));
        assertTrue(rec.getInputs().get(1).acceptsStack(new ItemStack(Blocks.COBBLESTONE)));
    }

    @Test
    public void MapHashCollision() {
        RecipeBuilder r = new RecipeBuilder<>()
                .inputs(new ItemStack(Blocks.COBBLESTONE))
                .inputs(new ItemStack(Blocks.COBBLESTONE, 2))
                .inputs(new ItemStack(Blocks.STONE, 2))
                .input("cobblestone", 2)
                .outputs(new ItemStack(Blocks.STONE))
                .EUt(1)
                .duration(1);

        Recipe rec = (Recipe) r.build().getResult();

        // create the MapItemStackIngredient and call hashCode so the hash cached to the "hash" field

        MapItemStackIngredient ing0FromGTRecipeInput = new MapItemStackIngredient(
                rec.getInputs().get(0).getInputStacks()[0], rec.getInputs().get(0));
        ing0FromGTRecipeInput.hashCode();
        MapItemStackIngredient ing1FromGTRecipeInput = new MapItemStackIngredient(
                rec.getInputs().get(1).getInputStacks()[0], rec.getInputs().get(0));
        ing1FromGTRecipeInput.hashCode();
        MapItemStackIngredient ing2FromGTRecipeInput = new MapItemStackIngredient(
                rec.getInputs().get(2).getInputStacks()[0], rec.getInputs().get(0));
        ing1FromGTRecipeInput.hashCode();

        // Reflection so the equals in AbstractMapIngredient doesn't return false due to anonymous class check failure

        try {
            Field hash = AbstractMapIngredient.class.getDeclaredField("hash");
            hash.setAccessible(true);
            hash.set(ing0FromGTRecipeInput, 1);
            hash.set(ing1FromGTRecipeInput, 1);
            hash.set(ing2FromGTRecipeInput, 1);
        } catch (IllegalAccessException | NoSuchFieldException e) {
            throw new RuntimeException(e);
        }

        // Add the cobblestone ingredients to the map, which should considered equals.
        Object2ObjectOpenHashMap<MapItemStackIngredient, Object> map = new Object2ObjectOpenHashMap<>();
        map.put(ing0FromGTRecipeInput, ing0FromGTRecipeInput);
        map.put(ing1FromGTRecipeInput, ing1FromGTRecipeInput);

        assertEquals(1, map.keySet().size());

        // Add the stone, which is not equal and is a new key
        map.put(ing2FromGTRecipeInput, ing2FromGTRecipeInput);

        assertEquals(2, map.keySet().size());
    }

    @Test
    public void wildcardInput() {
        // test that all variants of a wildcard input can be used to find a recipe
        RecipeMap<?> recipeMap = new RecipeMapBuilder<>("test", new SimpleRecipeBuilder())
                .itemInputs(1)
                .itemOutputs(4)
                .build();
        recipeMap
                .recipeBuilder()
                .inputs(new ItemStack(Blocks.STAINED_HARDENED_CLAY, 1, GTValues.W))
                .outputs(new ItemStack(Blocks.COBBLESTONE, 1))
                .EUt(1)
                .duration(1)
                .buildAndRegister();

        for (int i = 0; i < 16; i++) { // Blocks.STAINED_HARDENED_CLAY has 16 variants
            Recipe recipe = recipeMap.findRecipe(
                    Integer.MAX_VALUE,
                    Collections.singletonList(new ItemStack(Blocks.STAINED_HARDENED_CLAY, 1, i)),
                    Collections.emptyList());

            assertNotNull(recipe);
        }
    }
}
