import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;

import arc.files.Fi;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Lines;
import arc.struct.IntSeq;
import arc.struct.Seq;
import mindustry.Vars;
import mindustry.entities.units.BuildPlan;
import mindustry.game.Schematic;
import mindustry.gen.Unit;
import mindustry.graphics.Pal;
import mindustry.input.Placement;
import port.input.LinkedWorldCamera;
import port.input.WorldDraftGesture;

/** Native Build library, stock World copies and placement against the original build queue. */
final class UpstreamNativeSchematics {
    private enum Panel { LIBRARY, DETAILS, REQUIREMENTS, TRANSFORMS, METADATA }
    private enum Mode { NONE, COPY, PLACE }
    private record Confirmation(String question, Runnable accept) {}
    private record Metadata(String name, String description, String tags) {}
    private record Entry(Fi file, String name) {}

    private static final int rowsPerPage = 6;
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private static final List<String> transformRows = List.of("Rotate left", "Rotate right", "Mirror horizontally",
        "Mirror vertically");
    private final WorldDraftGesture copy = new WorldDraftGesture();
    private final UpstreamNativeTextEntry.Editor editor;
    private final UpstreamNativeFilePicker files;
    private final List<Entry> entries = new ArrayList<>();
    private final IntSeq overlay = new IntSeq();
    private List<String> requirements = List.of();
    private UpstreamSchematicPlacement storage;
    private Fi directory, selectedFile;
    private Panel panel;
    private Mode mode = Mode.NONE;
    private Schematic selected;
    private boolean capturedDetails, enteredPlacement, confirmFocus;
    private String placementName, query = "", notice = "";
    private long fileSize, fileModified;
    private Confirmation confirmation;
    private Metadata metadata, originalMetadata;
    private int libraryFocus, focus;
    private Seq<BuildPlan> template = new Seq<>(), preview = new Seq<>();
    private Unit previewUnit;
    private int previewX, previewY, previewTiles, previewQueue;

    UpstreamNativeSchematics(BiFunction<String, Integer, String> editor) {
        this(UpstreamNativeTextEntry.immediate(editor), new Fi("/"));
    }

    UpstreamNativeSchematics(BiFunction<String, Integer, String> editor, Fi fileRoot) {
        this(UpstreamNativeTextEntry.immediate(editor), fileRoot);
    }

    UpstreamNativeSchematics(UpstreamNativeTextEntry.Editor editor) {
        this(editor, new Fi("/"));
    }

    private UpstreamNativeSchematics(UpstreamNativeTextEntry.Editor editor, Fi fileRoot) {
        this.editor = editor;
        files = new UpstreamNativeFilePicker(fileRoot, editor);
    }

    private UpstreamSchematicPlacement storage() {
        if (storage == null || !Vars.schematicDirectory.equals(directory)) {
            directory = Vars.schematicDirectory;
            storage = new UpstreamSchematicPlacement(directory);
        }
        return storage;
    }

    boolean panelOpen() {
        return panel != null;
    }

    boolean worldActive() {
        return mode != Mode.NONE;
    }

    boolean copying() {
        return mode == Mode.COPY;
    }

    boolean captured() {
        return copying() && copy.captured();
    }

    boolean takePlacementEntry() {
        boolean entered = enteredPlacement;
        enteredPlacement = false;
        return entered;
    }

    void interrupt(boolean touching) {
        copy.interrupt(touching);
    }

    void release() {
        copy.release();
    }

    void reset() {
        panel = null;
        mode = Mode.NONE;
        selected = null;
        selectedFile = null;
        confirmation = null;
        files.close();
        enteredPlacement = false;
        copy.cancel();
        template.clear();
        clearPreview();
    }

    void beginCopy() {
        if (!Vars.state.rules.schematicsAllowed) return;
        panel = null;
        mode = Mode.COPY;
        copy.cancel();
        notice = "";
        System.out.println("UPSTREAM_NATIVE_SCHEMATIC_COPY");
    }

    void beginTouch(int x, int y) {
        if (copying()) copy.beginTouch(x, y);
    }

    void extend(int x, int y) {
        if (copying()) copy.extend(x, y);
    }

    void backWorld() {
        if (copying() && copy.endpoints() != null) copy.cancel();
        else leaveWorld();
        notice = "";
    }

    void leaveWorld() {
        mode = Mode.NONE;
        copy.cancel();
        notice = "";
    }

    void transformMenu() {
        if (mode != Mode.PLACE) return;
        panel = Panel.TRANSFORMS;
        focus = 0;
    }

