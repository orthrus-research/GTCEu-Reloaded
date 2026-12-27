package gregtech.kernel.law.fixture;

import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.DynamicTest;

/** Holds what a class of the kernel must not hold. */
public abstract class Impure {
    static final double CONSTANT = 0.1;

    private float[] field;

    abstract List<Double> boxed();

    abstract void parameter(long number, double amount);

    abstract void foreign(DynamicTest test);

    static Object byName(String name) throws ClassNotFoundException {
        return Class.forName(name);
    }

    static Object handle() {
        return MethodHandles.lookup();
    }

    static Object reference() {
        Supplier<MethodHandles.Lookup> lookup = MethodHandles::lookup;
        return lookup.get();
    }

    static Object array() {
        return new double[1][];
    }

    static long local(long number) {
        float part = number / 2.5f;
        return (long) part;
    }
}
