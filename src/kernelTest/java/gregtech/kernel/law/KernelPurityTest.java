package gregtech.kernel.law;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import gregtech.kernel.ExactMath;
import gregtech.kernel.law.fixture.Impure;
import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.Instruction;
import java.lang.classfile.TypeKind;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.DoubleEntry;
import java.lang.classfile.constantpool.FloatEntry;
import java.lang.classfile.constantpool.MethodHandleEntry;
import java.lang.classfile.constantpool.MethodTypeEntry;
import java.lang.classfile.constantpool.NameAndTypeEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.classfile.constantpool.Utf8Entry;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.NewPrimitiveArrayInstruction;
import java.net.URISyntaxException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The kernel counts in whole numbers, and of the JDK it uses only the classes listed here. Its class files show both.
 */
class KernelPurityTest {
    /** Any class of the kernel. The folder or JAR it comes from holds the others. */
    private static final Class<?> KERNEL_CLASS = ExactMath.class;

    private static final String KERNEL = "gregtech/kernel/";
    private static final Pattern CLASS_NAME = Pattern.compile("L(\\w[\\w$]*(?:/[\\w$]+)+)[;<]");
    private static final Set<String> JDK_CLASSES = Set.of(
            "java/lang/ArithmeticException",
            "java/lang/IllegalArgumentException",
            "java/lang/Long",
            "java/lang/Math",
            "java/lang/Object",
            "java/lang/Record",
            "java/lang/String",
            "java/math/BigInteger",
            "java/util/LinkedHashMap",
            "java/util/Map",
            "java/util/Objects");
    // The compiler names them for the methods of a record, for a lambda and for a text made with +.
    private static final Pattern COMPILER_CLASS = Pattern.compile("java/lang/(invoke|runtime)/[\\w$]+");
    private static final Set<String> COMPILER_CALLS = Set.of(
            "java/lang/invoke/LambdaMetafactory",
            "java/lang/invoke/StringConcatFactory",
            "java/lang/runtime/ObjectMethods");
    private static final Pattern FLOATING_OPCODE = Pattern.compile(
            "[FD](LOAD|STORE|CONST|ALOAD|ASTORE|ADD|SUB|MUL|DIV|REM|NEG|CMP[LG]|RETURN|2.)(_.*)?|[IL]2[FD]");

    @Test
    void theKernelIsPure() throws IOException, URISyntaxException {
        List<byte[]> classes = classFiles(KERNEL_CLASS);
        assertFalse(classes.isEmpty(), "No class file of the kernel found");
        assertEquals(
                List.of(),
                classes.stream().flatMap(file -> problems(file).stream()).toList());
    }

    @Test
    void aClassThatIsNotPureIsFound() {
        String name = "gregtech/kernel/law/fixture/Impure";
        assertEquals(
                List.of(
                        name + ": a constant of the type double",
                        name + ": a constant of the type float",
                        name + ": array, type [D",
                        name + ": call of java/lang/invoke/MethodHandles in handle",
                        name + ": class java/lang/Class",
                        name + ": class java/lang/ClassNotFoundException",
                        name + ": class java/lang/Double",
                        name + ": class java/util/function/Supplier",
                        name + ": class java/util/List",
                        name + ": class org/junit/jupiter/api/DynamicTest",
                        name + ": CONSTANT, type D",
                        name + ": field, type [F",
                        name + ": instruction F2L in local",
                        name + ": instruction FDIV in local",
                        name + ": instruction FLOAD_2 in local",
                        name + ": instruction FSTORE_2 in local",
                        name + ": instruction L2F in local",
                        name + ": parameter, type (JD)V",
                        name + ": reference to java/lang/invoke/MethodHandles"),
                problems(MutantLoader.bytes(Impure.class)));
        assertEquals(
                List.of("org/junit/jupiter/api/Test: stands outside the kernel"),
                problems(MutantLoader.bytes(Test.class)).stream()
                        .filter(problem -> problem.contains("stands"))
                        .toList());
    }

