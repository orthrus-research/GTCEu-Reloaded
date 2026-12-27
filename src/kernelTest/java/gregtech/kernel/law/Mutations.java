package gregtech.kernel.law;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassHierarchyResolver;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LineNumber;
import java.lang.constant.ConstantDescs;
import java.lang.constant.DirectMethodHandleDesc;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Makes the changed copies of a class. A fault goes into each place that can take one in the named methods, in the
 * methods of the same class that these call, and in their lambdas.
 */
final class Mutations {
    // The compiler names the method that holds the code of a lambda after the method around it.
    private static final Pattern LAMBDA = Pattern.compile("lambda\\$(.+)\\$[0-9]+");

    private final ClassFile classFile;
    private final ClassModel target;

    private Mutations(Class<?> target) {
        ClassHierarchyResolver resolver = ClassHierarchyResolver.ofResourceParsing(target.getClassLoader())
                .orElse(ClassHierarchyResolver.defaultResolver());
        this.classFile = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(resolver));
        this.target = classFile.parse(MutantLoader.bytes(target));
    }

    static List<Mutant> of(Class<?> target, String... methods) {
        Mutations mutations = new Mutations(target);
        List<Mutant> mutants = new ArrayList<>();
        Map<String, Integer> names = new HashMap<>();
        for (MethodModel method : mutations.reachable(List.of(methods))) {
            int position = 0;
            int line = 0;
            for (CodeElement element : method.code().orElseThrow()) {
                if (element instanceof LineNumber number) line = number.line();
                for (Fault fault : Fault.at(element)) {
                    String name =
                            target.getSimpleName() + "." + describe(method) + ", line " + line + ": " + fault.change();
                    int count = names.merge(name, 1, Integer::sum);
                    mutants.add(new Mutant(
                            sourceMethod(method),
                            count == 1 ? name : name + " (place " + count + ")",
                            mutations.change(method, position, fault)));
                }
                position++;
            }
        }
        return mutants;
    }

    /** The names and types of the methods that {@link #of} seeds faults in. */
    static Set<String> covered(Class<?> target, String... methods) {
        return new Mutations(target)
                .reachable(List.of(methods)).stream()
                        .map(method -> method.methodName().stringValue()
                                + method.methodType().stringValue())
                        .collect(Collectors.toSet());
    }

    private Collection<MethodModel> reachable(List<String> names) {
        Map<String, MethodModel> bodies = new LinkedHashMap<>();
        for (MethodModel method : target.methods()) {
            if (method.code().isPresent()) bodies.put(key(method), method);
        }

        Deque<MethodModel> open = new ArrayDeque<>();
        for (String name : names) {
            List<MethodModel> named = bodies.values().stream()
                    .filter(method -> method.methodName().equalsString(name))
                    .toList();
            if (named.isEmpty()) {
                throw new IllegalArgumentException(
                        target.thisClass().asInternalName() + " has no method " + name + " with a body");
            }
            open.addAll(named);
        }

        Map<String, MethodModel> reached = new LinkedHashMap<>();
        while (!open.isEmpty()) {
            MethodModel method = open.remove();
            if (reached.putIfAbsent(key(method), method) != null) continue;
            method.code()
                    .orElseThrow()
                    .elementStream()
                    .flatMap(Mutations::called)
                    .filter(bodies::containsKey)
                    .forEach(call -> open.add(bodies.get(call)));
        }
        return reached.values();
    }

    /** The methods that an instruction names, in the form of {@link #key}. */
    private static Stream<String> called(CodeElement element) {
        return switch (element) {
            case InvokeInstruction call ->
                Stream.of(key(
                        call.owner().asSymbol().descriptorString(),
                        call.name().stringValue(),
                        call.type().stringValue()));
            case InvokeDynamicInstruction call ->
                call.bootstrapArgs().stream()
                        .filter(DirectMethodHandleDesc.class::isInstance)
                        .map(DirectMethodHandleDesc.class::cast)
                        .map(handle ->
                                key(handle.owner().descriptorString(), handle.methodName(), handle.lookupDescriptor()));
            default -> Stream.empty();
        };
    }

    private String key(MethodModel method) {
        return key(
                target.thisClass().asSymbol().descriptorString(),
                method.methodName().stringValue(),
                method.methodType().stringValue());
    }

    private static String key(String owner, String name, String type) {
        return owner + name + type;
    }

    private byte[] change(MethodModel method, int position, Fault fault) {
        // The class file API may build a method more than once, so each time starts to count anew.
        CodeTransform change = CodeTransform.ofStateful(() -> {
            AtomicInteger next = new AtomicInteger();
            return (code, element) -> {
                if (next.getAndIncrement() == position) {
                    fault.code().accept(code);
                } else {
                    code.with(element);
                }
            };
        });
        return classFile.transformClass(
                target,
                ClassTransform.transformingMethodBodies(other -> key(other).equals(key(method)), change));
    }

    private static String sourceMethod(MethodModel method) {
        Matcher lambda = LAMBDA.matcher(method.methodName().stringValue());
        if (!lambda.matches()) return method.methodName().stringValue();
        return switch (lambda.group(1)) {
            case "new" -> ConstantDescs.INIT_NAME;
            case "static" -> ConstantDescs.CLASS_INIT_NAME;
            default -> lambda.group(1);
        };
    }

    private static String describe(MethodModel method) {
        String source = sourceMethod(method);
        return method.methodName().equalsString(source) ? source : source + " (lambda)";
    }
}
