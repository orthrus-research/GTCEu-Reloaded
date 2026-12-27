package gregtech.kernel.law;

import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.Opcode;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.ArrayStoreInstruction;
import java.lang.classfile.instruction.BranchInstruction;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.IncrementInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.OperatorInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A mistake that one instruction can take: what changes, and the code that stands in for the instruction. That code
 * leaves the stack as the instruction would.
 */
record Fault(String change, Consumer<CodeBuilder> code) {
    private static final ClassDesc MATH = ClassDesc.of(Math.class.getName());
    private static final ClassDesc BIG_INTEGER = ClassDesc.of(BigInteger.class.getName());

    // The names of the opcodes are put together from these, for example L and ADD.
    private static final Pattern OPERATOR = Pattern.compile("([IL])(ADD|SUB|MUL|DIV|REM)");
    private static final Pattern JUMP = Pattern.compile("(IF|IF_ICMP|IF_ACMP)(EQ|NE|LT|LE|GT|GE|NULL|NONNULL)");
    private static final Map<String, String> SYMBOLS = Map.ofEntries(
            Map.entry("ADD", "+"),
            Map.entry("SUB", "-"),
            Map.entry("MUL", "*"),
            Map.entry("DIV", "/"),
            Map.entry("REM", "%"),
            Map.entry("EQ", "=="),
            Map.entry("NE", "!="),
            Map.entry("LT", "<"),
            Map.entry("LE", "<="),
            Map.entry("GT", ">"),
            Map.entry("GE", ">="),
            Map.entry("NULL", "== null"),
            Map.entry("NONNULL", "!= null"));
    private static final Map<String, String> OTHER_OPERATOR =
            Map.of("ADD", "SUB", "SUB", "ADD", "MUL", "ADD", "DIV", "REM", "REM", "DIV");
    private static final Map<String, String> MOVED_BY_ONE = Map.of("LT", "LE", "LE", "LT", "GT", "GE", "GE", "GT");
    private static final Map<String, String> NEGATED = Map.of(
            "EQ", "NE", "NE", "EQ", "LT", "GE", "GE", "LT", "GT", "LE", "LE", "GT", "NULL", "NONNULL", "NONNULL",
            "NULL");

    private static final Map<String, String> PLAIN_OPERATOR = Map.of(
            "floorDiv", "DIV",
            "floorMod", "REM",
            "addExact", "ADD",
            "subtractExact", "SUB",
            "multiplyExact", "MUL");
    private static final Map<String, String> OTHER_METHOD = Map.of(
            "add", "subtract",
            "subtract", "add",
            "multiply", "add",
            "divide", "mod",
            "mod", "divide",
            "longValueExact", "longValue");
    private static final Map<Integer, Integer> OTHER_CONSTANT = Map.of(0, 1, 1, 0, -1, 1);

    /** The faults that an element of a method's code can take. */
    static List<Fault> at(CodeElement element) {
        return switch (element) {
            case OperatorInstruction operator -> operator(operator.opcode());
            case IncrementInstruction step ->
                List.of(new Fault(
                        "+= " + step.constant() + " becomes -=",
                        // iinc can add -32768 but not 32768
                        code -> code.iload(step.slot())
                                .loadConstant(step.constant())
                                .isub()
                                .istore(step.slot())));
            case ConstantInstruction constant -> constant(constant.constantValue());
            case BranchInstruction jump -> jump(jump);
            case InvokeInstruction call -> call(call);
            case ArrayStoreInstruction store ->
                List.of(new Fault("array store is left out", code -> {
                    pop(code, store.typeKind());
                    code.pop2(); // the array and the index
                }));
            case FieldInstruction field
            when field.opcode() == Opcode.PUTFIELD || field.opcode() == Opcode.PUTSTATIC ->
                List.of(new Fault("store to field " + field.name() + " is left out", code -> {
                    pop(code, TypeKind.from(field.typeSymbol()));
                    if (field.opcode() == Opcode.PUTFIELD) code.pop();
                }));
            default -> List.of();
        };
    }

    private static List<Fault> operator(Opcode opcode) {
        Matcher name = OPERATOR.matcher(opcode.name());
        if (!name.matches()) return List.of();
        String other = OTHER_OPERATOR.get(name.group(2));
        return List.of(new Fault(
                becomes(name.group(2), other),
                code -> code.with(OperatorInstruction.of(Opcode.valueOf(name.group(1) + other)))));
    }

    private static List<Fault> constant(ConstantDesc value) {
        boolean isLong = value instanceof Long;
        if (!isLong && !(value instanceof Integer)) return List.of();
        long number = ((Number) value).longValue();
        Integer other = number == (int) number ? OTHER_CONSTANT.get((int) number) : null;
        if (other == null) return List.of();
        return List.of(new Fault(number + " becomes " + other, code -> {
            if (isLong) {
                code.loadConstant(other.longValue());
            } else {
                code.loadConstant(other.intValue());
            }
        }));
    }

    private static List<Fault> jump(BranchInstruction jump) {
        Matcher name = JUMP.matcher(jump.opcode().name());
        if (!name.matches()) return List.of();
        String condition = name.group(2);
        List<String> others = new ArrayList<>(List.of(NEGATED.get(condition)));
        if (MOVED_BY_ONE.containsKey(condition)) others.add(MOVED_BY_ONE.get(condition));
        return others.stream()
                .map(other -> new Fault(
                        "jump if " + becomes(condition, other),
                        code -> code.branch(Opcode.valueOf(name.group(1) + other), jump.target())))
                .toList();
    }

    private static List<Fault> call(InvokeInstruction call) {
        ClassDesc owner = call.owner().asSymbol();
        String name = call.name().stringValue();
        MethodTypeDesc type = call.typeSymbol();
        String method = owner.displayName() + "." + name;

        if (owner.equals(MATH) && PLAIN_OPERATOR.containsKey(name)) {
            String operator = PLAIN_OPERATOR.get(name);
            return List.of(
                    new Fault(method + " becomes " + SYMBOLS.get(operator), code -> plain(code, operator, type)));
        }
        if (owner.equals(BIG_INTEGER) && OTHER_METHOD.containsKey(name)) {
            String other = OTHER_METHOD.get(name);
            return List.of(new Fault(method + " becomes " + other, code -> code.invokevirtual(owner, other, type)));
        }
        if (type.returnType().equals(ConstantDescs.CD_void) && !name.equals(ConstantDescs.INIT_NAME)) {
            return List.of(new Fault("call of " + method + " is left out", code -> {
                type.parameterList().reversed().forEach(parameter -> pop(code, TypeKind.from(parameter)));
                if (call.opcode() != Opcode.INVOKESTATIC) code.pop();
                code.nop(); // a try block must hold an instruction
            }));
        }
        return List.of();
    }

    /** The operator that a method of Math stands for. Some of these methods take a long and an int. */
    private static void plain(CodeBuilder code, String operator, MethodTypeDesc type) {
        boolean isLong = type.parameterType(0).equals(ConstantDescs.CD_long);
        if (isLong && type.parameterType(1).equals(ConstantDescs.CD_int)) code.i2l();
        code.with(OperatorInstruction.of(Opcode.valueOf((isLong ? "L" : "I") + operator)));
        if (isLong && type.returnType().equals(ConstantDescs.CD_int)) code.l2i();
    }

    private static String becomes(String symbol, String other) {
        return SYMBOLS.get(symbol) + " becomes " + SYMBOLS.get(other);
    }

    private static void pop(CodeBuilder code, TypeKind type) {
        if (type.slotSize() == 2) {
            code.pop2();
        } else {
            code.pop();
        }
    }
}
