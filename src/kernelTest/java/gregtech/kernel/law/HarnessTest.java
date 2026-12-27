package gregtech.kernel.law;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gregtech.kernel.law.fixture.CornerBinding;
import gregtech.kernel.law.fixture.HalfBinding;
import gregtech.kernel.law.fixture.NoMethodBinding;
import gregtech.kernel.law.fixture.SampleBinding;
import gregtech.kernel.law.fixture.SilentBinding;
import gregtech.kernel.law.fixture.TooManySurvivorsBinding;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.OperatorInstruction;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The harness has to fail where a binding, its data or the search for faults is not as it should be. */
class HarnessTest {
    private static final Function<String, byte[]> SAMPLE = LawEntry.resources("/gregtech/kernel/law/fixture/");
    private static final Law SAMPLE_LAW = SampleBinding.class.getAnnotation(Law.class);
    private static final String HALF_DATA = "in_number:i,out_half:i\n4,2\n-6,-3\n";

    @Test
    void aGoodBindingPasses() {
        LawSuite suite = new LawSuite(SAMPLE, List.of(SampleBinding.class));
        assertEquals(Map.of(), failures(suite));

        LawEntry entry = LawEntry.readIndex(SAMPLE).getFirst();
        int faults = Mutations.of(SAMPLE_LAW.target(), SAMPLE_LAW.methods()).size();
        assertEquals(
                "law,sha256,rows,target,methods,faults,killed,survivors\n"
                        + "sample," + entry.sha256() + ",22,gregtech.kernel.law.fixture.Sample,"
                        + "add take scale pair split digits," + faults + "," + faults + ",0\n",
                suite.report());
    }

    @Test
    void theReportDoesNotDependOnTheOrderOfTheTests() throws Throwable {
        LawSuite suite = new LawSuite(SAMPLE, List.of(SampleBinding.class));
        for (DynamicTest test : suite.tests().reversed()) test.getExecutable().execute();
        assertContains(suite.report(), "\nsample,");
    }

    @Test
    void everyKindOfFaultIsSeeded() {
        List<String> names = Mutations.of(SAMPLE_LAW.target(), SAMPLE_LAW.methods()).stream()
                .map(Mutant::name)
                .toList();
        List<String> withoutLines = names.stream()
                .map(name -> name.replaceFirst(", line [0-9]+", ""))
                .toList();
        List<String> kinds = List.of(
                "Sample.digits: + becomes -",
                "Sample.pair: - becomes +",
                "Sample.pair: * becomes +",
                "Sample.pair: / becomes %",
                "Sample.digits (lambda): % becomes /",
                "Sample.split: Math.floorDiv becomes /",
                "Sample.split: Math.floorMod becomes %",
                "Sample.add: Math.addExact becomes +",
                "Sample.take: Math.subtractExact becomes -",
                "Sample.add: Math.multiplyExact becomes *",
                "Sample.split: += 1 becomes -=",
                "Sample.split: jump if >= becomes >",
                "Sample.split: jump if >= becomes <",
                "Sample.digits: jump if <= becomes <",
                "Sample.digits: 0 becomes 1",
                "Sample.pair: 1 becomes 0",
                "Sample.digits: -1 becomes 1",
                "Sample.take: call of Sample.set is left out",
                "Sample.split: array store is left out",
                "Sample.set: store to field count is left out",
                "Sample.scale: BigInteger.add becomes subtract",
                "Sample.scale: BigInteger.subtract becomes add",
                "Sample.scale: BigInteger.multiply becomes add",
                "Sample.scale: BigInteger.mod becomes divide",
                "Sample.scale: BigInteger.divide becomes mod",
                "Sample.scale: BigInteger.longValueExact becomes longValue");
        assertEquals(
                List.of(),
                kinds.stream().filter(kind -> !withoutLines.contains(kind)).toList(),
                () -> "Seeded:\n" + String.join("\n", names));
        assertTrue(names.contains("Sample.take, line 19: Math.subtractExact becomes -"));
    }

