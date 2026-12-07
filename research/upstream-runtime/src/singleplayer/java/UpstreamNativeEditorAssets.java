import java.io.IOException;
import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Pattern;

import arc.files.Fi;
import arc.graphics.Pixmap;
import arc.struct.Seq;
import arc.util.Strings;
import arc.util.serialization.Jval;
import mindustry.Vars;
import mindustry.ctype.ContentType;
import mindustry.editor.Arm11MapEditor;
import mindustry.mod.DataManager;
import mindustry.mod.DataPatcher;
import mindustry.mod.data.DataAsset;
import mindustry.mod.data.DataAssetType;
import mindustry.mod.data.ContentAsset;
import mindustry.mod.data.ImageAsset;
import mindustry.mod.data.PatchAsset;
import port.audio.Arm11Audio;
import port.render.UpstreamCanvasTexture;

/** Bottom-screen authoring of the pinned map's assets and data patches. */
final class UpstreamNativeEditorAssets {
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private static final String assetClipboard = "asset-clipboard.txt";
    private static final Pattern unsafeContentName = Pattern.compile("[\\s\\[\\]{}`!@#$%^&*();:,]");
    private enum Page { PATCHES, PATCH, SOURCE, WARNINGS, IMPORT, ARCHIVE, TYPES, ASSETS, ASSET,
        CONTENT_TYPES, ASSET_IMPORT, ASSET_INSPECT, SPRITE_ARCHIVE }
    private record Row(String label, Runnable action) {}

