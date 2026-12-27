package gregtech.api.quantity;

import org.jetbrains.annotations.ApiStatus;

/** What a displayed number measures. Each flow is its amount per second. */
@ApiStatus.Experimental
public enum Measure {
    LIQUID_VOLUME,
    LIQUID_FLOW,
    GAS_AMOUNT,
    GAS_FLOW,
    MASS,
    MASS_FLOW,
    PRESSURE,
    ENERGY
}
