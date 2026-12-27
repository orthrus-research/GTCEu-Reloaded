package gregtech.kernel.law.fixture;

import gregtech.kernel.law.Law;

/** Declares a survivor that the data of the sample law do not leave. */
@Law(value = "sample", target = Sample.class, methods = "digits", survivors = 1)
public final class TooManySurvivorsBinding extends SampleBinding {}
