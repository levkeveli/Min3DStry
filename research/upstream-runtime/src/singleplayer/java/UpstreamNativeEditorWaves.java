import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import arc.files.Fi;
import arc.math.geom.Point2;
import arc.struct.Seq;
import arc.util.serialization.JsonReader;
import arc.util.serialization.JsonValue;
import arc.util.serialization.JsonWriter;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.content.StatusEffects;
import mindustry.content.UnitTypes;
import mindustry.editor.Arm11MapEditor;
import mindustry.game.SpawnGroup;
import mindustry.game.Team;
import mindustry.game.Waves;
import mindustry.type.UnitType;

/** Lower-screen editor for the stock WaveInfoDialog spawn-group fields. */
final class UpstreamNativeEditorWaves {
    private static final int A = 1, B = 2, LEFT = 1 << 5, RIGHT = 1 << 4, UP = 1 << 6, DOWN = 1 << 7;
    private static final int rowsPerPage = 6;

    private record Row(String label, Runnable action) {}
    private enum Page { GROUPS, GROUP, OPTIONS, TOOLS, FILTER, GRAPH }
    private enum Sort { FIRST_WAVE, HEALTH, UNIT }

    private final Arm11MapEditor editor;
    private final Runnable edited;
    private final Fi clipboard = new Fi("/3ds/min3dstry/waves-clipboard.json");
    private final UpstreamNativeTextEntry keyboard = new UpstreamNativeTextEntry();
    private final UpstreamNativeWaveGraph graph = new UpstreamNativeWaveGraph();
    private final List<Row> rows = new ArrayList<>();
    private JsonValue rules;
    private Seq<SpawnGroup> groups;
    private SpawnGroup group;
    private UnitType filter;
    private Page page;
    private Sort sort;
    private int focus, groupFocus, fieldFocus;
    private int waveFilter;
    private boolean dirty, reversed, confirmFocus;
    private Runnable confirmed;
    private String heading, originalWaves, prompt, notice = "";

    UpstreamNativeEditorWaves(Arm11MapEditor editor, Runnable edited) {
        this.editor = editor;
        this.edited = edited;
    }

    boolean open() { return groups != null; }

    boolean show() {
        try {
            rules = new JsonReader().parse(editor.tags.get("rules", "{}"));
            if (!rules.isObject()) return false;
            var waves = rules.get("spawns");
            groups = waves == null ? defaults() : Vars.maps.readWaves(waves.toJson(JsonWriter.OutputType.json));
            if (groups.isEmpty()) groups = defaults();
            originalWaves = Vars.maps.writeWaves(groups);
            dirty = reversed = confirmFocus = false;
            confirmed = null;
            filter = null;
            sort = Sort.FIRST_WAVE;
            waveFilter = -1;
            notice = "";
            groupFocus = 0;
            showGroups();
            System.out.println("UPSTREAM_NATIVE_EDITOR_WAVES_OPEN groups=" + groups.size);
            return true;
        } catch (RuntimeException badRules) {
            close();
            return false;
        }
    }

    private Seq<SpawnGroup> defaults() {
        return Vars.maps.readWaves(Vars.maps.writeWaves(Vars.waves.get()));
    }

    private void close() {
        keyboard.dismiss();
        rules = null;
        groups = null;
        group = null;
        rows.clear();
        confirmed = null;
    }

    private void begin(Page next, String title, int position) {
        page = next;
        heading = title;
        focus = position;
        rows.clear();
    }

