import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Locale;
import java.util.TreeMap;
import java.util.TreeSet;

import arc.Core;
import arc.files.Fi;
import arc.struct.StringMap;
import mindustry.Vars;
import mindustry.editor.Arm11MapEditor;
import mindustry.gen.Iconc;
import mindustry.io.JsonIO;
import mindustry.type.MapLocales;

/** Authors the original map locale bundles without changing the live game state. */
final class UpstreamNativeEditorLocales {
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private static final String tag = "locales";
    private enum Page { LOCALES, ADD_LOCALE, PROPERTIES, PROPERTY, TRANSLATIONS, TRANSFER, LOCALE_TRANSFER, ICONS, FILTERS }
    private enum Status { DIFFERENT, MISSING, SAME }
    private record Row(String label, Runnable action) {}

    private final Arm11MapEditor editor;
    private final Runnable edited;
    private final Fi transferDirectory;
    private final UpstreamNativeTextEntry keyboard = new UpstreamNativeTextEntry();
    private final ArrayList<Row> rows = new ArrayList<>();
    private final EnumSet<Status> visible = EnumSet.allOf(Status.class);
    private MapLocales draft, baseline;
    private UpstreamNativeTitleMenu menu;
    private Page page, filterReturn;
    private String original, locale, key, title, notice, query, iconQuery, prompt;
    private boolean confirmFocus, byValue, applyToAll;
    private Runnable confirmed;

    UpstreamNativeEditorLocales(Arm11MapEditor editor, Runnable edited) {
        this(editor, edited, new Fi("/3ds/min3dstry"));
    }

    UpstreamNativeEditorLocales(Arm11MapEditor editor, Runnable edited, Fi transferDirectory) {
        this.editor = editor;
        this.edited = edited;
        this.transferDirectory = transferDirectory;
    }

    boolean open() {
        return draft != null;
    }

    boolean show() {
        try {
            baseline = JsonIO.read(MapLocales.class, editor.tags.get(tag, "{}"));
            original = JsonIO.write(baseline);
        } catch (RuntimeException invalid) {
            return false;
        }
        draft = baseline.copy();
        notice = "";
        confirmed = null;
        applyToAll = false;
        show(Page.LOCALES, 0);
        System.out.println("UPSTREAM_NATIVE_EDITOR_LOCALES open=" + draft.size);
        return true;
    }

    private void close() {
        draft = baseline = null;
        confirmed = null;
        rows.clear();
        menu = null;
    }

    private void apply() {
        String updated = JsonIO.write(draft);
        if (!updated.equals(original)) {
            editor.tags.put(tag, updated);
            edited.run();
            System.out.println("UPSTREAM_NATIVE_EDITOR_LOCALES applied=" + draft.size);
        }
        close();
    }

    private void show(Page next, int selection) {
        page = next;
        rows.clear();
        switch (next) {
            case LOCALES -> {
                title = "Map locales";
                row("Apply map locales", this::apply);
                row("Add locale", () -> show(Page.ADD_LOCALE, 0));
                if (!original.equals(JsonIO.write(draft))) row("Restore saved bundles", () ->
                    ask("Restore saved map locales?", () -> {
                        draft = baseline.copy();
                        show(Page.LOCALES, 0);
                    }));
                for (String code : sortedLocales(draft)) row(code, () -> selectLocale(code));
                row("Transfer all locales", () -> show(Page.TRANSFER, 0));
            }
            case ADD_LOCALE -> {
                title = "Add locale";
                var codes = new TreeSet<String>();
                if (Vars.locales != null) {
                    for (Locale stock : Vars.locales) codes.add(stock.toString());
                }
                // The ARM11 package contains the original Mindustry bundles.
                var bundles = new Fi("/romfs/bundles");
                if (bundles.isDirectory()) {
                    for (Fi file : bundles.list()) {
                        String name = file.name();
                    if (name.startsWith("bundle_") && name.endsWith(".properties")) {
                            codes.add(name.substring(7, name.length() - 11));
                        }
                    }
                }
                codes.add("en");
                codes.add("router");
                for (String code : codes) if (!draft.containsKey(code)) row(code, () -> {
                    draft.put(code, new StringMap());
                    selectLocale(code);
                });
            }
            case PROPERTIES -> {
                title = "Map locale / " + locale;
                row("Add property", this::add);
                row(query.isEmpty() ? "Search properties" : "Search  " + query, () ->
                    keyboard.request("Search properties", query, 64, false, text -> {
                        query = text.toLowerCase(Locale.ROOT);
                        show(Page.PROPERTIES, 1);
                    }));
                row(byValue ? "Search by text" : "Search by name", () -> {
                    byValue = !byValue;
                    show(Page.PROPERTIES, 2);
                });
                row(applyToAll ? "Edit all locales: On" : "Edit all locales: Off", () -> {
                    applyToAll = !applyToAll;
                    show(Page.PROPERTIES, 3);
                });
                row("Delete locale", () -> ask("Delete this map locale?", () -> {
                    draft.remove(locale);
                    show(Page.LOCALES, 0);
                }));
                var properties = new TreeSet<String>();
                for (String name : draft.get(locale).keys()) properties.add(name);
                for (String name : properties) if ((byValue ? draft.get(locale).get(name, "") : name)
                    .toLowerCase(Locale.ROOT).contains(query) && visible.contains(status(locale, name, false))) {
                    row(name.isEmpty() ? "(Empty name)" : name, () -> {
                        key = name;
                        show(Page.PROPERTY, 0);
                    });
                }
                row("Transfer this locale", () -> show(Page.LOCALE_TRANSFER, 0));
                row("Translation filters", () -> filterFrom(Page.PROPERTIES));
            }
            case PROPERTY -> property();
            case TRANSLATIONS -> {
                title = "Translations / " + key;
                row("Translation filters", () -> filterFrom(Page.TRANSLATIONS));
                for (String code : sortedLocales(draft)) {
                    String text = draft.get(code).get(key);
                    if (visible.contains(status(code, key, true))) {
                        row(code + "  " + (text == null ? "(Missing)" : text), () -> editText(code));
                    }
                }
            }
            case TRANSFER, LOCALE_TRANSFER -> transfer(next == Page.LOCALE_TRANSFER);
            case ICONS -> icons();
            case FILTERS -> {
                title = "Translation filters";
                filter("Different text", Status.DIFFERENT);
                filter("Missing translations", Status.MISSING);
                filter("Matching text", Status.SAME);
            }
        }
        menu = new UpstreamNativeTitleMenu(new String[0], rows.stream().map(Row::label).toArray(String[]::new),
            selection);
    }

