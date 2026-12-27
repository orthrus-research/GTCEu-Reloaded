package gregtech.kernel.law.binding;

import gregtech.kernel.Division;
import gregtech.kernel.ExactMath;
import gregtech.kernel.law.Inputs;
import gregtech.kernel.law.Law;
import gregtech.kernel.law.LawBinding;
import gregtech.kernel.law.Outputs;

// Two faults change nothing here, because divide adds its quotient to 0: the check of that sum left out, and the 0
// subtracted from the quotient. RateMeterTest finds both.
@Law(
        value = "split-product",
        target = ExactMath.class,
        methods = {"divide", "addDivided"},
        survivors = 2)
public final class SplitProduct implements LawBinding {
    @Override
    public void apply(Inputs in, Outputs out) {
        try {
            Division division = ExactMath.divide(in.number("a"), in.number("w"), in.number("d"), in.number("r"));
            out.put("quotient", division.quotient());
            out.put("remainder", division.remainder());
        } catch (ArithmeticException e) {
            out.none("quotient");
            out.none("remainder");
        }
    }
}
