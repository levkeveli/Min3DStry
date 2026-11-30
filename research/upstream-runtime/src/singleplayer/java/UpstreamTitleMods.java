import arc.Core;
import arc.Settings;
import arc.files.Fi;
import arc.util.Strings;
import mindustry.Vars;
import mindustry.mod.Mods;
import mindustry.mod.Mods.LoadedMod;
import mindustry.mod.Mods.ModState;

/** Installed packages and enable controls from the stock Mods dialog. */
final class UpstreamTitleMods {
    private UpstreamTitleMods() {}

    static boolean show(UpstreamSinglePlayerApp menus, Fi directory, Settings settings, Mods loadedMods) {
        boolean headless = Vars.headless;
        Vars.headless = false;
        try {
            var mods = loadedMods == null ? UpstreamInstalledMods.inspect(directory) : loadedMods;
            return showList(menus, settings, mods);
        } finally {
            Vars.headless = headless;
        }
    }

    private static boolean showList(UpstreamSinglePlayerApp menus, Settings settings, Mods mods) {
        var entries = mods.list();
        var title = label("mods");
        System.out.println("UPSTREAM_TITLE_MODS entries=" + entries.size);
        for (var mod : entries) {
            System.out.println("UPSTREAM_TITLE_MOD_STATE name=" + mod.name + " state=" + mod.state.name());
        }
        if (entries.isEmpty()) {
            return menus.chooseTitleRow(title, 0, new String[]{label("back")}, label("mods.none")) != -2;
        }
        int selected = 0;
        while (true) {
            selected = menus.chooseTitlePagedRow(title, entries.size, selected, index -> {
                var mod = entries.get(index);
                return name(mod) + "  " + label(statusKey(mod));
            });
            if (selected < 0) {
                if (selected == -2) return false;
                if (!mods.requiresReload()) return true;
                System.out.println("UPSTREAM_TITLE_MOD_RELOAD");
                menus.chooseTitleRow(label("mods.reloadexit"), 0, new String[]{label("ok")});
                return false;
            }
            var mod = entries.get(selected);
            boolean toggleAllowed = mod.isSupported();
            String[] actions = toggleAllowed
                ? new String[]{label(mod.enabled() ? "mod.disable" : "mod.enable"), label("back")}
                : new String[]{label("back")};
            var author = mod.meta.author == null ? "" : line(Core.bundle.format("mod.author", mod.meta.author));
            var version = label("mod.version") + " " + line(mod.meta.version);
            var description = line(mod.meta.shortDescription());
            var details = new arc.struct.Seq<String>();
            details.add(label(statusKey(mod)), version);
            if (!author.isEmpty()) details.add(author);
            if (!description.isEmpty()) details.add(description);
            if (mods.requiresReload()) details.add(label("mod.reloadrequired"));
            System.out.println("UPSTREAM_TITLE_MOD_DETAILS name=" + mod.name + " toggle=" + toggleAllowed);
            int action = menus.chooseTitleRow(name(mod), 0, actions, details.toArray(String.class));
            if (action == -2) return false;
            if (action == 0 && toggleAllowed) {
                toggle(mods, mod, settings);
                selected = entries.indexOf(mod, true);
            }
        }
    }

    static void toggle(Mods mods, LoadedMod mod, Settings settings) {
        if (!mod.isSupported()) return;
        var enabled = !mod.enabled();
        mods.setEnabled(mod, enabled);
        settings.manualSave();
        System.out.println("UPSTREAM_TITLE_MOD_SET name=" + mod.name + " enabled=" + enabled);
    }

    static String statusKey(LoadedMod mod) {
        if (mod.isOutdated()) return "mod.incompatiblemod";
        if (mod.isBlacklisted()) return "mod.blacklisted";
        if (!mod.isSupported()) return "mod.incompatiblegame";
        if (mod.state == ModState.circularDependencies) return "mod.circulardependencies";
        if (mod.state == ModState.incompleteDependencies) return "mod.incompletedependencies";
        if (mod.hasUnmetDependencies()) return "mod.unmetdependencies";
        if (mod.hasContentErrors()) return "mod.erroredcontent";
        if (mod.failed()) return "mod.failed";
        if (mod.enabled() && mod.meta.hidden) return "mod.multiplayer.compatible";
        return mod.enabled() ? "mod.enabled" : "mod.disabled";
    }

    private static String name(LoadedMod mod) {
        return line(mod.meta.displayName == null ? mod.meta.name : mod.meta.displayName);
    }

    private static String label(String key) {
        return line(Core.bundle.get(key));
    }

    private static String line(String value) {
        return value == null ? "" : Strings.stripColors(value).replace('\r', ' ').replace('\n', ' ').strip();
    }
}
