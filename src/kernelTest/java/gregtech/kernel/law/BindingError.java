package gregtech.kernel.law;

/**
 * A binding that does not fit the columns of its data. This is an error and not an exception, so that a binding that
 * catches the exceptions of the code under test does not take its own mistake for one of them.
 */
final class BindingError extends Error {
    private static final long serialVersionUID = 1;

    BindingError(String message) {
        super(message);
    }
}
