import java.util.ArrayList;
import java.util.List;

import arc.util.Strings;

/** Focus and hit testing for the title routes and their read-only context. */
final class UpstreamNativeTitleMenu {
    static final int pageSize = 6, rowTop = 54, rowPitch = 26, rowHeight = 24;
    static final int back = -1, noAction = -3;
    private static final int textColumns = 28;

    private record Row(String label, int action) {}
    private final List<Row> rows = new ArrayList<>();
    private final int[] actionStarts;
    private int page, focus = -1, preferredAction;

    UpstreamNativeTitleMenu(String[] headings, String[] actions, int initial) {
        for (String heading : headings) append(heading, noAction);
        actionStarts = new int[actions.length];
        for (int i = 0; i < actions.length; i++) {
            actionStarts[i] = rows.size();
            append(actions[i], i);
        }
        if (actions.length == 0) return;
        preferredAction = Math.max(0, Math.min(initial, actions.length - 1));
        int wanted = actionStarts[preferredAction];
        if (headings.length == 0 || wanted < pageSize) {
            focus = wanted;
            page = wanted / pageSize;
        }
    }

    private void append(String label, int action) {
        String plain = Strings.stripColors(label).replace('\r', ' ');
        for (String line : plain.split("\n", -1)) {
            String remaining = line.strip();
            while (remaining.codePointCount(0, remaining.length()) > textColumns) {
                int limit = remaining.offsetByCodePoints(0, textColumns);
                int end = remaining.lastIndexOf(' ', limit);
                if (end <= 0) end = limit;
                rows.add(new Row(remaining.substring(0, end), action));
                remaining = remaining.substring(end).stripLeading();
            }
            rows.add(new Row(remaining, action));
        }
    }

    private int first() {
        return page * pageSize;
    }

    private int end() {
        return Math.min(first() + pageSize, rows.size());
    }

    int pageCount() {
        return Math.max(1, (rows.size() + pageSize - 1) / pageSize);
    }

    boolean previousPage() { return page > 0; }
    boolean nextPage() { return page + 1 < pageCount(); }
    int focusOnPage() { return focus < 0 ? focus : focus - first(); }
    int action() { return focus < 0 ? noAction : rows.get(focus).action(); }

    int enabledRows() {
        int enabled = 0;
        for (int i = first(); i < end(); i++) {
            if (rows.get(i).action() >= 0) enabled |= 1 << (i - first());
        }
        return enabled;
    }

    List<String> labels() {
        var result = new ArrayList<String>(end() - first());
        for (int i = first(); i < end(); i++) result.add(rows.get(i).label());
        return result;
    }

    private void focusPage() {
        focus = -1;
        for (int i = first(); i < end(); i++) {
            int action = rows.get(i).action();
            if (action == preferredAction) {
                focus = i;
                return;
            }
            if (action >= 0 && focus < 0) focus = i;
        }
    }

    void move(int direction) {
        if (actionStarts.length == 0 || direction == 0) return;
        int selected = action();
        int next = selected >= 0 ? Math.floorMod(selected + direction, actionStarts.length)
            : direction < 0 ? actionStarts.length - 1 : 0;
        preferredAction = next;
        focus = actionStarts[next];
        page = focus / pageSize;
    }

    void turnPage(int direction) {
        int next = Math.max(0, Math.min(page + direction, pageCount() - 1));
        if (page == next) return;
        page = next;
        focusPage();
    }

    int touch(int packed) {
        if (packed < 0) return noAction;
        int x = packed & 0xffff, y = packed >>> 16;
        if (x >= 320 || y >= 240) return noAction;
        if (y >= 216) {
            if (x >= 80 && x < 240) return back;
            turnPage(x < 80 ? -1 : 1);
        } else if (x >= 8 && x < 312 && y >= rowTop) {
            int offset = y - rowTop;
            int row = first() + offset / rowPitch;
            if (row < end() && offset % rowPitch < rowHeight) return rows.get(row).action();
        }
        return noAction;
    }
}
