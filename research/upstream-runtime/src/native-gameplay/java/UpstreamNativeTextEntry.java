import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/** Bottom-screen text entry. A form receives the new value only on Done. */
final class UpstreamNativeTextEntry {
    @FunctionalInterface
    interface Editor {
        void request(String title, String initial, int limit, boolean multiline, Consumer<String> callback);
    }

    static Editor immediate(BiFunction<String, Integer, String> edit) {
        return (title, value, limit, multiline, callback) -> {
            String result = edit.apply(value, limit);
            if (result != null) callback.accept(result);
        };
    }

    void request(String title, String value, int limit, boolean multiline, Consumer<String> callback) {
        show(title, value, limit, multiline, false, callback);
    }

    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private static final int l = 1 << 9, r = 1 << 8, x = 1 << 10, y = 1 << 11;
    private static final int columns = 10, keyRows = 4;
    private static final String letters = "1234567890qwertyuiopasdfghjkl-zxcvbnm.,/";
    private static final String symbols = "!@#$%^&*()[]{}<>+=_:;?\"'~\u0060|\\-.,/";

    private final StringBuilder text = new StringBuilder();
    private Consumer<String> complete;
    private String title = "";
    private int limit, caret, row, col;
    private boolean shifted, symbolPage, multiline, masked;

    boolean open() {
        return complete != null;
    }

    void show(String title, String original, int limit, boolean multiline, boolean masked, Consumer<String> recipient) {
        if (open()) throw new IllegalStateException("Text entry already open");
        this.title = title;
        this.limit = limit;
        this.multiline = multiline;
        this.masked = masked;
        text.setLength(0);
        text.append(original);
        caret = text.length();
        shifted = false;
        symbolPage = false;
        row = keyRows;
        col = 6;
        complete = recipient;
        System.out.println("UPSTREAM_NATIVE_KEYBOARD_VISIBILITY open=true");
    }

    void dismiss() {
        if (open()) System.out.println("UPSTREAM_NATIVE_KEYBOARD_VISIBILITY open=false");
        complete = null;
        text.setLength(0);
    }

    private void done() {
        if (!fits()) return;
        String value = text.toString();
        var callback = complete;
        dismiss();
        callback.accept(value);
    }

    void input(int pressed, int touch) {
        if ((pressed & b) != 0) {
            dismiss();
            return;
        }
        if ((pressed & x) != 0) shifted = !shifted;
        if ((pressed & y) != 0) symbolPage = !symbolPage;
        if ((pressed & l) != 0) moveCaret(-1);
        if ((pressed & r) != 0) moveCaret(1);
        if ((pressed & up) != 0) moveRow(-1);
        if ((pressed & down) != 0) moveRow(1);
        if ((pressed & left) != 0) col = adjacentKey(-1);
        if ((pressed & right) != 0) col = adjacentKey(1);

        int sx = touch & 0xffff, sy = touch >>> 16;
        if (touch >= 0 && sx < 320 && sy >= 64 && sy < 240) {
            row = sy >= 208 ? keyRows : (sy - 64) / 36;
            col = row == keyRows ? sx / 40 : sx / 32;
            activate();
        } else if ((pressed & a) != 0) {
            activate();
        }
    }

    private void moveRow(int step) {
        int previous = row;
        row = Math.floorMod(row + step, keyRows + 1);
        if (previous == keyRows) col = col * 40 / 32;
        if (row == keyRows) col = col * 32 / 40;
        if (row != keyRows && key(row, col).isEmpty()) {
            while (col > 0 && key(row, col).isEmpty()) col--;
        }
    }

    private int adjacentKey(int step) {
        int count = row == keyRows ? 8 : columns;
        for (int i = 1; i < count; i++) {
            int next = Math.floorMod(col + i * step, count);
            if (row == keyRows || !key(row, next).isEmpty()) return next;
        }
        return col;
    }

    private void activate() {
        if (row < keyRows) {
            insert(key(row, col));
            return;
        }
        switch (col) {
            case 0 -> shifted = !shifted;
            case 1 -> symbolPage = !symbolPage;
            case 2 -> insert(" ");
            case 3 -> delete();
            case 4 -> moveCaret(-1);
            case 5 -> moveCaret(1);
            case 6 -> done();
            case 7 -> dismiss();
        }
    }

    private void insert(String value) {
        if (text.length() + value.length() > limit) return;
        text.insert(caret, value);
        caret += value.length();
    }

    private void delete() {
        if (caret == 0) return;
        int previous = Character.offsetByCodePoints(text, caret, -1);
        text.delete(previous, caret);
        caret = previous;
    }

    private void moveCaret(int step) {
        if ((step < 0 && caret == 0) || (step > 0 && caret == text.length())) return;
        caret = Character.offsetByCodePoints(text, caret, step);
    }

    private String key(int row, int col) {
        int index = row * columns + col;
        if (multiline && index == 39) return "\n";
        var keySet = symbolPage ? symbols : letters;
        if (index >= keySet.length()) return "";
        String value = keySet.substring(index, index + 1);
        return shifted && !symbolPage ? value.toUpperCase(Locale.ROOT) : value;
    }

    int focus() {
        return row * columns + col;
    }

    boolean fits() {
        return text.length() <= limit;
    }

    List<String> labels() {
        var result = new ArrayList<String>();
        result.add(title);
        result.add(preview());
        for (int row = 0; row < keyRows; row++) {
            for (int col = 0; col < columns; col++) {
                var label = key(row, col);
                result.add(label.equals("\n") ? "Enter" : label);
            }
        }
        result.add(shifted ? "SHIFT" : "Shift");
        result.add(symbolPage ? "ABC" : "Sym");
        result.addAll(List.of("Space", "Del", "<", ">", "Done", "Cancel"));
        return result;
    }

    private String preview() {
        int before = Character.codePointCount(text, 0, caret);
        int after = Character.codePointCount(text, caret, text.length());
        int start = Character.offsetByCodePoints(text, caret, -Math.min(before, 18));
        int end = Character.offsetByCodePoints(text, caret, Math.min(after, 18));
        return (start == 0 ? "" : "...") + previewSection(start, caret) + "|" + previewSection(caret, end)
            + (end == text.length() ? "" : "...");
    }

    private String previewSection(int start, int end) {
        if (!masked) return text.substring(start, end).replace("\n", "\\n").replace('\r', ' ');
        return "*".repeat(Character.codePointCount(text, start, end));
    }
}
