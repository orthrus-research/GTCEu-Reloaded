package gregtech.kernel.law;

/**
 * Calls the code under test with the inputs of a row and hands over its results. A binding needs a constructor without
 * parameters that is not private. One instance serves one run, so it may hold the state that the steps of a run share.
 */
public interface LawBinding {
    void apply(Inputs in, Outputs out);
}
