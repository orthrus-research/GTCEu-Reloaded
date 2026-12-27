package gregtech.api.quantity;

import java.util.Objects;
import org.jetbrains.annotations.ApiStatus;

/**
 * What the display needs to know about a material to turn its mass into a volume or an amount.
 *
 * @param density   in mg/L, positive
 * @param molarMass in mg/mol, or 0 if the material has none and is known only by mass fractions
 */
@ApiStatus.Experimental
public record Substance(Phase phase, long density, long molarMass) {

    @ApiStatus.Experimental
    public enum Phase {
        SOLID,
        LIQUID,
        GAS
    }

    /** @throws IllegalArgumentException if the density is not positive, or the molar mass is negative */
    public Substance {
        Objects.requireNonNull(phase, "phase");
        if (density <= 0) {
            throw new IllegalArgumentException("Density must be positive: " + density);
        }
        if (molarMass < 0) {
            throw new IllegalArgumentException("Molar mass must not be negative: " + molarMass);
        }
    }

    public boolean hasMolarMass() {
        return molarMass != 0;
    }
}
