import arc.Core;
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

    static void discover(Fi directory) {
        Vars.mods = load(directory);
    }

    static Mods inspect(Fi directory) {
        var tree = Vars.tree;
        var bundle = Core.bundle;
        var modDirectory = Vars.modDirectory;
        boolean skipModCode = Vars.skipModCode;
        Vars.tree = new FileTree();
        // Loading the inventory must leave the title bundle and live file tree intact.
        Core.bundle = null;
        try {
            return load(directory);
        } finally {
            Vars.tree = tree;
            Core.bundle = bundle;
            Vars.modDirectory = modDirectory;
            Vars.skipModCode = skipModCode;
        }
    }

    private static Mods load(Fi directory) {
        if (Core.files == null) Core.files = new MockFiles();
        if (Vars.platform == null) Vars.platform = new Platform() {};
        if (Vars.tree == null) Vars.tree = new FileTree();
        Vars.skipModCode = true;
        Vars.modDirectory = directory.child("mods");
        // This ROM contains the pinned stock v8 build 160.8.
        Version.number = 8;
        Version.build = 160;
        Version.revision = 8;
        var mods = new Mods();
        if (Vars.modDirectory.isDirectory()) {
            // Even though the port mocks Arc's graphics, installed mods follow client compatibility.
            boolean headless = Vars.headless;
            Vars.headless = false;
            try {
                mods.load();
            } finally {
                Vars.headless = headless;
            }
        }
        return mods;
    }
}
