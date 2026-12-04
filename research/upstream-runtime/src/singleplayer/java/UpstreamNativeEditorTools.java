import arc.Core;
import java.util.ArrayList;
import java.util.List;
import mindustry.editor.EditorTool;

/** Bottom-screen tool and alternate-mode selection for the stock editor. */
final class UpstreamNativeEditorTools {
    private static final int a = 1, b = 2, start = 8, up = 1 << 6, down = 1 << 7;
    private static final EditorTool[] tools = {
        EditorTool.pencil, EditorTool.line, EditorTool.eraser, EditorTool.fill, EditorTool.spray, EditorTool.pick
    };
    private static final List<String> labels = List.of("Pencil", "Line", "Eraser", "Fill", "Spray", "Picker");
    private int selected, focus;
    private int choosingMode = -1;
    private boolean open;

    EditorTool selected() { return tools[selected]; }
    boolean open() { return open; }

    void show() {
        open = true;
        choosingMode = -1;
        focus = selected;
    }

    String caption() {
        var tool = selected();
        return labels.get(selected) + (tool.mode < 0 ? "" : " / " + modeLabel(tool, tool.mode));
    }

    void input(int pressed, int touch) {
        int x = touch & 0xffff, y = touch >>> 16;
        if ((pressed & start) != 0) {
            open = false;
            return;
        }
        if ((pressed & b) != 0 || touch >= 0 && y >= 216 && x >= 80 && x < 240) {
            if (choosingMode >= 0) {
                choosingMode = -1;
                focus = selected;
            } else {
                open = false;
            }
            return;
        }
        int count = choosingMode < 0 ? tools.length : tools[choosingMode].altModes.length + 1;
        focus = Math.floorMod(focus + ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0), count);
        int row = (y - 54) / 26;
        boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= 54 && row < count && (y - 54) % 26 < 24;
        if (hit) focus = row;
        if (!hit && (pressed & a) == 0) return;
        if (choosingMode >= 0) {
            selected = choosingMode;
            tools[selected].mode = focus - 1;
            open = false;
        } else if (tools[focus].altModes.length == 0) {
            selected = focus;
            open = false;
        } else {
            choosingMode = focus;
            focus = tools[choosingMode].mode + 1;
        }
    }

    void draw(UpstreamTerrainRenderProbe target) {
        if (choosingMode < 0) {
            target.linkedSession(labels, "Editor tools", "", focus, false, false, "", false);
            return;
        }
        var rows = new ArrayList<String>(tools[choosingMode].altModes.length + 1);
        for (int i = -1; i < tools[choosingMode].altModes.length; i++) rows.add(modeLabel(tools[choosingMode], i));
        target.linkedSession(rows, "Tool mode", "", focus, false, false, "", false);
    }

    private static String modeLabel(EditorTool tool, int mode) {
        return mode < 0 ? "Normal" : Core.bundle.get("toolmode." + tool.altModes[mode]);
    }
}