    @Test
    void aFaultLeavesAValidClass() {
        LawSuite suite = suite("corner", "in_number:i,out_lower:i,out_guarded:i\n5,-32763,2\n", CornerBinding.class);
        assertEquals(Map.of(), failures(suite));

        Law law = CornerBinding.class.getAnnotation(Law.class);
        String names = Mutations.of(law.target(), law.methods()).toString();
        assertContains(names, ": += -32768 becomes -=", ": call of Corner.note is left out");
    }

    @Test
    void aResultThatIsLeftOutFails() {
        Map<String, String> failures = failures(suite("half", HALF_DATA, SilentBinding.class));
        assertContains(failures.get("half: data"), "2 of 2 rows", "column out_half: expected [2], actual no result");
        assertContains(failures.get("half: seeded faults"), "Without a fault");
    }

    @Test
    void anExceptionFails() {
        LawSuite suite = suite("half", HALF_DATA + "7,3\n", HalfBinding.class);
        assertContains(
                failures(suite).get("half: data"),
                "1 of 3 rows",
                "half.csv, line 4, law half, run 2, step 0",
                "expected [out_half=3], actual java.lang.IllegalArgumentException: Odd number 7 at ",
                "inputs [in_number=7]");
        assertFalse(suite.report().contains("\nhalf,"), suite.report());
    }

    @Test
    void aWrongResultInTheLastRowFails() {
        String data = text(SAMPLE.apply("sample.csv"));
        assertTrue(data.endsWith(",13\n"));
        LawSuite suite = suite("sample", data.substring(0, data.length() - 2) + "4\n", SampleBinding.class);
        assertContains(
                failures(suite).get("sample: data"),
                "1 of 22 rows",
                "sample.csv, line 23, law sample, run 3, step 2, column out_digits: expected [14], actual [13]",
                "inputs [in_change=add, in_amount=12, in_factors=1 -1 5, in_parts=11]");
    }

    @Test
    void aSurvivorThatIsNotDeclaredFails() {
        String data = text(SAMPLE.apply("sample.csv"));
        String firstRow = data.substring(0, data.indexOf("\n0,1,") + 1);
        assertContains(
                failures(suite("sample", firstRow, SampleBinding.class)).get("sample: seeded faults"),
                "No fault in method take is found",
                "faults survive, the binding declares 0",
                "\n  Sample.pair, line 32: * becomes +");
    }

    @Test
    void aDeclaredSurvivorThatDoesNotExistFails() {
        Map<String, String> failures = failures(new LawSuite(SAMPLE, List.of(TooManySurvivorsBinding.class)));
        assertEquals(List.of("sample: seeded faults"), List.copyOf(failures.keySet()));
        assertContains(failures.get("sample: seeded faults"), "0 of ", "the binding declares 1");
    }

    @Test
    void aBindingThatNamesNoMethodFails() {
        LawSuite suite = new LawSuite(SAMPLE, List.of(NoMethodBinding.class));
        Map<String, String> failures = failures(suite);
        assertEquals(List.of("sample: seeded faults"), List.copyOf(failures.keySet()));
        assertContains(failures.get("sample: seeded faults"), "names no method of its target");
        assertFalse(suite.report().contains("\nsample,"), suite.report());
    }

    @Test
    void aMethodWithoutAPlaceForAFaultFails() {
        VecFile data = sampleData();
        AssertionError error =
                assertThrows(AssertionError.class, () -> SeededFaults.check(data, SampleBinding.class, List.of()));
        assertContains(error.getMessage(), "Method split has no place for a fault");
        assertThrows(IllegalArgumentException.class, () -> Mutations.of(SAMPLE_LAW.target(), "join"));
    }