    private static TreeSet<String> sortedLocales(MapLocales bundles) {
        var sorted = new TreeSet<String>();
        for (String code : bundles.keys()) sorted.add(code);
        return sorted;
    }

    private void row(String label, Runnable action) {
        rows.add(new Row(label, action));
    }

    private void selectLocale(String code) {
        locale = code;
        query = "";
        byValue = false;
        show(Page.PROPERTIES, 0);
    }

    private void filterFrom(Page source) {
        filterReturn = source;
        show(Page.FILTERS, 0);
    }

    private void filter(String label, Status status) {
        row(label + (visible.contains(status) ? ": On" : ": Off"), () -> {
            if (!visible.remove(status)) visible.add(status);
            show(Page.FILTERS, status.ordinal());
        });
    }

    private Status status(String code, String name, boolean translations) {
        String current = draft.get(code).get(name);
        if (translations && current == null) return Status.MISSING;
        for (var entry : draft) {
            if (entry.key.equals(code)) continue;
            String other = entry.value.get(name);
            if (!translations && other == null) return Status.MISSING;
            if (other != null && other.equals(current)) return Status.SAME;
        }
        return Status.DIFFERENT;
    }

    private void add() {
        keyboard.request("New property name", "", 64, false, name ->
            keyboard.request("New property text", draft.get(locale).get(name, ""), 1000, true, value -> {
                if (applyToAll) {
                    for (StringMap bundle : draft.values()) bundle.put(name, value);
                } else draft.get(locale).put(name, value);
                key = name;
                show(Page.PROPERTY, 0);
            }));
    }

    private void property() {
        title = "Property / " + key;
        StringMap bundle = draft.get(locale);
        row("Edit text  " + bundle.get(key), () -> editText(locale));
        row("Rename property", () -> keyboard.request("Property name", key, 64, false, name -> {
            if (!name.equals(key)) {
                if (name.indexOf('=') >= 0 || name.indexOf(':') >= 0 || bundle.containsKey(name)) {
                    notice = "Choose a new property name";
                    return;
                }
                if (applyToAll) {
                    for (StringMap other : draft.values()) {
                        if (!other.containsKey(name) && other.containsKey(key)) other.put(name, other.remove(key));
                    }
                } else bundle.put(name, bundle.remove(key));
                key = name;
            }
            show(Page.PROPERTY, 1);
        }));
        row("Translations", () -> show(Page.TRANSLATIONS, 0));
        row("Copy to missing locales", () -> {
            for (StringMap other : draft.values()) {
                if (!other.containsKey(key)) other.put(key, bundle.get(key));
            }
            notice = "Copied to missing locales";
        });
        row("Append stock icon", () -> {
            iconQuery = "";
            show(Page.ICONS, 0);
        });
        String previous = baseline.containsKey(locale) ? baseline.get(locale).get(key) : null;
        if (previous != null && !previous.equals(bundle.get(key))) {
            row("Restore saved text", () -> {
                bundle.put(key, previous);
                show(Page.PROPERTY, 0);
            });
        }
        row("Delete property", () -> ask("Delete this locale property?", () -> {
            if (applyToAll) {
                for (StringMap other : draft.values()) other.remove(key);
            } else bundle.remove(key);
            show(Page.PROPERTIES, 0);
        }));
    }

