import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.function.Predicate;

import arc.files.Fi;
import arc.func.Intc;
import arc.math.geom.Point2;
import arc.struct.ObjectSet;
import arc.struct.Seq;
import arc.util.serialization.Jval;
import mindustry.Vars;
import mindustry.ctype.UnlockableContent;
import mindustry.editor.Arm11MapEditor;
import mindustry.game.MapObjectives;
import mindustry.game.MapObjectives.*;
import mindustry.game.Team;
import mindustry.io.JsonIO;
import mindustry.world.Block;

/** Edits a staged copy of the stock map-objective graph. */
final class UpstreamNativeEditorObjectives {
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private static final int pageSize = 6;
    private static final int maxClipboardBytes = 4 * 1024 * 1024;
    private static final Fi clipboard = new Fi("/3ds/min3dstry/objectives-clipboard.json");
    private enum Page { INDEX, ADD, EDIT, CHOOSE, DEPENDENCIES, POSITIONS, TRANSFER }
    private record Row(String label, Runnable action) {}

    private final Arm11MapEditor editor;
    private final Runnable changed;
    private final UpstreamNativeTextEntry keyboard = new UpstreamNativeTextEntry();
    private final ArrayList<Row> rows = new ArrayList<>();
    private MapObjectives draft;
    private MapObjective selected;
    private Jval rulesTag;
    private Page page;
    private int focus, listFocus, fieldFocus;
    private String baseline, title, prompt, notice;
    private Runnable confirmed;
    private boolean confirmFocus;

    UpstreamNativeEditorObjectives(Arm11MapEditor editor, Runnable changed) {
        this.editor = editor;
        this.changed = changed;
    }

    boolean open() {
        return draft != null;
    }

    boolean show() {
        try {
            rulesTag = Jval.read(editor.tags.get("rules", "{}"));
            if (!rulesTag.isObject()) return false;
            var saved = rulesTag.get("objectives");
            draft = saved == null ? JsonIO.copy(Vars.state.rules.objectives)
                : JsonIO.read(MapObjectives.class, saved.toString(Jval.Jformat.plain));
            baseline = JsonIO.write(draft);
            listFocus = fieldFocus = 0;
            index();
            return true;
        } catch (RuntimeException invalid) {
            close();
            return false;
        }
    }

    private void close() {
        draft = null;
        selected = null;
        rulesTag = null;
        baseline = null;
        confirmed = null;
        rows.clear();
        keyboard.dismiss();
    }

    private void begin(Page page, String title, int position) {
        this.page = page;
        this.title = title;
        focus = position;
        rows.clear();
        notice = "";
    }

    private void row(String title, Runnable action) {
        rows.add(new Row(title, action));
    }

    private String label(MapObjective objective) {
        return (draft.all.indexOf(objective, true) + 1) + "  " + objective.typeName();
    }

    private void index() {
        begin(Page.INDEX, "Map objectives", listFocus);
        row("Apply objectives", this::apply);
        row("Add objective", this::add);
        row("Import / Export", this::transfer);
        for (MapObjective objective : draft) row(label(objective), () -> {
            listFocus = focus;
            selected = objective;
            fieldFocus = 0;
            edit();
        });
        focus = Math.min(focus, rows.size() - 1);
    }

    private void apply() {
        String serialized = JsonIO.write(draft);
        if (!baseline.equals(serialized)) {
            Vars.state.rules.objectives = draft;
            rulesTag.put("objectives", Jval.read(serialized));
            editor.tags.put("rules", rulesTag.toString());
            changed.run();
            System.out.println("UPSTREAM_NATIVE_EDITOR_OBJECTIVES_APPLIED count=" + draft.all.size);
        }
        close();
    }

    private void add() {
        begin(Page.ADD, "Add objective", 0);
        for (var provider : MapObjectives.allObjectiveTypes) {
            row(provider.get().typeName(), () -> {
                selected = provider.get();
                draft.add(selected);
                listFocus = draft.all.size + 2;
                fieldFocus = 0;
                edit();
            });
        }
    }

    private void edit() {
        begin(Page.EDIT, label(selected), fieldFocus);
        fields(selected);
        row(selected.hidden ? "Hidden  On" : "Hidden  Off", () -> {
            selected.hidden = !selected.hidden;
            edit();
        });
        text("Details", selected.details, true, value -> selected.details = value);
        text("Completion logic", selected.completionLogicCode, true, value -> selected.completionLogicCode = value);
        text("Flags added (one per line)", String.join("\n", selected.flagsAdded), true,
            value -> selected.flagsAdded = lines(value));
        text("Flags removed (one per line)", String.join("\n", selected.flagsRemoved), true,
            value -> selected.flagsRemoved = lines(value));
        row("Prerequisites  " + selected.parents.size, () -> dependencies(0));
        row("Remove objective", () -> ask("Remove objective and its links?", () -> {
            for (MapObjective objective : draft) objective.parents.remove(selected, true);
            draft.all.remove(selected, true);
            selected = null;
            index();
        }));
        focus = Math.min(focus, rows.size() - 1);
    }

