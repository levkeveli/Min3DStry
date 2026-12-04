import arc.Core;
import arc.files.Fi;
import arc.util.I18NBundle;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.content.Items;
import mindustry.game.Team;
import mindustry.io.MapIO;
import mindustry.type.Item;
import mindustry.world.Tile;
import mindustry.world.blocks.distribution.Conveyor.ConveyorBuild;
import mindustry.world.blocks.production.GenericCrafter.GenericCrafterBuild;

/**
 * Runs the stock Glacier multi-stage factory chain on the shared JVM:
 * scrap -> Pulverizer -> sand -> Silicon Smelter (+ coal) -> silicon -> Container,
 * then starves the input and checks the chain drains.
 */
public final class UpstreamStockCrafterChainReference {
    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("Expected the stock map, save path and bundle");
        var save = new Fi(args[1]);
        Core.bundle = I18NBundle.createBundle(new Fi(args[2]), Locale.ENGLISH);
        var session = UpstreamSinglePlayerSession.create(save.parent(), "en");
        try {
            session.start(new Fi(args[0]), null, "stock-crafter-chain");
            Vars.state.rules.waves = false;
            Vars.state.rules.lighting = false;
            var team = Vars.state.rules.defaultTeam;
            int x = 60, y = 40;
            clear(x - 6, y - 4, x + 12, y + 4);

            // Scrap -> belt -> 1x1 Pulverizer -> sand belt -> 2x2 Silicon Smelter -> belt -> Container.
            Vars.world.tile(x - 3, y).setBlock(Blocks.itemSource, team, 0);
            Vars.world.tile(x - 2, y).setBlock(Blocks.conveyor, team, 0);
            Vars.world.tile(x - 1, y).setBlock(Blocks.conveyor, team, 0);
            Vars.world.tile(x, y).setBlock(Blocks.pulverizer, team, 0);
            Vars.world.tile(x + 1, y).setBlock(Blocks.conveyor, team, 0);
            Vars.world.tile(x + 2, y).setBlock(Blocks.siliconSmelter, team, 0);
            // Coal -> belt -> Silicon Smelter.
            Vars.world.tile(x + 2, y - 3).setBlock(Blocks.itemSource, team, 0);
            Vars.world.tile(x + 2, y - 2).setBlock(Blocks.conveyor, team, 1);
            Vars.world.tile(x + 2, y - 1).setBlock(Blocks.conveyor, team, 1);
            // Silicon -> belt -> Container.
            Vars.world.tile(x + 4, y).setBlock(Blocks.conveyor, team, 0);
            Vars.world.tile(x + 5, y).setBlock(Blocks.conveyor, team, 0);
            Vars.world.tile(x + 6, y).setBlock(Blocks.reinforcedContainer, team, 0);
            // Stock power for both crafters.
            Vars.world.tile(x, y - 1).setBlock(Blocks.powerSource, team, 0);
            Vars.world.tile(x + 2, y + 2).setBlock(Blocks.powerSource, team, 0);

            // The stock serializer rebuilds building proximity on load; the fixture
            // places blocks directly, so round-trip the save before simulating.
            session.save(save);
            session.start(null, save, "stock-crafter-chain");

            var scrap = Vars.world.tile(x - 3, y).build;
            var coal = Vars.world.tile(x + 2, y - 3).build;
            scrap.configure(Items.scrap);
            coal.configure(Items.coal);
            var pulverizer = (GenericCrafterBuild) Vars.world.tile(x, y).build;
            var smelter = (GenericCrafterBuild) Vars.world.tile(x + 2, y).build;
            var container = Vars.world.tile(x + 6, y).build;

            stepUntil(session, 2400, () -> {
                var belt = Vars.world.tile(x + 1, y).build;
                if (!(belt instanceof ConveyorBuild conveyor) || conveyor.len == 0) return false;
                // v160.8 ConveyorBuild.ids is an Item[] (Conveyor.java:125).
                Item carried = conveyor.ids[0];
                return carried == Items.sand;
            });
            var belt = Vars.world.tile(x + 1, y).build;
            if (!(belt instanceof ConveyorBuild conveyor) || conveyor.len == 0
                    || conveyor.ids[0] != Items.sand) {
                throw new AssertionError("The stock Pulverizer did not put sand on the original conveyor");
            }
            stepUntil(session, 2400, () -> smelter.items.get(Items.sand) > 0);
            if (smelter.items.get(Items.sand) <= 0) {
                throw new AssertionError("The original conveyor did not feed sand into the Silicon Smelter");
            }
            stepUntil(session, 2400, () -> {
                var output = Vars.world.tile(x + 4, y).build;
                if (!(output instanceof ConveyorBuild siliconBelt) || siliconBelt.len == 0) return false;
                Item carried = siliconBelt.ids[0];
                return carried == Items.silicon;
            });
            var output = Vars.world.tile(x + 4, y).build;
            if (!(output instanceof ConveyorBuild siliconBelt) || siliconBelt.len == 0
                    || siliconBelt.ids[0] != Items.silicon) {
                throw new AssertionError("The stock Silicon Smelter did not put silicon on the original conveyor");
            }
            stepUntil(session, 2400, () -> container.items.get(Items.silicon) > 0);
            if (container.items.get(Items.silicon) <= 0) {
                throw new AssertionError("The original conveyor did not store silicon in the Container");
            }
            int stored = container.items.get(Items.silicon);
            System.out.println("UPSTREAM_STOCK_CRAFTER_CHAIN sand=belt silicon=" + stored);

            // Starve the chain: no scrap, then no sand.
            Vars.world.tile(x - 3, y).setBlock(Blocks.air);
            stepUntil(session, 3000, () -> smelter.items.get(Items.sand) == 0 && pulverizer.items.get(Items.scrap) == 0);
            if (smelter.items.get(Items.sand) != 0 || pulverizer.items.get(Items.scrap) != 0) {
                throw new AssertionError("The starved stock chain did not drain its inputs");
            }
            int drained = 0;
            boolean quiet = false;
            for (int window = 0; window < 10 && !quiet; window++) {
                int before = container.items.get(Items.silicon);
                stepUntil(session, 300, () -> false);
                int after = container.items.get(Items.silicon);
                quiet = before == after && smelter.items.get(Items.sand) == 0;
                drained = after;
            }
            if (!quiet) throw new AssertionError("The starved stock chain never drained");
            stepUntil(session, 600, () -> false);
            if (container.items.get(Items.silicon) != drained) {
                throw new AssertionError("The starved stock chain kept producing silicon");
            }
            System.out.println("UPSTREAM_STOCK_CRAFTER_STARVED sand=0 stored=" + stored + " drained=" + drained);

            session.save(save);
            System.out.println("UPSTREAM_STOCK_CRAFTER_CHAIN_DONE stored=" + drained);
        } finally {
            session.shutdown();
        }
    }

    private static void clear(int x1, int y1, int x2, int y2) {
        for (int y = Math.max(1, y1); y <= Math.min(Vars.world.height() - 2, y2); y++) {
            for (int x = Math.max(1, x1); x <= Math.min(Vars.world.width() - 2, x2); x++) {
                Tile tile = Vars.world.tile(x, y);
                tile.setBlock(Blocks.air);
                tile.setFloor(Blocks.stone.asFloor());
                tile.setOverlay(Blocks.air);
            }
        }
    }

    private static void stepUntil(UpstreamSinglePlayerSession session, int limit, BooleanSupplier done) {
        for (int i = 0; i < limit && !done.getAsBoolean(); i++) session.stepSimulation(0f, 0f);
    }
}
