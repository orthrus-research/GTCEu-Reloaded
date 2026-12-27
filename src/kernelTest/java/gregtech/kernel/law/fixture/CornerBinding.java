package gregtech.kernel.law.fixture;

import gregtech.kernel.law.Inputs;
import gregtech.kernel.law.Law;
import gregtech.kernel.law.LawBinding;
import gregtech.kernel.law.Outputs;

/** Finds every fault of its target. */
@Law(
        value = "corner",
        target = Corner.class,
        methods = {"lower", "guarded"})
public final class CornerBinding implements LawBinding {
    @Override
    public void apply(Inputs in, Outputs out) {
        out.put("lower", Corner.lower(Math.toIntExact(in.number("number"))));
        out.put("guarded", Corner.guarded());
    }
}
