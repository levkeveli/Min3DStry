import arc.Core;
import arc.Settings;
import arc.files.Fi;
import arc.mock.MockFiles;
import mindustry.Vars;
import mindustry.core.FileTree;
import mindustry.core.Platform;
import mindustry.core.Version;
import mindustry.mod.Mods;

/** Reads the same installation inventory with the stock JVM and ARM11 runtimes. */
public final class UpstreamLocalModsProbe {
    public static void main(String[] args) {
        var directory = new Fi(args.length == 0 ? "/3ds/min3dstry/mod-discovery-probe" : args[0]);
        Core.files = new MockFiles();
        Core.settings = new Settings();
        Core.settings.setDataDirectory(directory);
        Core.settings.setAutosave(false);
        Core.settings.load();
        Vars.headless = true;
        Vars.platform = new Platform() {
            @Override
            public ClassLoader loadJar(Fi jar, ClassLoader parent) {
                throw new UnsupportedOperationException("Java class loading is outside the mod discovery probe");
            }
        };
        Vars.tree = new FileTree();
        Vars.modDirectory = directory.child("mods");
        Version.number = 8;
        Version.build = 160;
        Version.revision = 8;
        // This probe exercises installation discovery without running mod code.
        Vars.skipModCode = true;

        var mods = new Mods();
        mods.load();
        for (var mod : mods.getMods()) {
            System.out.println("UPSTREAM_LOCAL_MOD\t" + mod.name + "\t" + mod.meta.displayName
                + "\t" + mod.meta.version + "\t" + mod.state.name());
        }
        for (var mod : mods.orderedMods()) {
            System.out.println("UPSTREAM_LOCAL_MOD_ORDER\t" + mod.name);
        }
        for (String entry : mods.getModStrings()) {
            System.out.println("UPSTREAM_LOCAL_MOD_SERIALIZED\t" + entry);
        }
        System.out.println("UPSTREAM_LOCAL_MODS_DONE count=" + mods.getMods().size);
    }
}
