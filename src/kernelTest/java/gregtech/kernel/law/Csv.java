package gregtech.kernel.law;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Reads the CSV of the test data: ASCII, LF line ends, a header, no quoting and no blank lines. */
final class Csv {
    private Csv() {}

    /** The cells of each line. Line {@code n} of the file is at {@code n - 1}. Every line is as long as the header. */
    static List<List<String>> read(String file, byte[] bytes) {
        for (int i = 0; i < bytes.length; i++) {
            if (bytes[i] != '\n' && (bytes[i] < ' ' || bytes[i] > '~')) {
                throw new IllegalArgumentException(file + ": byte " + i + " is neither printable ASCII nor LF");
            }
        }
        if (bytes.length == 0) throw new IllegalArgumentException(file + " is empty");
        if (bytes[bytes.length - 1] != '\n') throw new IllegalArgumentException(file + " has no line end at its end");

        List<List<String>> lines = new ArrayList<>();
        String text = new String(bytes, 0, bytes.length - 1, StandardCharsets.US_ASCII);
        for (String line : text.split("\n", -1)) {
            String place = file + ", line " + (lines.size() + 1);
            if (line.isEmpty()) throw new IllegalArgumentException(place + " is blank");
            List<String> cells = List.of(line.split(",", -1));
            if (!lines.isEmpty() && cells.size() != lines.getFirst().size()) {
                throw new IllegalArgumentException(place + " has " + cells.size() + " cells, the header has "
                        + lines.getFirst().size());
            }
            lines.add(cells);
        }
        return lines;
    }

    static IllegalArgumentException malformed(String file, int line, String column, String cell, String expected) {
        return new IllegalArgumentException(
                file + ", line " + line + ", column " + column + ": expected " + expected + ", found [" + cell + "]");
    }
}
