package gregtech.api.capability.impl;

import gregtech.api.capability.IOpticalComputationProvider;
import gregtech.api.recipes.RecipeMap;
import java.util.Collection;
import net.minecraft.world.World;

final class ConditionComputationController extends PendingComputationTestController {

    final ConditionRuntimeWorld environment = new ConditionRuntimeWorld();
    boolean computationAvailable = true;

    ConditionComputationController(RecipeMap<?> map) {
        super(map);
    }

    @Override
    public World getWorld() {
        return environment;
    }

    @Override
    public int requestCWUt(int cwut, boolean simulate, Collection<IOpticalComputationProvider> seen) {
        int result = super.requestCWUt(cwut, simulate, seen);
        return computationAvailable ? result : 0;
    }
}
