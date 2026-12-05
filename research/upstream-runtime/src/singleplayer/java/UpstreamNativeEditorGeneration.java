import java.util.ArrayList;
import java.util.Locale;

import arc.Core;
import arc.files.Fi;
import arc.math.Mathf;
import arc.math.Rand;
import arc.struct.Seq;
import arc.util.serialization.Jval;
import mindustry.Vars;
import mindustry.editor.Arm11MapEditor;
import mindustry.io.JsonIO;
import mindustry.maps.Maps;
import mindustry.maps.filters.Arm11FilterOptions;
import mindustry.maps.filters.GenerateFilter;
import mindustry.maps.filters.LogicFilter;
import mindustry.maps.filters.MirrorFilter;

/** Edits stock generation filters stored as map metadata. */
final class UpstreamNativeEditorGeneration {
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private static final int pageSize = 6;
    private static final Fi clipboard = new Fi("/3ds/min3dstry/generation-clipboard.json");
    private enum Page { LIST, ADD, FILTER, CONTENT, TRANSFER, PREVIEW }
    private record Row(String label, Runnable action) {}

    private final Arm11MapEditor editor;
    private final Runnable changed;
    private final UpstreamNativeTextEntry keyboard = new UpstreamNativeTextEntry();
    private final ArrayList<Row> rows = new ArrayList<>();
    private Seq<GenerateFilter> draft;
    private UpstreamNativeGenerationPreview preview;
    private String baseline, heading, notice, prompt, search;
    private Page page;
    private int focus, listFocus, optionFocus, selected;
    private int previewSeed;
    private boolean confirmFocus;
    private Runnable confirmation;

    UpstreamNativeEditorGeneration(Arm11MapEditor editor, Runnable changed) {
        this.editor = editor;
        this.changed = changed;
    }

    boolean open() { return draft != null; }

    boolean show() {
        try {
            String original = editor.tags.get("genfilters", "");
            draft = original.isEmpty() ? Vars.maps.readFilters("") : read(original);
            baseline = JsonIO.write(draft);
            listFocus = optionFocus = selected = 0;
            previewSeed = Mathf.random(999999999);
            list();
            return true;
        } catch (RuntimeException invalid) {
            close();
            return false;
        }
    }

    private void close() {
        draft = null;
        preview = null;
        baseline = null;
        confirmation = null;
        rows.clear();
        keyboard.dismiss();
    }

    private void begin(Page page, String heading, int focus) {
        this.page = page;
        this.heading = heading;
        this.focus = focus;
        rows.clear();
        notice = "";
    }

    private void row(String label, Runnable command) {
        rows.add(new Row(label, command));
    }

    private void list() {
        begin(Page.LIST, "Generation filters", listFocus);
        row("Apply filters", this::apply);
        row("Add filter", this::chooseFilter);
        row("Import / Export", this::transfer);
        for (int i = 0; i < draft.size; i++) {
            int index = i;
            row((index + 1) + "  " + draft.get(index).name(), () -> {
                selected = index;
                optionFocus = 0;
                filter();
            });
        }
        focus = Math.min(focus, rows.size() - 1);
    }

    private void apply() {
        String serialized = JsonIO.write(draft);
        if (!serialized.equals(baseline)) {
            // MapInfoDialog stores the graph with neutral seeds. The stock loader seeds a playthrough.
            draft.each(filter -> filter.seed = 0);
            editor.tags.put("genfilters", JsonIO.write(draft));
            changed.run();
            System.out.println("UPSTREAM_NATIVE_EDITOR_GENERATION_APPLIED count=" + draft.size);
        }
        close();
    }

    private void chooseFilter() {
        begin(Page.ADD, "Add generation filter", 0);
        for (var provider : Maps.allFilterTypes) row(provider.get().name(), () -> {
            selected = draft.size;
            draft.add(provider.get());
            optionFocus = 0;
            filter();
        });
    }