    void rotate(int direction) {
        if (mode == Mode.PLACE) {
            UpstreamSchematicTransforms.rotate(template, direction);
            clearPreview();
        }
    }

    void showLibrary() {
        reload();
        panel = Panel.LIBRARY;
        focus = libraryFocus;
        notice = "";
        System.out.println("UPSTREAM_NATIVE_SCHEMATICS_LIBRARY entries=" + entries.size());
    }

    private void reload() {
        entries.clear();
        String filter = query.toLowerCase(Locale.ROOT);
        for (var file : storage().libraryFiles()) {
            String display = UpstreamSchematicPlacement.readDisplayName(file);
            String name = display == null ? file.nameWithoutExtension() : display;
            if (name.toLowerCase(Locale.ROOT).contains(filter)) entries.add(new Entry(file, name));
        }
        libraryFocus = Math.min(libraryFocus, entries.size() + 2);
    }

    Seq<BuildPlan> worldAction(Unit unit, int x, int y) {
        var queued = new Seq<BuildPlan>();
        if (!Vars.state.rules.schematicsAllowed) {
            notice = "Schematics are disabled";
            return queued;
        }
        if (copying()) {
            if (copy.endpoints() == null) copy.anchor(x, y);
            else if (!copy.captured()) {
                var bounds = copy.endpoints();
                var schematic = storage().stock().create(bounds.startX(), bounds.startY(), bounds.endX(), bounds.endY(),
                    Vars.player.team());
                if (schematic.tiles.isEmpty()) {
                    notice = "No buildings in selection";
                } else {
                    selected = schematic;
                    selectedFile = null;
                    capturedDetails = true;
                    panel = Panel.DETAILS;
                    focus = 0;
                    notice = "";
                    System.out.println("UPSTREAM_NATIVE_SCHEMATIC_CAPTURE width=" + selected.width
                        + " height=" + selected.height + " blocks=" + selected.tiles.size);
                }
            }
        } else if (mode == Mode.PLACE && unit != null && unit.canBuild()) {
            var plans = preview(unit, x, y, true);
            for (var plan : plans) {
                if (!plan.cachedValid) continue;
                plan.block.onNewPlan(plan);
                UpstreamLiveBuildControls.queuePlan(unit, plan, plan.block, plan.rotation);
                queued.add(plan);
            }
            clearPreview();
            notice = queued.isEmpty() ? "No valid plans here" : "Queued " + queued.size;
            System.out.println("UPSTREAM_NATIVE_SCHEMATIC_SUBMIT plans=" + queued.size);
        }
        return queued;
    }

    private Seq<BuildPlan> preview(Unit unit, int x, int y, boolean validate) {
        if (unit == null || !unit.canBuild() || !Vars.state.rules.schematicsAllowed) return new Seq<>();
        int tiles = Vars.world.tileChanges, queue = unit.plans().size;
        if (!validate && unit == previewUnit && x == previewX && y == previewY
            && tiles == previewTiles && queue == previewQueue) return preview;
        preview.clear();
        for (var original : template) {
            preview.add(new BuildPlan(original.x + x, original.y + y, original.rotation, original.block, original.config));
        }
        storage().checkPreview(unit, preview);
        previewX = x;
        previewY = y;
        previewTiles = tiles;
        previewQueue = queue;
        previewUnit = unit;
        return preview;
    }

    private void clearPreview() {
        preview.clear();
        previewUnit = null;
    }

