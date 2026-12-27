package gregtech.kernel.law.fixture;

import gregtech.kernel.law.Inputs;
import gregtech.kernel.law.Law;
import gregtech.kernel.law.LawBinding;
import gregtech.kernel.law.Outputs;
import java.util.OptionalLong;

/** A binding as it should be. Its data hold every type of column and find every fault. */
@Law(
        value = "sample",
        target = Sample.class,
        methods = {"add", "take", "scale", "pair", "split", "digits"})
public class SampleBinding implements LawBinding {
    private final Sample sample = new Sample();

    @Override
    public void apply(Inputs in, Outputs out) {
        String result = "ok";
        try {
            change(in);
        } catch (ArithmeticException tooLarge) {
            result = "too-large";
        }

        out.put("result", result);
        out.put("count", sample.count());
        OptionalLong parts = in.optionalNumber("parts");
        out.put("shares", parts.isEmpty() ? new long[0] : sample.split(Math.toIntExact(parts.getAsLong())));
        long digits = sample.digits();
        if (digits == -1) {
            out.none("digits");
        } else {
            out.put("digits", digits);
        }
    }

    private void change(Inputs in) {
        switch (in.word("change")) {
            case "add" -> {
                long amount = in.bigNumber("amount").longValueExact();
                for (long factor : in.numbers("factors")) sample.add(amount, factor);
            }
            case "take" -> sample.take(in.number("amount"));
            case "scale" -> sample.scale(in.numbers("factors")[0], in.number("amount"));
            case "pair" -> sample.pair();
            default -> throw new IllegalArgumentException(in.word("change"));
        }
    }
}
