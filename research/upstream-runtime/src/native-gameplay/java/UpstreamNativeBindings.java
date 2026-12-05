import java.util.ArrayList;
import java.util.List;

import arc.Core;
import arc.Settings;
import port.input.SelectGesture;

/** Logical face actions stay stable while their physical buttons may vary by view. */
final class UpstreamNativeBindings {
    private static final int[] face = {1, 2, 1 << 10, 1 << 11};
    private static final String[] names = {"A", "B", "X", "Y"};
    private static final String[] inspectActions = {"Unused", "Back", "Inspect", "Tools"};
    private static final String[] commandActions = {"Select", "Back", "Commands", "Tools"};
    private static final int mask = 3 | 1 << 10 | 1 << 11;
    private static final int defaults = 0 | 1 << 2 | 2 << 4 | 3 << 6;

    enum Context {
        WORLD("World", "Primary", "Back", "Inspect / Command menu", "Tools"),
        BUILD("Build", "Choose", "Back", "Details", "Schematics"),
        MAP("Map", "View", "Back", "Ping", "Options"),
        STATUS("Status", "Activate", "Back", "Details", "More"),
        EDITOR("Editor canvas", "Apply tool", "Erase / cancel", "Undo", "Redo");

        final String label;
        final String[] actions;

        Context(String label, String... actions) {
            this.label = label;
            this.actions = actions;
        }

        String key() { return "native-face-buttons-" + name(); }
    }

    private static final Context[] contexts = Context.values();
    private final int[] bindings = new int[contexts.length];
    private Settings loaded;

    UpstreamNativeBindings() {
        java.util.Arrays.fill(bindings, defaults);
    }

    private void load() {
        if (loaded == Core.settings) return;
        loaded = Core.settings;
        for (Context context : contexts) {
            int value = loaded == null ? defaults : loaded.getInt(context.key(), defaults);
            bindings[context.ordinal()] = valid(value) ? value : defaults;
        }
    }

    void reload() {
        loaded = null;
        java.util.Arrays.fill(bindings, defaults);
    }

    private static boolean valid(int mapping) {
        if ((mapping & ~0xff) != 0) return false;
        int seen = 0;
        for (int action = 0; action < face.length; action++) seen |= 1 << physical(mapping, action);
        return seen == 15;
    }

    private static int physical(int mapping, int action) {
        return mapping >>> (action * 2) & 3;
    }

    private static int replace(int mapping, int action, int button) {
        int shift = action * 2;
        return mapping & ~(3 << shift) | button << shift;
    }

    private int mapping(Context context) {
        load();
        return context == null ? defaults : bindings[context.ordinal()];
    }

    static List<String> contextRows() {
        var rows = new ArrayList<String>(contexts.length);
        for (Context context : contexts) rows.add(context.label);
        return rows;
    }

    List<String> rows(Context context) {
        int mapping = mapping(context);
        var rows = new ArrayList<String>(face.length + 2);
        for (int action = 0; action < face.length; action++) {
            rows.add(context.actions[action] + "  /  " + names[physical(mapping, action)]);
        }
        rows.add("Restore this context");
        rows.add("Changing a button swaps its action");
        return rows;
    }

    void activate(Context context, int row) {
        if (row == face.length) {
            save(context, defaults);
            return;
        }
        int mapping = mapping(context);
        int old = physical(mapping, row), next = (old + 1) % face.length;
        for (int action = 0; action < face.length; action++) {
            if (physical(mapping, action) == next) {
                save(context, replace(replace(mapping, action, old), row, next));
                return;
            }
        }
    }

    void restoreDefaults() {
        load();
        for (Context context : contexts) {
            bindings[context.ordinal()] = defaults;
            if (loaded != null) loaded.put(context.key(), defaults);
        }
    }

    private void save(Context context, int mapping) {
        load();
        bindings[context.ordinal()] = mapping;
        if (loaded != null) {
            loaded.put(context.key(), mapping);
            loaded.forceSave();
        }
        System.out.println("UPSTREAM_NATIVE_BINDING context=" + context.name() + " mapping=" + mapping);
    }

    String hint(Context context, boolean motion, boolean inspector, boolean command) {
        int mapping = mapping(context);
        if (mapping == defaults || motion) return "";
        String[] actions = context.actions;
        if (context == Context.WORLD) {
            if (command) actions = commandActions;
            else if (inspector) actions = inspectActions;
        }
        var text = new StringBuilder();
        for (int action = 0; action < face.length; action++) {
            if (actions[action].equals("Unused")) continue;
            if (!text.isEmpty()) text.append("   ");
            text.append(names[physical(mapping, action)]).append(' ').append(actions[action]);
        }
        return text.toString();
    }

    String buttonLabel(Context context, int action, String label) {
        return buttonName(context, action) + ' ' + label;
    }

    String actionLabel(Context context, int action, String label) {
        return mapping(context) == defaults ? label : label + " (" + buttonName(context, action) + ")";
    }

    String buttonName(Context context, int action) {
        return names[physical(mapping(context), action)];
    }

    static final class Router {
        private Context previous;
        private int previousMapping = defaults, releasedRequired;

        SelectGesture.Sample route(UpstreamNativeBindings bindings, Context context, SelectGesture.Sample raw,
                                  boolean changed) {
            int mapping = bindings.mapping(context);
            releasedRequired &= raw.held();
            if (changed || previous != context || previousMapping != mapping) releasedRequired |= raw.held() & mask;
            previous = context;
            previousMapping = mapping;
            if (mapping == defaults && releasedRequired == 0) return raw;
            return new SelectGesture.Sample(remap(raw.held() & ~releasedRequired, mapping),
                remap(raw.pressed() & ~releasedRequired, mapping), raw.zoomStep(), raw.toggleMap(), raw.dragBlocksZoom());
        }

        private static int remap(int input, int mapping) {
            int routed = input & ~mask;
            for (int action = 0; action < face.length; action++) {
                if ((input & face[physical(mapping, action)]) != 0) routed |= face[action];
            }
            return routed;
        }
    }
}
