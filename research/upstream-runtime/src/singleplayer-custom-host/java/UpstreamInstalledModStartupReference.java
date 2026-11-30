import arc.Core;
import arc.files.Fi;
import arc.util.I18NBundle;
import mindustry.Vars;
import mindustry.content.Items;
import mindustry.ctype.ContentType;
import mindustry.game.Gamemode;
import mindustry.io.MapIO;
import mindustry.type.Item;
import mindustry.type.Liquid;
import mindustry.world.blocks.production.GenericCrafter;
import mindustry.world.blocks.production.GenericCrafter.GenericCrafterBuild;

/** Exercises the original local registry through the playable session and stock save path. */
public final class UpstreamInstalledModStartupReference {
    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("Expected a data directory, stock map and save");
        var directory = new Fi(args[0]);
        var map = new Fi(args[1]);
        var save = new Fi(args[2]);
        Core.bundle = I18NBundle.createEmptyBundle();
        var session = UpstreamSinglePlayerSession.create(directory, "en", null,
            UpstreamSinglePlayerSession.loadSettings(directory));
        try {
            GenericCrafter refiner = Vars.content.getByName(ContentType.block, "fixture-addon-refiner");
            Item ore = Vars.content.getByName(ContentType.item, "fixture-core-ore");
            Item alloy = Vars.content.getByName(ContentType.item, "fixture-addon-alloy");
            Liquid solvent = Vars.content.getByName(ContentType.liquid, "fixture-core-solvent");
            if (refiner == null || ore == null || alloy == null || solvent == null
                    || refiner.id != 447 || ore.id != 22 || alloy.id != 23 || solvent.id != 11) {
                throw new AssertionError("Local content did not reach the playable registry with stock IDs");
            }
            session.startCustomGame(MapIO.createMap(map, false), Gamemode.sandbox);
            Vars.state.rules.waves = false;
            Vars.state.rules.infiniteResources = false;
            var tile = Vars.world.tile(74, 29);
            tile.setBlock(refiner, Vars.state.rules.defaultTeam, 0);
            var build = (GenericCrafterBuild)tile.build;
            build.items.add(Items.copper, 2);
            build.items.add(ore, 3);
            for (int tick = 0; tick < 180 && build.items.get(alloy) < 4; tick++) {
                session.stepSimulation(0, 0);
            }
            float liquid = build.liquids.get(solvent);
            if (build.items.get(alloy) != 4 || build.items.get(Items.copper) != 0
                    || build.items.get(ore) != 0 || liquid <= 0f) {
                throw new AssertionError("The original recipe did not consume and produce the registered mod resources");
            }
            session.save(save);
            if (!session.start(null, save, "modded-startup-save")) throw new AssertionError("Stock save did not reopen");
            var reopened = (GenericCrafterBuild)Vars.world.build(74, 29);
            if (reopened.block != refiner || reopened.items.get(alloy) != 4 || reopened.liquids.get(solvent) != liquid) {
                throw new AssertionError("Stock save reload did not retain the installed building and inventory");
            }
            System.out.println("UPSTREAM_INSTALLED_MOD_STARTUP x=74 y=29 block=" + refiner.name
                + " id=" + refiner.id + " alloy=4 solvent=" + liquid + " save=ok");
        } finally {
            session.shutdown();
        }
    }
}
