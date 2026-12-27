package gregtech.kernel.law;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/** An input or a result of a data file, named without the prefix {@code in_} or {@code out_}. */
record VecColumn(String name, Type type) {
    /** The types of format vec/1. */
    enum Type {
        NUMBER("i"),
        OPTIONAL("i?"),
        LIST("i*"),
        WORD("e");

        private static final Pattern INTEGER = Pattern.compile("0|-?[1-9][0-9]*");
        private static final Pattern LETTERS = Pattern.compile("[a-z0-9-]+");

        final String symbol;

        Type(String symbol) {
            this.symbol = symbol;
        }

        static Type of(String symbol) {
            return Arrays.stream(values())
                    .filter(type -> type.symbol.equals(symbol))
                    .findFirst()
                    .orElseThrow();
        }

        /** Tells whether the text is the canonical spelling of a value of this type. */
        boolean allows(String cell) {
            return switch (this) {
                case NUMBER -> INTEGER.matcher(cell).matches();
                case OPTIONAL -> cell.isEmpty() || INTEGER.matcher(cell).matches();
                case LIST ->
                    cell.isEmpty()
                            || Arrays.stream(cell.split(" ", -1))
                                    .allMatch(number -> INTEGER.matcher(number).matches());
                case WORD -> LETTERS.matcher(cell).matches();
            };
        }
    }

    /** Finds a column for a binding, which has to know its name and its type. */
    static int find(List<VecColumn> columns, String prefix, String name, Type... types) {
        for (int i = 0; i < columns.size(); i++) {
            VecColumn column = columns.get(i);
            if (!column.name.equals(name)) continue;
            if (Arrays.asList(types).contains(column.type)) return i;
            throw new BindingError("The binding uses the wrong type for column " + prefix + name + ", which has type "
                    + column.type.symbol);
        }
        throw new BindingError("The binding names a column " + prefix + name + " that is not in the data, which have "
                + String.join(
                        ", ",
                        columns.stream().map(column -> prefix + column.name).toList()));
    }
}
