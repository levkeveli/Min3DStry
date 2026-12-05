import java.util.List;

import arc.files.Fi;

import mindustry.editor.Arm11MapEditor;

/** Bottom-screen session actions for the stock map editor. */
final class UpstreamNativeEditorSession {
    enum Action { NONE, EXPORT, UNDO, REDO, EXIT }

    private static final int a = 1, b = 2, start = 8, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private final UpstreamNativeTextEntry keyboard = new UpstreamNativeTextEntry();
    private final Arm11MapEditor editor;
    private final UpstreamNativeEditorProcessors processors;
    private boolean open, metadata, dirty, confirming, confirmFocus;
    private int focus;
    private String notice = "";

    UpstreamNativeEditorSession(Arm11MapEditor editor, Fi clipboard) {
        this.editor = editor;
        processors = new UpstreamNativeEditorProcessors(editor, clipboard, keyboard::request, this::changed);
    }

    void show() {
        open = true;
        notice = "";
    }

    boolean open() { return open; }
    void changed() {
        dirty = true;
        notice = "";
    }
    void exported() {
        dirty = false;
        notice = "Map exported";
    }
    void exportFailed() { notice = "Could not export map"; }
    String caption(String tool) {
        if (!notice.isEmpty()) return notice;
        return (dirty ? "Unsaved map  /  " : "Map editor  /  ") + tool;
    }

    Action input(int pressed, int touch) {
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
            if (metadata) {
                metadata = false;
                focus = 1;
            } else {
                open = false;
            }
            return Action.NONE;
        }
        int count = metadata ? 4 : 6;
        focus = Math.floorMod(focus + ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0), count);
        int row = (y - 54) / 26;
        boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= 54 && row < count && y < 54 + row * 26 + 24;
        if (hit) focus = row;
        if (!hit && (pressed & a) == 0) return Action.NONE;
        notice = "";
        if (metadata) {
            switch (focus) {
                case 0 -> edit("Name", "name", 50, false);
                case 1 -> edit("Description", "description", 1000, true);
                case 2 -> edit("Author", "author", 50, false);
                case 3 -> processors.show();
            }
            return Action.NONE;
        }
        switch (focus) {
            case 0 -> open = false;
            case 1 -> {
                metadata = true;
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
        if (keyboard.open()) {
            target.linkedKeyboard(keyboard.labels(), keyboard.focus(), keyboard.fits());
            return;
        }
        if (processors.open()) {
            processors.draw(target);
            return;
        }
        var rows = metadata ? List.of(label("Name", "name"), label("Description", "description"), label("Author", "author"),
            "World processors")
            : List.of("Resume editing", "Map metadata", "Export map", "Undo", "Redo", "Exit editor");
        int enabled = metadata ? 15 : 39 | (editor.canUndo() ? 8 : 0) | (editor.canRedo() ? 16 : 0);
        target.linkedSession(rows, metadata ? "Map metadata" : "Map editor", notice, focus, false, false,
            confirming ? "Exit and discard unsaved edits?" : "", confirmFocus, enabled);
    }

    private String label(String title, String key) {
        String value = editor.tags.get(key, "");
        int newline = value.indexOf('\n');
        return title + "  " + (newline < 0 ? value : value.substring(0, newline));
    }
}
