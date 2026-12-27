package gregtech.kernel.law;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * A line of the index of the test data. The index and the data files stand side by side, and a function that gives the
 * bytes of a file by its name, or null if there is none, stands for their folder.
 */
record LawEntry(String law, String file, int rows, String sha256) {
    static final String INDEX = "index.csv";

    private static final List<String> HEADER = List.of("law", "format", "file", "rows", "sha256", "statement");
    private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");
    private static final List<Pattern> CELLS = List.of(
            Pattern.compile("[a-z0-9-]+"),
            Pattern.compile(Pattern.quote(VecFile.FORMAT)),
            Pattern.compile("[a-z0-9][a-z0-9_-]*\\.csv"),
            Pattern.compile("[1-9][0-9]{0,8}"),
            HASH,
            HASH);

    /** A folder on the class path, given with a slash at both ends. */
    static Function<String, byte[]> resources(String folder) {
        return file -> {
            try (InputStream in = LawEntry.class.getResourceAsStream(folder + file)) {
                return in == null ? null : in.readAllBytes();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        };
    }

    static List<LawEntry> readIndex(Function<String, byte[]> files) {
        byte[] bytes = files.apply(INDEX);
        if (bytes == null) throw new IllegalArgumentException(INDEX + ", the index of the test data, is missing");
        List<List<String>> lines = Csv.read(INDEX, bytes);
        if (!lines.getFirst().equals(HEADER)) {
            throw new IllegalArgumentException(
                    INDEX + ", line 1: expected " + String.join(",", HEADER) + ", found " + lines.getFirst());
        }
        if (lines.size() == 1) throw new IllegalArgumentException(INDEX + " names no law");

        List<LawEntry> entries = new ArrayList<>();
        for (List<String> cells : lines.subList(1, lines.size())) {
            int line = entries.size() + 2;
            for (int i = 0; i < HEADER.size(); i++) {
                if (!CELLS.get(i).matcher(cells.get(i)).matches()) {
                    throw Csv.malformed(
                            INDEX,
                            line,
                            HEADER.get(i),
                            cells.get(i),
                            CELLS.get(i).pattern());
                }
            }
            if (!entries.isEmpty() && entries.getLast().law.compareTo(cells.getFirst()) >= 0) {
                throw Csv.malformed(INDEX, line, "law", cells.getFirst(), "each law once, sorted by name");
            }
            entries.add(new LawEntry(cells.get(0), cells.get(2), Integer.parseInt(cells.get(3)), cells.get(4)));
        }
        return entries;
    }

    /** Reads the data file and checks that it is the one the index names. */
    VecFile load(Function<String, byte[]> files) {
        byte[] bytes = files.apply(file);
        if (bytes == null) throw new IllegalArgumentException(file + ", the data of law " + law + ", is missing");
        String hash = hash(bytes);
        if (!hash.equals(sha256)) {
            throw new IllegalArgumentException(file + ": the index gives the SHA-256 " + sha256 + ", found " + hash);
        }
        VecFile data = VecFile.parse(file, bytes);
        if (data.rows().size() != rows) {
            throw new IllegalArgumentException(file + ": the index gives " + rows + " rows, found "
                    + data.rows().size());
        }
        return data;
    }

    static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
