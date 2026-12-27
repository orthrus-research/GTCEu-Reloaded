package gregtech.kernel.law;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Says which law a binding ties to which code. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface Law {
    /** The name of the law in the index of the test data. */
    String value();

    /** The class under test. Seeded faults are made in this class. */
    Class<?> target();

    /** The names of the methods of the target that carry the law. Each one must hold a fault that the data find. */
    String[] methods();

    /** How many seeded faults the data cannot find, because the changed code still keeps the law. */
    int survivors() default 0;
}
