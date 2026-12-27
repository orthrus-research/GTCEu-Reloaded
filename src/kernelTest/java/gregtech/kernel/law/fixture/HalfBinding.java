package gregtech.kernel.law.fixture;

import gregtech.kernel.law.Inputs;
import gregtech.kernel.law.Law;
import gregtech.kernel.law.LawBinding;
import gregtech.kernel.law.Outputs;

/** Does not foresee that an odd number is refused. */
@Law(value = "half", target = Half.class, methods = "of")
public final class HalfBinding implements LawBinding {
    @Override
    public void apply(Inputs in, Outputs out) {
        out.put("half", Half.of(in.number("number")));
    }
}
