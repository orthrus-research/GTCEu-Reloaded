package gregtech.client.renderer.look;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

/**
 * Strict JSON as a multimesh file must be written. Gson takes much of what is refused here, and keeps the last of a key
 * that stands twice. An object comes as a {@link Map} without its {@code notes}, a list as a {@link List}, a text as a
 * {@link String}, a whole number as a {@link Long} ({@link Long#MIN_VALUE} or {@link Long#MAX_VALUE} for one too long
 * to hold), a number with a point, an exponent or a minus before zero as {@link #NOT_WHOLE}, and {@code true},
 * {@code false} and {@code null} as a {@link Boolean} or {@link #NULL}.
 *
 * <p>It does not call itself, and refuses a text over {@link #MAX_BYTES} bytes or objects and lists that stand more
 * than 32 deep, in {@code notes} too.
 */
@SideOnly(Side.CLIENT)
final class MultimeshJson {

    static final Object NOT_WHOLE = new Object();

    static final Object NULL = new Object();

    private static final String NOTES = "notes";

    static final int MAX_BYTES = 4 * 1024 * 1024;

    /** Objects and lists inside one another, the outermost being one. */
    private static final int MAX_NESTING = 32;

    /** An object or list still open. */
    private static final class Open {

        private final @Nullable Map<String, Object> object;
        private final @Nullable List<Object> list;
        private final @Nullable Set<String> keys;

        /** Whether what it holds is inside notes: checked and not kept. */
        private final boolean skipped;

        private String key = "";

        private Open(boolean isObject, boolean skipped) {
            this.skipped = skipped;
            this.object = isObject && !skipped ? new LinkedHashMap<>() : null;
            this.list = !isObject && !skipped ? new ArrayList<>() : null;
            this.keys = isObject ? new HashSet<>() : null;
        }

        private @Nullable Object value() {
            return keys != null ? object : list;
        }

        private void add(@Nullable Object value) {
            if (skipped) return;
            if (object != null) {
                if (!NOTES.equals(key)) object.put(key, value);
            } else {
                list.add(value);
            }
        }
    }

    private final String text;
    private int at;

    private MultimeshJson(String text) {
        this.text = text;
    }

    static Object parse(byte[] bytes) {
        if (bytes.length > MAX_BYTES) {
            throw new MultimeshRefusal("budget", "file", "is over " + MAX_BYTES + " bytes");
        }
        try {
            return new MultimeshJson(StandardCharsets.UTF_8
                            .newDecoder()
                            .decode(ByteBuffer.wrap(bytes))
                            .toString())
                    .document();
        } catch (CharacterCodingException e) {
            throw new MultimeshRefusal("json", "file", "is not UTF-8");
        }
    }

    private Object document() {
        Deque<Open> open = new ArrayDeque<>();
        while (true) {
            space();
            Object value;
            char first = peek();
            if (first == '{' || first == '[') {
                at++;
                if (open.size() == MAX_NESTING) throw bad("objects and lists stand too deep");
                Open parent = open.peek();
                boolean skipped = parent != null && (parent.skipped || parent.keys != null && NOTES.equals(parent.key));
                Open child = new Open(first == '{', skipped);
                space();
                if (peek() == (first == '{' ? '}' : ']')) {
                    at++;
                    value = child.value();
                } else {
                    open.push(child);
                    if (first == '{') key(child);
                    continue;
                }
            } else {
                value = scalar(first);
            }
            // hand the value to what holds it, and close all that ends with it
            while (true) {
                Open holder = open.peek();
                space();
                if (holder == null) {
                    if (at < text.length()) throw bad("there is more after the value");
                    return value;
                }
                holder.add(value);
                char next = next();
                if (next == ',') {
                    if (holder.keys != null) key(holder);
                    break;
                }
                if (next != (holder.keys != null ? '}' : ']')) throw bad("expected a comma or an end");
                open.pop();
                value = holder.value();
            }
        }
    }

    private void key(Open holder) {
        space();
        if (next() != '"') throw bad("expected a key");
        holder.key = string();
        if (!holder.keys.add(holder.key)) throw bad("the key " + holder.key + " stands twice in one object");
        space();
        if (next() != ':') throw bad("expected a colon");
    }

    private Object scalar(char first) {
        if (first == '"') {
            at++;
            return string();
        }
        if (first == '-' || first >= '0' && first <= '9') return number();
        if (literal("true")) return Boolean.TRUE;
        if (literal("false")) return Boolean.FALSE;
        if (literal("null")) return NULL;
        throw bad("expected a value");
    }

    private boolean literal(String word) {
        if (!text.startsWith(word, at)) return false;
        at += word.length();
        return true;
    }

    private Object number() {
        int start = at;
        boolean negative = take('-');
        boolean zero = peek() == '0';
        if (zero) at++;
        else digits();
        boolean whole = !(negative && zero);
        if (take('.')) {
            digits();
            whole = false;
        }
        if (take('e') || take('E')) {
            if (!take('+')) take('-');
            digits();
            whole = false;
        }
        if (!whole) return NOT_WHOLE;
        // longer than 18 digits is out of every range, and need not be held
        if (at - start > 18) return negative ? Long.MIN_VALUE : Long.MAX_VALUE;
        return Long.parseLong(text, start, at, 10);
    }

    private void digits() {
        int start = at;
        while (at < text.length() && text.charAt(at) >= '0' && text.charAt(at) <= '9') at++;
        if (at == start) throw bad("expected a digit");
    }

    /** Reads the rest of a text whose opening quote is taken. */
    private String string() {
        StringBuilder read = new StringBuilder();
        while (true) {
            char c = next();
            if (c == '"') break;
            if (c < 0x20) throw bad("a control character in a text");
            read.append(c == '\\' ? escape() : c);
        }
        for (int i = 0; i < read.length(); i++) {
            char c = read.charAt(i);
            if (Character.isHighSurrogate(c) && i + 1 < read.length() && Character.isLowSurrogate(read.charAt(i + 1))) {
                i++;
            } else if (Character.isSurrogate(c)) {
                throw bad("a text holds half a surrogate pair");
            }
        }
        return read.toString();
    }

    private char escape() {
        char c = next();
        return switch (c) {
            case '"', '\\', '/' -> c;
            case 'b' -> '\b';
            case 'f' -> '\f';
            case 'n' -> '\n';
            case 'r' -> '\r';
            case 't' -> '\t';
            case 'u' -> hex();
            default -> throw bad("an unknown escape");
        };
    }

    private char hex() {
        int code = 0;
        for (int i = 0; i < 4; i++) {
            char c = next();
            // Character.digit also takes the digits of other scripts
            int digit = c < 128 ? Character.digit(c, 16) : -1;
            if (digit < 0) throw bad("a bad escape");
            code = code * 16 + digit;
        }
        return (char) code;
    }

    private void space() {
        while (at < text.length() && " \t\r\n".indexOf(text.charAt(at)) >= 0) at++;
    }

    private char peek() {
        if (at >= text.length()) throw bad("the text ends too soon");
        return text.charAt(at);
    }

    private char next() {
        char c = peek();
        at++;
        return c;
    }

    private boolean take(char c) {
        if (at >= text.length() || text.charAt(at) != c) return false;
        at++;
        return true;
    }

    private MultimeshRefusal bad(String problem) {
        return new MultimeshRefusal("json", "character " + at, problem);
    }
}
