package gregtech.kernel.law.binding;

import gregtech.kernel.RateMeter;
import gregtech.kernel.law.Inputs;
import gregtech.kernel.law.Law;
import gregtech.kernel.law.LawBinding;
import gregtech.kernel.law.Outputs;

// The method total only hands out what settled finds, so it has no place for a fault.
// The law says nothing about take; RateMeterTest tests it.
@Law(
        value = "rate-reading",
        target = RateMeter.class,
        methods = {"settled", "book", "setRate"})
public final class RateReading implements LawBinding {
    private final RateMeter meter = new RateMeter();
    private long now;

    @Override
    public void apply(Inputs in, Outputs out) {
        try {
            play(in);
            out.put("total", meter.total(now));
        } catch (ArithmeticException overflow) {
            out.none("total");
        }
    }

    private void play(Inputs in) {
        switch (in.word("event")) {
            case "rate" -> meter.setRate(now, given(in, "amount"), given(in, "divisor"));
            case "wait" -> this.now += given(in, "ticks");
            case "read" -> meter.total(now);
            case "book" -> meter.book(now);
            default -> throw new IllegalArgumentException("No such event: " + in.word("event"));
        }
    }

    private static long given(Inputs in, String name) {
        return in.optionalNumber(name).orElseThrow();
    }
}
