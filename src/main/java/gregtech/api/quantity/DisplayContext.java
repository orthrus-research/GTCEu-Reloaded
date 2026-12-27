package gregtech.api.quantity;

import org.jetbrains.annotations.ApiStatus;

/** Where a mass is shown, which decides what it is shown as. */
@ApiStatus.Experimental
public enum DisplayContext {

    /** An item, shown by mass. */
    ITEM,
    /** The content of a tank or vessel. */
    CONTAINER,
    /** A flow; the mass is what passes in one second. */
    PIPE;

    /**
     * A solid is always shown by mass. In a container or pipe a liquid is shown by volume, and a gas by amount, or by
     * mass if it has no molar mass.
     */
    public Measure measure(Substance substance) {
        Measure measure = switch (substance.phase()) {
            case SOLID -> Measure.MASS;
            case LIQUID -> Measure.LIQUID_VOLUME;
            case GAS -> substance.hasMolarMass() ? Measure.GAS_AMOUNT : Measure.MASS;
        };
        return switch (this) {
            case ITEM -> Measure.MASS;
            case CONTAINER -> measure;
            case PIPE ->
                switch (measure) {
                    case LIQUID_VOLUME -> Measure.LIQUID_FLOW;
                    case GAS_AMOUNT -> Measure.GAS_FLOW;
                    default -> Measure.MASS_FLOW;
                };
        };
    }
}
