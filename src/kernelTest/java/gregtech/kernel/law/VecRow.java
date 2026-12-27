package gregtech.kernel.law;

import java.util.List;

/** One row of a data file: the line it stands on, its place among the runs, and its cells. */
record VecRow(int line, int run, int step, List<String> inputs, List<String> outputs) {}