    private void showGroups() {
        begin(Page.GROUPS, "Map waves", groupFocus);
        rows.add(new Row("Apply waves", () -> {
            String updated = Vars.maps.writeWaves(groups);
            if (!updated.equals(originalWaves)) {
                // The stock writer emits the live Rules, and the editor keeps its map tag in sync.
                Vars.state.rules.spawns = groups;
                rules.remove("spawns");
                rules.addChild("spawns", new JsonReader().parse(updated));
                editor.tags.put("rules", rules.toJson(JsonWriter.OutputType.json));
                edited.run();
                System.out.println("UPSTREAM_NATIVE_EDITOR_WAVES_APPLIED groups=" + groups.size);
            }
            close();
        }));
        rows.add(new Row("Add group", () -> {
            group = new SpawnGroup(UnitTypes.dagger);
            groups.add(group);
            groupFocus = 0;
            fieldFocus = 0;
            dirty = true;
            chooseUnit();
        }));
        rows.add(new Row("Wave tools", this::showTools));
        var visible = new ArrayList<SpawnGroup>();
        for (var entry : groups) {
            if ((filter == null || entry.type == filter) && (waveFilter < 0 || entry.getSpawned(waveFilter) > 0)) {
                visible.add(entry);
            }
        }
        Comparator<SpawnGroup> order = switch (sort) {
            case FIRST_WAVE -> Comparator.<SpawnGroup>comparingInt(g -> g.begin).thenComparingInt(g -> g.type.id);
            case HEALTH -> Comparator.<SpawnGroup>comparingDouble(g -> g.type.health).thenComparingInt(g -> g.begin);
            case UNIT -> Comparator.<SpawnGroup>comparingInt(g -> g.type.id).thenComparingInt(g -> g.begin);
        };
        visible.sort(reversed ? order.reversed() : order);
        for (var entry : visible) {
            rows.add(new Row(entry.type.localizedName + "  /  Wave " + (entry.begin + 1), () -> {
                group = entry;
                groupFocus = focus;
                fieldFocus = 0;
                showGroup();
            }));
        }
        focus = Math.max(0, Math.min(focus, rows.size() - 1));
    }

    private void showGroup() {
        begin(Page.GROUP, group.type.localizedName + " / Spawn group", fieldFocus);
        rows.add(new Row("Unit  " + group.type.localizedName, this::chooseUnit));
        integer("First wave", group.begin + 1, 1, value -> group.begin = value - 1);
        field("Last wave", group.end == SpawnGroup.never ? "" : Integer.toString(group.end + 1), value ->
            group.end = value.isEmpty() ? SpawnGroup.never : integer(value, 1) - 1);
        integer("Wave interval", group.spacing, 1, value -> group.spacing = value);
        integer("Initial units", group.unitAmount, 0, value -> group.unitAmount = value);
        field("Extra units per wave", group.unitScaling == SpawnGroup.never || group.unitScaling == 0 ? "0"
            : Float.toString(1f / group.unitScaling), value -> {
            float increase = positiveFloat(value);
            float interval = 1f / increase;
            group.unitScaling = Float.isFinite(interval) ? interval : SpawnGroup.never;
        });
        integer("Unit limit", group.max, 0, value -> group.max = value);
        field("Initial shields", Float.toString(group.shields), value -> group.shields = positiveFloat(value));
        field("Shields per wave", Float.toString(group.shieldScaling), value -> group.shieldScaling = positiveFloat(value));
        rows.add(new Row("Team  " + (group.team == null ? "Default wave team" : group.team.localized()), this::chooseTeam));
        rows.add(new Row("Spawn  " + (group.spawn == -1 ? "All spawns"
            : Point2.x(group.spawn) + ", " + Point2.y(group.spawn)), this::chooseSpawn));
        rows.add(new Row("Status  " + (group.effect == null || group.effect == StatusEffects.none
            ? "None" : group.effect.localizedName), this::chooseStatus));
        rows.add(new Row("Duplicate group", () -> {
            int index = groups.indexOf(group, true) + 1;
            group = group.copy();
            groups.insert(index, group);
            fieldFocus = 0;
            dirty = true;
            showGroup();
        }));
        rows.add(new Row("Remove group", () -> {
            groups.remove(group, true);
            group = null;
            dirty = true;
            showGroups();
        }));
    }

