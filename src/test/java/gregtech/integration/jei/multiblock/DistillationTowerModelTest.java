package gregtech.integration.jei.multiblock;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.client.renderer.look.MultimeshPatterns;
import gregtech.common.metatileentities.multi.electric.MetaTileEntityDistillationTower;
import gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityFluidHatch;
import gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityMultiFluidHatch;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.MetaTileEntityMEInputHatch;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.MetaTileEntityMEOutputBus;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.MetaTileEntityMEOutputHatch;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.slot.ExportOnlyAEFluidSlot;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.stack.WrappedFluidStack;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidTank;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What the distillation tower gives its model, and that the model fits the tower at every height. */
class DistillationTowerModelTest {

    private static final String MODEL = "/assets/gregtech/multimeshes/distillation_tower.json";
    private static final Set<String> NAMES = names();

    private static PreviewTestRegistry registry;
    private static MetaTileEntityDistillationTower advanced;

    @BeforeAll
    static void setup() throws ReflectiveOperationException {
        registry = new PreviewTestRegistry();
        advanced = registry.register(new MetaTileEntityDistillationTower(PreviewTestRegistry.id("model_tower"), true));
    }

    @AfterAll
    static void restore() throws IllegalAccessException {
        if (registry != null) registry.close();
    }

    @Test
    void onlyTheTowerWithHatchScanningNamesTheModel() {
        assertEquals(MetaTileEntityDistillationTower.MODEL, advanced.getMultimesh());
        assertEquals(
                MetaTileEntityDistillationTower.MODEL,
                ((MetaTileEntityDistillationTower) advanced.createMetaTileEntity(null)).getMultimesh());
        assertNull(registry.tower.getMultimesh(), "without hatch scanning");
        MetaTileEntityDistillationTower subclass =
                new MetaTileEntityDistillationTower(PreviewTestRegistry.id("own_tower"), true) {};
        assertNull(subclass.getMultimesh(), "a subclass");
    }

    @Test
    void theSizeIsTheTowersHeightLessTwo() {
        for (int height : new int[] {3, 7, 13}) {
            DistillationTowerHatchPlacesTest.Tower tower = tower(height - 2);
            form(tower);
            assertEquals(height - 2, tower.controller.getMultimeshCount(), "height " + height);
        }
    }

    @Test
    void theModelFitsTheTowerAtEveryHeight() throws IOException {
        byte[] model = model();
        MultimeshPatterns.assertMatchesAtEveryCount(
                (MetaTileEntityDistillationTower) advanced.createMetaTileEntity(null), model);

        // the pattern takes any cell kind that is drawn; the outer cells are sliced, the core is air
        JsonObject file = json(model);
        JsonObject size = file.getAsJsonArray("sizes").get(0).getAsJsonObject();
        assertEquals("[1,1]", size.getAsJsonArray("count").toString(), "first size");
        assertEquals(11, file.getAsJsonArray("sizes").size());
        for (Map.Entry<String, JsonElement> piece :
                file.getAsJsonObject("pieces").entrySet()) {
            for (String kind : piece.getValue().getAsJsonObject().getAsJsonObject("cells").entrySet().stream()
                    .map(Map.Entry::getKey)
                    .toList()) {
                assertTrue(List.of("own", "air", "slice").contains(kind), piece.getKey() + " has a " + kind + " cell");
            }
        }
    }

    @Test
    void theModelNamesWhatTheTowerGives() throws IOException {
        JsonObject file = json(model()).getAsJsonObject("names");
        assertEquals(NAMES, strings(file.getAsJsonArray("values")));
        assertEquals(NAMES, strings(file.getAsJsonArray("tanks")));
    }

    @Test
    void everyNameIsAnsweredAtAnyHeightAndUnformed() {
        for (int height : new int[] {1, 5, 11}) {
            DistillationTowerHatchPlacesTest.Tower tower = tower(height);
            assertAnswers(tower, "unformed");
            form(tower);
            assertAnswers(tower, "height " + height);
            tower.controller.invalidateStructure();
            assertAnswers(tower, "taken apart");
        }
    }

    @Test
    void layersWithoutAHatchAndLayersNotBuiltAreEmpty() {
        DistillationTowerHatchPlacesTest.Tower tower = tower(5);
        MetaTileEntityFluidHatch output = output(tower, 3);
        int capacity = output.getExportFluids().getTankAt(0).getCapacity();
        output.getExportFluids().getTankAt(0).fill(water(capacity / 4), true);
        form(tower);

        Map<String, Float> values = tower.controller.getMultimeshValues();
        Map<String, FluidStack> fluids = tower.controller.getMultimeshFluids();
        for (String name : NAMES) {
            boolean filled = name.equals("out_3");
            assertEquals(filled ? 0.25F : 0F, values.get(name), 1e-6F, name);
            if (filled) assertEquals(capacity / 4, fluids.get(name).amount);
            else assertNull(fluids.get(name), name);
        }
    }

    @Test
    void theFeedShowsTheInputHatch() {
        DistillationTowerHatchPlacesTest.Tower tower = tower(1);
        MetaTileEntityFluidHatch input = new MetaTileEntityFluidHatch(PreviewTestRegistry.id("input"), 1, false);
        tower.world.put(tower.inputPos, input);
        IFluidTank tank = input.getImportFluids().getTankAt(0);
        tank.fill(water(tank.getCapacity() / 2), true);
        form(tower);
        assertEquals(0.5F, tower.controller.getMultimeshValues().get("feed"), 1e-6F);
        assertEquals(
                FluidRegistry.WATER,
                tower.controller.getMultimeshFluids().get("feed").getFluid());
    }

