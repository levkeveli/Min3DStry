import arc.Core;
import arc.struct.Seq;
import arc.util.Strings;
import java.util.ArrayList;
import java.util.List;
import mindustry.editor.Arm11MapEditor;
import mindustry.editor.EditorTool;
import mindustry.editor.MapEditor;
import mindustry.game.Team;
import mindustry.world.Block;
import port.input.SelectGesture;

/** Bottom-screen chooser for stock map editor tools, modes and paint options. */
final class UpstreamNativeEditorTools {
    private enum Page { TOOLS, MODES, OPTIONS, TEAM, ROTATION, PAINT, BLOCKS, BRUSH }

    private static final int a = 1, b = 2, start = 8, left = 1 << 5, right = 1 << 4, up = 1 << 6, down = 1 << 7;
    private static final EditorTool[] tools = {
        EditorTool.pencil, EditorTool.line, EditorTool.eraser, EditorTool.fill, EditorTool.spray, EditorTool.pick
    };
    private static final List<String> labels = List.of("Pencil", "Line", "Eraser", "Fill", "Spray", "Picker");
    private static final List<String> rotations = List.of("0 degrees", "90 degrees", "180 degrees", "270 degrees");
    private static final int pageSize = 6;
    private final Arm11MapEditor editor;
    private final Seq<Block> palette;
    private int blockIndex;
    private int selected, focus, choosingMode;
    private Page page;
    private boolean open, grid;

    UpstreamNativeEditorTools(Arm11MapEditor editor, Seq<Block> palette) {
        this.editor = editor;
        this.palette = palette;
    }

    void blockIndex(int index) { blockIndex = index; }
    int blockIndex() { return blockIndex; }

    String brushLabel() {
        return Core.bundle.get("editor.brush") + " " + Strings.autoFixed(editor.brushSize, 1);
    }

    EditorTool selected() { return tools[selected]; }
    boolean open() { return open; }
    boolean grid() { return grid; }

    void show() {
        open = true;
        page = Page.TOOLS;
        focus = selected;
    }

    String caption() {
        var tool = selected();
        return labels.get(selected) + (tool.mode < 0 ? "" : " / " + modeLabel(tool, tool.mode));
    }

    void input(int pressed, int touch) {
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        if ((pressed & start) != 0) {
            open = false;
            return;
        }
        if ((pressed & b) != 0 || footer && x >= 80 && x < 240) {
            switch (page) {
                case TOOLS, OPTIONS -> open = false;
                case MODES -> show();
                case TEAM, ROTATION -> showOptions(page == Page.TEAM ? 0 : 1);
                case PAINT -> showOptions(0);
                case BLOCKS -> showPaint(0);
                case BRUSH -> showPaint(1);
            }
            return;
        }
        if (page == Page.TOOLS && ((pressed & SelectGesture.R) != 0 || footer && x >= 240)) {
            showOptions(0);
            return;
        }
        if (page == Page.OPTIONS && ((pressed & SelectGesture.L) != 0 || footer && x < 80)) {
            show();
            return;
        }

        if (page == Page.OPTIONS && ((pressed & SelectGesture.R) != 0 || footer && x >= 240)) {
            showPaint(0);
            return;
        }
        if (page == Page.PAINT && ((pressed & SelectGesture.L) != 0 || footer && x < 80)) {
            showOptions(0);
            return;
        }
        if (page == Page.BLOCKS || page == Page.BRUSH) {
            inputPaintList(pressed, touch);
            return;
        }

        int count = switch (page) {
            case TOOLS -> tools.length;
            case MODES -> tools[choosingMode].altModes.length + 1;
            case OPTIONS -> 6;
            case TEAM -> Team.baseTeams.length;
            case ROTATION -> rotations.size();
            case PAINT -> 2;
            default -> throw new IllegalStateException("Expected editor tools page");
        };
        focus = Math.floorMod(focus + ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0), count);
        int row = (y - 54) / 26;
        boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= 54 && row < count && (y - 54) % 26 < 24;
        if (hit) focus = row;
        if (!hit && (pressed & a) == 0) return;

