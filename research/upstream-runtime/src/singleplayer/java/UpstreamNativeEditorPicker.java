import arc.Core;
import arc.files.Fi;
import arc.util.Strings;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import mindustry.io.MapIO;
import mindustry.maps.Map;

/** Bottom-screen entry point for the stock editor. */
final class UpstreamNativeEditorPicker {
    record Choice(Fi source) {}

    private static final int rowsPerPage = 6;
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;

    private final Fi userMaps;
    private final List<Map> bundled;
    private final UpstreamNativeFilePicker files;
    private boolean open = true;
    private int focus;
    private String notice = "";
    private Choice choice;

    UpstreamNativeEditorPicker(Fi root, Fi userMaps, List<Map> bundled) {
        this.userMaps = userMaps;
        this.bundled = bundled;
        files = new UpstreamNativeFilePicker(root, new UpstreamNativeTextEntry()::request);
    }

    boolean open() { return open; }
    Choice choice() { return choice; }

    void failedToOpen() {
        choice = null;
        open = true;
        notice = Strings.stripColors(Core.bundle.get("map.invalid"));
    }

    void input(int pressed, int touch) {
        if (files.open()) {
            files.input(pressed, touch);
            return;
        }

        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        if ((pressed & b) != 0 || footer && x >= 80 && x < 240) {
            open = false;
            return;
        }

        int count = bundled.size() + 2;
        int page = focus / rowsPerPage;
        int pages = ((pressed & right) != 0 || footer && x >= 240 ? 1 : 0)
            - ((pressed & left) != 0 || footer && x < 80 ? 1 : 0);
        if (pages != 0) {
            focus = Math.max(0, Math.min(page + pages, (count - 1) / rowsPerPage)) * rowsPerPage;
            return;
        }

        int step = ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0);
        focus = Math.floorMod(focus + step, count);
        int row = (y - 54) / 26, index = page * rowsPerPage + row;
        boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= 54 && row < rowsPerPage && index < count
            && y < 54 + row * 26 + 24;
        if (hit) focus = index;
        if (!hit && (pressed & a) == 0) return;

        notice = "";
        if (focus == 0) select(null);
        else if (focus == 1) files.show(userMaps, "msav", null, (source, replace) -> {
            var map = MapIO.createMap(source, true);
            if (map.width < 1 || map.height < 1) throw new IOException("Invalid map dimensions");
            select(source);
        });
        else select(bundled.get(focus - 2).file);
    }

    private void select(Fi source) {
        choice = new Choice(source);
        open = false;
    }

    void draw(UpstreamTerrainRenderProbe target) {
        if (files.open()) {
            files.draw(target);
            return;
        }

        int start = focus / rowsPerPage * rowsPerPage;
        int end = Math.min(start + rowsPerPage, bundled.size() + 2);
        var rows = new ArrayList<String>(end - start);
        for (int i = start; i < end; i++) {
            rows.add(switch (i) {
                case 0 -> Core.bundle.get("editor.newmap");
                case 1 -> Core.bundle.get("editor.importfile");
                default -> Strings.stripColors(bundled.get(i - 2).name());
            });
        }
        target.linkedSession(rows, Core.bundle.get("editor"), notice, focus - start, start > 0,
            end < bundled.size() + 2, "", false);
    }
}