    private void showTools() {
        int position = page == Page.TOOLS ? focus : 0;
        begin(Page.TOOLS, "Wave tools", position);
        rows.add(new Row("Wave filter  " + (waveFilter < 0 ? "All" : waveFilter + 1), () ->
            keyboard.request("Filter by wave", waveFilter < 0 ? "" : Integer.toString(waveFilter + 1), 10, false, value -> {
                try {
                    waveFilter = value.isBlank() ? -1 : integer(value.trim(), 1) - 1;
                    notice = "";
                    showTools();
                } catch (NumberFormatException invalid) {
                    notice = "Invalid wave";
                }
            })));
        rows.add(new Row("Unit filter  " + (filter == null ? "All" : filter.localizedName), this::filterUnits));
        rows.add(new Row("Sort  " + switch (sort) {
            case FIRST_WAVE -> "First wave";
            case HEALTH -> "Unit health";
            case UNIT -> "Unit type";
        }, () -> {
            sort = switch (sort) {
                case FIRST_WAVE -> Sort.HEALTH;
                case HEALTH -> Sort.UNIT;
                case UNIT -> Sort.FIRST_WAVE;
            };
            showTools();
        }));
        rows.add(new Row(reversed ? "Order  Descending" : "Order  Ascending", () -> {
            reversed = !reversed;
            showTools();
        }));
        rows.add(new Row("Clear groups", () -> ask("Clear all groups?", () -> changeGroups(new Seq<>()))));
        rows.add(new Row("Restore stock defaults", () -> ask("Restore stock waves?", () -> changeGroups(defaults()))));
        rows.add(new Row("Generate random waves", () -> ask("Replace current wave groups?",
            () -> changeGroups(Waves.generate(1f / 10f)))));
        rows.add(new Row("Wave graph", () -> {
            begin(Page.GRAPH, "Wave graph", 0);
            graph.show(groups);
            System.out.println("UPSTREAM_NATIVE_EDITOR_WAVE_GRAPH groups=" + groups.size);
        }));
        rows.add(new Row("Import waves-clipboard.json", this::importWaves));
        rows.add(new Row("Export waves-clipboard.json", () -> {
            if (clipboard.exists()) ask("Overwrite waves clipboard?", this::exportWaves);
            else exportWaves();
        }));
    }

    private void importWaves() {
        try {
            if (!clipboard.exists() || clipboard.isDirectory() || clipboard.length() > 4L * 1024 * 1024) {
                throw new IllegalArgumentException();
            }
            String text = clipboard.readString("UTF-8").strip();
            if (!text.startsWith("[")) throw new IllegalArgumentException();
            var imported = Vars.maps.readWaves(text);
            ask("Replace staged wave groups?", () -> changeGroups(imported));
        } catch (RuntimeException invalid) {
            notice = "Could not read waves-clipboard.json";
        }
    }

    private void exportWaves() {
        try {
            clipboard.writeString(Vars.maps.writeWaves(groups), false, "UTF-8");
            notice = "Exported waves-clipboard.json";
        } catch (RuntimeException failure) {
            notice = "Could not write waves-clipboard.json";
        }
    }

    private void filterUnits() {
        begin(Page.FILTER, "Filter by unit", 0);
        rows.add(new Row("All units", () -> setFilter(null)));
        for (UnitType unit : Vars.content.units()) {
            if (!unit.isHidden()) rows.add(new Row(unit.localizedName, () -> setFilter(unit)));
        }
    }

    private void setFilter(UnitType unit) {
        filter = unit;
        showTools();
    }

    private void changeGroups(Seq<SpawnGroup> replacement) {
        groups = replacement;
        dirty = true;
        groupFocus = 0;
        notice = "";
        showGroups();
    }

    private void ask(String message, Runnable action) {
        prompt = message;
        confirmed = action;
        confirmFocus = false;
    }

    private void integer(String name, int value, int minimum, IntConsumer change) {
        field(name, Integer.toString(value), edited -> change.accept(integer(edited, minimum)));
    }

    private static int integer(String value, int minimum) {
        int number = Integer.parseInt(value);
        if (number < minimum) throw new NumberFormatException();
        return number;
    }

    private static float positiveFloat(String value) {
        float number = Float.parseFloat(value);
        if (!Float.isFinite(number) || number < 0) throw new NumberFormatException();
        return number;
    }

    private void field(String label, String value, Consumer<String> change) {
        rows.add(new Row(label + "  " + (value.isEmpty() ? "No limit" : value), () ->
            keyboard.request(label, value, 32, false, entered -> {
                if (entered.equals(value)) return;
                try {
                    change.accept(entered.trim());
                    changedField();
                } catch (NumberFormatException invalid) {
                    notice = "Invalid " + label;
                }
            })));
    }

