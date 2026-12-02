import arc.Core;
import arc.files.Fi;
import arc.util.I18NBundle;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.content.Items;
import mindustry.content.Liquids;
import mindustry.content.UnitTypes;
import mindustry.game.Gamemode;
import mindustry.game.Team;
import mindustry.io.MapIO;
import mindustry.world.Tile;
import mindustry.world.blocks.payloads.BuildPayload;
import mindustry.world.blocks.payloads.Constructor.ConstructorBuild;
import mindustry.world.blocks.payloads.Payload;
import mindustry.world.blocks.payloads.PayloadDeconstructor.PayloadDeconstructorBuild;
import mindustry.world.blocks.payloads.PayloadLoader.PayloadLoaderBuild;
import mindustry.world.blocks.payloads.PayloadRouter.PayloadRouterBuild;
import mindustry.world.blocks.payloads.PayloadUnloader.PayloadUnloaderBuild;
import mindustry.world.blocks.payloads.UnitPayload;
import mindustry.world.blocks.units.Reconstructor;
import mindustry.world.blocks.units.Reconstructor.ReconstructorBuild;

/**
 * Exercises the ported Erekir payload transport blocks on the shared JVM:
 * a Constructor feeds a Payload Loader through a payload conveyor, a Payload
 * Unloader takes the loaded container's items, and a Payload Router feeds two
 * adjacent deconstructors.
 */
