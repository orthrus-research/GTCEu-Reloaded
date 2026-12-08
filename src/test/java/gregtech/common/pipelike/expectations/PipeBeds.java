package gregtech.common.pipelike.expectations;

import java.util.List;
import java.util.function.Supplier;

/** The pipe implementations the expectations run against. A new implementation adds its bed here. */
final class PipeBeds {

    private PipeBeds() {}

    record Named(String name, Supplier<PipeBed> make) {

        @Override
        public String toString() {
            return name;
        }
    }

    static List<Named> all() {
        return List.of(
                new Named("current", CurrentPipeBed::new),
                new Named("cables and item pipes on a graph", () -> new CurrentPipeBed(true)));
    }
}
