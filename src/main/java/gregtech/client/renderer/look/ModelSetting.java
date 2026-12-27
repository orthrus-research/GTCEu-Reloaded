package gregtech.client.renderer.look;

import gregtech.common.ConfigHolder;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * The player's choice of three-dimensional machines, as the resources in use were loaded with it. The models are read
 * with the resources, so another choice shows from the next reload. Client thread.
 */
@SideOnly(Side.CLIENT)
public final class ModelSetting {

    private static boolean loaded = ConfigHolder.client.enableThreeDimensionalMachines;

    private ModelSetting() {}

    /** Reads the setting for a load of the resources that begins. */
    public static void load() {
        loaded = ConfigHolder.client.enableThreeDimensionalMachines;
    }

    /** @return whether the setting is another than the one the resources were loaded with */
    static boolean needsReload() {
        return loaded != ConfigHolder.client.enableThreeDimensionalMachines;
    }

    /**
     * Shows the settings after some of them were changed. The models come with the resources, and the game builds its
     * chunks anew after a reload.
     *
     * @param worldRunning whether there are chunks to show
     * @param reload       loads the resources
     * @param redraw       builds the chunks anew
     */
    public static void changed(boolean worldRunning, Runnable reload, Runnable redraw) {
        if (needsReload()) reload.run();
        else if (worldRunning) redraw.run();
    }
}
