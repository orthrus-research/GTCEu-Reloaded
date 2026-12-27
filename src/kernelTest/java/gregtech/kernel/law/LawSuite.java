package gregtech.kernel.law;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.function.Executable;

/** The tests of the laws in an index, and the report on those that passed. */
final class LawSuite {
    private static final String REPORT_HEADER = "law,sha256,rows,target,methods,faults,killed,survivors\n";

    private final Function<String, byte[]> files;
    private final List<Class<? extends LawBinding>> bindings;
    // The tests may run in any order and at the same time.
    private final Set<String> passed = ConcurrentHashMap.newKeySet();
    private final Map<String, String> lines = new ConcurrentSkipListMap<>();

    LawSuite(Function<String, byte[]> files, List<Class<? extends LawBinding>> bindings) {
        this.files = files;
        this.bindings = bindings;
    }

    /** Two tests for each law: one of the data and one of the seeded faults. */
    List<DynamicTest> tests() {
        List<DynamicTest> tests = new ArrayList<>();
        Set<String> laws = new HashSet<>();
        for (LawEntry entry : LawEntry.readIndex(files)) {
            laws.add(entry.law());
            List<Class<? extends LawBinding>> bound = bindings.stream()
                    .filter(binding -> entry.law().equals(lawOf(binding)))
                    .toList();
            if (bound.size() == 1) {
                tests.add(test(entry.law() + ": data", () -> testData(entry, bound.getFirst())));
                tests.add(test(entry.law() + ": seeded faults", () -> testFaults(entry, bound.getFirst())));
            } else {
                tests.add(failure(
                        entry.law(),
                        "Law " + entry.law() + " has " + bound.size() + " bindings, it needs one: "
                                + bound.stream().map(Class::getName).collect(Collectors.joining(", "))));
            }
        }

        for (Class<? extends LawBinding> binding : bindings) {
            String law = lawOf(binding);
            if (law == null) {
                tests.add(failure(binding.getSimpleName(), binding.getName() + " does not say its law with @Law"));
            } else if (!laws.contains(law)) {
                tests.add(failure(law, binding.getName() + " binds law " + law + ", which the index does not name"));
            }
        }
        return tests;
    }

    /** One line for each law whose two tests have passed. */
    String report() {
        return lines.entrySet().stream()
                .filter(line -> passed.contains(line.getKey()))
                .map(Map.Entry::getValue)
                .collect(Collectors.joining("", REPORT_HEADER, ""));
    }

    private void testData(LawEntry entry, Class<? extends LawBinding> binding) {
        new LawRun(entry.law(), entry.load(files), binding).all().requireGreen();
        passed.add(entry.law());
    }

    private void testFaults(LawEntry entry, Class<? extends LawBinding> binding) throws InterruptedException {
        SeededFaults.Result result = SeededFaults.check(entry.load(files), binding);
        Law law = binding.getAnnotation(Law.class);
        String line = String.join(
                ",",
                entry.law(),
                entry.sha256(),
                Integer.toString(entry.rows()),
                law.target().getName(),
                String.join(" ", law.methods()),
                Integer.toString(result.faults()),
                Integer.toString(result.killed()),
                Integer.toString(law.survivors()));
        lines.put(entry.law(), line + "\n");
    }

    private static String lawOf(Class<? extends LawBinding> binding) {
        Law law = binding.getAnnotation(Law.class);
        return law == null ? null : law.value();
    }

    private static DynamicTest test(String name, Executable test) {
        return DynamicTest.dynamicTest(name, test);
    }

    private static DynamicTest failure(String name, String message) {
        return test(name, () -> {
            throw new AssertionError(message);
        });
    }
}
