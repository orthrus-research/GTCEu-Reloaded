package gregtech.kernel.law.fixture;

import gregtech.kernel.law.Inputs;
import gregtech.kernel.law.Law;
import gregtech.kernel.law.LawBinding;
import gregtech.kernel.law.Outputs;

/** Calls the code but leaves out its result. */
@Law(value = "half", target = Half.class, methods = "of")
public final class SilentBinding implements LawBinding {
    @Override
    public void apply(Inputs in, Outputs out) {
        Half.of(in.number("number"));
    }
}
