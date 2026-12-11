package gregtech.api.recipes;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.Bootstrap;
import gregtech.api.GregTechAPI;
import gregtech.api.definition.SourceOrigin;
import gregtech.api.recipes.builders.SimpleRecipeBuilder;
import gregtech.api.recipes.definition.ItemIngredient;
import gregtech.api.recipes.definition.ItemValue;
import gregtech.api.recipes.definition.RecipeAttribute;
import gregtech.api.recipes.definition.RecipeDefinition;
import gregtech.api.unification.RecyclingManager;
import gregtech.api.unification.material.Materials;
import gregtech.api.unification.stack.ItemAndMetadata;
import gregtech.api.unification.stack.MaterialStack;
import gregtech.api.unification.stack.RecyclingData;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SharedRecyclingOwnershipTest {

    private static final AtomicInteger IDS = new AtomicInteger();

    @BeforeAll
    static void bootstrap() {
        Bootstrap.perform();
    }

    @Test
    void separateRegistrarsShareDependencyResolutionAndClearOnlyTheirOwnGroups() {
        var manager = GregTechAPI.RECYCLING_MANAGER;
        var before = manager.snapshot();
        var first = new RecipeDefinitionRegistrar();
        var second = new RecipeDefinitionRegistrar();
        var map = new RecipeMapBuilder<>("shared_recycling_" + IDS.incrementAndGet(), new SimpleRecipeBuilder())
                .itemInputs(1)
                .itemOutputs(1)
                .build();
        try {
            manager.registerRecyclingData(key(Items.APPLE), data(100));
            manager.registerRecyclingData(key(Items.FLINT), data(7));
            assertTrue(first.replace("same-name", List.of(recipe(map, "upstream", Items.APPLE, 2, Items.FLINT)))
                    .value()
                    .isPresent());
            assertTrue(second.replace("same-name", List.of(recipe(map, "downstream", Items.FLINT, 3, Items.FEATHER)))
                    .value()
                    .isPresent());
            assertEquals(data(600), manager.getRecyclingData(key(Items.FEATHER)));
            assertTrue(first.replace("same-name", List.of(recipe(map, "upstream", Items.APPLE, 4, Items.FLINT)))
                    .value()
                    .isPresent());
            assertEquals(data(1200), manager.getRecyclingData(key(Items.FEATHER)));
            assertTrue(first.clear().value().isPresent());
            assertEquals(data(21), manager.getRecyclingData(key(Items.FEATHER)));
            assertEquals(List.of("same-name"), second.groups());
            assertEquals(1, map.getRecipeList().size());
            assertTrue(second.clear().value().isPresent());
            assertEquals(before.get(key(Items.FEATHER)), manager.snapshot().get(key(Items.FEATHER)));
        } finally {
            first.clear();
            second.clear();
            restore(manager, before);
        }
    }

    @Test
    void separateRegistrarsCannotHideCrossOwnerCyclesOrClaimAnOwnedOutput() {
        var manager = GregTechAPI.RECYCLING_MANAGER;
        var before = manager.snapshot();
        var first = new RecipeDefinitionRegistrar();
        var second = new RecipeDefinitionRegistrar();
        var map = new RecipeMapBuilder<>("shared_cycle_" + IDS.incrementAndGet(), new SimpleRecipeBuilder())
                .itemInputs(1)
                .itemOutputs(1)
                .build();
        try {
            manager.registerRecyclingData(key(Items.APPLE), data(100));
            assertTrue(first.replace("upstream", List.of(recipe(map, "first", Items.APPLE, 1, Items.FLINT)))
                    .value()
                    .isPresent());
            assertTrue(second.replace("downstream", List.of(recipe(map, "second", Items.FLINT, 1, Items.FEATHER)))
                    .value()
                    .isPresent());
            var stable = manager.snapshot();
            long revision = map.getRecipeRevision();
            var cycle = first.replace("upstream", List.of(recipe(map, "cycle", Items.FEATHER, 1, Items.FLINT)));
            assertTrue(cycle.value().isEmpty());
            assertEquals(
                    "recipe.recycling.conflict", cycle.diagnostics().getFirst().code());
            var conflict = second.replace("duplicate", List.of(recipe(map, "duplicate", Items.COAL, 1, Items.FLINT)));
            assertTrue(conflict.value().isEmpty());
            assertEquals("duplicate", conflict.diagnostics().getFirst().origin().declaration());
            assertEquals(stable, manager.snapshot());
            assertEquals(revision, map.getRecipeRevision());
        } finally {
            first.clear();
            second.clear();
            restore(manager, before);
        }
    }

    @Test
    void nativeOwnersCanPrepareWithoutPublishingAndStaleChangesCannotEraseOtherOwners() {
        var manager = new RecyclingManager();
        var graph = manager.ownership();
        var first = new RecyclingOwner();
        var second = new RecyclingOwner();
        manager.registerRecyclingData(key(Items.APPLE), data(100));
        var firstChange =
                graph.prepare(first, "same", List.of(contribution("first", Items.APPLE, 2, Items.FLINT)), false);
        var staleEmpty = graph.prepare(second, "empty", List.of(), true);
        var staleReal =
                graph.prepare(second, "same", List.of(contribution("second", Items.FLINT, 3, Items.FEATHER)), false);
        assertNull(manager.getRecyclingData(key(Items.FLINT)));
        firstChange.publish();
        assertFalse(staleEmpty.isCurrent());
        assertFalse(staleReal.isCurrent());
        assertThrows(IllegalStateException.class, staleEmpty::publish);
        assertThrows(IllegalStateException.class, staleReal::publish);
        assertEquals(data(200), manager.getRecyclingData(key(Items.FLINT)));
        graph.prepare(second, "same", List.of(contribution("second", Items.FLINT, 3, Items.FEATHER)), false)
                .publish();
        assertEquals(data(600), manager.getRecyclingData(key(Items.FEATHER)));
        graph.prepare(first, "all", List.of(), true).publish();
        assertNull(manager.getRecyclingData(key(Items.FLINT)));
        assertNull(manager.getRecyclingData(key(Items.FEATHER)));
        graph.prepare(first, "same", List.of(contribution("first", Items.APPLE, 4, Items.FLINT)), false)
                .publish();
        assertEquals(data(1200), manager.getRecyclingData(key(Items.FEATHER)));
        graph.prepare(second, "all", List.of(), true).publish();
        assertEquals(data(400), manager.getRecyclingData(key(Items.FLINT)));
        assertNull(manager.getRecyclingData(key(Items.FEATHER)));
    }

    @Test
    void nativeRegistryChangesInvalidatePreparedGraphPublication() {
        var manager = new RecyclingManager();
        var owner = new RecyclingOwner();
        manager.registerRecyclingData(key(Items.APPLE), data(100));
        var prepared = manager.ownership()
                .prepare(owner, "first", List.of(contribution("first", Items.APPLE, 2, Items.FLINT)), false);
        manager.registerRecyclingData(key(Items.APPLE), data(200));
        assertFalse(prepared.isCurrent());
        assertThrows(IllegalStateException.class, prepared::publish);
        assertNull(manager.getRecyclingData(key(Items.FLINT)));
        manager.ownership()
                .prepare(owner, "first", List.of(contribution("first", Items.APPLE, 2, Items.FLINT)), false)
                .publish();
        assertEquals(data(400), manager.getRecyclingData(key(Items.FLINT)));
    }

    @Test
    void clearReleasesMetadataEditedOutsideItsGroupInsteadOfWedging() {
        var manager = new RecyclingManager();
        var owner = new RecyclingOwner();
        var other = new RecyclingOwner();
        manager.registerRecyclingData(key(Items.APPLE), data(100));
        manager.ownership()
                .prepare(owner, "first", List.of(contribution("first", Items.APPLE, 2, Items.FLINT)), false)
                .publish();
        assertEquals(data(200), manager.getRecyclingData(key(Items.FLINT)));
        manager.registerRecyclingData(key(Items.FLINT), data(999));
        // Changes by another owner still refuse to resolve over an owned entry that was edited outside.
        assertThrows(
                IllegalStateException.class,
                () -> manager.ownership()
                        .prepare(other, "other", List.of(contribution("other", Items.APPLE, 1, Items.FEATHER)), false));
        manager.ownership().prepare(owner, "all", List.of(), true).publish();
        assertEquals(data(999), manager.getRecyclingData(key(Items.FLINT)));
        manager.ownership().prepare(owner, "all", List.of(), true).publish();
        manager.ownership()
                .prepare(other, "other", List.of(contribution("other", Items.APPLE, 1, Items.FEATHER)), false)
                .publish();
        assertEquals(data(100), manager.getRecyclingData(key(Items.FEATHER)));
        assertEquals(data(999), manager.getRecyclingData(key(Items.FLINT)));
    }

    private static RecyclingContribution contribution(String name, Item input, int count, Item output) {
        return new RecyclingContribution(origin(name), key(output), 1, Map.of(key(input), (long) count));
    }

    private static RecipeDefinition recipe(RecipeMap<?> map, String name, Item input, int count, Item output) {
        return new RecipeDefinition(
                        origin(name),
                        map.unlocalizedName,
                        List.of(ItemIngredient.exact(new ItemStack(input, count))),
                        List.of(ItemValue.of(new ItemStack(output))),
                        40,
                        8,
                        false)
                .withAttributes(new RecipeAttribute.Recycling());
    }

    private static SourceOrigin origin(String name) {
        return new SourceOrigin("java", "SharedRecyclingOwnershipTest.java", 1, 1, name, "recipes");
    }

    private static ItemAndMetadata key(Item item) {
        return new ItemAndMetadata(item, 0);
    }

    private static RecyclingData data(long amount) {
        return new RecyclingData(new MaterialStack(Materials.Iron, amount));
    }

    private static void restore(RecyclingManager manager, Map<ItemAndMetadata, RecyclingData> before) {
        var replacement = new HashMap<ItemAndMetadata, RecyclingData>();
        manager.snapshot().keySet().forEach(key -> replacement.put(key, null));
        replacement.putAll(before);
        manager.prepare(manager.revision(), replacement).publish();
    }
}
