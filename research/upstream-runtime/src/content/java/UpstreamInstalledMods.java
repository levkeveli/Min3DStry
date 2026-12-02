import arc.Core;
import arc.Settings;
import arc.files.Fi;
import arc.mock.MockFiles;
import mindustry.Vars;
import mindustry.core.FileTree;
import mindustry.core.Platform;
import mindustry.core.Version;
import mindustry.mod.Mods;

/** Sets up the original local mod loader for the TeaVM runtime. */
final class UpstreamInstalledMods {
    private UpstreamInstalledMods() {}

    static UpstreamWorldLoadProbe.ProbeApplication initializeWorld(
            Fi directory, Settings settings, boolean loadPresetMaps, boolean installedMods) {
        return UpstreamWorldLoadProbe.initialize(directory, settings, loadPresetMaps, () -> {
            if (installedMods) discover(directory);
            Vars.content.createBaseContent();
            if (installedMods) Vars.content.createModContent();
        });
    }

    private static void discover(Fi directory) {
        if (Core.files == null) Core.files = new MockFiles();
        if (Vars.platform == null) Vars.platform = new Platform() {};
        if (Vars.tree == null) Vars.tree = new FileTree();
        Vars.skipModCode = true;
        Vars.modDirectory = directory.child("mods");
        // This ROM contains the pinned stock v8 build 160.8.
        Version.number = 8;
        Version.build = 160;
        Version.revision = 8;
        Vars.mods = new Mods();
        if (Vars.modDirectory.isDirectory()) Vars.mods.load();
    }
}