    private void editText(String code) {
        StringMap bundle = draft.get(code);
        int selection = menu.action();
        keyboard.request("Property text / " + code, bundle.get(key, ""), 1000, true, value -> {
            bundle.put(key, value);
            show(page, selection);
        });
    }

    private void icons() {
        title = "Append stock icon";
        row(iconQuery.isEmpty() ? "Search icons" : "Search  " + iconQuery, () ->
            keyboard.request("Search icons", iconQuery, 64, false, text -> {
                iconQuery = text.toLowerCase(Locale.ROOT).replace(" ", "");
                show(Page.ICONS, 0);
            }));
        var codes = new TreeMap<String, Integer>();
        for (var icon : Iconc.codes) codes.put(icon.key, icon.value);
        Fi table = new Fi("/romfs/icons/icons.properties");
        if (table.exists()) for (String line : table.readString("UTF-8").split("\n")) {
            int equals = line.indexOf('='), bar = line.indexOf('|', equals + 1);
            if (equals < 1 || bar < 0 || !Core.atlas.has(line.substring(bar + 1).strip())) continue;
            codes.putIfAbsent(line.substring(equals + 1, bar), Integer.parseInt(line.substring(0, equals)));
        }
        codes.forEach((name, code) -> {
            if (name.toLowerCase(Locale.ROOT).replace(" ", "").contains(iconQuery)) row(name, () -> {
                var bundle = draft.get(locale);
                bundle.put(key, bundle.get(key) + (char)code.intValue());
                show(Page.PROPERTY, 4);
            });
        });
    }

    private void transfer(boolean single) {
        title = single ? "Transfer / " + locale : "Transfer map locales";
        Fi file = transferDirectory.child(single ? "map-locale.txt" : "map-locales.txt");
        row("Import " + file.name(), () -> importText(file, single));
        row("Export " + file.name(), () -> {
            if (file.exists()) ask("Overwrite the SD file?", () -> exportText(file, single));
            else exportText(file, single);
        });
    }

    private void importText(Fi file, boolean single) {
        try {
            if (!file.exists() || file.isDirectory() || file.length() > 4L * 1024 * 1024) {
                throw new IllegalArgumentException();
            }
            String text = file.readString("UTF-8");
            if (single) {
                var imported = new StringMap();
                readProperties(text, imported);
                ask("Replace staged locale?", () -> {
                    draft.put(locale, imported);
                    show(Page.PROPERTIES, 0);
                });
                return;
            }
            var imported = new MapLocales();
            StringMap bundle = null;
            for (String line : text.split("\\r?\\n|\\r")) {
                if (line.endsWith(":") && !line.contains("=")) {
                    bundle = new StringMap();
                    imported.put(line.substring(0, line.length() - 1), bundle);
                } else if (bundle != null) readProperty(line, bundle);
            }
            ask("Replace all staged locales?", () -> {
                draft = imported;
                show(Page.LOCALES, 0);
            });
        } catch (RuntimeException invalid) {
            notice = "Could not read the SD file";
        }
    }

    // The pinned MapLocalesDialog clipboard format is shared with the desktop.
    private static void readProperties(String text, StringMap bundle) {
        for (String line : text.split("\\r?\\n|\\r")) readProperty(line, bundle);
    }

    private static void readProperty(String line, StringMap bundle) {
        int separator = line.indexOf(" = ");
        if (separator >= 0) bundle.put(line.substring(0, separator),
            line.substring(separator + 3).replace("\\n", "\n").replace("\\\n", "\\n"));
    }

    private void exportText(Fi file, boolean single) {
        var text = new StringBuilder();
        if (single) writeProperties(text, draft.get(locale));
        else for (String code : sortedLocales(draft)) {
            text.append(code).append(":\n");
            writeProperties(text, draft.get(code));
        }
        try {
            file.writeString(text.toString(), false, "UTF-8");
            notice = "Wrote " + file.name();
            System.out.println("UPSTREAM_NATIVE_EDITOR_LOCALES export=" + file.name());
        } catch (RuntimeException failure) {
            notice = "Could not write the SD file";
        }
    }

    private static void writeProperties(StringBuilder text, StringMap bundle) {
        for (var entry : bundle) {
            text.append(entry.key).append(" = ")
                .append(entry.value.replace("\\n", "\\\\n").replace("\n", "\\n")).append('\n');
        }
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
                case LOCALES -> {
                    if (original.equals(JsonIO.write(draft))) close();
                    else ask("Discard map locale edits?", this::close);
                }
                case ADD_LOCALE, PROPERTIES, TRANSFER -> show(Page.LOCALES, 0);
                case PROPERTY, LOCALE_TRANSFER -> show(Page.PROPERTIES, 0);
                case TRANSLATIONS -> show(Page.PROPERTY, 2);
                case ICONS -> show(Page.PROPERTY, 4);
                case FILTERS -> show(filterReturn, 0);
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
        target.linkedSession(menu.labels(), title, notice, menu.focusOnPage(), menu.previousPage(),
            menu.nextPage(), confirmed == null ? "" : prompt, confirmFocus, menu.enabledRows());
    }
}