    private void fields(MapObjective objective) {
        if (objective instanceof ResearchObjective value) {
            unlocked("Research", value.content, content -> value.content = content);
        } else if (objective instanceof ProduceObjective value) {
            unlocked("Produce", value.content, content -> value.content = content);
        } else if (objective instanceof ItemObjective value) {
            content("Item", value.item, Vars.content.items(), item -> true, item -> value.item = item);
            integer("Amount", value.amount, count -> value.amount = count);
        } else if (objective instanceof CoreItemObjective value) {
            content("Core item", value.item, Vars.content.items(), item -> true, item -> value.item = item);
            integer("Amount", value.amount, count -> value.amount = count);
        } else if (objective instanceof BuildCountObjective value) {
            content("Block", value.block, Vars.content.blocks(), Block::synthetic, block -> value.block = block);
            integer("Count", value.count, count -> value.count = count);
        } else if (objective instanceof UnitCountObjective value) {
            content("Unit", value.unit, Vars.content.units(), unit -> !unit.isHidden(), unit -> value.unit = unit);
            integer("Count", value.count, count -> value.count = count);
        } else if (objective instanceof DestroyUnitsObjective value) {
            integer("Count", value.count, count -> value.count = count);
        } else if (objective instanceof TimerObjective value) {
            numeric("Seconds", Float.toString(value.duration / 60f), entered -> {
                float seconds = Float.parseFloat(entered);
                if (seconds < 0 || !Float.isFinite(seconds * 60f)) throw new NumberFormatException();
                value.duration = seconds * 60f;
            });
            text("Timer text", value.text, true, entered -> value.text = entered);
        } else if (objective instanceof DestroyBlockObjective value) {
            content("Block", value.block, Vars.content.blocks(), Block::synthetic, block -> value.block = block);
            team(value.team, choice -> value.team = choice);
            point("Tile", value.pos, tile -> value.pos = tile, this::edit);
        } else if (objective instanceof DestroyBlocksObjective value) {
            content("Block", value.block, Vars.content.blocks(), Block::synthetic, block -> value.block = block);
            team(value.team, choice -> value.team = choice);
            row("Tiles  " + value.positions.length, () -> positions(value));
        } else if (objective instanceof FlagObjective value) {
            text("Flag", value.flag, false, entered -> value.flag = entered);
            text("Flag text", value.text, true, entered -> value.text = entered);
        }
    }

    private static String[] lines(String value) {
        return value.lines().filter(line -> !line.isBlank()).toArray(String[]::new);
    }

    private void text(String name, String value, boolean multiline, Consumer<String> set) {
        row(name + (value == null || value.isEmpty() ? "" : "  /  Edit"), () ->
            keyboard.request(name, value == null ? "" : value,
                Math.max(value == null ? 0 : value.length(), UpstreamProcessorConfiguration.MAX_SOURCE_BYTES),
                multiline, entered -> {
                    set.accept(entered);
                    edit();
                }));
    }

    private void integer(String name, int value, Intc set) {
        numeric(name, Integer.toString(value), entered -> {
            int number = Integer.parseInt(entered);
            if (number < 0) throw new NumberFormatException();
            set.get(number);
        });
    }

    private void numeric(String name, String value, Consumer<String> set) {
        row(name + "  " + value, () -> keyboard.request(name, value, 32, false, entered -> {
            try {
                set.accept(entered.trim());
                edit();
            } catch (NumberFormatException invalid) {
                notice = "Invalid " + name;
            }
        }));
    }

    private void point(String name, Point2 value, Consumer<Point2> set, Runnable back) {
        String current = value.x + "," + value.y;
        row(name + "  " + current, () -> keyboard.request(name + " (x,y)", current, 20, false, entered -> {
            try {
                String[] pair = entered.split(",", -1);
                if (pair.length != 2) throw new NumberFormatException();
                int x = Integer.parseInt(pair[0].trim()), y = Integer.parseInt(pair[1].trim());
                if (x < 0 || y < 0 || x >= editor.width() || y >= editor.height()) throw new NumberFormatException();
                set.accept(new Point2(x, y));
                back.run();
            } catch (NumberFormatException invalid) {
                notice = "Enter coordinates inside this map";
            }
        }));
    }

    private void positions(DestroyBlocksObjective objective) {
        begin(Page.POSITIONS, "Target tiles", 0);
        point("Add tile", new Point2(), tile -> {
            var next = java.util.Arrays.copyOf(objective.positions, objective.positions.length + 1);
            next[next.length - 1] = tile;
            objective.positions = next;
        }, () -> positions(objective));
        for (int i = 0; i < objective.positions.length; i++) {
            final int index = i;
            var tile = objective.positions[i];
            point("Tile " + (i + 1), tile, updated -> objective.positions[index] = updated,
                () -> positions(objective));
            row("Remove " + tile.x + "," + tile.y, () -> {
                var next = new Point2[objective.positions.length - 1];
                System.arraycopy(objective.positions, 0, next, 0, index);
                System.arraycopy(objective.positions, index + 1, next, index, next.length - index);
                objective.positions = next;
                positions(objective);
            });
        }
    }

