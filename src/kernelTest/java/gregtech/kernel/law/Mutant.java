package gregtech.kernel.law;

/**
 * A copy of a class with one seeded fault.
 *
 * @param method the method of the source that holds the fault, also where the fault is in a lambda of it
 * @param name   the class, the method, the line and the change, for messages
 * @param bytes  the class file
 */
record Mutant(String method, String name, byte[] bytes) {}
