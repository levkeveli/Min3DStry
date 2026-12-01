package mindustry.logic;

import java.util.ArrayList;
import java.util.List;

import arc.struct.Seq;
import mindustry.logic.LStatements.InvalidStatement;

/** Reuses the stock tokenizer, distinguishing deliberate noops from invalid imported instructions. */
public final class UpstreamHandheldLogicParser extends LParser {
    private UpstreamHandheldLogicParser(String text, boolean privileged) {
        super(text, privileged);
    }

    public static Seq<LStatement> readStrict(String text, boolean privileged) {
        var parser = new UpstreamHandheldLogicParser(text, privileged);
        var result = parser.parse();
        while (parser.pos < parser.chars.length) {
            char c = parser.chars[parser.pos++];
            if (c == '#') parser.comment();
            else if (c != ';' && !Character.isWhitespace(c)) parser.error("Too many instructions.");
        }
        return result;
    }

    @Override
    void statement() {
        int start = pos, size = statements.size;
        while (start < chars.length && (chars[start] == ' ' || chars[start] == '\t')) start++;
        super.statement();
        if (statements.size == size) return;
        if (statements.peek() == null || (statements.peek() instanceof InvalidStatement && !explicitNoop(start))) {
            error("Invalid instruction at index " + size + ".");
        }
    }

    private boolean explicitNoop(int start) {
        if (start + 4 > chars.length || !new String(chars, start, 4).equals("noop")) return false;
        if (start + 4 == chars.length) return true;
        char next = chars[start + 4];
        return next == ';' || next == '#' || Character.isWhitespace(next);
    }

    public static List<String> tokens(String canonicalStatement) {
        var parser = new UpstreamHandheldLogicParser(canonicalStatement, true);
        List<String> tokens = new ArrayList<>();
        while (parser.pos < parser.chars.length) {
            char c = parser.chars[parser.pos];
            if (c == '\n' || c == ';' || c == '#') break;
            if (c == ' ' || c == '\t') {
                parser.pos++;
            } else {
                tokens.add(c == '"' ? parser.string() : parser.token());
            }
        }
        return tokens;
    }
}
