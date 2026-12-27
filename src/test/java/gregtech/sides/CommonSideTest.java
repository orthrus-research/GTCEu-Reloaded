package gregtech.sides;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Stream;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.MultiANewArrayInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;

/**
 * A dedicated server must not load CodeChickenLib for GregTech (R-343). No class outside the client packages, and not
 * itself client-only, may extend or implement a CodeChickenLib type, nor keep a field or a method that names one or
 * whose code touches one, where the server does not strip it. This test cannot see client classes that common code
 * reaches, nor what reflection loads; the server drivers of the game tests log what loads each class and cover those.
 */
class CommonSideTest {

    private static final String CCL = "codechicken/";
    private static final String SIDE_ONLY = Type.getDescriptor(SideOnly.class);

    @Test
    void noCommonClassKeepsOrBuildsCodeChickenLibTypesOnAServer() throws IOException, URISyntaxException {
        Path classes = Path.of(gregtech.api.GTValues.class
                .getProtectionDomain()
                .getCodeSource()
                .getLocation()
                .toURI());
        List<ClassNode> nodes = new ArrayList<>();
        try (Stream<Path> files = Files.walk(classes)) {
            for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".class"))::iterator) {
                try (InputStream in = Files.newInputStream(file)) {
                    ClassNode node = new ClassNode();
                    new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                    nodes.add(node);
                }
            }
        }
        SortedSet<String> clientOnly = new TreeSet<>();
        for (ClassNode node : nodes) {
            if (isClientOnly(node.visibleAnnotations) || isClientOnly(node.invisibleAnnotations)) {
                clientOnly.add(node.name);
            }
        }
        SortedSet<String> found = new TreeSet<>();
        for (ClassNode node : nodes) {
            if (!node.name.startsWith("gregtech/") || node.name.startsWith("gregtech/client/")) continue;
            if (isWithinClientOnly(node.name, clientOnly)) continue;
            if (node.superName != null && node.superName.startsWith(CCL)) {
                found.add(node.name + " extends " + node.superName);
            }
            for (String face : node.interfaces) {
                if (face.startsWith(CCL)) found.add(node.name + " implements " + face);
            }
            for (FieldNode field : node.fields) {
                if (field.desc.contains("L" + CCL)
                        && !isClientOnly(field.visibleAnnotations)
                        && !isClientOnly(field.invisibleAnnotations)) {
                    found.add(node.name + " field " + field.name + " " + field.desc);
                }
            }
            Set<String> strippedLambdas = new HashSet<>();
            for (MethodNode method : node.methods) {
                if (isClientOnly(method.visibleAnnotations) || isClientOnly(method.invisibleAnnotations)) {
                    strippedLambdas.add("lambda$" + method.name + "$");
                }
            }
            for (MethodNode method : node.methods) {
                // the server strips a lambda with the client-only method it is written in
                if ((method.access & Opcodes.ACC_SYNTHETIC) != 0
                        && strippedLambdas.stream().anyMatch(method.name::startsWith)) {
                    continue;
                }
                // the server verifies and reflects on every method it keeps; a lambda goes with the method it is in
                if (method.desc.contains("L" + CCL)
                        && (method.access & Opcodes.ACC_SYNTHETIC) == 0
                        && !isClientOnly(method.visibleAnnotations)
                        && !isClientOnly(method.invisibleAnnotations)) {
                    found.add(node.name + " method " + method.name + method.desc);
                }
                if (isClientOnly(method.visibleAnnotations) || isClientOnly(method.invisibleAnnotations)) continue;
                String verb = method.name.equals("<clinit>") ? " initialises " : " " + method.name + " reaches ";
                for (var insn : method.instructions) {
                    String reached = reached(insn);
                    if (reached != null && reached.contains(CCL)) found.add(node.name + verb + reached);
                }
            }
        }
        assertEquals(
                "", String.join("\n", found), "common classes that keep or build CodeChickenLib types on a server");
    }

    private static boolean isWithinClientOnly(String name, SortedSet<String> clientOnly) {
        for (String outer = name; ; ) {
            if (clientOnly.contains(outer)) return true;
            int dollar = outer.lastIndexOf('$');
            if (dollar < 0) return false;
            outer = outer.substring(0, dollar);
        }
    }

    private static boolean isClientOnly(List<AnnotationNode> annotations) {
        if (annotations == null) return false;
        for (AnnotationNode annotation : annotations) {
            if (!annotation.desc.equals(SIDE_ONLY) || annotation.values == null) continue;
            for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
                if (annotation.values.get(i + 1) instanceof String[] value && value[1].equals("CLIENT")) return true;
            }
        }
        return false;
    }

    private static String reached(Object insn) {
        if (insn instanceof MethodInsnNode m) return m.owner + "." + m.name + m.desc;
        if (insn instanceof FieldInsnNode f) return f.owner + "." + f.name + " " + f.desc;
        if (insn instanceof TypeInsnNode t) return t.desc;
        if (insn instanceof MultiANewArrayInsnNode a) return a.desc;
        if (insn instanceof LdcInsnNode l && l.cst instanceof Type type) return type.getDescriptor();
        if (insn instanceof InvokeDynamicInsnNode d) return d.desc + " " + d.bsm + " " + Arrays.toString(d.bsmArgs);
        return null;
    }
}
