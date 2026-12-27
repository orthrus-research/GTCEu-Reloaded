package gregtech.kernel.law;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** Takes the results of one row, by the name of their column without {@code out_}. Each result is given once. */
public final class Outputs {
    private final List<VecColumn> columns;
    private final String[] cells;

    Outputs(List<VecColumn> columns) {
        this.columns = columns;
        this.cells = new String[columns.size()];
    }

    /** A number, for type {@code i} or {@code i?}. */
    public void put(String name, long value) {
        set(name, Long.toString(value), VecColumn.Type.NUMBER, VecColumn.Type.OPTIONAL);
    }

    /** A number, for type {@code i} or {@code i?}. */
    public void put(String name, BigInteger value) {
        requireValue(name, value);
        set(name, value.toString(), VecColumn.Type.NUMBER, VecColumn.Type.OPTIONAL);
    }

    /** A list, for type {@code i*}. */
    public void put(String name, long[] values) {
        requireValue(name, values);
        String cell = Arrays.stream(values).mapToObj(Long::toString).collect(Collectors.joining(" "));
        set(name, cell, VecColumn.Type.LIST);
    }

    /** A word, for type {@code e}. */
    public void put(String name, String word) {
        requireValue(name, word);
        if (!VecColumn.Type.WORD.allows(word)) {
            throw new BindingError("The binding gives out_" + name + " the text '" + word + "', which is not a word");
        }
        set(name, word, VecColumn.Type.WORD);
    }

    /** No number, for type {@code i?}. */
    public void none(String name) {
        set(name, "", VecColumn.Type.OPTIONAL);
    }

    /** The result for a column in the text form of the data, or null if the binding gave none. */
    String cell(int column) {
        return cells[column];
    }

    private void set(String name, String cell, VecColumn.Type... types) {
        int column = VecColumn.find(columns, "out_", name, types);
        if (cells[column] != null) throw new BindingError("The binding gives out_" + name + " twice in one row");
        cells[column] = cell;
    }

    private static void requireValue(String name, Object value) {
        if (value == null) throw new BindingError("The binding gives null for out_" + name);
    }
}
