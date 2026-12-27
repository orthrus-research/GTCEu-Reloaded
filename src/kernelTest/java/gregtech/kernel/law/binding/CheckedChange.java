package gregtech.kernel.law.binding;

import gregtech.kernel.ExactMath;
import gregtech.kernel.law.Inputs;
import gregtech.kernel.law.Law;
import gregtech.kernel.law.LawBinding;
import gregtech.kernel.law.Outputs;

@Law(value = "checked-change", target = ExactMath.class, methods = "addAll")
public final class CheckedChange implements LawBinding {
    @Override
    public void apply(Inputs in, Outputs out) {
        long[] counts = in.numbers("counts");
        out.put("result", change(counts, in.numbers("changes")));
        out.put("counts", counts);
    }

    private static String change(long[] counts, long[] changes) {
        try {
            ExactMath.addAll(counts, changes);
            return "done";
        } catch (ArithmeticException e) {
            return "overflow";
        }
    }
}