    @Test
    void aFaultThatMakesAnInvalidClassFails() {
        ClassFile classFile = ClassFile.of();
        byte[] invalid = classFile.transformClass(
                classFile.parse(MutantLoader.bytes(SAMPLE_LAW.target())),
                ClassTransform.transformingMethodBodies((code, element) -> {
                    if (element instanceof OperatorInstruction operator && operator.opcode() == Opcode.LMUL) {
                        code.imul();
                    } else {
                        code.with(element);
                    }
                }));
        Mutant mutant = new Mutant("pair", "a product of the wrong type", invalid);

        AssertionError error = assertThrows(
                AssertionError.class, () -> SeededFaults.check(sampleData(), SampleBinding.class, List.of(mutant)));
        assertContains(error.getMessage(), "invalid class", mutant.name());
        assertTrue(error.getCause() instanceof VerifyError, () -> "Cause: " + error.getCause());
    }

    @Test
    void aFaultThatNeverEndsIsFound() throws InterruptedException {
        VecFile data = sampleData();
        Mutant endless = Mutations.of(SAMPLE_LAW.target(), "digits").stream()
                .filter(mutant -> mutant.name().endsWith("/ becomes %"))
                .findFirst()
                .orElseThrow();
        Class<? extends LawBinding> changed =
                MutantLoader.load(SAMPLE_LAW.target(), endless.bytes(), SampleBinding.class);

        Duration limit = Duration.ofMillis(200);
        LawRun run = new LawRun("sample", data, changed);
        assertFalse(SeededFaults.ends(run::untilMismatch, limit), "The fault was to make an endless loop");
        assertTrue(SeededFaults.isFound(SAMPLE_LAW, data, SampleBinding.class, endless, limit));
    }

    @Test
    void eachLawNeedsOneBinding() {
        assertContains(failures(new LawSuite(SAMPLE, List.of())).get("sample"), "Law sample has 0 bindings");
        assertContains(
                failures(new LawSuite(SAMPLE, List.of(SampleBinding.class, TooManySurvivorsBinding.class)))
                        .get("sample"),
                "Law sample has 2 bindings",
                SampleBinding.class.getName(),
                TooManySurvivorsBinding.class.getName());
    }

    @Test
    void eachBindingNeedsALaw() {
        Map<String, String> failures = failures(new LawSuite(SAMPLE, List.of(HalfBinding.class, LawBinding.class)));
        assertEquals(List.of("sample", "half", "LawBinding"), List.copyOf(failures.keySet()));
        assertContains(failures.get("half"), HalfBinding.class.getName(), "which the index does not name");
        assertContains(failures.get("LawBinding"), "@Law");
    }

    @Test
    void aFileThatDiffersFromItsIndexFails() {
        byte[] index = SAMPLE.apply(LawEntry.INDEX);
        byte[] data = text(SAMPLE.apply("sample.csv")).replaceFirst("ok", "no").getBytes(StandardCharsets.US_ASCII);
        Function<String, byte[]> changed = file -> file.equals(LawEntry.INDEX) ? index : data;
        assertContains(
                failures(new LawSuite(changed, List.of(SampleBinding.class))).get("sample: data"),
                "sample.csv: the index gives the SHA-256 ",
                "found " + LawEntry.hash(data));

        byte[] rows = text(index).replace(",22,", ",23,").getBytes(StandardCharsets.US_ASCII);
        assertContains(
                failures(new LawSuite(
                                file -> file.equals(LawEntry.INDEX) ? rows : SAMPLE.apply(file),
                                List.of(SampleBinding.class)))
                        .get("sample: data"),
                "sample.csv: the index gives 23 rows, found 22");

        assertContains(
                failures(new LawSuite(file -> file.equals(LawEntry.INDEX) ? index : null, List.of(SampleBinding.class)))
                        .get("sample: data"),
                "sample.csv, the data of law sample, is missing");
    }