    @Test
    void aHatchWithSeveralTanksShowsTheirLevelsTogetherAndTheFirstFluid() {
        DistillationTowerHatchPlacesTest.Tower tower = tower(1);
        MetaTileEntityMultiFluidHatch hatch =
                new MetaTileEntityMultiFluidHatch(PreviewTestRegistry.id("quad"), 2, 4, true);
        tower.world.put(new BlockPos(1, 2, 1), hatch);
        form(tower);
        int capacity = hatch.getExportFluids().getTankAt(0).getCapacity();

        hatch.getExportFluids().getTankAt(1).fill(new FluidStack(FluidRegistry.LAVA, capacity / 4), true);
        hatch.getExportFluids().getTankAt(3).fill(water(capacity / 2), true);
        assertEquals(0.75F, tower.controller.getMultimeshValues().get("out_2"), 1e-6F);
        assertEquals(
                FluidRegistry.LAVA,
                tower.controller.getMultimeshFluids().get("out_2").getFluid());

        hatch.getExportFluids().getTankAt(0).fill(water(capacity), true);
        assertEquals(1F, tower.controller.getMultimeshValues().get("out_2"), "no more than full");
        assertEquals(
                FluidRegistry.WATER,
                tower.controller.getMultimeshFluids().get("out_2").getFluid());
    }

    @Test
    void anMeHatchShowsNothing() {
        DistillationTowerHatchPlacesTest.Tower tower = tower(2);
        MetaTileEntityMEInputHatch input = new MetaTileEntityMEInputHatch(PreviewTestRegistry.id("me_input"));
        ExportOnlyAEFluidSlot stocked =
                (ExportOnlyAEFluidSlot) input.getImportFluids().getTankAt(0).getDelegate();
        stocked.setStock(WrappedFluidStack.fromFluidStack(water(500)));
        tower.world.put(tower.inputPos, input);
        MetaTileEntityMEOutputHatch output = new MetaTileEntityMEOutputHatch(PreviewTestRegistry.id("me_output"));
        tower.world.put(new BlockPos(1, 2, 1), output);
        form(tower);
        output.getExportFluids().fill(water(1000), true);
        assertEquals(500, stocked.getFluidAmount(), "the input hatch holds something to hide");

        for (String name : new String[] {"feed", "out_2"}) {
            assertEquals(0F, tower.controller.getMultimeshValues().get(name), name);
            assertNull(tower.controller.getMultimeshFluids().get(name), name);
        }
    }

    @Test
    void anMePartThatFeedsNoFluidLeavesTheFeed() {
        DistillationTowerHatchPlacesTest.Tower tower = tower(1);
        MetaTileEntityFluidHatch input = new MetaTileEntityFluidHatch(PreviewTestRegistry.id("input"), 1, false);
        tower.world.put(tower.inputPos, input);
        IFluidTank tank = input.getImportFluids().getTankAt(0);
        tank.fill(water(tank.getCapacity() / 2), true);
        tower.world.put(new BlockPos(-1, 0, 1), new MetaTileEntityMEOutputBus(PreviewTestRegistry.id("me_items")));
        form(tower);
        assertTrue(
                tower.controller.getMultiblockParts().stream()
                        .anyMatch(part -> part instanceof MetaTileEntityMEOutputBus),
                "the output bus is part of the tower");

        assertEquals(0.5F, tower.controller.getMultimeshValues().get("feed"), 1e-6F);
        assertEquals(
                FluidRegistry.WATER,
                tower.controller.getMultimeshFluids().get("feed").getFluid());
    }

    private static DistillationTowerHatchPlacesTest.Tower tower(int layers) {
        return new DistillationTowerHatchPlacesTest.Tower(advanced, layers);
    }

    private static void form(DistillationTowerHatchPlacesTest.Tower tower) {
        tower.controller.checkStructurePattern();
        assertTrue(tower.controller.isStructureFormed());
    }

    private static MetaTileEntityFluidHatch output(DistillationTowerHatchPlacesTest.Tower tower, int layer) {
        MetaTileEntityFluidHatch hatch = new MetaTileEntityFluidHatch(PreviewTestRegistry.id("output"), 1, true);
        tower.world.put(new BlockPos(1, layer, 1), (MetaTileEntity) hatch);
        return hatch;
    }

    private static FluidStack water(int amount) {
        return new FluidStack(FluidRegistry.WATER, amount);
    }

    private static void assertAnswers(DistillationTowerHatchPlacesTest.Tower tower, String when) {
        Map<String, Float> values = tower.controller.getMultimeshValues();
        Map<String, FluidStack> fluids = tower.controller.getMultimeshFluids();
        assertEquals(NAMES, values.keySet(), when);
        assertEquals(NAMES, fluids.keySet(), when);
        values.forEach((name, value) -> assertEquals(0F, value, name + " " + when));
        fluids.forEach((name, fluid) -> assertNull(fluid, name + " " + when));
    }

    private static Set<String> names() {
        Set<String> names = new LinkedHashSet<>();
        names.add("feed");
        for (int i = 1; i <= 12; i++) names.add("out_" + i);
        return names;
    }

    private static byte[] model() throws IOException {
        try (InputStream in = DistillationTowerModelTest.class.getResourceAsStream(MODEL)) {
            assertNotNull(in, MODEL);
            return in.readAllBytes();
        }
    }

    private static JsonObject json(byte[] model) {
        return new JsonParser().parse(new String(model, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static Set<String> strings(JsonArray array) {
        List<String> list = new ArrayList<>();
        array.forEach(element -> list.add(element.getAsString()));
        return new LinkedHashSet<>(list);
    }
}