    private void changedField() {
        notice = "";
        dirty = true;
        showGroup();
    }

    private void option(String label, Runnable change) {
        rows.add(new Row(label, () -> {
            change.run();
            changedField();
        }));
    }

    private void chooseUnit() {
        begin(Page.OPTIONS, "Spawn unit", 0);
        for (UnitType unit : Vars.content.units()) {
            if (!unit.isHidden() && !unit.internal) option(unit.localizedName, () -> group.type = unit);
        }
    }

    private void chooseTeam() {
        begin(Page.OPTIONS, "Spawn team", 0);
        option("Default wave team", () -> group.team = null);
        for (Team team : Team.all) option(team.localized(), () -> group.team = team);
    }

    private void chooseSpawn() {
        begin(Page.OPTIONS, "Spawn tile", 0);
        option("All spawns", () -> group.spawn = -1);
        for (var tile : editor.tiles()) {
            if (tile.overlay() == Blocks.spawn) option(tile.x + ", " + tile.y, () -> group.spawn = tile.pos());
        }
    }

    private void chooseStatus() {
        begin(Page.OPTIONS, "Spawn status", 0);
        option("None", () -> group.effect = null);
        for (var effect : Vars.content.statusEffects()) {
            if (effect != StatusEffects.none) option(effect.localizedName, () -> group.effect = effect);
        }
    }

    void input(int pressed, int touch) {
        if (keyboard.open()) {
            keyboard.input(pressed, touch);
            return;
        }
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        boolean back = (pressed & B) != 0 || footer && x >= 80 && x < 240;
        if (confirmed != null) {
            if ((pressed & LEFT) != 0) confirmFocus = false;
            if ((pressed & RIGHT) != 0) confirmFocus = true;
            boolean hit = touch >= 0 && y >= 110 && y < 150;
            if (hit) confirmFocus = x >= 160;
            if (back || hit || (pressed & A) != 0) {
                Runnable action = confirmed;
                confirmed = null;
                if (!back && confirmFocus) action.run();
            }
            return;
        }
        if (back) {
            switch (page) {
                case OPTIONS -> showGroup();
                case FILTER -> showTools();
                case GRAPH -> {
                    graph.close();
                    showTools();
                }
                case TOOLS, GROUP -> showGroups();
                case GROUPS -> {
                    if (dirty) ask("Discard wave edits?", this::close);
                    else close();
                }
            }
            return;
        }
        if (page == Page.GRAPH) {
            graph.input(pressed, touch);
            return;
        }
        if (rows.isEmpty()) return;
        int page = focus / rowsPerPage;
        int step = ((pressed & RIGHT) != 0 || footer && x >= 240 ? 1 : 0)
            - ((pressed & LEFT) != 0 || footer && x < 80 ? 1 : 0);
        if (step != 0) {
            focus = Math.max(0, Math.min((rows.size() - 1) / rowsPerPage, page + step)) * rowsPerPage;
            return;
        }
        focus = Math.floorMod(focus + ((pressed & DOWN) != 0 ? 1 : 0) - ((pressed & UP) != 0 ? 1 : 0), rows.size());
        int row = (y - 54) / 26;
        int index = page * rowsPerPage + row;
        boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= 54 && row < rowsPerPage && index < rows.size()
            && y < 54 + row * 26 + 24;
        if (hit) focus = index;
        if (hit || (pressed & A) != 0) {
            if (this.page == Page.GROUP) fieldFocus = focus;
            rows.get(focus).action().run();
        }
    }

    void draw(UpstreamTerrainRenderProbe target) {
        if (keyboard.open()) {
            target.linkedKeyboard(keyboard.labels(), keyboard.focus(), keyboard.fits());
            return;
        }
        if (page == Page.GRAPH) {
            graph.draw(target);
            return;
        }
        int start = focus / rowsPerPage * rowsPerPage;
        var labels = new ArrayList<String>(rowsPerPage);
        for (int i = start; i < rows.size() && i < start + rowsPerPage; i++) labels.add(rows.get(i).label());
        target.linkedSession(labels, heading, notice, focus - start, start > 0,
            start + rowsPerPage < rows.size(), confirmed == null ? "" : prompt, confirmFocus);
    }
}
