package gregtech.kernel.law;

import gregtech.kernel.law.binding.CarriedRemainder;
import gregtech.kernel.law.binding.CheckedChange;
import gregtech.kernel.law.binding.LargestRemainder;
import gregtech.kernel.law.binding.RateReading;
import gregtech.kernel.law.binding.SplitProduct;
import java.util.List;

/** The bindings of this mod, one for each law in the index of the test data. */
final class LawBindings {
    private LawBindings() {}

    static List<Class<? extends LawBinding>> all() {
        return List.of(
                CarriedRemainder.class,
                CheckedChange.class,
                LargestRemainder.class,
                RateReading.class,
                SplitProduct.class);
    }
}
