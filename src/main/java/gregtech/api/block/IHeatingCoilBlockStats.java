package gregtech.api.block;

import gregtech.api.recipes.properties.impl.TemperatureProperty;
import gregtech.api.unification.material.Material;
import gregtech.client.model.ActiveVariantBlockBakedModel;
import java.util.function.BooleanSupplier;
import net.minecraft.util.IStringSerializable;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Implement this interface on the Block Enum for your Heating Coil block
 *
 * <p>
 * It extends {@link IStringSerializable} because the built mod renames {@link #getName()} to the game's name for that
 * interface's method, since coils that are block variants implement both. Without the extension, the renaming misses
 * some implementers and calls, which then fail with {@link NoSuchMethodError} or {@link AbstractMethodError}.
 *
 * @see gregtech.common.blocks.BlockWireCoil.CoilType
 */
public interface IHeatingCoilBlockStats extends IStringSerializable {

    /**
     * @return The Unique Name of the Heating Coil
     */
    @NotNull
    String getName();

    /**
     * @return the temperature the Heating Coil provides
     */
    int getCoilTemperature();

    /**
     * This is used for the amount of parallel recipes in the multi smelter
     *
     * @return the level of the Heating Coil
     */
    int getLevel();

    /**
     * This is used for the energy discount in the multi smelter
     *
     * @return the energy discount of the Heating Coil
     */
    int getEnergyDiscount();

    /**
     * This is used for the energy discount in the cracking unit and pyrolyse oven
     *
     * @return the tier of the coil
     */
    int getTier();

    /**
     * Used for {@link TemperatureProperty#registerCoilType(int, Material, String)}
     *
     * @return the {@link Material} of the Heating Coil if it has one, otherwise {@code null}
     */
    @Nullable
    Material getMaterial();

    default int getColor() {
        return getMaterial() == null ? 0xFFFFFFFF : getMaterial().getMaterialRGB();
    }

    @SideOnly(Side.CLIENT)
    default ActiveVariantBlockBakedModel createModel(BooleanSupplier bloomConfig) {
        return null;
    }
}
