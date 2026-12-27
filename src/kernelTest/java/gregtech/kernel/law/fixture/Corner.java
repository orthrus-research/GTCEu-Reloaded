package gregtech.kernel.law.fixture;

/** Code in which a fault can easily make the class invalid. */
final class Corner {
    private static int noted;

    private Corner() {}

    /** Takes off the largest number that one instruction can take off a local variable. It cannot add as much. */
    static int lower(int number) {
        number -= 32768;
        return number;
    }

    /** Has a try block that holds one instruction. */
    static int guarded() {
        try {
            note();
        } catch (IllegalStateException e) {
            throw new AssertionError(e);
        }
        return noted;
    }

    private static void note() {
        noted = 2;
    }
}