    private void filter() {
        var filter = draft.get(selected);
        begin(Page.FILTER, (selected + 1) + "  " + filter.name(), optionFocus);
        listFocus = selected + 3;
        if (filter instanceof LogicFilter logic) row("Logic code", () -> {
            String source = logic.code == null ? "" : logic.code;
            keyboard.request("Generation logic", source, Math.max(UpstreamProcessorConfiguration.MAX_SOURCE_BYTES,
                source.length()), true, value -> {
                    if (!source.equals(value)) logic.code = value;
                    filter();
                });
        });
        for (var option : Arm11FilterOptions.describe(filter)) {
            if (option instanceof Arm11FilterOptions.Number value) numeric(value);
            else if (option instanceof Arm11FilterOptions.Toggle value) toggle(value);
            else if (option instanceof Arm11FilterOptions.Content value) {
                row(name(value.name()) + "  " + value.get().get().localizedName, () -> {
                    search = "";
                    content(value);
                });
            }
        }
        if (filter instanceof MirrorFilter mirror) {
            numeric(new Arm11FilterOptions.Number("axis-x", () -> mirror.axisX, value -> mirror.axisX = value, 0, 1, 0));
            numeric(new Arm11FilterOptions.Number("axis-y", () -> mirror.axisY, value -> mirror.axisY = value, 0, 1, 0));
        }
        if (selected > 0) row("Move earlier", () -> move(-1));
        if (selected + 1 < draft.size) row("Move later", () -> move(1));
        row("Duplicate filter", () -> {
            draft.insert(++selected, filter.copy());
            filter();
        });
        row("Remove filter", () -> ask("Remove this filter?", () -> {
            draft.remove(selected);
            list();
        }));
        focus = Math.min(focus, rows.size() - 1);
    }

    private static String name(String name) {
        return switch (name) {
            case "axis-x" -> "Mirror axis X (0–1)";
            case "axis-y" -> "Mirror axis Y (0–1)";
            default -> Core.bundle.get("filter.option." + name, name);
        };
    }

    private void numeric(Arm11FilterOptions.Number option) {
        String label = name(option.name());
        String current = Float.toString(option.get().get());
        row(label + "  " + current, () -> keyboard.request(label, current, 32, false, edited -> {
            try {
                float value = Float.parseFloat(edited.trim());
                if (!Float.isFinite(value) || value < option.min() || value > option.max()) throw new NumberFormatException();
                if (value != option.get().get()) {
                    if (option.step() >= 1f) {
                        value = option.min() + Math.round((value - option.min()) / option.step()) * option.step();
                    }
                    option.set().get(value);
                }
                filter();
            } catch (NumberFormatException invalid) {
                notice = "Enter " + option.min() + " to " + option.max();
            }
        }));
    }

    private void toggle(Arm11FilterOptions.Toggle option) {
        row(name(option.name()) + (option.get().get() ? "  On" : "  Off"), () -> {
            option.set().get(!option.get().get());
            filter();
        });
    }

    private void content(Arm11FilterOptions.Content option) {
        begin(Page.CONTENT, name(option.name()), 0);
        row("Search  " + search, () -> keyboard.request("Find blocks", search, 120, false, value -> {
            search = value.trim();
            content(option);
        }));
        String query = search.toLowerCase(Locale.ROOT);
        for (var block : Vars.content.blocks()) {
            if (!option.choices().get(block) || !block.localizedName.toLowerCase(Locale.ROOT).contains(query)
                && !block.name.toLowerCase(Locale.ROOT).contains(query)) continue;
            row(block.localizedName, () -> {
                option.set().get(block);
                filter();
            });
        }
    }

    private void move(int delta) {
        draft.swap(selected, selected + delta);
        selected += delta;
        optionFocus = 0;
        filter();
    }

    private void transfer() {
        begin(Page.TRANSFER, "Generation clipboard", 0);
        row("Import generation-clipboard.json", this::importClipboard);
        row("Export generation-clipboard.json", () -> {
            if (clipboard.exists()) ask("Overwrite generation clipboard?", this::exportClipboard);
            else exportClipboard();
        });
        row("Clear filters", () -> ask("Clear the staged filters?", () -> replace(new Seq<>())));
        row("Restore stock defaults", () -> ask("Replace the staged filters?", () -> replace(Vars.maps.readFilters(""))));
        row("Preview terrain", this::preview);
        row("Randomize preview", () -> {
            previewSeed = Mathf.random(999999999);
            preview();
        });
    }