    private void unlocked(String name, UnlockableContent current, Consumer<UnlockableContent> set) {
        row(name + "  " + current.localizedName, () -> {
            begin(Page.CHOOSE, name, 0);
            for (var category : Vars.content.getContentMap()) {
                for (var content : category) {
                    if (content instanceof UnlockableContent choice && choice.techNode != null && !choice.isHidden()) {
                        choose(choice.localizedName, () -> set.accept(choice));
                    }
                }
            }
        });
    }

    private <T extends UnlockableContent> void content(String name, T current, Seq<T> values,
                                                      Predicate<T> allowed, Consumer<T> set) {
        row(name + "  " + current.localizedName, () -> {
            begin(Page.CHOOSE, name, 0);
            for (T choice : values) if (allowed.test(choice)) choose(choice.localizedName, () -> set.accept(choice));
        });
    }

    private void team(Team current, Consumer<Team> set) {
        row("Team  " + current.localized(), () -> {
            begin(Page.CHOOSE, "Team", 0);
            for (Team choice : Team.baseTeams) choose(choice.localized(), () -> set.accept(choice));
        });
    }

    private void choose(String label, Runnable set) {
        row(label, () -> {
            set.run();
            edit();
        });
    }

    private void dependencies(int position) {
        begin(Page.DEPENDENCIES, "Prerequisites", position);
        for (MapObjective objective : draft) {
            if (objective == selected) continue;
            boolean linked = selected.parents.contains(objective, true);
            row((linked ? "On  " : "Off  ") + label(objective), () -> {
                if (linked) selected.parents.remove(objective, true);
                else if (hasPath(objective, selected)) {
                    notice = "This link would create a cycle";
                    return;
                } else selected.parents.add(objective);
                dependencies(focus);
            });
        }
    }

    private static boolean hasPath(MapObjective from, MapObjective target) {
        var visited = new ObjectSet<MapObjective>();
        var pending = Seq.with(from);
        while (pending.any()) {
            var next = pending.pop();
            if (next == target) return true;
            if (visited.add(next)) pending.addAll(next.parents);
        }
        return false;
    }

    private void transfer() {
        begin(Page.TRANSFER, "Objective clipboard", 0);
        row("Import objectives-clipboard.json", this::importObjectives);
        row("Export objectives-clipboard.json", () -> {
            if (clipboard.exists()) ask("Overwrite the objective clipboard?", this::exportObjectives);
            else exportObjectives();
        });
        row("Clear all objectives", () -> ask("Remove all staged objectives?", () -> replace(new MapObjectives())));
    }

    private void importObjectives() {
        try {
            if (!clipboard.exists() || clipboard.isDirectory() || clipboard.length() > maxClipboardBytes) {
                throw new IllegalArgumentException();
            }
            String text = clipboard.readString("UTF-8");
            var json = Jval.read(text);
            if (!json.isArray()) throw new IllegalArgumentException();
            var imported = JsonIO.read(MapObjectives.class, text);
            if (json.asArray().size != imported.all.size) throw new IllegalArgumentException();
            for (MapObjective objective : imported) {
                for (MapObjective parent : objective.parents) {
                    if (hasPath(parent, objective)) throw new IllegalArgumentException();
                }
            }
            ask("Replace the staged objective graph?", () -> replace(imported));
        } catch (RuntimeException invalid) {
            notice = "Could not import objective clipboard";
        }
    }

    private void exportObjectives() {
        try {
            clipboard.writeString(JsonIO.write(draft), false, "UTF-8");
            notice = "Objective clipboard saved";
        } catch (RuntimeException failure) {
            notice = "Could not write objective clipboard";
        }
    }

    private void replace(MapObjectives replacement) {
        draft = replacement;
        selected = null;
        listFocus = 0;
        index();
    }

    private void ask(String prompt, Runnable next) {
        this.prompt = prompt;
        confirmed = next;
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
            switch (page) {
                case CHOOSE, DEPENDENCIES, POSITIONS -> edit();
                case ADD, EDIT, TRANSFER -> index();
                case INDEX -> {
                    if (baseline.equals(JsonIO.write(draft))) close();
                    else ask("Discard objective changes?", this::close);
                }
            }
            return;
        }
        if (rows.isEmpty()) return;
        int currentPage = focus / pageSize;
        int step = ((pressed & right) != 0 || footer && x >= 240 ? 1 : 0)
            - ((pressed & left) != 0 || footer && x < 80 ? 1 : 0);
        if (step != 0) {
            focus = Math.max(0, Math.min(currentPage + step, (rows.size() - 1) / pageSize)) * pageSize;
            return;
        }
        focus = Math.floorMod(focus + ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0), rows.size());
        int row = (y - 54) / 26;
        int index = currentPage * pageSize + row;
        boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= 54 && row < pageSize
            && index < rows.size() && y < 54 + row * 26 + 24;
        if (hit) focus = index;
        if (hit || (pressed & a) != 0) {
            if (page == Page.EDIT) fieldFocus = focus;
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
        target.linkedSession(labels, title, notice, rows.isEmpty() ? -1 : focus - start, start > 0,
            start + pageSize < rows.size(), confirmed == null ? "" : prompt, confirmFocus);
    }
}
