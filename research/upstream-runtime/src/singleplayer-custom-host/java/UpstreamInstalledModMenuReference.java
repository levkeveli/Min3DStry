import arc.Core;
import arc.Settings;
import arc.files.Fi;
import arc.util.I18NBundle;
import mindustry.Vars;
import mindustry.core.FileTree;
import mindustry.mod.Mods;
import mindustry.mod.Mods.ModState;

/** Verifies the stock title menu predicates and the enabled list after restart. */
public final class UpstreamInstalledModMenuReference {
    public static void main(String[] args) {
        if (args.length != 2) throw new IllegalArgumentException("Expected the staged mod directory and original bundle");
        var directory = new Fi(args[0]);
        var settings = readSettings(directory);
        var bundle = I18NBundle.createBundle(new Fi(args[1]));
        Core.bundle = bundle;
        var tree = new FileTree();
        Vars.tree = tree;
        var oldMods = new Mods();
        Vars.mods = oldMods;
        Vars.headless = true;

        var future = directory.child("mods").child("future").child("mod.hjson");
        future.writeString("name: Future Fixture\nminGameVersion: 999\n", false);
        var mods = UpstreamInstalledMods.inspect(directory);
        if (Vars.mods != oldMods || Core.bundle != bundle || Vars.tree != tree || !Vars.headless) {
            throw new AssertionError("Opening the inventory replaced the active session");
        }

        Vars.headless = false;
        var addon = mods.list().find(mod -> mod.name.equals("fixture-addon"));
        var incompatible = mods.list().find(mod -> mod.name.equals("future-fixture"));
        var missing = mods.list().find(mod -> mod.name.equals("missing-dependency"));
        if (addon == null || !addon.enabled() || addon.state != ModState.enabled
                || incompatible == null || incompatible.isSupported()
                || !UpstreamTitleMods.statusKey(incompatible).equals("mod.incompatiblegame")
                || missing == null || !UpstreamTitleMods.statusKey(missing).equals("mod.unmetdependencies")) {
            throw new AssertionError("Stock mod status was missing or misclassified");
        }
        UpstreamTitleMods.toggle(mods, incompatible, settings);
        if (mods.requiresReload()) throw new AssertionError("An unsupported mod was accepted");
        UpstreamTitleMods.toggle(mods, addon, settings);
        if (!mods.requiresReload() || addon.enabled()) throw new AssertionError("Original restart state was lost");

        var persisted = readSettings(directory);
        UpstreamInstalledMods.discover(directory);
        var entries = Vars.mods.getModStrings();
        if (persisted.getBool("mod-fixture-addon-enabled", true) || entries.size != 1
                || !entries.first().equals("fixture-core:1.2")) {
            throw new AssertionError("The original client loader did not reopen the new enabled list: " + entries);
        }
        System.out.println("UPSTREAM_STOCK_MOD_MENU inventory=stock disable=persisted reload=required enabled=fixture-core:1.2");
    }

    private static Settings readSettings(Fi directory) {
        var settings = new Settings();
        settings.setDataDirectory(directory);
        settings.setAutosave(false);
        settings.load();
        Core.settings = settings;
        return settings;
    }
}
