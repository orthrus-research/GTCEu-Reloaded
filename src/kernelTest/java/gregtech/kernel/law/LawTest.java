package gregtech.kernel.law;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gregtech.kernel.ExactMath;
import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Tests the kernel with the data of each law, and tests that the data find faults in it. The report on the laws that
 * passed goes to the file that the system property {@code gregtech.laws.report} names, if it is set.
 */
class LawTest {
    private static final String REPORT = System.getProperty("gregtech.laws.report");

    // Only their unit tests check these methods.
    private static final List<String> WITHOUT_LAW = List.of("RateMeter.take(J)J", "RateMeter.total(J)J");

    private static LawSuite suite;

    /** A run that fails must not leave the lines of an earlier one. */
    @BeforeAll
    static void deleteOldReport() throws IOException {
        if (REPORT != null) Files.deleteIfExists(Path.of(REPORT));
    }

    @AfterAll
    static void writeReport() throws IOException {
        if (REPORT == null || suite == null) return;
        Path report = Path.of(REPORT).toAbsolutePath();
        Files.createDirectories(report.getParent());
        Files.writeString(report, suite.report());
    }

    @TestFactory
    List<DynamicTest> laws() {
        suite = new LawSuite(LawEntry.resources("/gregtech/laws/"), LawBindings.all());
        return suite.tests();
    }

    @Test
    void everyBindingIsListed() throws IOException, URISyntaxException {
        List<String> listed = LawBindings.all().stream()
                .map(binding -> binding.getSimpleName() + ".class")
                .sorted()
                .toList();
        Path folder = Path.of(LawBindings.all().getFirst().getResource("").toURI());
        try (Stream<Path> files = Files.list(folder)) {
            assertEquals(
                    listed,
                    files.map(file -> file.getFileName().toString())
                            .filter(name -> !name.contains("$"))
                            .sorted()
                            .toList());
        }
    }

    @Test
    void everyMethodOfTheKernelHasALawOrIsListed() throws IOException, URISyntaxException, ClassNotFoundException {
        Map<Class<?>, Set<String>> covered = new HashMap<>();
        for (Class<? extends LawBinding> binding : LawBindings.all()) {
            Law law = binding.getAnnotation(Law.class);
            covered.computeIfAbsent(law.target(), target -> new HashSet<>())
                    .addAll(Mutations.covered(law.target(), law.methods()));
        }

        List<String> withoutLaw = new ArrayList<>();
        for (byte[] file : KernelPurityTest.classFiles(ExactMath.class)) {
            String name = ClassFile.of().parse(file).thisClass().asInternalName();
            Class<?> type = Class.forName(name.replace('/', '.'));
            // The compiler writes the methods of a record.
            if (type.isRecord()) continue;
            for (Method method : type.getDeclaredMethods()) {
                String signature = method.getName()
                        + MethodType.methodType(method.getReturnType(), method.getParameterTypes())
                                .descriptorString();
                if (method.isSynthetic() || covered.getOrDefault(type, Set.of()).contains(signature)) continue;
                withoutLaw.add(type.getSimpleName() + "." + signature);
            }
        }
        assertEquals(WITHOUT_LAW, withoutLaw.stream().sorted().toList());
    }
}
