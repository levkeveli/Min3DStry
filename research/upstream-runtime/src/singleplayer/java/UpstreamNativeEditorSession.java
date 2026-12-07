import java.util.List;

import arc.files.Fi;
import mindustry.Vars;
import mindustry.editor.Arm11MapEditor;
import mindustry.game.Gamemode;

/** Bottom-screen session actions for the stock map editor. */
final class UpstreamNativeEditorSession {
    enum Action { NONE, EXPORT, UNDO, REDO, RESIZE, REFRESH_PALETTE, PREPARE_PLAYTEST, CANCEL_PLAYTEST, PLAYTEST, EXIT }

    private enum Page { MENU, METADATA, MAP_SETTINGS, MAP_FILES, EDITOR_BINDINGS, RESIZE, PLAYTEST }

    record Resize(int width, int height, int shiftX, int shiftY) {
        boolean canApply(Arm11MapEditor editor) {
            return validSize(width) && validSize(height)
                && (width != editor.width() || height != editor.height() || shiftX != 0 || shiftY != 0);
        }
    }

    private static final int a = 1, b = 2, start = 8, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    // The pinned stock MapResizeDialog accepts these dimensions and four-character shifts.
    private static final int minSize = 50, maxSize = 800;
    private static final String[] resizeFields = {"Width", "Height", "Shift X", "Shift Y"};
    private final UpstreamNativeTextEntry keyboard = new UpstreamNativeTextEntry();
    private final UpstreamNativeBindings bindings = new UpstreamNativeBindings();
    private final Arm11MapEditor editor;
    private final UpstreamNativeEditorProcessors processors;
    private final UpstreamNativeEditorWaves waves;
    private final UpstreamNativeEditorRules rules;
    private final UpstreamNativeEditorObjectives objectives;
    private final UpstreamNativeEditorGeneration generation;
    private final boolean playtestingAvailable;
    private final UpstreamNativeEditorLocales locales;
    private final UpstreamNativeEditorAssets assets;
    private final int[] resizeValues = new int[resizeFields.length];
    private Page page = Page.MENU;
    private boolean open, dirty, confirming, confirmFocus;
    private int focus;
    private String notice = "";
    private List<Gamemode> playtestModes = List.of();

    UpstreamNativeEditorSession(Arm11MapEditor editor) {
        this(editor, false);
    }

    UpstreamNativeEditorSession(Arm11MapEditor editor, boolean playtestingAvailable) {
        this(editor, new Fi("logic-clipboard.mlog"), playtestingAvailable);
    }

    UpstreamNativeEditorSession(Arm11MapEditor editor, Fi clipboard) {
        this(editor, clipboard, false);
    }

    UpstreamNativeEditorSession(Arm11MapEditor editor, Fi clipboard, boolean playtestingAvailable) {
        this.editor = editor;
        processors = new UpstreamNativeEditorProcessors(editor, clipboard, keyboard::request, this::changed);
        waves = new UpstreamNativeEditorWaves(editor, this::changed);
        rules = new UpstreamNativeEditorRules(editor, this::changed);
        objectives = new UpstreamNativeEditorObjectives(editor, this::changed);
        generation = new UpstreamNativeEditorGeneration(editor, this::changed);
        this.playtestingAvailable = playtestingAvailable;
        locales = new UpstreamNativeEditorLocales(editor, this::changed);
        assets = new UpstreamNativeEditorAssets(this::changed);
    }

    void show() {
        open = true;
        notice = "";
    }

    boolean open() { return open; }
    UpstreamNativeBindings bindings() { return bindings; }

    void stopAssetAudioPreview() {
        assets.stopAudioPreview();
    }

    void changed() {
        dirty = true;
        notice = "";
    }
    void exported() {
        dirty = false;
        notice = "Map exported";
    }
    void exportFailed() { notice = "Could not export map"; }

    boolean choosePlaytestMode(List<Gamemode> modes) {
        if (modes.isEmpty()) {
            notice = "No stock playtest mode available";
            return false;
        }
        playtestModes = modes;
        page = Page.PLAYTEST;
        focus = 0;
        return true;
    }

    Gamemode playtestMode() {
        return playtestModes.get(focus);
    }

    void playtestFinished(String message) {
        bindings.reload();
        page = Page.MENU;
        open = false;
        playtestModes = List.of();
        focus = 0;
        notice = message;
    }
    String caption(String tool) {
        if (!notice.isEmpty()) return notice;
        return (dirty ? "Unsaved map  /  " : "Map editor  /  ") + tool;
    }

