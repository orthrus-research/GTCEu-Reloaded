package gregtech.api.block;

import net.minecraftforge.common.property.IUnlistedProperty;
import org.jetbrains.annotations.NotNull;

/** The extended state that hands a block's model its {@link MultimeshSlice}; unset for a block that draws its cube. */
public final class MultimeshSliceProperty implements IUnlistedProperty<MultimeshSlice> {

    MultimeshSliceProperty() {}

    @NotNull
    @Override
    public String getName() {
        return "multimesh_slice";
    }

    @Override
    public boolean isValid(MultimeshSlice value) {
        return true;
    }

    @NotNull
    @Override
    public Class<MultimeshSlice> getType() {
        return MultimeshSlice.class;
    }

    @Override
    public String valueToString(MultimeshSlice value) {
        return String.valueOf(value);
    }
}
