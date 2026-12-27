package gregtech.kernel.law;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Runs a binding over the rows of a data file and compares its results with the expected ones, as text. */
final class LawRun {
    private static final int SHOWN = 5;

    private final String law;
    private final VecFile data;
    private final Class<? extends LawBinding> binding;
    private final List<String> shown = new ArrayList<>();
    private LawBinding instance;
    private int mismatches;
    private Throwable firstError;

    LawRun(String law, VecFile data, Class<? extends LawBinding> binding) {
        this.law = law;
        this.data = data;
        this.binding = binding;
    }

    /** Compares every row. */
    LawRun all() {
        data.rows().forEach(this::compare);
        return this;
    }

    /** Compares the rows up to the first one that differs, or until its thread is interrupted. */
    LawRun untilMismatch() {
        for (VecRow row : data.rows()) {
            if (mismatches > 0 || Thread.currentThread().isInterrupted()) break;
            compare(row);
        }
        return this;
    }

    /** How many rows differ. */
    int mismatches() {
        return mismatches;
    }

    /** The first thing that the code under test or the binding threw, or null. */
    Throwable firstError() {
        return firstError;
    }

    void requireGreen() {
        if (mismatches == 0) return;
        throw new AssertionError(
                mismatches + " of " + data.rows().size() + " rows of law " + law + " differ. The first of them:\n"
                        + String.join("\n", shown),
                firstError);
    }

    private void compare(VecRow row) {
        Outputs results = new Outputs(data.outputs());
        List<String> differences = new ArrayList<>();
        try {
            if (row.step() == 0) this.instance = null;
            if (instance == null) this.instance = newInstance();
            instance.apply(new Inputs(data.inputs(), row.inputs()), results);

            for (int i = 0; i < data.outputs().size(); i++) {
                String expected = row.outputs().get(i);
                String actual = results.cell(i);
                if (!expected.equals(actual)) {
                    differences.add("column out_" + data.outputs().get(i).name() + ": expected [" + expected
                            + "], actual " + (actual == null ? "no result" : "[" + actual + "]"));
                }
            }
        } catch (Throwable thrown) { // whatever a changed class does, it is a wrong result of this row
            if (firstError == null) this.firstError = thrown;
            StackTraceElement[] trace = thrown.getStackTrace();
            differences.add("expected [" + cells("out_", data.outputs(), row.outputs()) + "], actual " + thrown
                    + (trace.length == 0 ? "" : " at " + trace[0]));
        }
        if (differences.isEmpty()) return;

        mismatches++;
        if (shown.size() < SHOWN) {
            shown.add("%s, line %d, law %s, run %d, step %d, %s; inputs [%s]"
                    .formatted(
                            data.name(),
                            row.line(),
                            law,
                            row.run(),
                            row.step(),
                            String.join(", ", differences),
                            cells("in_", data.inputs(), row.inputs())));
        }
    }

    private LawBinding newInstance() throws Throwable {
        Constructor<? extends LawBinding> constructor;
        try {
            constructor = binding.getDeclaredConstructor();
        } catch (NoSuchMethodException e) {
            throw new BindingError(binding.getName() + " has no constructor without parameters");
        }
        if (Modifier.isPrivate(constructor.getModifiers())) {
            throw new BindingError("The constructor of " + binding.getName() + " is private");
        }

        constructor.setAccessible(true); // it may be package-private
        try {
            return constructor.newInstance();
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private static String cells(String prefix, List<VecColumn> columns, List<String> cells) {
        return IntStream.range(0, columns.size())
                .mapToObj(i -> prefix + columns.get(i).name() + "=" + cells.get(i))
                .collect(Collectors.joining(", "));
    }
}