    Action input(int pressed, int touch) {
        if (assets.open()) {
            var previous = Vars.content;
            assets.input(pressed, touch);
            return Vars.content == previous ? Action.NONE : Action.REFRESH_PALETTE;
        }
        if (locales.open()) {
            locales.input(pressed, touch);
            return Action.NONE;
        }
        if (generation.open()) {
            generation.input(pressed, touch);
            return Action.NONE;
        }
        if (objectives.open()) {
            objectives.input(pressed, touch);
            return Action.NONE;
        }
        if (rules.open()) {
            rules.input(pressed, touch);
            return Action.NONE;
        }
        if (waves.open()) {
            waves.input(pressed, touch);
            return Action.NONE;
        }
        if (keyboard.open()) {
            keyboard.input(pressed, touch);
            return Action.NONE;
        }
        if (processors.open()) {
            processors.input(pressed, touch);
            return Action.NONE;
        }
        int x = touch & 0xffff, y = touch >>> 16;
        boolean back = (pressed & (b | start)) != 0 || touch >= 0 && y >= 216 && x >= 80 && x < 240;
        if (confirming) {
            if ((pressed & left) != 0) confirmFocus = false;
            if ((pressed & right) != 0) confirmFocus = true;
            boolean hit = touch >= 0 && y >= 110 && y < 150;
            if (hit) confirmFocus = x >= 160;
            if (back || hit || (pressed & a) != 0) {
                confirming = false;
                if (!back && confirmFocus) {
                    System.out.println("UPSTREAM_NATIVE_EDITOR_EXIT discard=true");
                    return Action.EXIT;
                }
                System.out.println("UPSTREAM_NATIVE_EDITOR_DISCARD canceled=true");
            }
            return Action.NONE;
        }
        if (back) {
            notice = "";
            switch (page) {
                case PLAYTEST -> {
                    page = Page.METADATA;
                    focus = 4;
                    playtestModes = List.of();
                    return Action.CANCEL_PLAYTEST;
                }
                case RESIZE -> {
                    page = Page.METADATA;
                    focus = 3;
                }
                case METADATA -> {
                    page = Page.MENU;
                    focus = 1;
                }
                case MAP_SETTINGS -> {
                    page = Page.METADATA;
                    focus = 5;
                }
                case MAP_FILES -> {
                    page = Page.MAP_SETTINGS;
                    focus = 5;
                }
                case EDITOR_BINDINGS -> {
                    page = Page.MAP_SETTINGS;
                    focus = 4;
                }
                case MENU -> open = false;
            }
            return Action.NONE;
        }
        if ((page == Page.METADATA || page == Page.MAP_SETTINGS)
            && ((pressed & right) != 0 || touch >= 0 && y >= 216 && x >= 240)) {
            page = page == Page.METADATA ? Page.MAP_SETTINGS : Page.MAP_FILES;
            focus = 0;
            notice = "";
            return Action.NONE;
        }
        if ((page == Page.MAP_SETTINGS || page == Page.MAP_FILES)
            && ((pressed & left) != 0 || touch >= 0 && y >= 216 && x < 80)) {
            page = page == Page.MAP_FILES ? Page.MAP_SETTINGS : Page.METADATA;
            focus = 5;
            notice = "";
            return Action.NONE;
        }
        int count = switch (page) {
            case MENU -> 6;
            case METADATA -> 6;
            case MAP_SETTINGS -> 6;
            case MAP_FILES -> 1;
            case EDITOR_BINDINGS -> 5;
            case RESIZE -> 5;
            case PLAYTEST -> playtestModes.size();
        };
        focus = Math.floorMod(focus + ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0), count);
        int row = (y - 54) / 26;
        boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= 54 && row < count && y < 54 + row * 26 + 24;
        if (hit) focus = row;
        if (!hit && (pressed & a) == 0) return Action.NONE;
        notice = "";
        if (page == Page.PLAYTEST) return Action.PLAYTEST;
        if (page == Page.MAP_FILES) {
            assets.show();
            return Action.NONE;
        }
        if (page == Page.MAP_SETTINGS) {
            if (focus == 0 && !rules.show()) notice = "Could not read map rules";
            if (focus == 1 && !objectives.show()) notice = "Could not read map objectives";
            if (focus == 2 && !generation.show()) notice = "Could not read map generation filters";
            if (focus == 3) processors.show();
            if (focus == 4) {
                page = Page.EDITOR_BINDINGS;
                focus = 0;
            }
            if (focus == 5 && !locales.show()) notice = "Could not open map locales";
            return Action.NONE;
        }
        if (page == Page.EDITOR_BINDINGS) {
            bindings.activate(UpstreamNativeBindings.Context.EDITOR, focus);
            return Action.NONE;
        }
        if (page == Page.RESIZE) {
            if (focus < resizeFields.length) editResize(focus);
            else if (resize().canApply(editor)) return Action.RESIZE;
            return Action.NONE;
        }
        if (page == Page.METADATA) {
            switch (focus) {
                case 0 -> edit("Name", "name", 50, false);
                case 1 -> edit("Description", "description", 1000, true);
                case 2 -> edit("Author", "author", 50, false);
                case 3 -> {
                    page = Page.RESIZE;
                    focus = 0;
                    resetResizeFields();
                }
                case 4 -> {
                    if (playtestingAvailable) return Action.PREPARE_PLAYTEST;
                }
                case 5 -> {
                    if (!waves.show()) notice = "Could not read map wave rules";
                }
            }
            return Action.NONE;
        }
        switch (focus) {
            case 0 -> open = false;
            case 1 -> {
                page = Page.METADATA;
                focus = 0;
            }
            case 2 -> { return Action.EXPORT; }
            case 3 -> { if (editor.canUndo()) return Action.UNDO; }
            case 4 -> { if (editor.canRedo()) return Action.REDO; }
            case 5 -> {
                if (!dirty) {
                    System.out.println("UPSTREAM_NATIVE_EDITOR_EXIT discard=false");
                    return Action.EXIT;
                }
                confirming = true;
                System.out.println("UPSTREAM_NATIVE_EDITOR_DISCARD open=true");
                confirmFocus = false;
            }
        }
        return Action.NONE;
    }

    Resize resize() {
        return new Resize(resizeValues[0], resizeValues[1], resizeValues[2], resizeValues[3]);
    }

    void resized() {
        changed();
        resetResizeFields();
        notice = "Map resized";
    }

    private void resetResizeFields() {
        resizeValues[0] = editor.width();
        resizeValues[1] = editor.height();
        resizeValues[2] = resizeValues[3] = 0;
    }

    private void editResize(int field) {
        boolean dimension = field < 2;
        keyboard.request(resizeFields[field], Integer.toString(resizeValues[field]), dimension ? 3 : 4, false, value -> {
            int number;
            try {
                number = Integer.parseInt(value);
            } catch (NumberFormatException invalid) {
                notice = dimension ? "Enter a size from 50 to 800" : "Enter a signed shift in tiles";
                return;
            }
            if (dimension && !validSize(number)) {
                notice = "Enter a size from 50 to 800";
                return;
            }
            resizeValues[field] = number;
        });
    }

    private static boolean validSize(int size) {
        return size >= minSize && size <= maxSize;
    }

    private void edit(String title, String key, int limit, boolean multiline) {
        String original = editor.tags.get(key, "");
        keyboard.request(title, original, limit, multiline, value -> {
            if (!original.equals(value)) {
                editor.tags.put(key, value);
                changed();
            }
        });
    }

    void draw(UpstreamTerrainRenderProbe target) {
        if (assets.open()) {
            assets.draw(target);
            return;
        }
        if (locales.open()) {
            locales.draw(target);
            return;
        }
        if (generation.open()) {
            generation.draw(target);
            return;
        }
        if (objectives.open()) {
            objectives.draw(target);
            return;
        }
        if (rules.open()) {
            rules.draw(target);
            return;
        }
        if (waves.open()) {
            waves.draw(target);
            return;
        }
        if (keyboard.open()) {
            target.linkedKeyboard(keyboard.labels(), keyboard.focus(), keyboard.fits());
            return;
        }
        if (processors.open()) {
            processors.draw(target);
            return;
        }
        var rows = switch (page) {
            case MENU -> List.of("Resume editing", "Map metadata", "Export map", "Undo", "Redo", "Exit editor");
            case METADATA -> List.of(label("Name", "name"), label("Description", "description"), label("Author", "author"),
                "Resize map", playtestingAvailable ? "Playtest" : "Playtest unavailable", "Map waves");
            case MAP_SETTINGS -> List.of("Map rules", "Map objectives", "Generation filters", "World processors",
                "Editor controls", "Map locales");
            case MAP_FILES -> List.of("Map assets");
            case EDITOR_BINDINGS -> bindings.rows(UpstreamNativeBindings.Context.EDITOR);
            case RESIZE -> List.of(resizeLabel(0), resizeLabel(1), resizeLabel(2), resizeLabel(3), "Apply resize");
            case PLAYTEST -> playtestModes.stream().map(mode -> "Play " + mode).toList();
        };
        String heading = switch (page) {
            case MENU -> "Map editor";
            case METADATA -> "Map metadata";
            case MAP_SETTINGS -> "Map settings";
            case MAP_FILES -> "Map files";
            case EDITOR_BINDINGS -> "Editor / Face buttons";
            case RESIZE -> "Resize map";
            case PLAYTEST -> "Editor playtest / Choose mode";
        };
        int enabled = switch (page) {
            case MENU -> 39 | (editor.canUndo() ? 8 : 0) | (editor.canRedo() ? 16 : 0);
            case METADATA -> playtestingAvailable ? 63 : 47;
            case MAP_SETTINGS -> 63;
            case MAP_FILES -> 1;
            case EDITOR_BINDINGS -> 31;
            case RESIZE -> resize().canApply(editor) ? 31 : 15;
            case PLAYTEST -> -1;
        };
        String message = page == Page.RESIZE && notice.isEmpty() ? "Applying clears undo / redo" : notice;
        target.linkedSession(rows, heading, message, focus, page == Page.MAP_SETTINGS || page == Page.MAP_FILES,
            page == Page.METADATA || page == Page.MAP_SETTINGS,
            confirming ? "Exit and discard unsaved edits?" : "", confirmFocus, enabled);
    }

    private String resizeLabel(int field) {
        return resizeFields[field] + "  " + resizeValues[field];
    }

    private String label(String title, String key) {
        String value = editor.tags.get(key, "");
        int newline = value.indexOf('\n');
        return title + "  " + (newline < 0 ? value : value.substring(0, newline));
    }
}