        switch (page) {
            case TOOLS -> selectTool();
            case MODES -> {
                selected = choosingMode;
                tools[selected].mode = focus - 1;
                open = false;
            }
            case OPTIONS -> selectOption();
            case TEAM -> {
                editor.drawTeam = Team.baseTeams[focus];
                showOptions(0);
            }
            case ROTATION -> {
                editor.rotation = focus;
                showOptions(1);
            }
            case PAINT -> {
                if (focus == 0) {
                    page = Page.BLOCKS;
                    focus = blockIndex;
                    System.out.println("UPSTREAM_NATIVE_EDITOR_PALETTE open=true blocks=" + palette.size);
                } else {
                    page = Page.BRUSH;
                    focus = 0;
                    for (int i = 0; i < MapEditor.brushSizes.length; i++) {
                        if (editor.brushSize == MapEditor.brushSizes[i]) focus = i;
                    }
                }
            }
            default -> throw new IllegalStateException("Expected editor tools page");
        }
    }

    private void showPaint(int row) {
        page = Page.PAINT;
        focus = row;
    }

    private int paintCount() {
        return page == Page.BLOCKS ? palette.size : MapEditor.brushSizes.length;
    }

    private void inputPaintList(int pressed, int touch) {
        int count = paintCount();
        if (count == 0) return;
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        int direction = ((pressed & (right | SelectGesture.R)) != 0 || footer && x >= 240 ? 1 : 0)
            - ((pressed & (left | SelectGesture.L)) != 0 || footer && x < 80 ? 1 : 0);
        focus = Math.max(0, Math.min(count - 1, focus + direction * pageSize));
        focus = Math.floorMod(focus + ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0), count);
        int first = focus / pageSize * pageSize;
        int row = (y - 54) / 26;
        boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= 54
            && row < pageSize && first + row < count && (y - 54) % 26 < 24;
        if (hit) focus = first + row;
        if (!hit && (pressed & a) == 0) return;
        if (page == Page.BLOCKS) {
            blockIndex = focus;
            System.out.println("UPSTREAM_NATIVE_EDITOR_BLOCK block=" + palette.get(blockIndex).name);
            showPaint(0);
        } else {
            editor.brushSize = MapEditor.brushSizes[focus];
            System.out.println("UPSTREAM_NATIVE_EDITOR_BRUSH radius=" + editor.brushSize);
            showPaint(1);
        }
    }

    private void selectTool() {
        if (tools[focus].altModes.length == 0) {
            selected = focus;
            open = false;
        } else {
            choosingMode = focus;
            focus = tools[choosingMode].mode + 1;
            page = Page.MODES;
        }
    }

    private void showOptions(int row) {
        page = Page.OPTIONS;
        focus = row;
    }

    private void selectOption() {
        switch (focus) {
            case 0 -> {
                page = Page.TEAM;
                focus = editor.drawTeam.id < Team.baseTeams.length ? editor.drawTeam.id : 0;
            }
            case 1 -> {
                page = Page.ROTATION;
                focus = editor.rotation;
            }
            case 2 -> grid = !grid;
            case 3 -> editor.showFloor = !editor.showFloor;
            case 4 -> editor.showTerrain = !editor.showTerrain;
            case 5 -> editor.showBuildings = !editor.showBuildings;
        }
        if (page == Page.OPTIONS) {
            System.out.println("UPSTREAM_NATIVE_EDITOR_DISPLAY grid=" + grid + " floor=" + editor.showFloor
                + " terrain=" + editor.showTerrain + " buildings=" + editor.showBuildings);
        }
    }

    private static String displayOption(String label, boolean enabled) {
        return label + "  /  " + Core.bundle.get(enabled ? "on" : "off");
    }

    private void drawPaintList(UpstreamTerrainRenderProbe target) {
        int first = focus / pageSize * pageSize;
        int count = paintCount();
        int end = Math.min(first + pageSize, count);
        var rows = new ArrayList<String>(end - first);
        boolean previous = first != 0, next = end < count;
        if (page == Page.BRUSH) {
            for (int i = first; i < end; i++) rows.add(Strings.autoFixed(MapEditor.brushSizes[i], 1));
            target.linkedSession(rows, Core.bundle.get("editor.brush"), "", focus - first, previous, next, "", false);
            return;
        }
        int[] icons = new int[(end - first) * 2];
        for (int i = first; i < end; i++) {
            Block block = palette.get(i);
            rows.add(block.localizedName);
            int index = (i - first) * 2;
            icons[index] = UpstreamTerrainRenderProbe.EDITOR_BLOCK_ICON;
            icons[index + 1] = block.id;
        }
        String title = "Blocks, floors and overlays  " + (first / pageSize + 1) + "/" + ((count - 1) / pageSize + 1);
        target.linkedSessionIcons(rows, title, focus - first, previous, next, icons);
    }

    void draw(UpstreamTerrainRenderProbe target) {
        if (page == Page.BLOCKS || page == Page.BRUSH) {
            drawPaintList(target);
            return;
        }
        List<String> rows = switch (page) {
            case TOOLS -> labels;
            case MODES -> {
                var tool = tools[choosingMode];
                var modes = new ArrayList<String>(tool.altModes.length + 1);
                for (int i = -1; i < tool.altModes.length; i++) modes.add(modeLabel(tool, i));
                yield modes;
            }
            case OPTIONS -> List.of("Team  /  " + editor.drawTeam.localized(),
                "Rotation  /  " + rotations.get(editor.rotation), displayOption("Grid", grid),
                displayOption(Core.bundle.get("editor.showfloor"), editor.showFloor),
                displayOption(Core.bundle.get("editor.showterrain"), editor.showTerrain),
                displayOption(Core.bundle.get("editor.showblocks"), editor.showBuildings));
            case TEAM -> {
                var teams = new ArrayList<String>(Team.baseTeams.length);
                for (var team : Team.baseTeams) teams.add(team.localized());
                yield teams;
            }
            case ROTATION -> rotations;
            case PAINT -> List.of("Block  /  " + palette.get(blockIndex).localizedName, brushLabel());
            default -> throw new IllegalStateException("Expected editor tools page");
        };
        String title = switch (page) {
            case TOOLS -> "Editor tools";
            case MODES -> labels.get(choosingMode) + " mode";
            case OPTIONS -> "Editor options";
            case TEAM -> "Paint team";
            case ROTATION -> "Block rotation";
            case PAINT -> "Editor paint";
            default -> throw new IllegalStateException("Expected editor tools page");
        };
        target.linkedSession(rows, title, "", focus, page == Page.OPTIONS || page == Page.PAINT,
            page == Page.TOOLS || page == Page.OPTIONS, "", false);
    }

    private static String modeLabel(EditorTool tool, int mode) {
        return mode < 0 ? "Normal" : Core.bundle.get("toolmode." + tool.altModes[mode]);
    }
}