    void input(int pressed, int touch) {
        if (files.open()) {
            files.input(pressed, touch);
            return;
        }
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        boolean back = (pressed & b) != 0 || (footer && x >= 80 && x < 240);
        if (confirmation != null) {
            if ((pressed & left) != 0) confirmFocus = false;
            if ((pressed & right) != 0) confirmFocus = true;
            boolean confirmed = touch >= 0 && y >= 110 && y < 150;
            if (confirmed) confirmFocus = x >= 160;
            if (back || confirmed || (pressed & a) != 0) {
                var pending = confirmation;
                confirmation = null;
                if (!back && confirmFocus) pending.accept().run();
            }
            return;
        }
        if (back) {
            switch (panel) {
                case DETAILS -> {
                    if (capturedDetails) panel = null;
                    else showLibrary();
                }
                case REQUIREMENTS -> {
                    panel = Panel.DETAILS;
                    focus = 1;
                }
                case METADATA -> leaveMetadata();
                default -> panel = null;
            }
            return;
        }
        if (panel == Panel.LIBRARY && (pressed & (1 << 11)) != 0) {
            importFile();
            return;
        }

        if (panel == Panel.LIBRARY && (pressed & (1 << 10)) != 0) {
            openEntry(focus);
            return;
        }
        int size = rows();
        if (size == 0) return;
        focus = Math.min(focus, size - 1);
        int page = focus / rowsPerPage;
        int step = ((pressed & right) != 0 || (footer && x >= 240) ? 1 : 0)
            - ((pressed & left) != 0 || (footer && x < 80) ? 1 : 0);
        if (step != 0) {
            focus = Math.max(0, Math.min((size - 1) / rowsPerPage, page + step)) * rowsPerPage;
            rememberFocus();
            return;
        }
        focus = Math.floorMod(focus + ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0), size);
        int row = (y - 54) / 26, index = page * rowsPerPage + row;
        boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= 54 && row < rowsPerPage && index < size
            && y < 54 + row * 26 + 24;
        if (hit) focus = index;
        rememberFocus();
        if ((!hit && (pressed & a) == 0) || !enabled(focus)) return;

