import arc.Core;
import java.util.ArrayList;
import java.util.List;
import mindustry.editor.Arm11MapEditor;
import mindustry.editor.EditorTool;
import mindustry.game.Team;
import port.input.SelectGesture;

/** Bottom-screen chooser for stock map editor tools, modes and paint options. */
final class UpstreamNativeEditorTools {
    private enum Page { TOOLS, MODES, OPTIONS, TEAM, ROTATION }

    private static final int a = 1, b = 2, start = 8, up = 1 << 6, down = 1 << 7;
    private static final EditorTool[] tools = {
        EditorTool.pencil, EditorTool.line, EditorTool.eraser, EditorTool.fill, EditorTool.spray, EditorTool.pick
    };
    private static final List<String> labels = List.of("Pencil", "Line", "Eraser", "Fill", "Spray", "Picker");
    private static final List<String> rotations = List.of("0 degrees", "90 degrees", "180 degrees", "270 degrees");
    private final Arm11MapEditor editor;
    private int selected, focus, choosingMode;
    private Page page;
    private boolean open, grid;

    UpstreamNativeEditorTools(Arm11MapEditor editor) {
        this.editor = editor;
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

        int count = switch (page) {
            case TOOLS -> tools.length;
            case MODES -> tools[choosingMode].altModes.length + 1;
            case OPTIONS -> 6;
            case TEAM -> Team.baseTeams.length;
            case ROTATION -> rotations.size();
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
        return label + "  /  " + (enabled ? Core.bundle.get("on", "On") : Core.bundle.get("off", "Off"));
    }

    List<String> optionsRows() {
        return List.of("Team  /  " + editor.drawTeam.localized(),
            "Rotation  /  " + rotations.get(editor.rotation), displayOption("Grid", grid),
            displayOption(Core.bundle.get("editor.showfloor", "Show Floor"), editor.showFloor),
            displayOption(Core.bundle.get("editor.showterrain", "Show Terrain"), editor.showTerrain),
            displayOption(Core.bundle.get("editor.showblocks", "Show Blocks"), editor.showBuildings));
    }

    void draw(UpstreamTerrainRenderProbe target) {
        List<String> rows = switch (page) {
            case TOOLS -> labels;
            case MODES -> {
                var tool = tools[choosingMode];
                var modes = new ArrayList<String>(tool.altModes.length + 1);
                for (int i = -1; i < tool.altModes.length; i++) modes.add(modeLabel(tool, i));
                yield modes;
            }
            case OPTIONS -> optionsRows();
            case TEAM -> {
                var teams = new ArrayList<String>(Team.baseTeams.length);
                for (var team : Team.baseTeams) teams.add(team.localized());
                yield teams;
            }
            case ROTATION -> rotations;
        };
        String title = switch (page) {
            case TOOLS -> "Editor tools";
            case MODES -> labels.get(choosingMode) + " mode";
            case OPTIONS -> "Editor options";
            case TEAM -> "Paint team";
            case ROTATION -> "Block rotation";
        };
        target.linkedSession(rows, title, "", focus, page == Page.OPTIONS, page == Page.TOOLS, "", false);
    }

    private static String modeLabel(EditorTool tool, int mode) {
        return mode < 0 ? "Normal" : Core.bundle.get("toolmode." + tool.altModes[mode]);
    }
}
