import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import mindustry.Vars;
import mindustry.core.UI;

/** Stock chat channels and readable history in the linked bottom pane. */
final class UpstreamNativeChat {
    private enum Channel {
        ALL("All", ""), TEAM("Team", "/t "), ADMIN("Admin", "/a ");

        final String title, prefix;
        Channel(String title, String prefix) {
            this.title = title;
            this.prefix = prefix;
        }
    }

    private static final int historyLimit = 100, historyRows = 4, excerptLength = 40;
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private final ArrayList<String> history = new ArrayList<>();
    private final UpstreamNativeTextEntry.Editor edit;
    private Consumer<String> send;
    private Channel channel = Channel.ALL;
    private int offset, selected, detailOffset;
    private List<String> detail;

    UpstreamNativeChat(UpstreamNativeTextEntry.Editor edit) {
        this.edit = edit;
    }

    boolean open() { return send != null; }

    void show(Consumer<String> send) {
        this.send = send;
        selected = 1;
        offset = detailOffset = 0;
        detail = null;
    }

    void reset() {
        send = null;
        history.clear();
        channel = Channel.ALL;
        detail = null;
    }

    void receive(String line) {
        history.add(0, arc.util.Strings.stripColors(line).replace('\0', ' '));
        if (history.size() > historyLimit) history.remove(history.size() - 1);
        if (offset > 0) offset = Math.min(offset + 1, history.size() - 1);
    }

    void input(int pressed, int touch, boolean admin) {
        if (!admin && channel == Channel.ADMIN) channel = Channel.ALL;
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        boolean back = (pressed & b) != 0 || footer && x >= 80 && x < 240;
        int step = ((pressed & right) != 0 || footer && x >= 240 ? 1 : 0)
            - ((pressed & left) != 0 || footer && x < 80 ? 1 : 0);
        if (detail != null) {
            if (back) detail = null;
            else detailOffset = Math.max(0, Math.min(detailOffset + step * 6, (detail.size() - 1) / 6 * 6));
            return;
        }
        if (back) {
            send = null;
            return;
        }
        if (step != 0) {
            int last = Math.max(0, (history.size() - 1) / historyRows * historyRows);
            offset = Math.max(0, Math.min(offset + step * historyRows, last));
            selected = 0;
            return;
        }
        int count = 2 + Math.min(historyRows, history.size() - offset);
        selected = Math.floorMod(selected + ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0), count);
        int row = (y - 54) / 26;
        boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= 54 && row < count && y < 54 + row * 26 + 24;
        if (hit) selected = row;
        if (!hit && (pressed & a) == 0) return;
        switch (selected) {
            case 0 -> channel = switch (channel) {
                case ALL -> Channel.TEAM;
                case TEAM -> admin ? Channel.ADMIN : Channel.ALL;
                case ADMIN -> Channel.ALL;
            };
            case 1 -> {
                var composing = channel;
                edit.request("Chat  /  " + composing.title, "", Vars.maxTextLength - composing.prefix.length(),
                    false, value -> {
                        String message = value.trim();
                        if (!message.isEmpty()) send.accept(UI.formatIcons(composing.prefix + message));
                    });
            }
            default -> {
                detail = wrap(history.get(offset + selected - 2));
                detailOffset = 0;
            }
        }
    }

    void draw(UpstreamTerrainRenderProbe renderer) {
        List<String> rows;
        if (detail != null) {
            rows = detail.subList(detailOffset, Math.min(detailOffset + 6, detail.size()));
            renderer.linkedSession(rows, "Chat message", "", -1, detailOffset > 0, detailOffset + 6 < detail.size(),
                "", false, 0);
            return;
        }
        rows = new ArrayList<>();
        rows.add("Channel  /  " + channel.title);
        rows.add("Compose message");
        for (int i = offset; i < Math.min(offset + historyRows, history.size()); i++) {
            var clipped = wrap(history.get(i));
            rows.add(clipped.get(0) + (clipped.size() > 1 ? "..." : ""));
        }
        renderer.linkedSession(rows, "Chat", "", selected, offset > 0, offset + historyRows < history.size(),
            "", false);
    }

    static List<String> wrap(String message) {
        var lines = new ArrayList<String>();
        // TeaVM's regex engine does not support \\R.
        String normalized = message.replace("\r\n", "\n").replace('\r', '\n')
            .replace('\u000b', '\n').replace('\f', '\n').replace('\u0085', '\n')
            .replace('\u2028', '\n').replace('\u2029', '\n');
        for (String line : normalized.split("\n", -1)) {
            int start = 0;
            while (start < line.length()) {
                int count = Character.codePointCount(line, start, line.length());
                int end = Character.offsetByCodePoints(line, start, Math.min(excerptLength, count));
                lines.add(line.substring(start, end));
                start = end;
            }
            if (line.isEmpty()) lines.add("");
        }
        return lines;
    }
}