        switch (panel) {
            case LIBRARY -> libraryAction(focus, !hit);
            case DETAILS -> detailAction(focus);
            case TRANSFORMS -> {
                if (focus < 2) rotate(focus == 0 ? 1 : -1);
                else {
                    UpstreamSchematicTransforms.mirror(template, focus == 2);
                    clearPreview();
                }
            }
            case REQUIREMENTS -> { }
            case METADATA -> metadataAction(focus);
        }
    }

    private void rememberFocus() {
        if (panel == Panel.LIBRARY) libraryFocus = focus;
    }

    private void search() {
        editor.request("Search schematics", query, 100, false, answer -> {
            query = answer.trim();
            libraryFocus = focus = 0;
            reload();
        });
    }

    private void libraryAction(int row, boolean quickPlace) {
        if (row == 0) {
            search();
        } else if (row == 1) {
            try {
                storage().importClipboard();
                reload();
                notice = "Imported stock schematic";
            } catch (IOException | RuntimeException error) {
                notice = "Could not import clipboard.txt";
            }
        } else if (row == entries.size() + 2) {
            importFile();
        } else if (openEntry(row) && quickPlace && Vars.state.rules.schematicsAllowed) {
            detailAction(0);
        }
    }

    private boolean openEntry(int row) {
        int entryIndex = row - 2;
        if (entryIndex < 0 || entryIndex >= entries.size()) return false;
        var entry = entries.get(entryIndex);
        try {
            selected = UpstreamSchematicPlacement.readSchematic(entry.file());
            rememberFile(entry.file());
            panel = Panel.DETAILS;
            focus = 0;
            capturedDetails = false;
            notice = "";
            return true;
        } catch (IOException | RuntimeException error) {
            notice = "Unreadable schematic";
            return false;
        }
    }

    private void detailAction(int row) {
        switch (row) {
            case 0 -> {
                template = storage().stock().toPlans(selected, 0, 0);
                if (template.isEmpty()) {
                    notice = "No unlocked blocks in schematic";
                    return;
                }
                clearPreview();
                mode = Mode.PLACE;
                placementName = selected.name();
                panel = null;
                copy.cancel();
                enteredPlacement = true;
                notice = "";
                System.out.println("UPSTREAM_NATIVE_SCHEMATIC_PREVIEW plans=" + template.size);
            }
            case 1 -> {
                requirements = requirements();
                panel = Panel.REQUIREMENTS;
                focus = 0;
            }
            case 2 -> {
                if (selectedFile == null) {
                    editor.request("Save schematic", "", 100, false, name -> {
                        if (!name.isBlank()) save(name.trim(), false);
                    });
                } else {
                    if (storage().hasClipboard()) ask("Overwrite clipboard.txt?", this::exportClipboard);
                    else exportClipboard();
                }
            }
            case 3 -> {
                originalMetadata = new Metadata(selected.name(), selected.description(), selected.labels.toString(", "));
                metadata = originalMetadata;
                panel = Panel.METADATA;
                focus = 0;
                notice = "";
            }
            case 4 -> files.show(directory.parent(), Vars.schematicExtension, selectedFile.name(), (destination, replace) -> {
                checkSelectedFile();
                storage().exportFile(selectedFile, destination, replace);
                notice = "Exported " + destination.name();
            });
            case 5 -> ask("Delete " + selected.name() + "?", this::deleteSelected);
        }
    }

    private void ask(String question, Runnable accept) {
        confirmation = new Confirmation(question, accept);
        confirmFocus = false;
    }

    private void rememberFile(Fi file) {
        selectedFile = file;
        fileSize = file.file().length();
        fileModified = file.file().lastModified();
    }

    private void checkSelectedFile() throws IOException {
        var file = selectedFile.file();
        if (!file.isFile() || file.length() != fileSize || file.lastModified() != fileModified) {
            throw new IOException("Schematic changed. Reopen it from the library.");
        }
    }

    private void importFile() {
        files.show(directory.parent(), Vars.schematicExtension, null, (source, ignored) -> {
            storage().importFile(source);
            reload();
            focus = libraryFocus;
            notice = "Imported " + source.name();
        });
    }

    private void exportClipboard() {
        try {
            checkSelectedFile();
            storage().exportClipboard(selectedFile);
            notice = "Exported clipboard.txt";
        } catch (IOException | RuntimeException error) {
            notice = "Could not export schematic";
        }
    }

    private void deleteSelected() {
        try {
            checkSelectedFile();
            storage().deleteLibraryFile(selectedFile);
            selectedFile = null;
            selected = null;
            showLibrary();
            notice = "Schematic deleted";
        } catch (IOException | RuntimeException error) {
            notice = "Could not delete schematic. Reopen from the library.";
        }
    }

    private void metadataAction(int row) {
        if (row == 4) {
            leaveMetadata();
        } else if (row == 3) {
            try {
                checkSelectedFile();
                var labels = selected.labels;
                if (!metadata.tags().equals(originalMetadata.tags())) {
                    labels = new Seq<>();
                    for (String label : metadata.tags().split(",")) {
                        var name = label.trim();
                        if (!name.isEmpty() && !labels.contains(name)) labels.add(name);
                    }
                }
                storage().updateMetadata(selectedFile, metadata.name().trim(), metadata.description(), labels);
                rememberFile(selectedFile);
                selected = UpstreamSchematicPlacement.readSchematic(selectedFile);
                reload();
                closeMetadata();
                notice = "Schematic metadata saved";
            } catch (IOException | RuntimeException error) {
                notice = "Could not save. Enter a name or reopen the schematic.";
            }
        } else {
            String title = row == 0 ? "Schematic name" : row == 1 ? "Schematic description" : "Schematic tags";
            editor.request(title, metadataValue(row), row == 0 ? 100 : 500, row == 1, text -> {
                metadata = switch (row) {
                    case 0 -> new Metadata(text, metadata.description(), metadata.tags());
                    case 1 -> new Metadata(metadata.name(), text, metadata.tags());
                    default -> new Metadata(metadata.name(), metadata.description(), text);
                };
                notice = "";
            });
        }
    }

    private String metadataValue(int row) {
        return switch (row) {
            case 0 -> metadata.name();
            case 1 -> metadata.description();
            default -> metadata.tags();
        };
    }

    private void leaveMetadata() {
        if (metadata.equals(originalMetadata)) closeMetadata();
        else ask("Discard metadata edits?", this::closeMetadata);
    }

    private void closeMetadata() {
        panel = Panel.DETAILS;
        focus = 3;
        originalMetadata = metadata = null;
        notice = "";
    }

    private List<String> requirements() {
        var rows = new ArrayList<String>();
        for (var cost : selected.requirements()) {
            int needed = Math.round(cost.amount * Vars.state.rules.buildCostMultiplier);
            var core = Vars.player.team().core();
            boolean fits = Vars.state.rules.isInfiniteResources(Vars.player.team())
                || (core != null && core.items.get(cost.item) >= needed);
            rows.add(cost.item.localizedName + "  " + needed + (fits ? "" : "  short"));
        }
        if (rows.isEmpty()) rows.add("No item requirements");
        return rows;
    }

    private void save(String name, boolean replace) {
        try {
            var file = storage().writeCapture(selected, name, old -> {
                if (replace) return true;
                ask("Replace " + old + "?", () -> save(name, true));
                return false;
            });
            if (file != null) {
                rememberFile(file);
                reload();
                notice = "Saved " + selected.name();
                System.out.println("UPSTREAM_NATIVE_SCHEMATIC_SAVE file=" + file.name());
            }
        } catch (IOException | RuntimeException error) {
            notice = "Could not save schematic";
        }
    }

    private int rows() {
        return switch (panel) {
            case LIBRARY -> 3 + entries.size();
            case DETAILS -> selectedFile == null ? 3 : 6;
            case REQUIREMENTS -> requirements.size();
            case TRANSFORMS -> transformRows.size();
            case METADATA -> 5;
        };
    }

    private boolean enabled(int row) {
        return panel != Panel.REQUIREMENTS && (panel != Panel.DETAILS || row != 0 || Vars.state.rules.schematicsAllowed);
    }

    private String label(int row) {
        return switch (panel) {
            case LIBRARY -> switch (row) {
                case 0 -> "Search";
                case 1 -> "Import clipboard.txt";
                default -> row == entries.size() + 2 ? "Import .msch file" : entries.get(row - 2).name();
            };
            case DETAILS -> switch (row) {
                case 0 -> Vars.state.rules.schematicsAllowed ? "Place preview" : "Schematics disabled here";
                case 1 -> "Requirements";
                case 2 -> selectedFile == null ? "Save schematic" : "Export clipboard.txt";
                case 3 -> "Edit metadata";
                case 4 -> "Export .msch file";
                default -> "Delete schematic";
            };
            case REQUIREMENTS -> requirements.get(row);
            case TRANSFORMS -> transformRows.get(row);
            case METADATA -> switch (row) {
                case 0 -> "Name  " + metadata.name();
                case 1 -> "Description  " + metadata.description().replace('\n', ' ');
                case 2 -> "Tags  " + metadata.tags();
                case 3 -> "Apply metadata";
                default -> "Cancel";
            };
        };
    }

    void draw(UpstreamTerrainRenderProbe target) {
        if (files.open()) {
            files.draw(target);
            return;
        }
        int size = rows(), first = focus / rowsPerPage * rowsPerPage, enabled = 0;
        var labels = new ArrayList<String>();
        for (int row = first; row < Math.min(first + rowsPerPage, size); row++) {
            labels.add(label(row));
            if (enabled(row)) enabled |= 1 << (row - first);
        }
        String title = switch (panel) {
            case LIBRARY -> query.isEmpty() ? "Schematics" : "Schematics  /  " + query;
            case DETAILS -> (selectedFile == null ? "Copied area" : selected.name()) + "  "
                + selected.width + "x" + selected.height;
            case REQUIREMENTS -> "Requirements";
            case TRANSFORMS -> "Transform schematic";
            case METADATA -> "Schematic metadata  /  Separate tags with commas";
        };
        target.linkedSession(labels, title, notice, focus - first, first > 0, first + rowsPerPage < size,
            confirmation == null ? "" : confirmation.question(), confirmFocus, enabled);
    }

    void drawWorld(UpstreamTerrainRenderProbe target, LinkedWorldCamera.View camera, Unit unit, int x, int y,
                   boolean following, float zoom) {
        if (copying()) {
            var points = copy.endpoints();
            if (points != null) {
                var area = Placement.normalizeArea(points.startX(), points.startY(), points.endX(), points.endY(),
                    0, false, Vars.maxSchematicSize);
                float size = Vars.tilesize;
                Lines.stroke(1f, Pal.accent);
                Lines.rect((area.x - 0.5f) * size, (area.y - 0.5f) * size,
                    (area.x2 - area.x + 1) * size, (area.y2 - area.y + 1) * size);
                Draw.reset();
            }
            target.linkedWorldControls(zoom, following, x * Vars.tilesize, y * Vars.tilesize, Vars.tilesize, false);
            String caption = notice.isEmpty() ? (points == null ? "Copy area  /  Set first corner" : "Copy area  /  Choose end") : notice;
            target.linkedTargetFooter(caption, points == null ? "Set start" : "Review copy", !copy.captured());
            return;
        }

        overlay.clear();
        int count = 0;
        for (var plan : preview(unit, x, y, false)) {
            if (plan.cachedValid) count++;
            int size = plan.block.size * Vars.tilesize;
            int px = Math.round(plan.drawx()), py = Math.round(plan.drawy());
            if (px + size < camera.left() || px - size >= camera.left() + camera.width()
                || py + size < camera.bottom() || py - size >= camera.bottom() + camera.height()) continue;
            overlay.add(px);
            overlay.add(py);
            overlay.add(size);
            overlay.add(plan.cachedValid ? 1 : 0);
        }
        if (overlay.size > 0) target.linkedDraft(overlay.items, overlay.size / 4);
        target.linkedWorldControls(zoom, following, x * Vars.tilesize, y * Vars.tilesize, Vars.tilesize, false);
        target.linkedSchematicFooter(notice.isEmpty() ? placementName : notice, count);
    }
}
