import java.io.IOException;
import java.util.ArrayList;
import java.util.Locale;

import arc.files.Fi;
import arc.struct.Seq;
import arc.util.serialization.Jval;
import mindustry.Vars;
import mindustry.mod.DataManager;
import mindustry.mod.data.DataAssetType;
import mindustry.mod.data.PatchAsset;

/** Bottom-screen authoring of the pinned map's stock data patches. */
final class UpstreamNativeEditorAssets {
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private enum Page { PATCHES, PATCH, SOURCE, WARNINGS, IMPORT }
    private record Row(String label, Runnable action) {}

    private final UpstreamNativeTextEntry keyboard = new UpstreamNativeTextEntry();
    private final UpstreamNativeFilePicker files;
    private final Fi root;
    private final Runnable edited;
    private final ArrayList<Row> rows = new ArrayList<>();
    private DataManager data;
    private Seq<PatchAsset> original, draft;
    private UpstreamNativeTitleMenu menu;
    private Page page;
    private Runnable confirmed;
    private boolean confirmFocus;
    private int patchIndex, replacement;
    private String title, notice, query, prompt;

    UpstreamNativeEditorAssets(Runnable edited) {
        this(edited, new Fi("/3ds/min3dstry"));
    }

    UpstreamNativeEditorAssets(Runnable edited, Fi root) {
        this.edited = edited;
        this.root = root;
        files = new UpstreamNativeFilePicker(root, keyboard::request);
    }

    boolean open() {
        return draft != null;
    }

    void show() {
        data = Vars.state.data;
        original = data.getPatches().copy();
        draft = original.copy();
        confirmed = null;
        notice = query = "";
        show(Page.PATCHES, 0);
        System.out.println("UPSTREAM_NATIVE_EDITOR_PATCHES open=" + draft.size);
    }

    private void show(Page next, int selected) {
        page = next;
        rows.clear();
        String[] headings = new String[0];
        switch (next) {
            case PATCHES -> {
                title = "Map data patches";
                row("Apply patches", this::apply);
                row("Import patch", () -> chooseImport(-1));
                row(query.isEmpty() ? "Search patches" : "Search  " + query, () ->
                    keyboard.request("Search patches", query, 64, false, text -> {
                        query = text.toLowerCase(Locale.ROOT);
                        show(Page.PATCHES, 2);
                    }));
                for (int i = 0; i < draft.size; i++) {
                    String label = patchLabel(draft.get(i));
                    if (!label.toLowerCase(Locale.ROOT).contains(query)) continue;
                    int index = i;
                    row(label, () -> {
                        patchIndex = index;
                        show(Page.PATCH, 0);
                    });
                }
            }
            case PATCH -> {
                PatchAsset patch = draft.get(patchIndex);
                title = patchLabel(patch);
                row("Read patch source", () -> show(Page.SOURCE, 0));
                row("Replace patch", () -> chooseImport(patchIndex));
                row("Export patch", () -> exportPatch(patch));
                if (!patch.warnings.isEmpty()) row("Patch warnings", () -> show(Page.WARNINGS, 0));
                row("Delete patch", () -> ask("Delete this map patch?", () -> {
                    draft.remove(patchIndex);
                    show(Page.PATCHES, 0);
                }));
            }
            case SOURCE -> {
                title = "Patch source";
                headings = draft.get(patchIndex).patch.replace("\t", "  ").split("\n", -1);
            }
            case WARNINGS -> {
                title = "Patch warnings";
                headings = draft.get(patchIndex).warnings.toArray(String.class);
            }
            case IMPORT -> {
                title = "Import patch";
                for (String extension : DataAssetType.patch.extensions) {
                    row("Choose ." + extension, () -> files.show(root, extension, null, (file, ignored) ->
                        stagePatch(file.readString("UTF-8"), file.name())));
                }
                row("Read patch-clipboard.txt", () -> {
                    try {
                        stagePatch(root.child("patch-clipboard.txt").readString("UTF-8"), null);
                    } catch (IOException | RuntimeException invalid) {
                        notice = "Could not read patch clipboard";
                    }
                });
            }
        }
        menu = new UpstreamNativeTitleMenu(headings, rows.stream().map(Row::label).toArray(String[]::new), selected);
    }

    private static String patchLabel(PatchAsset patch) {
        return patch.name.isEmpty() ? patch.path : patch.name;
    }