    /** What a class file holds against the rules, each once and in the order of the alphabet. */
    private static List<String> problems(byte[] classFile) {
        ClassModel type = ClassFile.of().parse(classFile);
        Set<String> problems = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (!type.thisClass().asInternalName().startsWith(KERNEL)) problems.add("stands outside the kernel");
        for (PoolEntry entry : type.constantPool()) {
            switch (entry) {
                case FloatEntry _ -> problems.add("a constant of the type float");
                case DoubleEntry _ -> problems.add("a constant of the type double");
                case ClassEntry used -> {
                    String name = used.asInternalName();
                    if (name.startsWith("[")) {
                        addFloating(problems, "array", name);
                    } else {
                        addClass(problems, name);
                    }
                }
                case Utf8Entry text -> {
                    // The types of members, their generic types and their annotations are all text of this form.
                    Matcher used = CLASS_NAME.matcher(text.stringValue());
                    while (used.find()) {
                        // Those methods take a Class as well. A call of one of its own methods is a ClassEntry.
                        if (!used.group(1).equals("java/lang/Class")) addClass(problems, used.group(1));
                    }
                }
                case NameAndTypeEntry used ->
                    addFloating(problems, used.name().stringValue(), used.type().stringValue());
                case MethodTypeEntry used ->
                    addFloating(problems, "method type", used.descriptor().stringValue());
                case MethodHandleEntry used -> {
                    String owner = used.reference().owner().asInternalName();
                    if (COMPILER_CLASS.matcher(owner).matches() && !COMPILER_CALLS.contains(owner)) {
                        problems.add("reference to " + owner);
                    }
                }
                default -> {}
            }
        }

        type.fields()
                .forEach(field -> addFloating(
                        problems,
                        field.fieldName().stringValue(),
                        field.fieldType().stringValue()));
        type.methods().forEach(method -> {
            String name = method.methodName().stringValue();
            addFloating(problems, name, method.methodType().stringValue());
            method.code().stream()
                    .flatMap(code -> code.elementStream())
                    .filter(InvokeInstruction.class::isInstance)
                    .map(call -> ((InvokeInstruction) call).owner().asInternalName())
                    .filter(owner -> COMPILER_CLASS.matcher(owner).matches())
                    .forEach(owner -> problems.add("call of " + owner + " in " + name));
            method.code().stream()
                    .flatMap(code -> code.elementStream())
                    .filter(KernelPurityTest::isFloating)
                    .forEach(
                            element -> problems.add("instruction " + ((Instruction) element).opcode() + " in " + name));
        });
        return problems.stream()
                .map(problem -> type.thisClass().asInternalName() + ": " + problem)
                .toList();
    }

    private static void addClass(Set<String> problems, String name) {
        boolean isKnown = name.startsWith(KERNEL)
                || JDK_CLASSES.contains(name)
                || COMPILER_CLASS.matcher(name).matches();
        if (!isKnown) problems.add("class " + name);
    }

    /** Looks for the letters F and D among the primitive types of a descriptor. */
    private static void addFloating(Set<String> problems, String name, String descriptor) {
        String primitives = descriptor.replaceAll("L[^;]+;", "");
        if (primitives.contains("F") || primitives.contains("D")) problems.add(name + ", type " + descriptor);
    }

    private static boolean isFloating(CodeElement element) {
        if (element instanceof NewPrimitiveArrayInstruction array) {
            return array.typeKind() == TypeKind.FLOAT || array.typeKind() == TypeKind.DOUBLE;
        }
        return element instanceof Instruction instruction
                && FLOATING_OPCODE.matcher(instruction.opcode().name()).matches();
    }

    static List<byte[]> classFiles(Class<?> type) throws IOException, URISyntaxException {
        Path source =
                Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
        if (Files.isDirectory(source)) return classFiles(source);
        try (FileSystem jar = FileSystems.newFileSystem(source)) {
            return classFiles(jar.getPath("/"));
        }
    }

    private static List<byte[]> classFiles(Path folder) throws IOException {
        List<byte[]> classFiles = new ArrayList<>();
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file :
                    files.filter(path -> path.toString().endsWith(".class")).toList()) {
                classFiles.add(Files.readAllBytes(file));
            }
        }
        return classFiles;
    }
}
