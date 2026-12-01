package gregtech.api.metatileentity;

import java.util.List;
import net.minecraft.util.text.ITextComponent;
import org.jetbrains.annotations.NotNull;

public interface IDataInfoProvider {

    @NotNull
    List<ITextComponent> getDataInfo();
}