    @Test
    void aMalformedIndexFails() {
        String index = text(SAMPLE.apply(LawEntry.INDEX));
        String header = index.lines().findFirst().orElseThrow() + "\n";
        String line = index.substring(header.length());
        assertAll(
                () -> assertIndexFails(null, "index.csv", "is missing"),
                () -> assertIndexFails("", "index.csv is empty"),
                () -> assertIndexFails(header, "index.csv names no law"),
                () -> assertIndexFails(line, "index.csv, line 1", "expected law,format,file"),
                () -> assertIndexFails(index.replace("vec/1", "vec/2"), "line 2, column format", "found [vec/2]"),
                () -> assertIndexFails(index.replace("sample.csv", "../sample.csv"), "line 2, column file"),
                () -> assertIndexFails(index.replace(",22,", ",022,"), "line 2, column rows", "found [022]"),
                () -> assertIndexFails(index.replaceFirst("[0-9a-f]{64}", "0"), "line 2, column sha256"),
                () -> assertIndexFails(index + line, "line 3, column law", "each law once, sorted by name"),
                () -> assertIndexFails(index + "\n", "line 3 is blank"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "+1,,,a,0,0",
                "01,,,a,0,0",
                "-0,,,a,0,0",
                "1.0,,,a,0,0",
                " 1,,,a,0,0",
                ",,,a,0,0",
                "1,x,,a,0,0",
                "1,,1  2,a,0,0",
                "1,,1 ,a,0,0",
                "1,,1;2,a,0,0",
                "1,,,,0,0",
                "1,,,A,0,0",
                "1,,,\"a\",0,0",
                "1,,,a,,0",
                "1,,,a,0",
                "1,,,a,0,0,0",
                "1,,,a,0,0\r",
                "1,,,\u00e4,0,0",
                "",
            })
    void aMalformedCellFails(String row) {
        String header = "in_number:i,in_maybe:i?,in_list:i*,in_word:e,out_first:i,out_last:i\n";
        parse(header + "1,,,a,0,0\n-20,-3,4 -5 0,a-1,0,0\n"); // the same columns with good cells
        assertParseFails(header + "1,,,a,0,0\n" + row + "\n");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "in_a:i,out_b:i\n1,1", // no line end at the end
                "in_a:i\n1\n",
                "out_b:i\n1\n",
                "out_b:i,in_a:i\n1,1\n",
                "in_a:i,in_a:i,out_b:i\n1,1,1\n",
                "in_a:j,out_b:i\n1,1\n",
                "in_A:i,out_b:i\n1,1\n",
                "a:i,out_b:i\n1,1\n",
                "in_a,out_b\n1,1\n",
                "run:i,in_a:i,out_b:i\n0,1,1\n",
                "step:i,run:i,in_a:i,out_b:i\n0,0,1,1\n",
                "run:i,step:i,in_a:i,out_b:i\n1,0,1,1\n",
                "run:i,step:i,in_a:i,out_b:i\n0,1,1,1\n",
                "run:i,step:i,in_a:i,out_b:i\n0,0,1,1\n0,2,1,1\n",
                "run:i,step:i,in_a:i,out_b:i\n0,0,1,1\n2,0,1,1\n",
                "run:i,step:i,in_a:i,out_b:i\n0,0,1,1\n1,1,1,1\n",
                "run:i,step:i,in_a:i,out_b:i\n0,0,1,1\n1,0,1,1\n0,1,1,1\n",
            })
    void aMalformedFileFails(String text) {
        parse("run:i,step:i,in_a:i,out_b:i\n0,0,1,1\n0,1,1,1\n1,0,1,1\n"); // as it should be
        assertParseFails(text);
    }

    @Test
    void aMalformedCellIsNamed() {
        String header = "run:i,step:i,in_a:i,out_b:i*\n0,0,1,1\n";
        assertAll(
                () -> assertParseFails(header + "0,1,01,1\n", "line 3, column in_a: expected type i, found [01]"),
                () -> assertParseFails(header + "0,1,1,1  1\n", "line 3, column out_b", "type i*, found [1  1]"),
                () -> assertParseFails(header + "0,2,1,1\n", "line 3, column step: expected 1", "found [2]"),
                () -> assertParseFails(header + "2,0,1,1\n", "line 3, column run: expected 1", "found [2]"),
                () -> assertParseFails(header + "0,1,1\n", "line 3 has 3 cells, the header has 4"),
                () -> assertParseFails("in_a:j,out_b:i\n1,1\n", "line 1, column in_a:j"));
    }