    private final UpstreamNativeTextEntry keyboard = new UpstreamNativeTextEntry();
    private final UpstreamNativeFilePicker files;
    private final Fi root;
    private final Runnable edited;
    private final ArrayList<Row> rows = new ArrayList<>();
    private DataManager data;
    private Seq<PatchAsset> original, draft;
    private Seq<DataAsset> originalAssets, otherAssets;
    private UpstreamNativeTitleMenu menu;
    private Page page;
    private Runnable confirmed;
    private boolean confirmFocus;
    private int patchIndex, replacement;
    private int assetIndex;
    private boolean replacingAsset;
    private ContentType contentType;
    private DataAssetType assetType;
    private String title, notice, query, prompt;
    private UpstreamCanvasTexture spritePreview;
    private boolean audioPreview;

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
        originalAssets = data.getAllAssets().copy();
        otherAssets = originalAssets.select(asset -> asset.getType() != DataAssetType.patch);
        confirmed = null;
        notice = query = "";
        show(Page.PATCHES, 0);
        System.out.println("UPSTREAM_NATIVE_EDITOR_PATCHES open=" + draft.size);
    }

    private void show(Page next, int selected) {
        stopAudioPreview();
        page = next;
        rows.clear();
        if (spritePreview != null) {
            spritePreview.dispose();
            spritePreview = null;
        }
        String[] headings = new String[0];
        switch (next) {
            case PATCHES -> {
                title = "Map assets and patches";
                row("Apply map assets", this::apply);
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
                row("Assets ZIP", () -> show(Page.ARCHIVE, 0));
                row("Individual assets", () -> show(Page.TYPES, 0));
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
            case ARCHIVE -> {
                title = "Map assets ZIP";
                row("Import assets ZIP", () -> files.show(root, "zip", null,
                    (file, ignored) -> stageArchive(file)));
                row("Export assets ZIP", () -> files.show(root, "zip", "assets.zip", (file, replace) -> {
                    UpstreamEditorAssetArchive.write(file, allAssets(), replace);
                    notice = "Wrote " + file.name();
                }));
                row("Clear staged assets", () -> ask("Clear all map assets?", () -> {
                    draft.clear();
                    otherAssets.clear();
                    show(Page.PATCHES, 0);
                }));
            }
            case TYPES -> {
                title = "Individual map assets";
                for (DataAssetType type : DataAssetType.all) {
                    if (type == DataAssetType.patch) continue;
                    row(type.localized(), () -> {
                        assetType = type;
                        query = "";
                        show(Page.ASSETS, 0);
                    });
                }
            }
            case ASSETS -> {
                title = assetType.localized();
                row("Import asset", () -> {
                    replacingAsset = false;
                    show(assetType == DataAssetType.content ? Page.CONTENT_TYPES : Page.ASSET_IMPORT, 0);
                });
                row(query.isEmpty() ? "Search assets" : "Search  " + query, () ->
                    keyboard.request("Search assets", query, 64, false, text -> {
                        query = text.toLowerCase(Locale.ROOT);
                        show(Page.ASSETS, 1);
                    }));
                if (assetType == DataAssetType.image) row("Sprites ZIP", () -> show(Page.SPRITE_ARCHIVE, 0));
                for (int i = 0; i < otherAssets.size; i++) {
                    DataAsset asset = otherAssets.get(i);
                    if (asset.getType() != assetType || !asset.path.toLowerCase(Locale.ROOT).contains(query)) continue;
                    int index = i;
                    row(asset.path, () -> {
                        assetIndex = index;
                        show(Page.ASSET, 0);
                    });
                }
            }
            case ASSET -> assetActions();
            case SPRITE_ARCHIVE -> {
                title = "Sprites ZIP";
                row("Import sprite ZIP", () -> files.show(root, "zip", null,
                    (file, ignored) -> stageSpriteArchive(file)));
                row("Export sprite ZIP", () -> files.show(root, "zip", "images.zip", (file, replace) -> {
                    UpstreamEditorAssetArchive.writeSprites(file, otherAssets, replace);
                    notice = "Wrote " + file.name();
                }));
                row("Clear sprites", () -> ask("Clear all map sprites?", () -> {
                    otherAssets.removeAll(asset -> asset instanceof ImageAsset);
                    notice = "Sprite removal staged";
                }));
            }
            case CONTENT_TYPES -> {
                title = "Choose content type";
                for (ContentType type : ContentAsset.loadableContent) row(type.folderName, () -> {
                    contentType = type;
                    show(Page.ASSET_IMPORT, 0);
                });
            }
            case ASSET_IMPORT -> {
                title = replacingAsset ? "Replace asset" : "Import asset";
                for (String extension : assetType.extensions) assetImportRow(extension);
                if (assetType == DataAssetType.bundle) assetImportRow("txt");
                if (assetType == DataAssetType.content || assetType == DataAssetType.bundle && replacingAsset) {
                    row("Read asset clipboard", this::importAssetClipboard);
                }
            }
            case ASSET_INSPECT -> {
                DataAsset asset = otherAssets.get(assetIndex);
                title = "Asset details";
                headings = describe(asset);
                if (asset instanceof ImageAsset && asset.isCached()) {
                    try {
                        spritePreview = decodePreview(asset.getCacheFileNoNull());
                        System.out.println("UPSTREAM_NATIVE_EDITOR_SPRITE_PREVIEW width=" + spritePreview.width
                            + " height=" + spritePreview.height);
                    } catch (RuntimeException invalid) {
                        notice = "Could not preview sprite";
                    }
                }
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
            (destination, replace) -> UpstreamEditorAssetArchive.writeAsset(destination, patch, replace));
    }

    private void assetActions() {
        DataAsset asset = otherAssets.get(assetIndex);
        title = asset.path;
        row("Inspect asset", () -> show(Page.ASSET_INSPECT, 0));
        row("Replace asset", () -> {
            replacingAsset = true;
            if (asset instanceof ContentAsset content) contentType = content.type;
            show(Page.ASSET_IMPORT, 0);
        });
        row("Export asset", () -> {
            stopAudioPreview();
            files.show(root, Strings.getFileExtension(asset.path), Strings.getFileName(asset.path),
                (file, replace) -> UpstreamEditorAssetArchive.writeAsset(file, asset, replace));
        });
        if (asset instanceof ImageAsset image && !image.isGenerated() && image.byteHash != null) {
            row("Rename sprite path", () -> renameImage(image));
        }
        row("Delete asset", () -> ask("Delete this map asset?", () -> {
            otherAssets.remove(assetIndex);
            show(Page.ASSETS, 0);
        }));
        if (assetType == DataAssetType.sound || assetType == DataAssetType.music) {
            row("Preview audio", () -> previewAudio(asset));
        }
        if (assetType == DataAssetType.content || assetType == DataAssetType.bundle) {
            row("Write asset clipboard", () -> exportAssetClipboard(asset));
        }
    }

    private void previewAudio(DataAsset asset) {
        if (audioPreview) {
            stopAudioPreview();
            notice = "Audio preview stopped";
            return;
        }
        Fi cached = asset.getCacheFile();
        if (cached == null || !cached.exists()) {
            notice = "Missing audio data";
            return;
        }
        boolean mp3 = Strings.getFileExtension(asset.path).equalsIgnoreCase("mp3");
        int result = Arm11Audio.playAssetPreview(cached, mp3, asset.getType() == DataAssetType.music);
        audioPreview = result == 2;
        notice = switch (result) {
            case 2 -> "Playing audio preview";
            case 1 -> "Audio decoded, DSP unavailable";
            default -> "Could not preview audio";
        };
    }

    void stopAudioPreview() {
        if (audioPreview) {
            Arm11Audio.stopAssetPreview();
            audioPreview = false;
            notice = "";
        }
    }

    private void assetImportRow(String extension) {
        row("Choose ." + extension, () -> files.show(root, extension, null, (file, ignored) -> stageAsset(file)));
    }

    private void importAssetClipboard() {
        byte[] bytes;
        try {
            bytes = root.child(assetClipboard).readBytes();
        } catch (RuntimeException invalid) {
            notice = "Could not read asset clipboard";
            return;
        }
        if (replacingAsset) {
            stageAssetClipboard(otherAssets.get(assetIndex).path, bytes);
            return;
        }
        keyboard.request("Content name", "", 250, false, name -> {
            if (name.isEmpty() || !Strings.isSafeFilename(name) || unsafeContentName.matcher(name).find()
                || Vars.content.byName(name) != null) {
                notice = "Invalid or existing content name";
                return;
            }
            stageAssetClipboard(name + ".json", bytes);
        });
    }

    private void stageAssetClipboard(String path, byte[] bytes) {
        try {
            stageAsset(path, bytes);
        } catch (RuntimeException invalid) {
            notice = "Could not stage asset clipboard";
        }
    }

    private void exportAssetClipboard(DataAsset asset) {
        Fi file = root.child(assetClipboard);
        boolean replace = file.exists();
        Runnable write = () -> {
            try {
                UpstreamEditorAssetArchive.writeAsset(file, asset, replace);
                notice = "Wrote " + file.name();
            } catch (IOException | RuntimeException invalid) {
                notice = "Could not write asset clipboard";
            }
        };
        if (replace) ask("Replace asset clipboard?", write);
        else write.run();
    }

    private void stageAsset(Fi file) throws IOException {
        String path = file.name();
        if (replacingAsset) {
            path = otherAssets.get(assetIndex).path;
            if (assetType == DataAssetType.sound || assetType == DataAssetType.music) {
                int dot = path.lastIndexOf('.');
                if (dot > path.lastIndexOf('/')) path = path.substring(0, dot) + "." + file.extension();
            }
        } else if (assetType == DataAssetType.bundle && !file.extEquals("properties")) {
            path = file.nameWithoutExtension() + ".properties";
        }
        stageAsset(path, file.readBytes());
    }

    private void stageAsset(String path, byte[] bytes) {
        DataAsset candidate = UpstreamEditorAssetArchive.readAsset(assetType, contentType, path, bytes);
        if (replacingAsset) {
            otherAssets.set(assetIndex, candidate);
            show(Page.ASSET, 0);
        } else if (assetExists(assetType, candidate.path, candidate.name, null)) {
            notice = "That asset name or path exists";
            return;
        } else {
            otherAssets.add(candidate);
            show(Page.ASSETS, 0);
        }
        notice = "Asset staged";
    }

    private boolean assetExists(DataAssetType type, String path, String name, DataAsset ignored) {
        return otherAssets.contains(asset -> asset != ignored && asset.getType() == type
            && (asset.path.equalsIgnoreCase(path) || asset.name.equalsIgnoreCase(name)));
    }

    private void renameImage(ImageAsset image) {
        keyboard.request("Sprite path", image.path, 1000, false, entered -> {
            String path = entered.trim();
            if (path.isEmpty() || path.startsWith("/") || path.endsWith("/") || path.indexOf('\\') >= 0
                || path.indexOf(':') >= 0 || !DataAsset.validPath(path)) {
                notice = "Invalid sprite path";
                return;
            }
            if (!path.toLowerCase(Locale.ROOT).endsWith(".png")) path += ".png";
            String name = Strings.getFileNameWithoutExtension(path);
            if (assetExists(DataAssetType.image, path, name, image)) {
                notice = "That sprite name or path exists";
                return;
            }
            if (!path.equals(image.path)) otherAssets.set(assetIndex, new ImageAsset(path, image.byteHash));
            show(Page.ASSET, 0);
        });
    }

    private static String[] describe(DataAsset asset) {
        var lines = new ArrayList<String>();
        lines.add(asset.getFullPath());
        if (asset instanceof ContentAsset content) {
            for (String warning : content.warnings) lines.add(warning.replace("\t", "  "));
            for (String line : content.data.split("\n", -1)) lines.add(line.replace("\t", "  "));
        } else {
            Fi cached = asset.getCacheFile();
            if (cached == null || !cached.exists()) lines.add("Missing asset data");
            else if (asset.getType() == DataAssetType.bundle) {
                for (String line : cached.readString("UTF-8").split("\n", -1)) lines.add(line.replace("\t", "  "));
            } else lines.add(cached.length() + " bytes");
        }
        return lines.toArray(String[]::new);
    }

    static UpstreamCanvasTexture decodePreview(Fi file) {
        var image = new Pixmap(file);
        try {
            int longest = Math.max(image.width, image.height);
            if (longest <= 128) return new UpstreamCanvasTexture(image);
            int width = Math.max(1, 128 * image.width / longest);
            int height = Math.max(1, 128 * image.height / longest);
            var thumbnail = new Pixmap(width, height);
            try {
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        thumbnail.set(x, y, image.get(x * image.width / width, y * image.height / height));
                    }
                }
                return new UpstreamCanvasTexture(thumbnail);
            } finally {
                thumbnail.dispose();
            }
        } finally {
            image.dispose();
        }
    }

    private void stageArchive(Fi file) throws IOException {
        Seq<DataAsset> combined = allAssets();
        UpstreamEditorAssetArchive.Imported imported = UpstreamEditorAssetArchive.read(file, combined);
        if (!imported.assets().isEmpty()) {
            combined.addAll(imported.assets());
            // The stock editor sorts the combined set after ZIP import.
            combined.sort();
            draft.clear();
            otherAssets.clear();
            for (DataAsset asset : combined) {
                if (asset instanceof PatchAsset patch) draft.add(patch);
                else otherAssets.add(asset);
            }
        }
        notice = "Staged " + imported.assets().size + " assets, skipped " + imported.skipped();
    }

    private void stageSpriteArchive(Fi file) throws IOException {
        var imported = UpstreamEditorAssetArchive.readSprites(file, otherAssets);
        if (!imported.assets().isEmpty()) {
            var sprites = otherAssets.select(asset -> asset instanceof ImageAsset image
                && (!image.isGenerated() || !imported.assets().contains(replacement -> replacement.name.equals(image.name))));
            sprites.addAll(imported.assets());
            sprites.sort();
            otherAssets.removeAll(asset -> asset instanceof ImageAsset);
            otherAssets.addAll(sprites);
        }
        notice = "Staged " + imported.assets().size + " sprites, skipped " + imported.skipped();
    }

    private Seq<DataAsset> allAssets() {
        var result = new Seq<DataAsset>(draft.size + otherAssets.size);
        result.addAll(draft);
        result.addAll(otherAssets);
        return result;
    }

    private void apply() {
        if (!changed()) {
            close();
            return;
        }
        if (data != Vars.state.data || !sameAssets(data.getAllAssets(), originalAssets)) {
            notice = "Live map assets changed";
            return;
        }
        boolean patchesOnly = sameAssets(otherAssets, originalAssets.select(asset -> asset.getType() != DataAssetType.patch));
        var previousBlocks = data.getContent().isEmpty() ? null : Vars.content.blocks().copy();
        try {
            if (patchesOnly) data.reloadPatches(draft);
            else {
                data.load(allAssets());
                DataPatcher.fixContentArrays();
            }
        } catch (RuntimeException failure) {
            if (patchesOnly) data.reloadPatches(original);
            else {
                data.load(originalAssets);
                DataPatcher.fixContentArrays();
            }
            notice = "Could not apply data patches";
            return;
        } finally {
            if (previousBlocks != null && Vars.editor instanceof Arm11MapEditor editor) {
                editor.rebindDraftBlocks(previousBlocks);
            }
        }
        edited.run();
        int warnings = 0;
        for (PatchAsset patch : draft) warnings += patch.warnings.size;
        System.out.println("UPSTREAM_NATIVE_EDITOR_PATCHES applied=" + draft.size + " warnings=" + warnings);
        var content = data.getContent();
        if (!content.isEmpty()) {
            int loaded = content.count(asset -> asset.content != null && !asset.errored);
            System.out.println("UPSTREAM_NATIVE_EDITOR_CONTENT loaded=" + loaded + " total=" + content.size);
        }
        close();
    }

    private boolean changed() {
        return !sameAssets(originalAssets, allAssets());
    }

    private static boolean sameAssets(Seq<? extends DataAsset> first, Seq<? extends DataAsset> second) {
        if (first.size != second.size) return false;
        for (int i = 0; i < first.size; i++) if (first.get(i) != second.get(i)) return false;
        return true;
    }

    private void close() {
        stopAudioPreview();
        original = draft = null;
        originalAssets = otherAssets = null;
        data = null;
        confirmed = null;
        menu = null;
        rows.clear();
    }

    private void ask(String message, Runnable action) {
        stopAudioPreview();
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
                    if (changed()) ask("Discard staged map assets?", this::close);
                    else close();
                }
                case PATCH -> show(Page.PATCHES, 0);
                case IMPORT -> show(replacement < 0 ? Page.PATCHES : Page.PATCH, 0);
                case SOURCE, WARNINGS -> show(Page.PATCH, 0);
                case ARCHIVE, TYPES -> show(Page.PATCHES, 0);
                case ASSETS -> show(Page.TYPES, 0);
                case ASSET, CONTENT_TYPES, SPRITE_ARCHIVE -> show(Page.ASSETS, 0);
                case ASSET_IMPORT -> show(replacingAsset ? Page.ASSET
                    : assetType == DataAssetType.content ? Page.CONTENT_TYPES : Page.ASSETS, 0);
                case ASSET_INSPECT -> show(Page.ASSET, 0);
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
        if (audioPreview && !Arm11Audio.updateAssetPreview()) {
            audioPreview = false;
            notice = "Audio preview finished";
        }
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
        if (spritePreview != null && confirmed == null) target.linkedAssetPreview(spritePreview);
    }
}
