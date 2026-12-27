package gregtech.kernel.law.binding;

import gregtech.kernel.Remainders;
import gregtech.kernel.law.Inputs;
import gregtech.kernel.law.Law;
import gregtech.kernel.law.LawBinding;
import gregtech.kernel.law.Outputs;

@Law(value = "carried-remainder", target = Remainders.class, methods = "divide")
public final class CarriedRemainder implements LawBinding {
    private final Remainders remainders = new Remainders();

    @Override
    public void apply(Inputs in, Outputs out) {
        long divisor = in.number("divisor");
        out.put("whole", remainders.divide(in.number("amount"), divisor));
        out.put("remainder", remainders.of(divisor));
    }
}
