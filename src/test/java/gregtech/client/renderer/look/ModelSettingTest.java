package gregtech.client.renderer.look;

import static org.junit.jupiter.api.Assertions.*;

import gregtech.common.ConfigHolder;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ModelSettingTest {

    @BeforeEach
    void start() {
        ConfigHolder.client.enableThreeDimensionalMachines = true;
        ModelSetting.load();
    }

    @AfterEach
    void reset() {
        ConfigHolder.client.preventBlinkingTooltips = false;
        start();
    }

    @Test
    void bothModelSettingsAreOffByDefault() {
        assertFalse(new ConfigHolder.ClientOptions().enableThreeDimensionalMachines);
        assertFalse(new ConfigHolder.MachineOptions().enableMultiblockModels);
    }

    @Test
    void onlyAnotherChoiceOfModelsNeedsAReload() {
        ConfigHolder.client.preventBlinkingTooltips = true;
        assertFalse(ModelSetting.needsReload(), "another setting");
        ConfigHolder.client.enableThreeDimensionalMachines = false;
        assertTrue(ModelSetting.needsReload());
        ModelSetting.load();
        assertFalse(ModelSetting.needsReload(), "loaded with the new choice");
        ConfigHolder.client.enableThreeDimensionalMachines = true;
        assertTrue(ModelSetting.needsReload());
        ConfigHolder.client.enableThreeDimensionalMachines = false;
        assertFalse(ModelSetting.needsReload(), "changed back before a reload");
    }

    @Test
    void aChangeReloadsOnceAndOnlyForAnotherChoiceOfModels() {
        List<String> done = new ArrayList<>();
        // a reload reads the setting, as the game's does
        Runnable reload = () -> {
            ModelSetting.load();
            done.add("reload");
        };
        Runnable redraw = () -> done.add("redraw");

        ConfigHolder.client.enableThreeDimensionalMachines = false;
        ModelSetting.changed(true, reload, redraw);
        assertEquals(List.of("reload"), done);
        ModelSetting.changed(true, reload, redraw);
        assertEquals(List.of("reload", "redraw"), done, "another setting, with a world to show it in");
        ModelSetting.changed(false, reload, redraw);
        assertEquals(List.of("reload", "redraw"), done, "another setting, from the title screen");

        ConfigHolder.client.enableThreeDimensionalMachines = true;
        ModelSetting.changed(false, reload, redraw);
        assertEquals(List.of("reload", "redraw", "reload"), done);
    }
}