    private void row(String label, Runnable action) {
        rows.add(new Row(label, action));
    }

    private void chooseImport(int index) {
        replacement = index;
        show(Page.IMPORT, 0);
    }

    private void stagePatch(String text, String filename) throws IOException {
        try {
            if (!Jval.read(text).isObject()) throw new IllegalArgumentException("Expected a patch object");
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid patch data", invalid);
        }
        var patch = new PatchAsset(text);
        if (replacement < 0 && filename != null && !draft.contains(p -> p.path.equals(filename))) patch.setPath(filename);
        if (replacement >= 0) {
            patch.setPath(draft.get(replacement).path);
            draft.set(replacement, patch);
        } else draft.add(patch);
        show(Page.PATCHES, 0);
        notice = "Patch staged";
    }

    private void exportPatch(PatchAsset patch) {
        files.show(root, "json", patch.name.isEmpty() ? "patch.json" : patch.name + ".json",
            (destination, ignored) -> destination.writeString(patch.patch, false, "UTF-8"));
    }

    private void apply() {
        if (!changed()) {
            close();
            return;
        }
        if (data != Vars.state.data || !samePatches(data.getPatches(), original)) {
            notice = "Live map assets changed";
            return;
        }
        try {
            data.reloadPatches(draft);
        } catch (RuntimeException failure) {
            data.reloadPatches(original);
            notice = "Could not apply data patches";
            return;
        }
        edited.run();
        System.out.println("UPSTREAM_NATIVE_EDITOR_PATCHES applied=" + draft.size);
        close();
    }

    private boolean changed() {
        return !samePatches(original, draft);
    }

    private static boolean samePatches(Seq<PatchAsset> first, Seq<PatchAsset> second) {
        if (first.size != second.size) return false;
        for (int i = 0; i < first.size; i++) if (first.get(i) != second.get(i)) return false;
        return true;
    }

    private void close() {
        original = draft = null;
        data = null;
        confirmed = null;
        menu = null;
        rows.clear();
    }

    private void ask(String message, Runnable action) {
        prompt = message;
        confirmed = action;
        confirmFocus = false;
    }

    void input(int pressed, int touch) {
        if (keyboard.open()) {
            keyboard.input(pressed, touch);
            return;
        }
        if (files.open()) {
            files.input(pressed, touch);
            return;
        }
        int x = touch & 0xffff, y = touch >>> 16;
        boolean back = (pressed & b) != 0 || touch >= 0 && y >= 216 && x >= 80 && x < 240;
        if (confirmed != null) {
            if ((pressed & left) != 0) confirmFocus = false;
            if ((pressed & right) != 0) confirmFocus = true;
            boolean hit = touch >= 0 && y >= 110 && y < 150;
            if (hit) confirmFocus = x >= 160;
            if (back || hit || (pressed & a) != 0) {
                Runnable action = confirmed;
                confirmed = null;
                if (!back && confirmFocus) action.run();
            }
            return;
        }
        if (back) {
            notice = "";
            switch (page) {
                case PATCHES -> {
                    if (changed()) ask("Discard staged patches?", this::close);
                    else close();
                }
                case PATCH -> show(Page.PATCHES, 0);
                case IMPORT -> show(replacement < 0 ? Page.PATCHES : Page.PATCH, 0);
                case SOURCE, WARNINGS -> show(Page.PATCH, 0);
            }
            return;
        }
        if ((pressed & up) != 0) menu.move(-1);
        if ((pressed & down) != 0) menu.move(1);
        if ((pressed & left) != 0) menu.turnPage(-1);
        if ((pressed & right) != 0) menu.turnPage(1);
        int action = touch >= 0 ? menu.touch(touch) : (pressed & a) != 0 ? menu.action() : -1;
        if (action >= 0) {
            notice = "";
            rows.get(action).action().run();
        }
    }

    void draw(UpstreamTerrainRenderProbe target) {
        if (keyboard.open()) {
            target.linkedKeyboard(keyboard.labels(), keyboard.focus(), keyboard.fits());
            return;
        }
        if (files.open()) {
            files.draw(target);
            return;
        }
        target.linkedSession(menu.labels(), title, notice, menu.focusOnPage(), menu.previousPage(),
            menu.nextPage(), confirmed == null ? "" : prompt, confirmFocus, menu.enabledRows());
    }
}