    @Test
    void aBindingThatDoesNotFitItsColumnsFails() {
        VecFile data =
                parse("in_number:i,in_list:i*,out_number:i,out_maybe:i?,out_word:e\n9223372036854775808,,0,,a\n");
        Inputs in = new Inputs(data.inputs(), data.rows().getFirst().inputs());
        Outputs out = new Outputs(data.outputs());
        out.put("number", BigInteger.TWO.pow(70));
        out.none("maybe");
        assertAll(
                () -> assertBindingFails(() -> in.word("maybe"), "in_maybe that is not in the data"),
                () -> assertBindingFails(() -> in.numbers("number"), "wrong type for column in_number"),
                () -> assertBindingFails(() -> in.optionalNumber("number"), "wrong type for column in_number"),
                () -> assertBindingFails(() -> in.number("number"), "in_number as a long", "9223372036854775808"),
                () -> assertBindingFails(() -> out.put("list", 1), "out_list that is not in the data"),
                () -> assertBindingFails(() -> out.put("word", 1), "wrong type for column out_word"),
                () -> assertBindingFails(() -> out.put("word", "A b"), "'A b', which is not a word"),
                () -> assertBindingFails(() -> out.put("word", (String) null), "null for out_word"),
                () -> assertBindingFails(() -> out.none("number"), "wrong type for column out_number"),
                () -> assertBindingFails(() -> out.put("number", 1), "out_number twice"),
                () -> assertBindingFails(() -> out.put("maybe", 1), "out_maybe twice"));
    }

    /** The tests of a suite that fail, with their messages. */
    private static Map<String, String> failures(LawSuite suite) {
        Map<String, String> failures = new LinkedHashMap<>();
        for (DynamicTest test : suite.tests()) {
            try {
                test.getExecutable().execute();
            } catch (Throwable failure) {
                failures.put(test.getDisplayName(), failure.getMessage());
            }
        }
        return failures;
    }

    /** A suite of one law with an index that fits the data. */
    private static LawSuite suite(String law, String data, Class<? extends LawBinding> binding) {
        byte[] bytes = data.getBytes(StandardCharsets.US_ASCII);
        String index = "law,format,file,rows,sha256,statement\n%s,vec/1,%s.csv,%d,%s,%s\n"
                .formatted(law, law, data.lines().count() - 1, LawEntry.hash(bytes), "0".repeat(64));
        return new LawSuite(
                file -> file.equals(LawEntry.INDEX) ? index.getBytes(StandardCharsets.US_ASCII) : bytes,
                List.of(binding));
    }

    private static VecFile sampleData() {
        return LawEntry.readIndex(SAMPLE).getFirst().load(SAMPLE);
    }

    private static VecFile parse(String text) {
        return VecFile.parse("test.csv", text.getBytes(StandardCharsets.UTF_8));
    }

    private static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.US_ASCII);
    }

    private static void assertParseFails(String text, String... parts) {
        String message =
                assertThrows(IllegalArgumentException.class, () -> parse(text)).getMessage();
        assertContains(message, "test.csv");
        assertContains(message, parts);
    }

    private static void assertIndexFails(String index, String... parts) {
        byte[] bytes = index == null ? null : index.getBytes(StandardCharsets.US_ASCII);
        LawSuite suite = new LawSuite(_ -> bytes, List.of(SampleBinding.class));
        assertContains(
                assertThrows(IllegalArgumentException.class, suite::tests).getMessage(), parts);
    }

    private static void assertBindingFails(Executable call, String... parts) {
        assertContains(assertThrows(BindingError.class, call).getMessage(), parts);
    }

    private static void assertContains(String message, String... parts) {
        for (String part : parts) {
            assertTrue(message != null && message.contains(part), () -> "[" + part + "] is not in: " + message);
        }
    }
}
