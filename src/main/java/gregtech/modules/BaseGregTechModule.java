package gregtech.modules;

import gregtech.api.modules.IGregTechModule;
import gregtech.api.util.GTUtility;
import java.util.Collections;
import java.util.Set;
import net.minecraft.util.ResourceLocation;
import org.jetbrains.annotations.NotNull;

public abstract class BaseGregTechModule implements IGregTechModule {

    @NotNull
    @Override
    public Set<ResourceLocation> getDependencyUids() {
        return Collections.singleton(GTUtility.gregtechId(GregTechModules.MODULE_CORE));
    }
}
