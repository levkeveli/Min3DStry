import arc.Core;
import arc.files.Fi;
import arc.util.I18NBundle;
import arc.graphics.Blending;
import arc.graphics.g2d.Draw;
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
        if (args.length < 3 || args.length > 4) {
            throw new IllegalArgumentException("Expected a data directory, stock map, save and optional atlas");
        }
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
            if (args.length == 4) verifyAtlasFallback(new Fi(args[3]), refiner, reopened);
            System.out.println("UPSTREAM_INSTALLED_MOD_STARTUP x=74 y=29 block=" + refiner.name
                + " id=" + refiner.id + " alloy=4 solvent=" + liquid + " save=ok");
        } finally {
            session.shutdown();
        }
    }

    private static void verifyAtlasFallback(Fi atlas, GenericCrafter refiner, GenericCrafterBuild build) {
        UpstreamTerrainDrawProbe.loadAtlas(atlas, () -> {});
        var error = Core.atlas.find("error");
        if (refiner.region != error) throw new AssertionError("The stock atlas did not resolve the absent sprite");
        int[] draws = {0};
        var target = new UpstreamTerrainDrawProbe.TerrainTarget() {
            @Override public void begin(int left, int bottom, int width, int height) {}
            @Override public void drawSolidQuad(float[] vertices, int offset, Blending blending) {}
            @Override public void end() {}
            @Override
            public void draw(int page, int left, int top, int width, int height, float x, float y,
                             float originX, float originY, float drawWidth, float drawHeight, float rotation,
                             int color, int mixColor, Blending blending) {
                if (page == UpstreamTerrainDrawProbe.pageIndex(error) && left == error.getX() && top == error.getY()
                        && width == error.width && height == error.height) draws[0]++;
            }
        };
        UpstreamTerrainDrawProbe.liveViewport(target);
        build.draw();
        if (draws[0] != 1) throw new AssertionError("The mod block did not draw the original fallback");

        var mods = Vars.mods;
        try {
            Vars.mods = null;
            UpstreamTerrainDrawProbe.liveViewport(target);
            try {
                Draw.rect(error, 0, 0);
                throw new AssertionError("The vanilla atlas check did not reject a missing sprite");
            } catch (IllegalStateException expected) {
                if (!"Missing terrain sprite".equals(expected.getMessage())) throw expected;
            }
        } finally {
            Vars.mods = mods;
        }
        System.out.println("UPSTREAM_INSTALLED_MOD_ATLAS mod=stock-error vanilla=strict");
    }
}
