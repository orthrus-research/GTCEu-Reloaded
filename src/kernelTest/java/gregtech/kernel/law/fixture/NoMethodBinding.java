package gregtech.kernel.law.fixture;

import gregtech.kernel.law.Law;

/** Names no method, so no fault is seeded and none could survive. */
@Law(
        value = "sample",
        target = Sample.class,
        methods = {})
public final class NoMethodBinding extends SampleBinding {}