public final class UpstreamStockPayloadTransportReference {
    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("Expected a stock map, save path and bundle");
        var save = new Fi(args[1]);
        Core.bundle = I18NBundle.createBundle(new Fi(args[2]), Locale.ENGLISH);
        var session = UpstreamSinglePlayerSession.create(save.parent(), "en");
        try {
            session.startCustomGame(MapIO.createMap(new Fi(args[0]), false), Gamemode.sandbox);
            Vars.state.rules.infiniteResources = false;
            // Reinforced Container requirements are 30 tungsten / 40 graphite.
            // The stock deconstructor refunds requirements * buildCostMultiplier
            // (1.5) = 45 / 60; deconstructRefundMultiplier only applies to the
            // deconstruct command, not to PayloadDeconstructorBuild.
            Vars.state.rules.buildCostMultiplier = 1.5f;
            Vars.state.rules.deconstructRefundMultiplier = 0.25f;
            var team = Vars.state.rules.defaultTeam;

            checkLoader(session, team, 20, 30);
            checkUnloader(session, team, 40, 30);
            checkRouter(session, team, 20, 60);
            checkReconstructor(session, team, 50, 30);

            session.save(save);
            System.out.println("UPSTREAM_STOCK_PAYLOAD_TRANSPORT loader=8 unloader=8 router=alternating");
        } finally {
            session.shutdown();
        }
    }

    /** Constructor -> payload conveyor -> Payload Loader fills a reinforced container from its items. */
    private static void checkLoader(UpstreamSinglePlayerSession session, Team team, int x, int y) {
        field(x - 3, y - 3, x + 8, y + 3);
        Vars.world.tile(x, y).setBlock(Blocks.constructor, team, 0);
        Vars.world.tile(x + 3, y).setBlock(Blocks.payloadConveyor, team, 0);
        Vars.world.tile(x + 6, y).setBlock(Blocks.payloadLoader, team, 0);
        power(x, y, team);
        power(x + 6, y, team);

        var constructor = at(x, y, ConstructorBuild.class);
        var loader = at(x + 6, y, PayloadLoaderBuild.class);
        constructor.configure(Blocks.reinforcedContainer);
        constructor.items.add(Items.tungsten, 45);
        constructor.items.add(Items.graphite, 60);
        loader.items.add(Items.tungsten, 8);

        stepUntil(session, 2000, () -> loader.getPayload() != null);
        requireContainer(loader.getPayload());
        stepUntil(session, 2000, () -> {
            Payload payload = loader.getPayload();
            return payload instanceof BuildPayload build && build.build.items.get(Items.tungsten) == 8;
        });
        var loaded = (BuildPayload) loader.getPayload();
        if (loaded.build.items.get(Items.tungsten) != 8 || !loader.items.empty()) {
            throw new AssertionError("The stock Payload Loader did not fill the container from its own items");
        }
        System.out.println("UPSTREAM_STOCK_PAYLOAD_LOADER content=reinforced-container loads=8");
    }

    /** The original Payload Unloader empties a loaded container into its own storage. */
    private static void checkUnloader(UpstreamSinglePlayerSession session, Team team, int x, int y) {
        field(x - 3, y - 3, x + 5, y + 5);
        Vars.world.tile(x, y).setBlock(Blocks.payloadUnloader, team, 0);
        power(x, y, team);

        var unloader = at(x, y, PayloadUnloaderBuild.class);
        var container = new BuildPayload(Blocks.reinforcedContainer, team);
        container.build.items.add(Items.tungsten, 8);
        unloader.handlePayload(unloader, container);
        if (unloader.getPayload() != container) {
            throw new AssertionError("The stock Payload Unloader rejected the loaded container");
        }
        stepUntil(session, 2000, () -> unloader.items.get(Items.tungsten) == 8);
        if (unloader.items.get(Items.tungsten) != 8) {
            throw new AssertionError("The stock Payload Unloader did not take the container's items");
        }
        System.out.println("UPSTREAM_STOCK_PAYLOAD_UNLOADER content=reinforced-container unloads=8");
    }

    /** One original Payload Router feeds both adjacent deconstructors. */
    private static void checkRouter(UpstreamSinglePlayerSession session, Team team, int x, int y) {
        field(x - 3, y - 5, x + 9, y + 5);
        Vars.world.tile(x, y).setBlock(Blocks.constructor, team, 0);
        Vars.world.tile(x + 3, y).setBlock(Blocks.payloadConveyor, team, 0);
        Vars.world.tile(x + 6, y).setBlock(Blocks.payloadRouter, team, 0);
        Vars.world.tile(x + 6, y - 3).setBlock(Blocks.smallDeconstructor, team, 0);
        Vars.world.tile(x + 6, y + 3).setBlock(Blocks.smallDeconstructor, team, 0);
        power(x, y, team);
        power(x + 6, y - 3, team);
        powerAt(x + 4, y + 3, team);

        var constructor = at(x, y, ConstructorBuild.class);
        var router = at(x + 6, y, PayloadRouterBuild.class);
        var below = at(x + 6, y - 3, PayloadDeconstructorBuild.class);
        var above = at(x + 6, y + 3, PayloadDeconstructorBuild.class);
        constructor.configure(Blocks.reinforcedContainer);
        constructor.items.add(Items.tungsten, 180);
        constructor.items.add(Items.graphite, 240);

        stepUntil(session, 8000, () -> below.deconstructing == null && above.deconstructing == null
            && below.items.get(Items.tungsten) == 45 && below.items.get(Items.graphite) == 60
            && above.items.get(Items.tungsten) == 45 && above.items.get(Items.graphite) == 60);
        if (below.items.get(Items.tungsten) != 45 || below.items.get(Items.graphite) != 60
                || above.items.get(Items.tungsten) != 45 || above.items.get(Items.graphite) != 60) {
            throw new AssertionError("The stock payload router did not feed both adjacent deconstructors");
        }
        System.out.println("UPSTREAM_STOCK_PAYLOAD_ROUTER sides=2 sorted=" + (router.sorted != null));
    }

    /** The original tank refabricator upgrades a Stell payload to a Locus. */
    private static void checkReconstructor(UpstreamSinglePlayerSession session, Team team, int x, int y) {
        field(x - 3, y - 3, x + 5, y + 5);
        power(x, y, team);
        Vars.world.tile(x, y).setBlock(Blocks.tankRefabricator, team, 0);
        Vars.world.tile(x - 2, y).setBlock(Blocks.liquidSource, team, 0);

        var reconstructor = at(x, y, ReconstructorBuild.class);
        var hydrogen = at(x - 2, y, mindustry.world.blocks.sandbox.LiquidSource.LiquidSourceBuild.class);
        hydrogen.configure(Liquids.hydrogen);
        reconstructor.items.add(Items.silicon, 40);
        reconstructor.items.add(Items.tungsten, 30);
        var payload = new UnitPayload(UnitTypes.stell.create(team));
        payload.set(reconstructor.x, reconstructor.y - 4f, 0f);
        reconstructor.handlePayload(reconstructor, payload);
        if (reconstructor.payload != payload) {
            throw new AssertionError("The stock tank refabricator rejected the Stell payload");
        }

        var block = (Reconstructor)reconstructor.block;

        stepUntil(session, 4000, () -> reconstructor.payload != null
            && reconstructor.payload.unit.type == UnitTypes.locus);
        if (reconstructor.payload == null || reconstructor.payload.unit.type != UnitTypes.locus) {
            throw new AssertionError("The stock tank refabricator did not upgrade Stell to Locus");
        }
        if (reconstructor.progress != 0f || reconstructor.items.get(Items.silicon) != 0
                || reconstructor.items.get(Items.tungsten) != 0) {
            throw new AssertionError("The stock tank refabricator did not consume its stock recipe");
        }
        System.out.println("UPSTREAM_STOCK_PAYLOAD_RECONSTRUCTOR stell=locus items=consumed construct="
            + block.constructTime);
    }

    private static <T> T at(int x, int y, Class<T> type) {
        var tile = Vars.world.tile(x, y);
        if (tile == null || !type.isInstance(tile.build)) {
            throw new AssertionError("Missing " + type.getSimpleName() + " at " + x + "," + y);
        }
        return type.cast(tile.build);
    }

    private static void requireContainer(Payload payload) {
        if (!(payload instanceof BuildPayload item) || item.build.block != Blocks.reinforcedContainer) {
            throw new AssertionError("The stock reinforced container did not reach the next building");
        }
    }

    private static void field(int x1, int y1, int x2, int y2) {
        for (int y = Math.max(1, y1); y <= Math.min(Vars.world.height() - 2, y2); y++) {
            for (int x = Math.max(1, x1); x <= Math.min(Vars.world.width() - 2, x2); x++) {
                Tile tile = Vars.world.tile(x, y);
                tile.setBlock(Blocks.air);
                tile.setFloor(Blocks.stone.asFloor());
                tile.setOverlay(Blocks.air);
            }
        }
    }

    private static void power(int x, int y, Team team) {
        powerAt(x, y - 2, team);
    }

    private static void powerAt(int x, int y, Team team) {
        Vars.world.tile(x, y).setBlock(Blocks.powerSource, team, 0);
    }

    private static void stepUntil(UpstreamSinglePlayerSession session, int limit, BooleanSupplier done) {
        for (int i = 0; i < limit && !done.getAsBoolean(); i++) session.stepSimulation(0f, 0f);
    }
}
