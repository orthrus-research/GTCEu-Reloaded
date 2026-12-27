package gregtech.kernel.law;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The test data of a law in format vec/1. The parser takes nothing that the format does not name. */
record VecFile(String name, List<VecColumn> inputs, List<VecColumn> outputs, List<VecRow> rows) {
    static final String FORMAT = "vec/1";

    private static final List<String> RUN_COLUMNS = List.of("run:i", "step:i");
    private static final Pattern COLUMN = Pattern.compile("(in|out)_([a-z0-9_]+):(i|i\\?|i\\*|e)");

    static VecFile parse(String name, byte[] bytes) {
        List<List<String>> lines = Csv.read(name, bytes);
        List<String> header = lines.getFirst();
        boolean hasRuns = header.size() > 2 && header.subList(0, 2).equals(RUN_COLUMNS);
        int first = hasRuns ? 2 : 0;

        List<VecColumn> inputs = new ArrayList<>();
        List<VecColumn> outputs = new ArrayList<>();
        for (String cell : header.subList(first, header.size())) {
            Matcher column = COLUMN.matcher(cell);
            if (!column.matches()) {
                throw Csv.malformed(
                        name, 1, cell, cell, "run:i and step:i first, then in_<name>:<type>, then out_<name>:<type>");
            }
            boolean isInput = column.group(1).equals("in");
            if (isInput && !outputs.isEmpty()) {
                throw Csv.malformed(name, 1, cell, cell, "every input to stand before the results");
            }
            List<VecColumn> columns = isInput ? inputs : outputs;
            if (columns.stream().anyMatch(other -> other.name().equals(column.group(2)))) {
                throw Csv.malformed(name, 1, cell, cell, "a name that is not taken");
            }
            columns.add(new VecColumn(column.group(2), VecColumn.Type.of(column.group(3))));
        }
        if (inputs.isEmpty() || outputs.isEmpty()) {
            throw new IllegalArgumentException(name + ", line 1: the header needs an input and a result");
        }

        List<VecRow> rows = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            List<String> cells = lines.get(i);
            int line = i + 1;
            int run = i - 1;
            int step = 0;
            if (hasRuns) {
                VecRow before = rows.isEmpty() ? null : rows.getLast();
                boolean isNextStep = before != null && cells.getFirst().equals(Integer.toString(before.run()));
                run = before == null ? 0 : isNextStep ? before.run() : before.run() + 1;
                step = isNextStep ? before.step() + 1 : 0;
                requireCount(name, line, "run", cells.get(0), run);
                requireCount(name, line, "step", cells.get(1), step);
            }
            int results = first + inputs.size();
            requireTypes(name, line, "in_", inputs, cells.subList(first, results));
            requireTypes(name, line, "out_", outputs, cells.subList(results, cells.size()));
            rows.add(new VecRow(line, run, step, cells.subList(first, results), cells.subList(results, cells.size())));
        }
        return new VecFile(name, List.copyOf(inputs), List.copyOf(outputs), List.copyOf(rows));
    }

    private static void requireCount(String name, int line, String column, String cell, int expected) {
        if (!cell.equals(Integer.toString(expected))) {
            throw Csv.malformed(name, line, column, cell, expected + ", as runs and steps count from 0 without gaps");
        }
    }

    private static void requireTypes(
            String name, int line, String prefix, List<VecColumn> columns, List<String> cells) {
        for (int i = 0; i < cells.size(); i++) {
            VecColumn column = columns.get(i);
            if (!column.type().allows(cells.get(i))) {
                throw Csv.malformed(name, line, prefix + column.name(), cells.get(i), "type " + column.type().symbol);
            }
        }
    }
}
