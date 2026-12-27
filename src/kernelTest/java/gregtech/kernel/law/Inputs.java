package gregtech.kernel.law;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalLong;

/** The inputs of one row, by the name of their column without {@code in_}. The expected results are not in here. */
public final class Inputs {
    private final List<VecColumn> columns;
    private final List<String> cells;

    Inputs(List<VecColumn> columns, List<String> cells) {
        this.columns = columns;
        this.cells = cells;
    }

    /** A number of type {@code i} that fits a {@code long}. */
    public long number(String name) {
        return toLong(name, cell(name, VecColumn.Type.NUMBER));
    }

    /** A number of type {@code i} of any size. */
    public BigInteger bigNumber(String name) {
        return new BigInteger(cell(name, VecColumn.Type.NUMBER));
    }

    /** A number of type {@code i?}, or none. */
    public OptionalLong optionalNumber(String name) {
        String cell = cell(name, VecColumn.Type.OPTIONAL);
        return cell.isEmpty() ? OptionalLong.empty() : OptionalLong.of(toLong(name, cell));
    }

    /** A list of type {@code i*}, in an array of its own. */
    public long[] numbers(String name) {
        String cell = cell(name, VecColumn.Type.LIST);
        if (cell.isEmpty()) return new long[0];
        return Arrays.stream(cell.split(" "))
                .mapToLong(number -> toLong(name, number))
                .toArray();
    }

    /** A word of type {@code e}. */
    public String word(String name) {
        return cell(name, VecColumn.Type.WORD);
    }

    private String cell(String name, VecColumn.Type type) {
        return cells.get(VecColumn.find(columns, "in_", name, type));
    }

    private static long toLong(String name, String number) {
        try {
            return Long.parseLong(number);
        } catch (NumberFormatException e) {
            throw new BindingError("The binding reads column in_" + name + " as a long, but holds " + number);
        }
    }
}
