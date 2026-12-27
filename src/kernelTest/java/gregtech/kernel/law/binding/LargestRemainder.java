package gregtech.kernel.law.binding;

import gregtech.kernel.Shares;
import gregtech.kernel.law.Inputs;
import gregtech.kernel.law.Law;
import gregtech.kernel.law.LawBinding;
import gregtech.kernel.law.Outputs;

// Two faults change nothing that a caller can see. A served part marked 1 instead of -1 is not chosen again: as long as
// another unit is missing, a part that still waits has a remainder of 2 or more. And firstLargest always replaces the
// index it starts from, because a part that waits has a larger remainder than the mark.
@Law(value = "largest-remainder", target = Shares.class, methods = "split", survivors = 2)
public final class LargestRemainder implements LawBinding {
    @Override
    public void apply(Inputs in, Outputs out) {
        try {
            out.put("shares", Shares.split(in.number("total"), in.numbers("weights")));
            out.put("result", "split");
        } catch (IllegalArgumentException | ArithmeticException refused) {
            out.put("shares", new long[0]);
            out.put("result", "refused");
        }
    }
}