    private void preview() {
        try {
            var random = new Rand(previewSeed);
            var filters = draft.map(filter -> {
                var copy = filter.copy();
                copy.seed = random.random(999999999);
                return copy;
            });
            preview = new UpstreamNativeGenerationPreview(editor, filters);
            begin(Page.PREVIEW, "Generation preview", 0);
            System.out.println("UPSTREAM_NATIVE_EDITOR_GENERATION_PREVIEW filters=" + filters.size);
        } catch (RuntimeException failure) {
            notice = "Could not preview these filters";
        }
    }

    @SuppressWarnings("unchecked")
    private static Seq<GenerateFilter> read(String text) {
        if (!Jval.read(text).isArray()) throw new IllegalArgumentException("Expected stock filter array");
        Seq<?> values = JsonIO.read(Seq.class, text);
        for (Object value : values) if (!(value instanceof GenerateFilter)) {
            throw new IllegalArgumentException("Invalid stock filter");
        }
        return (Seq<GenerateFilter>)values;
    }

    private void importClipboard() {
        try {
            if (!clipboard.exists() || clipboard.isDirectory() || clipboard.length() > 4L * 1024 * 1024) {
                throw new IllegalArgumentException();
            }
            var imported = read(clipboard.readString("UTF-8"));
            ask("Replace the staged filters?", () -> replace(imported));
        } catch (RuntimeException invalid) {
            notice = "Could not import generation clipboard";
        }
    }

    private void exportClipboard() {
        try {
            clipboard.writeString(JsonIO.write(draft), false, "UTF-8");
            notice = "Generation clipboard saved";
        } catch (RuntimeException invalid) {
            notice = "Could not save generation clipboard";
        }
    }

    private void replace(Seq<GenerateFilter> next) {
        draft = next;
        listFocus = 0;
        list();
    }

    private void ask(String prompt, Runnable action) {
        this.prompt = prompt;
        confirmation = action;
        confirmFocus = false;
    }

    void input(int pressed, int touch) {
        if (keyboard.open()) {
            keyboard.input(pressed, touch);
            return;
        }
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        boolean back = (pressed & b) != 0 || footer && x >= 80 && x < 240;
        if (confirmation != null) {
            if ((pressed & left) != 0) confirmFocus = false;
            if ((pressed & right) != 0) confirmFocus = true;
            boolean hit = touch >= 0 && y >= 110 && y < 150;
            if (hit) confirmFocus = x >= 160;
            if (back || hit || (pressed & a) != 0) {
                Runnable action = confirmation;
                confirmation = null;
                if (!back && confirmFocus) action.run();
            }
            return;
        }
        if (back) {
            switch (page) {
                case CONTENT -> filter();
                case ADD, FILTER, TRANSFER -> list();
                case PREVIEW -> {
                    preview = null;
                    transfer();
                }
                case LIST -> {
                    if (baseline.equals(JsonIO.write(draft))) close();
                    else ask("Discard generation changes?", this::close);
                }
            }
            return;
        }
        if (rows.isEmpty()) return;
        int start = focus / pageSize;
        int step = ((pressed & right) != 0 || footer && x >= 240 ? 1 : 0)
            - ((pressed & left) != 0 || footer && x < 80 ? 1 : 0);
        if (step != 0) {
            focus = Math.max(0, Math.min(start + step, (rows.size() - 1) / pageSize)) * pageSize;
            return;
        }
        focus = Math.floorMod(focus + ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0), rows.size());
        int row = (y - 54) / 26;
        int index = start * pageSize + row;
        boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= 54 && row < pageSize
            && index < rows.size() && y < 54 + row * 26 + 24;
        if (hit) focus = index;
        if (hit || (pressed & a) != 0) {
            if (page == Page.FILTER) optionFocus = focus;
            rows.get(focus).action().run();
        }
    }

    void draw(UpstreamTerrainRenderProbe target) {
        if (keyboard.open()) {
            target.linkedKeyboard(keyboard.labels(), keyboard.focus(), keyboard.fits());
            return;
        }
        int start = focus / pageSize * pageSize;
        var labels = new ArrayList<String>(pageSize);
        for (int i = start; i < rows.size() && i < start + pageSize; i++) labels.add(rows.get(i).label());
        target.linkedSession(labels, heading, notice, rows.isEmpty() ? -1 : focus - start, start > 0,
            start + pageSize < rows.size(), confirmation == null ? "" : prompt, confirmFocus);
        if (preview != null) preview.draw(target);
    }
}
