import port.render.UpstreamCrackAtlas;
import port.render.UpstreamFluidAtlas;
import port.render.UpstreamCanvasTexture;
import port.render.UpstreamLogicAtlas;
import port.render.UpstreamLogicFont;
import port.render.UpstreamLogicFramebuffer;
import port.render.UpstreamLogicFramebuffer.RasterTexture;
import port.render.WeatherNoiseTexture;
import port.logic.UpstreamClientLogic;
import port.audio.Arm11AudioReference;
import arc.Core;
import arc.Settings;
import arc.audio.AudioBus;
import arc.audio.Sound;
import arc.files.Fi;
import arc.graphics.Blending;
import arc.graphics.Camera;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.graphics.g2d.Lines;
import arc.graphics.g2d.SpriteBatch;
import arc.graphics.g2d.TextureAtlas.AtlasRegion;
import arc.graphics.g2d.TextureAtlas.TextureAtlasData;
import arc.graphics.g2d.TextureRegion;
import arc.math.geom.Vec2;
import arc.mock.MockAudio;
import arc.mock.MockGraphics;
import arc.struct.Seq;
import arc.struct.ObjectSet;
import arc.util.Time;
import arc.util.io.Reads;
import arc.util.io.Writes;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.function.Predicate;
import mindustry.Vars;
import mindustry.ui.Fonts;
import mindustry.ai.BlockIndexer;
import mindustry.content.Blocks;
import mindustry.core.Renderer;
import mindustry.content.Fx;
import mindustry.content.Items;
import mindustry.content.StatusEffects;
import mindustry.content.Liquids;
import mindustry.content.UnitTypes;
import mindustry.ctype.ContentType;
import mindustry.entities.bullet.BulletType;
import mindustry.entities.bullet.ContinuousLaserBulletType;
import mindustry.entities.bullet.LaserBoltBulletType;
import mindustry.entities.bullet.LaserBulletType;
import mindustry.entities.bullet.PointLaserBulletType;
import mindustry.entities.bullet.ShrapnelBulletType;
import mindustry.entities.units.BuildPlan;
import mindustry.gen.Builderc;
import mindustry.gen.Building;
import mindustry.gen.Groups;
import mindustry.gen.Payloadc;
import mindustry.gen.BlockUnitc;
import mindustry.gen.Crawlc;
import mindustry.gen.DisplayCmd;
import mindustry.gen.EffectCallPacket;
import mindustry.gen.Player;
import mindustry.gen.Tankc;
import mindustry.gen.UnitWaterMove;
import mindustry.world.blocks.heat.HeatConductor.HeatConductorBuild;
import mindustry.world.blocks.liquid.Conduit.ConduitBuild;
import mindustry.world.blocks.power.VariableReactor.VariableReactorBuild;
import mindustry.world.blocks.production.HeatCrafter.HeatCrafterBuild;
import mindustry.world.blocks.liquid.LiquidBlock;
import mindustry.game.Team;
import mindustry.game.MapObjectives;
import mindustry.game.MapObjectives.BuildCountObjective;
import mindustry.game.MapObjectives.ItemObjective;
import mindustry.game.MapObjectives.QuadMarker;
import mindustry.game.MapObjectives.TextureMarker;
import mindustry.graphics.CacheLayer;
import mindustry.graphics.Layer;
import mindustry.graphics.Pal;
import mindustry.logic.LMarkerControl;
import mindustry.type.Category;
import mindustry.world.Block;
import mindustry.world.blocks.defense.OverdriveProjector.OverdriveBuild;
import mindustry.world.blocks.defense.ShockwaveTower.ShockwaveTowerBuild;
import mindustry.world.blocks.defense.turrets.BaseTurret;
import mindustry.world.blocks.defense.turrets.ContinuousTurret;
import mindustry.world.blocks.defense.turrets.ItemTurret;
import mindustry.world.blocks.defense.turrets.LiquidTurret;
import mindustry.world.blocks.defense.turrets.PayloadAmmoTurret;
import mindustry.world.blocks.defense.turrets.PowerTurret;
import mindustry.world.blocks.defense.turrets.ReloadTurret;
import mindustry.world.blocks.power.LightBlock;
import mindustry.world.blocks.production.BeamDrill;
import mindustry.world.blocks.production.BeamDrill.BeamDrillBuild;
import mindustry.world.blocks.production.BurstDrill.BurstDrillBuild;
import mindustry.world.blocks.production.Drill.DrillBuild;
import mindustry.world.blocks.production.GenericCrafter.GenericCrafterBuild;
import mindustry.world.blocks.production.WallCrafter.WallCrafterBuild;
import mindustry.world.blocks.storage.CoreBlock;
import mindustry.world.blocks.campaign.Accelerator;
import mindustry.world.blocks.campaign.Accelerator.AcceleratorBuild;
import mindustry.world.blocks.logic.CanvasBlock;
import mindustry.world.blocks.logic.CanvasBlock.CanvasBuild;
import mindustry.world.blocks.logic.LogicBlock;
import mindustry.world.blocks.logic.LogicBlock.LogicBuild;
import mindustry.world.blocks.logic.LogicBlock.LogicLink;
import mindustry.world.blocks.logic.LogicDisplay.LogicDisplayBuild;
import mindustry.world.blocks.logic.LogicDisplay;
import mindustry.world.blocks.logic.TileableLogicDisplay.TileableLogicDisplayBuild;
import mindustry.world.blocks.payloads.BuildPayload;
import mindustry.world.blocks.payloads.Constructor;
import mindustry.world.blocks.payloads.Payload;
import mindustry.world.blocks.payloads.UnitPayload;
import mindustry.world.blocks.payloads.PayloadConveyor;
import mindustry.world.blocks.payloads.PayloadConveyor.PayloadConveyorBuild;
import mindustry.world.blocks.units.UnitFactory;
import mindustry.world.blocks.distribution.ItemBridge;
import mindustry.world.blocks.distribution.MassDriver;
import mindustry.world.blocks.payloads.PayloadMassDriver;
import mindustry.world.blocks.power.PowerNode;
import mindustry.world.blocks.units.UnitFactory.UnitFactoryBuild;
import mindustry.type.Item;

public final class UpstreamBuildingLayersReference implements UpstreamTerrainDrawProbe.TerrainTarget {
    private record Sprite(float x, float y, int page, int left, int top, int width, int height, float rotation, int color, int mixColor, Blending blending) {}
    private final List<Sprite> sprites = new ArrayList<>();
    private final List<float[]> solidQuads = new ArrayList<>();
    private float cloudSpan;
    private record UnitBuild(int page, int left, int top, int width, int height, float x, float y,
                             float rotation, float progress, float alpha, float phase) {}
    private final List<UnitBuild> unitBuilds = new ArrayList<>();
    private final List<UpstreamCanvasTexture> canvasDraws = new ArrayList<>();
    private int texturedQuads;
    private UpstreamCanvasTexture canvasQuadTexture;
    private float[] canvasQuadVertices;
    private final List<RasterTexture> displayDraws = new ArrayList<>();
    private final List<Integer> displayFirstPixels = new ArrayList<>();

    private static void verifyRoundTitles() {
        var rules = Vars.state.rules;
        boolean pvp = rules.pvp;
        try {
            rules.pvp = false;
            if (!Core.bundle.get("gameover").equals(UpstreamStatusHud.roundTitle(Team.crux))) {
                throw new AssertionError("Expected the original localized survival result");
            }
            rules.pvp = true;
            var expected = Core.bundle.format("gameover.pvp", Team.crux.coloredName());
            if (!expected.equals(UpstreamStatusHud.roundTitle(Team.crux)) || expected.equals("gameover.pvp")) {
                throw new AssertionError("Expected the original localized PvP team result");
            }
            System.out.println("UPSTREAM_ROUND_HUD survival=stock pvp=stock");
        } finally {
            rules.pvp = pvp;
        }
    }

    private static void verifyLiveChatInput() {
        var input = new UpstreamChatInput();
        int open = 1 << 22, send = 1 << 17, cancel = 1 << 19;
        if (input.update(send, -1) != null || input.open()) throw new AssertionError("Closed chat");
        input.update(open, -1);
        if (!input.open()) throw new AssertionError("Open chat");
        // Shift, H, ordinary i, space, 3, Backspace, and i again.
        input.update(0, 32 | 214 << 16);
        input.update(0, 176 | 132 << 16);
        input.update(0, 32 | 214 << 16);
        input.update(0, 240 | 93 << 16);
        input.update(0, 192 | 214 << 16);
        input.update(0, 80 | 53 << 16);
        input.update(0, 290 | 214 << 16);
        input.update(0, 240 | 93 << 16);
        if (!"Hi i".equals(input.update(send, -1)) || input.open()) {
            throw new AssertionError("Chat touch editing and submit");
        }
        input.update(open, -1);
        input.update(0, 240 | 93 << 16);
        if (input.update(cancel, -1) != null || input.open()) throw new AssertionError("Cancel chat");
        input.update(open, -1);
        for (int i = 0; i < Vars.maxTextLength + 5; i++) input.update(0, 240 | 93 << 16);
        if (input.update(send, -1).length() != Vars.maxTextLength) throw new AssertionError("Stock chat length");
        System.out.println("UPSTREAM_CHAT_TOUCH_REFERENCE submit=ok cancel=ok stockLimit=" + Vars.maxTextLength);
    }

    /**
     * Audits the stock catalog against the staged menu icons and classifies every
     * configurable catalog block by the stock config shape it exposes.
     */
    private static void verifyCatalogCoverage(Fi manifest) {
        var icons = new ObjectSet<String>();
        for (String line : manifest.readString().split("\n")) {
            String[] columns = line.split("\t");
            if (columns.length >= 2 && !"file".equals(columns[0])) icons.add(columns[1]);
        }

        var catalog = new UpstreamPlacementCatalog();
        int entries = 0, missingIcons = 0, item = 0, content = 0, toggle = 0, factory = 0,
            link = 0, command = 0, text = 0, color = 0, action = 0, unclassified = 0;
        for (var category : Category.all) {
            for (var block : catalog.getUnlockedByCategory(category)) {
                entries++;
                if (!icons.contains(block.name)) missingIcons++;
                if (!block.configurable) continue;
                if (block instanceof PowerNode || block instanceof ItemBridge
                    || block instanceof MassDriver || block instanceof PayloadMassDriver) {
                    link++;
                } else if (block instanceof UnitFactory) {
                    factory++;
                } else if (block.configurations.containsKey(Item.class)) {
                    item++;
                } else if (block.configurations.containsKey(Boolean.class)) {
                    toggle++;
                } else if (block.configurations.containsKey(Block.class)
                    || block.configurations.containsKey(mindustry.type.UnitType.class)) {
                    content++;
                } else if (block.configurations.containsKey(Integer.class)) {
                    color++;
                } else if (block.configurations.containsKey(String.class)) {
                    text++;
                } else if (block.configurations.containsKey(mindustry.ai.UnitCommand.class)) {
                    command++;
                } else if (block.configurations.isEmpty()) {
                    // Stock tap-action configs (launch pads, accelerators).
                    action++;
                } else {
                    unclassified++;
                }
            }
        }
        if (missingIcons != 0) {
            throw new AssertionError("Catalog blocks without a staged menu icon: " + missingIcons);
        }
        if (toggle == 0 || content == 0) {
            throw new AssertionError("Catalog audit did not see the switch/payload-router config kinds");
        }
        if (unclassified != 0) {
            throw new AssertionError("Unclassified stock config kinds: " + unclassified);
        }
        System.out.println("UPSTREAM_CONFIG_COVERAGE catalog=" + entries + " icons=ok item=" + item
            + " content=" + content + " toggle=" + toggle + " factory=" + factory + " link=" + link
            + " command=" + command + " text=" + text + " color=" + color + " action=" + action + " unclassified=0");
    }

    /**
     * Walks every unlocked category page through the touch catalog adapter and
     * fails if a page is unreachable or paging overshoots the stock entry count.
     */
    private static void verifyPalettePaging() {
        var catalog = new UpstreamPlacementCatalog();
        var menu = new UpstreamBuildMenu();
        int categories = 0, entries = 0, pages = 1;
        for (var category : Category.all) {
            var blocks = catalog.getUnlockedByCategory(category);
            if (blocks.isEmpty()) continue;
            categories++;
            entries += blocks.size;
            int expected = (blocks.size + UpstreamBuildMenu.ROWS - 1) / UpstreamBuildMenu.ROWS;
            pages = Math.max(pages, expected);
            menu.open(blocks.first());
            int visited = 1;
            while (menu.nextPage()) {
                if (visited > 64) throw new AssertionError("Catalog paging did not terminate");
                menu.tap(276, UpstreamBuildMenu.FOOTER_TOP + 8);
                if (visited >= expected) {
                    throw new AssertionError("Catalog paged past " + expected + " pages in "
                        + category.name());
                }
                visited++;
            }
            if (visited != expected) {
                throw new AssertionError("Category " + category.name() + " pages " + visited
                    + " of " + expected);
            }
            menu.tap(160, 218);
        }
        System.out.println("UPSTREAM_PALETTE_CATALOG categories=" + categories + " entries=" + entries
            + " pages=" + pages + " paging=ok");
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 3 && args[0].equals("--packaged-graphics")) {
            verifySpriteAtlas(new Fi(args[2]));
            var font = new Fi(args[1]);
            UpstreamLogicFont.load(font);
            verifyLogicFontPixels(font);
            return;
        }
        if (args.length == 2 && args[0].equals("--logic-font")) {
            var font = new Fi(args[1]);
            UpstreamLogicFont.load(font);
            verifyLogicFontPixels(font);
            return;
        }
        if (args.length < 3 || args.length == 6 || args.length > 7) {
            throw new IllegalArgumentException("Expected Glacier, sprites.aatls, block_colors.png, optional bundle base, logicids.dat, then paired world atlas tiles and logic font");
        }
        if (args.length >= 4) Core.bundle = UpstreamInterfaceLocale.loadForStockClient(new Fi(args[3]), 1, "en");
        CacheLayer.init();
        UpstreamWorldLoadProbe.load(new String[]{args[0]}, () -> Vars.indexer = new BlockIndexer());
        UpstreamTerrainDrawProbe.loadAtlas(new Fi(args[1]), UpstreamFluidAtlas::load);
        Vars.content.loadColors(new Fi(args[2]));
        UpstreamCrackAtlas.load();
        Fi menuIcons = new Fi(args[1]).parent().child("menu-icons.tsv");
        if (menuIcons.exists()) verifyCatalogCoverage(menuIcons);
        verifyPalettePaging();

        var target = new UpstreamBuildingLayersReference();
        var viewport = UpstreamTerrainDrawProbe.liveViewport(target);
        verifyLiveChatInput();
        if (args.length >= 4) verifyRoundTitles();
        target.verifyArcOrder();
        target.verifyTexturedLine();
        target.verifyAcceleratorTakeoff(viewport);
        target.verifyTeamPingDrawing();
        target.verifyFactory(viewport);
        target.verifyRemoteBuildPreview();

        // The visible two-tile wall starts one tile west of the viewport.
        viewport.moveTo(24, 30);
        var viewer = Team.sharded;
        if (args.length >= 4) verifyPowerBar(viewer);
        if (args.length >= 4) verifyLiquidBarLabels(viewer);
        if (args.length >= 4) verifyLiquidBarFixedLabels(viewer);
        if (args.length >= 4) verifyBasicBarLabels(viewer);
        if (args.length >= 4) verifySpecificBarProviders(viewer);
        verifyLiquidBar(viewer);
        verifyLiquidBarFixed(viewer);
        verifyBasicBars(viewer);
        var conveyor = Vars.world.tile(25, 31);
        var edgeWall = Vars.world.tile(23, 35);
        var offscreenWall = Vars.world.tile(21, 39);
        var drill = Vars.world.tile(28, 37);
        conveyor.setBlock(Blocks.conveyor, viewer, 1);
        edgeWall.setBlock(Blocks.copperWallLarge, viewer, 0);
        offscreenWall.setBlock(Blocks.copperWallLarge, viewer, 0);
        drill.setBlock(Blocks.mechanicalDrill, viewer, 0);

        target.sprites.clear();
        var layers = new UpstreamBuildingLayers();
        layers.render(viewport, viewer, build ->
            build.block == Blocks.conveyor || build.block == Blocks.copperWallLarge || build.block == Blocks.mechanicalDrill);

        int cached = target.firstAt(edgeWall.drawx(), edgeWall.drawy());
        int moving = target.firstAt(conveyor.drawx(), conveyor.drawy());
        int producing = target.firstAt(drill.drawx(), drill.drawy());
        long visibleWallSprites = target.sprites.stream()
            .filter(sprite -> sprite.x() == edgeWall.drawx() && sprite.y() == edgeWall.drawy() && !shadow(sprite)).count();
        if (visibleWallSprites != 1 || moving < 0 || cached <= moving || producing <= cached
                || target.firstAt(offscreenWall.drawx(), offscreenWall.drawy()) != -1) {
            throw new AssertionError("Unexpected stock building culling or layer order: " + target.sprites);
        }
        System.out.printf("UPSTREAM_BUILDING_LAYERS draws=%d wall=%d conveyor=%d drill=%d%n",
            target.sprites.size(), cached, moving, producing);
        var crack = Core.atlas.find("cracks-2-4");
        edgeWall.build.health = edgeWall.build.maxHealth * 0.5f;
        drill.build.health = drill.build.maxHealth * 0.5f;
        target.sprites.clear();
        layers.render(viewport, viewer, build -> build.block == Blocks.copperWallLarge || build.block == Blocks.mechanicalDrill);
        target.verifyCrack(crack, edgeWall.build);
        target.verifyCrack(crack, drill.build);
        System.out.println("UPSTREAM_BUILDING_CRACKS region=cracks-2-4 wall=1 drill=1");
        target.verifyFluidDrawing(layers, viewport, viewer);
        target.verifyBuildingEffects(layers, viewport, viewer);
        target.verifyDynamicLight(layers, viewport, viewer);
        target.verifyShadows(layers, viewport, viewer);
        target.verifyPayloadMix(layers, viewport, viewer);
        target.verifyCarriedBuildings(layers, viewport, viewer);
        target.verifyErekirConveyorCargo(layers, viewport, viewer);
        target.verifyUnits(viewer);
        target.verifyCarriedUnits(layers, viewport, viewer);
        target.verifyNavalWake(viewer);
        target.verifyTankTreads(viewer);
        target.verifyCoreVariants(layers, viewport, viewer);
        target.verifyErekirStarterBlocks(layers, viewport, viewer);
        target.verifyExtractorDraws(layers, viewport, viewer);
        target.verifyLiveBuildingRegistry(layers, viewport, viewer, block -> block instanceof BaseTurret, "TURRET");
        target.verifyTurretBarrel(layers, viewport, viewer);
        // The stock Liquid Bridge is liquid-category, so the live predicate's
        // Category.liquid branch must keep both bridge blocks drawable.
        if (Blocks.bridgeConduit.category != Category.liquid
                || Blocks.phaseConduit.category != Category.liquid) {
            throw new AssertionError("Stock Liquid Bridge is not in the liquid draw category");
        }
        int power = target.verifyLiveBuildingRegistry(
            layers, viewport, viewer, UpstreamBuildingLayers::supportsPowerDraw, "POWER");
        int distribution = target.verifyLiveBuildingRegistry(
            layers, viewport, viewer, UpstreamBuildingLayers::supportsDistributionDraw, "DISTRIBUTION");
        int liquid = target.verifyLiveBuildingRegistry(
            layers, viewport, viewer, block -> block.category == Category.liquid, "LIQUID");
        int materials = target.verifyLiveBuildingRegistry(layers, viewport, viewer,
            block -> UpstreamBuildingLayers.supportsMaterialDraw(block) && !(block instanceof CoreBlock),
            "MATERIAL");
        if (power != 26) throw new AssertionError("Expected 26 stock power buildings, got " + power);
        if (distribution != 28) {
            throw new AssertionError("Expected 28 stock distribution buildings, got " + distribution);
        }
        if (liquid != 21) throw new AssertionError("Expected 21 stock liquid buildings, got " + liquid);
        if (materials != 52) throw new AssertionError("Expected 52 stock material buildings, got " + materials);
        target.verifyLiquidBridgeTransfer(viewer);
        target.verifyLiquidRouterTransfer(viewer);
        target.verifyLiquidJunctionRouting(viewer);
        target.verifyCanvas(viewer);
        if (args.length >= 4) verifyObjectiveHud();
        if (args.length >= 5) verifyClientProcessor(new Fi(args[4]), viewer);
        if (args.length == 7) target.verifyLogicDisplay(new Fi(args[5]), new Fi(args[6]), viewer);
        target.verifyUnitProjectiles(viewport, viewer);
        target.verifyClientEffects(viewport);
        target.verifyTurretBeamBullets(viewport, viewer);
        target.verifyClientStatus(viewer);
        target.verifyGraphicsOverlays(layers, viewport, viewer);
        verifyPositionalAudioDispatch();
        Arm11AudioReference.verifyStockRegistry();
        UpstreamPuddleReference.verify();
        UpstreamWeatherLayersReference.verify();
    }

    private void verifyGraphicsOverlays(UpstreamBuildingLayers layers, UpstreamTerrainDrawProbe.Viewport viewport,
                                        Team viewer) {
        var previousSettings = Core.settings;
        float previousLaser = Renderer.laserOpacity;
        float previousUnitLaser = Renderer.unitLaserOpacity;
        float previousBridge = Renderer.bridgeOpacity;
        var local = Vars.world.tile(34, 33);
        var enemy = Vars.world.tile(38, 33);
        var node = Vars.world.tile(31, 34);
        var connected = Vars.world.tile(31, 38);
        local.setBlock(Blocks.graphitePress, viewer, 0);
        enemy.setBlock(Blocks.graphitePress, Team.crux, 0);
        node.setBlock(Blocks.powerNode, viewer, 0);
        connected.setBlock(Blocks.powerNode, viewer, 0);
        node.build.power.links.addUnique(connected.pos());
        connected.build.power.links.addUnique(node.pos());
        viewport.moveTo(24, 30);
        try {
            Core.settings = new Settings();
            Core.settings.put("lasersopacity", 0);
            Core.settings.put("unitlaseropacity", 30);
            Core.settings.put("bridgeopacity", 65);
            Core.settings.put("blockstatus", false);
            var laser = ((PowerNode)Blocks.powerNode).laser;
            sprites.clear();
            solidQuads.clear();
            layers.render(viewport, viewer, build -> build.block == Blocks.graphitePress || build.block == Blocks.powerNode);
            if (statusDiamond(local.build) || statusDiamond(enemy.build)
                    || sprites.stream().anyMatch(sprite -> matchesRegion(sprite, laser))
                    || Renderer.laserOpacity != 0f || Renderer.unitLaserOpacity != 0.3f || Renderer.bridgeOpacity != 0.65f) {
                throw new AssertionError("Stock graphics preferences did not hide status and power links or apply opacity");
            }

            Core.settings.put("blockstatus", true);
            Core.settings.put("lasersopacity", 100);
            sprites.clear();
            solidQuads.clear();
            layers.render(viewport, viewer, build -> build.block == Blocks.graphitePress || build.block == Blocks.powerNode);
            boolean alliedStatus = statusDiamond(local.build), enemyStatus = statusDiamond(enemy.build);
            boolean hasLaser = sprites.stream().anyMatch(sprite -> matchesRegion(sprite, laser));
            if (!alliedStatus || enemyStatus || !hasLaser || Renderer.laserOpacity != 1f) {
                throw new AssertionError("Expected the stock allied status and visible laser: allied=" + alliedStatus
                    + " enemy=" + enemyStatus + " laser=" + hasLaser + " opacity=" + Renderer.laserOpacity);
            }
            if (UpstreamBuildingLayers.stockStatusAlpha(0.625f) != 0f
                    || Math.abs(UpstreamBuildingLayers.stockStatusAlpha(0.9f) - 0.5f) > 0.001f) {
                throw new AssertionError("Stock status should fade with the rendered view scale");
            }
            verifyRangeOverlay(viewer);
            System.out.println("UPSTREAM_STOCK_GRAPHICS_OVERLAYS status=allied stockLaser=visible-hidden fade=stock");
        } finally {
            Core.settings = previousSettings;
            Renderer.laserOpacity = previousLaser;
            Renderer.unitLaserOpacity = previousUnitLaser;
            Renderer.bridgeOpacity = previousBridge;
        }
    }

    private void verifyRangeOverlay(Team viewer) {
        var previousPlayer = Vars.player;
        Vars.player = Player.create();
        Vars.player.team(viewer);
        try {
            var allied = Vars.world.tile(32, 33);
            var enemy = Vars.world.tile(32, 37);
            allied.setBlock(Blocks.duo, viewer, 0);
            enemy.setBlock(Blocks.duo, Team.crux, 0);
            solidQuads.clear();
            UpstreamNativeRangeOverlay.draw(allied);
            int rangeQuads = solidQuads.size();
            if (rangeQuads == 0) throw new AssertionError("Expected the stock allied range outline");
            UpstreamNativeRangeOverlay.draw(enemy);
            Core.settings.put("new3ds-show-turret-ranges", false);
            UpstreamNativeRangeOverlay.draw(allied);
            if (solidQuads.size() != rangeQuads) {
                throw new AssertionError("Opponent and disabled ranges must stay hidden");
            }
            System.out.println("UPSTREAM_STOCK_TURRET_RANGE allied=visible enemy=hidden disabled=hidden");
        } finally {
            Vars.player = previousPlayer;
        }
    }

    private boolean statusDiamond(Building build) {
        float offset = (build.block.size - 1f) * Vars.tilesize / 2f;
        float x = build.x + offset, y = build.y - offset;
        int expected = Float.floatToRawIntBits(build.status().color.toFloatBits()) & 0xffffff;
        return sprites.stream().anyMatch(sprite ->
            Math.abs(sprite.x() - x) < 0.001f && Math.abs(sprite.y() - y) < 0.001f
                && sprite.rotation() == 45f && matchesRegion(sprite, Core.atlas.white())
                && (sprite.color() & 0xffffff) == expected);
    }

    private void verifyTeamPingDrawing() {
        var previous = Vars.player;
        Vars.player = Player.create();
        Vars.player.team(Team.sharded);
        var teammate = Player.create();
        teammate.team(Team.sharded);
        teammate.name = "Teammate";
        teammate.color.set(Color.cyan);
        teammate.pingX = 240f;
        teammate.pingY = 264f;
        teammate.pingTime = 0.8f;
        teammate.pingText = "Build here";
        teammate.add();
        int before = solidQuads.size();
        var labels = new ArrayList<String>();
        try {
            var pings = new UpstreamWorldPings();
            pings.draw(60f, 2.5f, (text, x, y, flags, size, align, lineAlign) -> {
                if (x != teammate.pingX || y <= teammate.pingY) {
                    throw new AssertionError("The stock label must remain above the ping location");
                }
                labels.add(text.plain());
            });
            if (solidQuads.size() <= before || !labels.equals(List.of("Teammate", "Build here"))
                    || Math.abs(teammate.pingTime - 0.75f) > 0.0001f) {
                throw new AssertionError("Missing stock ping geometry, names or countdown");
            }
            pings.draw(1200f, 2.5f, (text, x, y, flags, size, align, lineAlign) -> {});
            if (teammate.isPinging()) throw new AssertionError("The original ping should expire");
            System.out.println("UPSTREAM_TEAM_PING_DRAW geometry=ok labels=2 expiry=ok");
        } finally {
            teammate.remove();
            Vars.player = previous;
        }
    }

    private void verifyRemoteBuildPreview() {
        var team = Vars.state.rules.defaultTeam;
        var core = team.core();
        var tile = Vars.world.tile(core.tileX() - 5, core.tileY());
        var unit = UnitTypes.alpha.create(team);
        unit.set(tile.worldx(), tile.worldy() - 24f);
        unit.addBuild(new mindustry.entities.units.BuildPlan(tile.x, tile.y, 0, Blocks.conveyor));
        unit.updateBuilding(true);
        sprites.clear();
        try {
            if (unit.isLocal() || !unit.activelyBuilding()) throw new AssertionError("Expected an active remote builder");
            port.render.UpstreamRemoteBuildPlans.draw(unit);
            if (firstAt(tile.worldx(), tile.worldy()) < 0 || sprites.size() < 4) {
                throw new AssertionError("The remote builder did not submit its conveyor preview and build beam");
            }
            System.out.println("UPSTREAM_REMOTE_BUILD_PREVIEW stock-conveyor=ok build-beam=ok");
        } finally {
            Draw.reset();
        }
    }
    private static void verifyPositionalAudioDispatch() {
        Core.audio = new MockAudio() {
            @Override public boolean initialized() { return true; }
        };
        Core.audio.sfxVolume = 0.8f;
        Core.camera = new Camera();
        Core.camera.width = 128f;
        var sample = new Sound() {
            @Override public boolean valid() { return true; }

            @Override
            protected int playSource(AudioBus bus, float volume, float pitch, float pan, boolean loop) {
                if (bus != Core.audio.soundBus || Math.abs(volume - 0.4f) > 0.001f || pitch != 1.2f
                        || pan != 0.5f || loop) {
                    throw new AssertionError("Arc did not preserve the original positional audio parameters");
                }
                return 23;
            }
        };
        if (sample.at(32f, 0f, 1.2f, 0.5f) != 23) throw new AssertionError("Arc did not return the backend voice");
        System.out.println("UPSTREAM_LIVE_AUDIO_REFERENCE volume=0.4 pitch=1.2 pan=0.5 voice=23");
    }

    private void verifyUnitProjectiles(UpstreamTerrainDrawProbe.Viewport viewport, Team viewer) {
        Vars.net.setClientConnected();
        Core.audio = new MockAudio();
        var gamma = UnitTypes.gamma.spawn(viewer, 648f, 208f, 0f);
        var dagger = UnitTypes.dagger.spawn(viewer, 648f, 224f, 0f);
        Vars.player.unit(gamma);
        var peer = Player.create();
        peer.team(viewer);
        peer.unit(dagger);
        if (!gamma.isLocal() || !dagger.isRemote()) throw new AssertionError("Expected local and remote units");
        UpstreamClientProjectiles.load();
        gamma.aim(730f, 208f, true);
        dagger.aim(730f, 224f, true);
        gamma.controlWeapons(true, true);
        dagger.controlWeapons(true, true);
        float oldDelta = Time.delta;
        Time.delta = 1f;
        try {
            for (int i = 0; i < 7; i++) {
                Time.update();
                UpstreamClientProjectiles.update();
            }
            if (Groups.bullet.count(bullet -> bullet.owner == gamma) != 2
                    || !Groups.bullet.contains(bullet -> bullet.owner == gamma && bullet.trail != null)
                    || !Groups.bullet.contains(bullet -> bullet.owner == dagger && bullet.vel.x > 0f)) {
                throw new AssertionError("The pinned Gamma burst, its trail or the remote Dagger did not advance");
            }
            sprites.clear();
            solidQuads.clear();
            viewport.moveTo(73, 20);
            int count = UpstreamClientProjectiles.draw(viewport);
            if (count < 3 || solidQuads.isEmpty()) throw new AssertionError("Stock projectiles did not draw");
            requireRegion(Core.atlas.find("bullet"));

            gamma.controlWeapons(true, false);
            dagger.controlWeapons(true, false);
            int shots = Arrays.stream(gamma.mounts).mapToInt(mount -> mount.totalShots).sum()
                + Arrays.stream(dagger.mounts).mapToInt(mount -> mount.totalShots).sum();
            for (int i = 0; i < 90; i++) {
                Time.update();
                UpstreamClientProjectiles.update();
            }
            int after = Arrays.stream(gamma.mounts).mapToInt(mount -> mount.totalShots).sum()
                + Arrays.stream(dagger.mounts).mapToInt(mount -> mount.totalShots).sum();
            if (!Groups.bullet.isEmpty() || shots != after) {
                throw new AssertionError("Stock projectiles did not clear after releasing both units");
            }
        } finally {
            Time.delta = oldDelta;
        }
        System.out.println("UPSTREAM_ORIGINAL_PROJECTILES gamma=burst dagger=remote atlas=ok trail=ok release=ok");
    }

    private void verifyClientEffects(UpstreamTerrainDrawProbe.Viewport viewport) {
        Vars.net.setClientConnected();
        UpstreamClientEffects.load();
        viewport.moveTo(73, 20);
        UpstreamClientEffects.follow(viewport);
        Groups.effect.clear();
        var lightning = Seq.with(new Vec2(600f, 200f), new Vec2(624f, 208f), new Vec2(640f, 196f));
        Fx.lightning.at(600f, 200f, 0f, Color.white, lightning);
        Fx.explosion.at(632f, 200f);
        if (Groups.effect.size() < 2) {
            throw new AssertionError("Stock effects did not enter Groups.effect: " + Groups.effect.size());
        }
        float oldDelta = Time.delta;
        try {
            Time.delta = 1f;
            UpstreamClientEffects.update();
            UpstreamClientEffects.update();
            sprites.clear();
            solidQuads.clear();
            int drawn = UpstreamClientEffects.draw(viewport);
            if (drawn < 2 || (sprites.isEmpty() && solidQuads.isEmpty())) {
                throw new AssertionError("Stock effects did not draw: drawn=" + drawn
                    + " sprites=" + sprites.size() + " quads=" + solidQuads.size());
            }
            var packet = new EffectCallPacket();
            packet.effect = Fx.explosion;
            packet.x = 648f;
            packet.y = 200f;
            packet.rotation = 0f;
            packet.color = Color.white;
            int before = Groups.effect.size();
            packet.handleClient();
            if (Groups.effect.size() <= before) {
                throw new AssertionError("Stock EffectCallPacket did not create a client effect");
            }
            for (int i = 0; i < 200; i++) {
                Time.delta = 1f;
                UpstreamClientEffects.update();
            }
            if (!Groups.effect.isEmpty()) {
                throw new AssertionError("Stock effects did not expire: " + Groups.effect.size());
            }
            System.out.println("UPSTREAM_CLIENT_EFFECTS lightning=arc explosion=impact draw=" + drawn
                + " packet=ok cleanup=ok");
        } finally {
            Time.delta = oldDelta;
            Groups.effect.clear();
        }
    }

    private void verifyTurretBeamBullets(UpstreamTerrainDrawProbe.Viewport viewport, Team viewer) {
        viewport.moveTo(73, 20);
        UpstreamClientEffects.follow(viewport);
        var owner = UnitTypes.dagger.spawn(viewer, 600f, 200f, 0f);
        float oldDelta = Time.delta;
        var tested = new StringBuilder();
        try {
            Time.delta = 1f;
            var candidates = new java.util.LinkedHashSet<BulletType>();
            for (var block : Vars.content.blocks()) {
                if (block instanceof PowerTurret turret && turret.shootType != null) {
                    candidates.add(turret.shootType);
                }
                if (block instanceof ContinuousTurret turret && turret.shootType != null) {
                    candidates.add(turret.shootType);
                }
                if (block instanceof ItemTurret turret) {
                    for (var bullet : turret.ammoTypes.values()) if (bullet != null) candidates.add(bullet);
                }
                if (block instanceof LiquidTurret turret) {
                    for (var bullet : turret.ammoTypes.values()) if (bullet != null) candidates.add(bullet);
                }
                if (block instanceof PayloadAmmoTurret turret) {
                    for (var bullet : turret.ammoTypes.values()) if (bullet != null) candidates.add(bullet);
                }
            }
            for (var type : candidates) {
                String kind = type instanceof LaserBulletType ? "laser"
                    : type instanceof LaserBoltBulletType ? "laserbolt"
                    : type instanceof ContinuousLaserBulletType ? "continuous"
                    : type instanceof ShrapnelBulletType ? "shrapnel"
                    : type instanceof PointLaserBulletType ? "pointlaser" : null;
                if (kind == null) continue;
                Groups.bullet.clear();
                var bullet = type.create(owner, viewer, 600f, 200f, 0f);
                if (bullet == null) {
                    throw new AssertionError("Stock " + kind + " bullet did not create: "
                        + type.getClass().getName());
                }
                UpstreamClientProjectiles.update();
                sprites.clear();
                solidQuads.clear();
                int drawn = UpstreamClientProjectiles.draw(viewport);
                if (drawn < 1 || (sprites.isEmpty() && solidQuads.isEmpty())) {
                    throw new AssertionError("Stock " + kind + " bullet did not draw: "
                        + type.getClass().getName() + " drawn=" + drawn
                        + " sprites=" + sprites.size() + " quads=" + solidQuads.size());
                }
                tested.append(tested.length() == 0 ? "" : ",").append(kind);
            }
        } finally {
            Time.delta = oldDelta;
            Groups.bullet.clear();
        }
        if (tested.length() == 0) throw new AssertionError("No stock turret beam bullet types were verified");
        System.out.println("UPSTREAM_TURRET_BEAMS tested=" + tested);
    }
    private void verifyClientStatus(Team viewer) {
        var unit = UnitTypes.dagger.spawn(viewer, 600f, 200f, 0f);
        unit.apply(StatusEffects.burning, 10f);
        if (!unit.hasEffect(StatusEffects.burning)) {
            throw new AssertionError("Stock burning status was not applied");
        }
        float oldDelta = Time.delta;
        float oldChance = StatusEffects.burning.effectChance;
        try {
            Time.delta = 1f;
            StatusEffects.burning.effectChance = 1000f;
            Groups.effect.clear();
            UpstreamClientStatus.update();
            if (Groups.effect.isEmpty()) {
                throw new AssertionError("Stock status Fx did not spawn");
            }
            StatusEffects.burning.effectChance = oldChance;
            for (int i = 0; i < 3; i++) UpstreamClientStatus.update();
            float remaining = unit.getDuration(StatusEffects.burning);
            if (!unit.hasEffect(StatusEffects.burning) || remaining > 6.5f || remaining < 5.5f) {
                throw new AssertionError("Stock status timer did not advance: " + remaining);
            }
            for (int i = 0; i < 10; i++) UpstreamClientStatus.update();
            if (unit.hasEffect(StatusEffects.burning)) {
                throw new AssertionError("Stock status did not expire");
            }
            unit.apply(StatusEffects.boss, 5f);
            for (int i = 0; i < 10; i++) UpstreamClientStatus.update();
            if (!unit.hasEffect(StatusEffects.boss)) {
                throw new AssertionError("Permanent stock status was removed");
            }
            unit.setDuration(StatusEffects.boss, 0f);
        } finally {
            Time.delta = oldDelta;
            StatusEffects.burning.effectChance = oldChance;
        }
        System.out.println("UPSTREAM_CLIENT_STATUS tick=stock expire=burning permanent=boss fx=ok");
    }

    private void verifyFactory(UpstreamTerrainDrawProbe.Viewport viewport) {
        for (var block : Vars.content.blocks()) {
            if (!(block instanceof UnitFactory factory)) continue;
            for (var plan : factory.plans) {
                plan.unit.loadIcon();
                var icon = plan.unit.fullIcon;
                if (icon.width > 128 || icon.height > 128 || !icon.found()) {
                    throw new AssertionError("The original factory icon does not fit the ARM11 scratch atlas: "
                        + plan.unit.name + " " + icon.width + "x" + icon.height);
                }
            }
        }
        viewport.moveTo(24, 30);
        var viewer = Team.sharded;
        var tile = Vars.world.tile(31, 35);
        tile.setBlock(Blocks.groundFactory, viewer, 1);
        var factory = (UnitFactory.UnitFactoryBuild)tile.build;
        var layers = new UpstreamBuildingLayers();
        var oldPlayer = Vars.player;
        Vars.player = Player.create();
        Vars.player.team(viewer);
        try {
            factory.currentPlan = -1;
            sprites.clear();
            unitBuilds.clear();
            layers.render(viewport, viewer, build -> build == factory);
            int idleSprites = sprites.size();
            if (idleSprites != 4 || !unitBuilds.isEmpty()) {
                throw new AssertionError("Expected the original factory base, shadow, output and top layers at rest: sprites="
                    + idleSprites + " units=" + unitBuilds.size() + " quads=" + solidQuads.size());
            }
            factory.currentPlan = 1;
            factory.progress = ((UnitFactory)factory.block).plans.get(1).time / 2f;
            verifyLiveFactoryClock(factory);
            factory.speedScl = 0.75f;
            factory.time = 40;
            solidQuads.clear();
            layers.render(viewport, viewer, build -> build == factory);
            var icon = UnitTypes.crawler.fullIcon;
            var expected = new UnitBuild(UpstreamTerrainDrawProbe.pageIndex(icon), icon.getX(), icon.getY(),
                icon.width, icon.height, factory.x, factory.y, factory.rotdeg() - 90f, 0.5f, 0.75f, -2f);
            if (!unitBuilds.equals(List.of(expected)) || solidQuads.isEmpty()) {
                throw new AssertionError("The pinned construction sprite or scan line was altered: " + unitBuilds);
            }
            factory.payload = new UnitPayload(UnitTypes.crawler.create(viewer));
            sprites.clear();
            layers.render(viewport, viewer, build -> build == factory);
            if (sprites.size() <= idleSprites) throw new AssertionError("Factory did not draw its stock output payload");
            System.out.println("UPSTREAM_FACTORY_GRAPHICS idle=3 construction=crawler progress=0.5 payload=ok");
        } finally {
            Vars.player = oldPlayer;
            tile.setBlock(Blocks.air);
            sprites.clear();
            solidQuads.clear();
            unitBuilds.clear();
        }
    }

    private static void verifyLiveFactoryClock(UnitFactory.UnitFactoryBuild factory) {
        float delta = Time.delta;
        float progress = factory.progress;
        try {
            Time.delta = 1f;
            factory.efficiency = 1f;
            factory.speedScl = 0f;
            factory.time = 0f;
            UpstreamRenderedNetworkProbe.advanceFactoryDraw(factory);
            UpstreamRenderedNetworkProbe.advanceFactoryDraw(factory);
            if (factory.speedScl <= 0f || factory.time <= 0f || factory.progress != progress
                    || factory.payload != null || factory.currentPlan != 1) {
                throw new AssertionError("The live factory did not animate independently of production");
            }
            float speed = factory.speedScl;
            float clock = factory.time;
            factory.efficiency = 0f;
            UpstreamRenderedNetworkProbe.advanceFactoryDraw(factory);
            if (factory.speedScl >= speed || factory.time != clock || factory.progress != progress) {
                throw new AssertionError("The live factory did not fade out after production stopped");
            }
        } finally {
            Time.delta = delta;
        }
    }

    @Override
    public void drawUnitBuild(int page, int left, int top, int width, int height,
                              float x, float y, float drawWidth, float drawHeight, float rotation,
                              float progress, Color tint, float alpha, float phase, int vertexColor) {
        unitBuilds.add(new UnitBuild(page, left, top, width, height, x, y, rotation, progress, alpha, phase));
    }

    private void verifyExtractorDraws(UpstreamBuildingLayers layers, UpstreamTerrainDrawProbe.Viewport viewport,
                                      Team viewer) {
        viewport.moveTo(24, 30);
        var tile = Vars.world.tile(31, 36);
        int tested = 0;
        for (var block : Vars.content.blocks()) {
            if (!UpstreamBuildingLayers.supportsExtractorDraw(block)) continue;
            var wall = Vars.world.tile(tile.x + block.size / 2 + 1, tile.y);
            boolean beamDrill = block instanceof BeamDrill;
            var oldWall = wall.block();
            var oldOre = tile.overlay();
            tile.setOverlay(Blocks.oreCopper);
            wall.setBlock(beamDrill ? Blocks.graphiticWall : Blocks.beryllicStoneWall);
            tile.setBlock(block, viewer, 0);
            try {
                var build = tile.build;
                build.onProximityUpdate();
                sprites.clear();
                layers.render(viewport, viewer, candidate -> candidate == build
                    && UpstreamRenderedNetworkProbe.supportsBuildingDraw(candidate));
                requireRegion(block.region);
                var idle = List.copyOf(sprites);
                if (build instanceof BurstDrillBuild burst) {
                    if (burst.dominantItem != Items.copper) throw new AssertionError("Burst drill ore missing");
                    burst.smoothProgress = 1f;
                } else if (build instanceof BeamDrillBuild beam) {
                    if (beam.facingAmount == 0) throw new AssertionError("Beam drill wall ore missing");
                    beam.warmup = 1f;
                } else if (build instanceof WallCrafterBuild crusher) {
                    if (!block.canPlaceOn(tile, viewer, 0)) throw new AssertionError("Crusher wall target missing");
                    crusher.totalTime = 19f;
                } else if (build instanceof DrillBuild drill) {
                    if (drill.dominantItem != Items.copper) throw new AssertionError("Floor drill ore missing");
                    drill.timeDrilled = 19f;
                    drill.warmup = 1f;
                }
                sprites.clear();
                layers.render(viewport, viewer, candidate -> candidate == build
                    && UpstreamRenderedNetworkProbe.supportsBuildingDraw(candidate));
                requireRegion(block.region);
                if (sprites.equals(idle)) throw new AssertionError("Stock extractor draw state unchanged: " + block.name);
                if (block instanceof BeamDrill beam) requireRegion(beam.laserCenter);
                tested++;
            } finally {
                tile.setBlock(Blocks.air);
                tile.setOverlay(oldOre);
                wall.setBlock(oldWall);
            }
        }
        if (tested != 10) throw new AssertionError("Expected ten stock extractors, got " + tested);
        System.out.printf("UPSTREAM_STOCK_EXTRACTOR_DRAW tested=%d active=%d%n", tested, tested);
    }

    private int verifyLiveBuildingRegistry(UpstreamBuildingLayers layers, UpstreamTerrainDrawProbe.Viewport viewport,
                                            Team viewer, Predicate<Block> included, String category) {
        viewport.moveTo(24, 30);
        var tile = Vars.world.tile(31, 36);
        int tested = 0;
        for (var block : Vars.content.blocks()) {
            if (!block.hasBuilding() || !included.test(block)) continue;
            tile.setBlock(block, viewer, 0);
            try {
                var building = tile.build;
                sprites.clear();
                layers.render(viewport, viewer, build -> build == building
                    && UpstreamRenderedNetworkProbe.supportsBuildingDraw(build));
                if (sprites.isEmpty()) throw new AssertionError("The live draw pass excludes " + block.name);
                tested++;
            } finally {
                tile.setBlock(Blocks.air);
            }
        }
        System.out.printf("UPSTREAM_STOCK_LIVE_%s_DRAW tested=%d%n", category, tested);
        return tested;
    }

    private static void verifyClientProcessor(Fi ids, Team team) {
        UpstreamClientLogic.initialize(ids);
        int copper = Vars.logicVars.lookupLogicId(Items.copper);
        if (copper < 0 || Vars.logicVars.lookupContent(ContentType.item, copper) != Items.copper) {
            throw new AssertionError("Original logic ID table did not resolve Copper");
        }
        var processorTile = Vars.world.tile(70, 15);
        var canvasTile = Vars.world.tile(72, 15);
        canvasTile.setBlock(Blocks.canvas, team);
        processorTile.setBlock(Blocks.microProcessor, team);
        var processor = (LogicBuild)processorTile.build;
        var canvas = (CanvasBuild)canvasTile.build;
        Vars.net.setClientConnected();
        byte[] config = LogicBlock.compress("getlink canvas 0\nop add color 3 2\nwrite color canvas 0\nend",
            Seq.with(new LogicLink(2, 0, "canvas1", true)));
        processor.configured(null, config);
        float oldDelta = Time.delta;
        Time.delta = 1f;
        try {
            for (int i = 0; i < 8; i++) UpstreamClientLogic.update(1f);
        } finally {
            Time.delta = oldDelta;
        }
        if (processor.executor.links.length != 1 || processor.executor.links[0] != canvas || canvas.getPixel(0) != 5) {
            throw new AssertionError("Stock client processor did not execute the configured Canvas write");
        }
        System.out.println("UPSTREAM_CLIENT_PROCESSOR_REFERENCE ids=ok compressed=ok link=ok canvas=5");
    }

    private static void verifySpecificBarProviders(Team viewer) {
        var conductor = (HeatConductorBuild)Blocks.heatRedirector.newBuilding().create(Blocks.heatRedirector, viewer);
        verifySpecificBar(conductor, "heat", Core.bundle.format("bar.heatamount", 0), 0f, Pal.lightOrange);
        conductor.heat = conductor.heatRequirement() / 2f;
        verifySpecificBar(conductor, "heat", Core.bundle.format("bar.heatamount", (int)conductor.heat),
            0.5f, Pal.lightOrange);

        var crucible = (HeatCrafterBuild)Blocks.carbideCrucible.newBuilding().create(Blocks.carbideCrucible, viewer);
        crucible.heat = crucible.heatRequirement() / 2f;
        String efficiency = Core.bundle.format("bar.heatpercent", (int)crucible.heat,
            (int)(crucible.efficiencyScale() * 100 + 0.01f));
        verifySpecificBar(crucible, "heat", efficiency, 0.5f, Pal.lightOrange);

        var reactor = (VariableReactorBuild)Blocks.fluxReactor.newBuilding().create(Blocks.fluxReactor, viewer);
        reactor.instability = 0.75f;
        verifySpecificBar(reactor, "instability", Core.bundle.get("bar.instability"), 0.75f, Pal.sap);

        var factory = (UnitFactoryBuild)Blocks.airFactory.newBuilding().create(Blocks.airFactory, viewer);
        factory.currentPlan = 0;
        factory.progress = ((UnitFactory)factory.block).plans.first().time / 2f;
        verifySpecificBar(factory, "progress", Core.bundle.format("bar.progress", "50"), 0.5f, Pal.ammo);
        System.out.println("UPSTREAM_BUILDING_BAR_REFERENCE heat=ok instability=ok factory=ok");
    }

    private static void verifySpecificBar(Building building, String key, String label, float value, Color tint) {
        var bar = building.block.buildBar(key, building);
        if (bar == null || !bar.hasValue()) throw new AssertionError("Missing original building bar: " + key);
        bar.act(0f);
        bar.advanceValue();
        if (!label.contentEquals(bar.displayName()) || Math.abs(bar.displayValue() - value) > 1e-6f
                || bar.displayColor(new Color()).rgba() != tint.rgba()) {
            throw new AssertionError("Unexpected " + key + " label, fill or tint: " + bar.displayName());
        }
    }

    private static void verifyPowerBar(Team viewer) {
        var consumer = Blocks.arc.newBuilding().create(Blocks.arc, viewer);
        var battery = Blocks.battery.newBuilding().create(Blocks.battery, viewer);
        if (!UpstreamBuildingPowerHud.showsPower(consumer, viewer)
                || UpstreamBuildingPowerHud.showsPower(consumer, Team.crux)) {
            throw new AssertionError("Stock building bars must only show to the owning team");
        }
        consumer.power.status = 0f;
        if (consumer.block.powerBarFraction(consumer) != 0f
                || !consumer.block.powerBarLabel(consumer).equals("Power")) {
            throw new AssertionError("Stock unpowered bar differs");
        }
        consumer.power.status = 0.4f;
        if (consumer.block.powerBarFraction(consumer) != 0.4f) {
            throw new AssertionError("Stock partial power bar differs");
        }
        battery.power.status = 0.25f;
        if (battery.block.powerBarFraction(battery) != 0.25f
                || !battery.block.powerBarLabel(battery).equals("Power: 1.0[gray]k[]")) {
            throw new AssertionError("Stock buffered power bar differs");
        }
        // Arc draws power while reloading even when disabled.
        ((ReloadTurret.ReloadTurretBuild)consumer).reloadCounter = ((ReloadTurret)Blocks.arc).reload;
        consumer.power.graph.add(battery);
        if (consumer.block.powerBarFraction(consumer) != 1f) {
            throw new AssertionError("A supplied idle consumer should show a full power bar");
        }
        System.out.println("UPSTREAM_STOCK_POWER_BAR states=dry,partial,buffered,supplied-idle team=filtered");
    }

    private static void verifyLiquidBar(Team viewer) {
        var conduit = Blocks.conduit.newBuilding().create(Blocks.conduit, viewer);
        if (!UpstreamBuildingLiquidHud.showsLiquid(conduit, viewer)
                || UpstreamBuildingLiquidHud.showsLiquid(conduit, Team.crux)) {
            throw new AssertionError("Stock liquid bars must only show to the owning team");
        }
        if (conduit.block.liquidBarFraction(conduit) != 0f) {
            throw new AssertionError("Stock empty liquid bar differs");
        }
        conduit.liquids.add(Liquids.water, conduit.block.liquidCapacity * 0.5f);
        if (Math.abs(conduit.block.liquidBarFraction(conduit) - 0.5f) > 1e-6f) {
            throw new AssertionError("Stock partial liquid bar differs");
        }
        if (!conduit.block.liquidBarColor(conduit).equals(Liquids.water.barColor())) {
            throw new AssertionError("Stock liquid bar color differs");
        }
        System.out.println("UPSTREAM_STOCK_LIQUID_BAR empty=0 partial=0.5 color=ok team=filtered");
    }

    private static void verifyLiquidBarLabels(Team viewer) {
        var conduit = Blocks.conduit.newBuilding().create(Blocks.conduit, viewer);
        if (!conduit.block.liquidBarLabel(conduit).equals(Core.bundle.get("bar.liquid"))) {
            throw new AssertionError("Stock empty liquid label differs");
        }
        conduit.liquids.add(Liquids.water, conduit.block.liquidCapacity * 0.5f);
        if (!conduit.block.liquidBarLabel(conduit).equals(Liquids.water.localizedName)) {
            throw new AssertionError("Stock liquid label differs");
        }
        System.out.println("UPSTREAM_STOCK_LIQUID_BAR_LABELS empty=bar partial=water");
    }

    private static void verifyLiquidBarFixed(Team viewer) {
        var generator = Blocks.steamGenerator.newBuilding().create(Blocks.steamGenerator, viewer);
        if (!UpstreamBuildingLiquidHud.showsLiquid(generator, viewer)
                || UpstreamBuildingLiquidHud.showsLiquid(generator, Team.crux)
                || generator.block.liquidBarCount() != 1
                || generator.block.liquidBarLiquid(generator, 0) != Liquids.water) {
            throw new AssertionError("Stock keyed liquid bar registration differs");
        }
        if (generator.block.liquidBarFraction(generator, 0) != 0f) {
            throw new AssertionError("Stock empty keyed liquid bar differs");
        }
        generator.liquids.add(Liquids.water, generator.block.liquidCapacity * 0.5f);
        if (Math.abs(generator.block.liquidBarFraction(generator, 0) - 0.5f) > 1e-6f
                || !generator.block.liquidBarColor(generator, 0).equals(Liquids.water.barColor())) {
            throw new AssertionError("Stock keyed liquid bar differs");
        }
        System.out.println("UPSTREAM_STOCK_LIQUID_BAR_KEYED liquid=water empty=0 partial=0.5 color=ok team=filtered");
    }

    private static void verifyLiquidBarFixedLabels(Team viewer) {
        var generator = Blocks.steamGenerator.newBuilding().create(Blocks.steamGenerator, viewer);
        if (!generator.block.liquidBarLabel(generator, 0).equals(Liquids.water.localizedName)) {
            throw new AssertionError("Stock keyed liquid label differs");
        }
        System.out.println("UPSTREAM_STOCK_LIQUID_BAR_KEYED_LABELS liquid=water");
    }

    private static void verifyBasicBars(Team viewer) {
        var container = Blocks.container.newBuilding().create(Blocks.container, viewer);
        if (!UpstreamBuildingBasicBars.showsHealth(container, viewer)
                || UpstreamBuildingBasicBars.showsHealth(container, Team.crux)) {
            throw new AssertionError("Stock health bars must only show to the owning team");
        }
        container.health = container.maxHealth * 0.5f;
        if (Math.abs(UpstreamBuildingBasicBars.healthFraction(container) - 0.5f) > 1e-6f) {
            throw new AssertionError("Stock partial health bar differs");
        }
        container.items.add(Items.copper, 1);
        if (UpstreamBuildingBasicBars.showsItems(container, viewer)) {
            throw new AssertionError("Non-configurable item blocks must not show the stock items bar");
        }
        var bridge = Blocks.itemBridge.newBuilding().create(Blocks.itemBridge, viewer);
        int add = Math.max(1, bridge.block.itemCapacity / 2);
        bridge.items.add(Items.copper, add);
        if (!UpstreamBuildingBasicBars.showsItems(bridge, viewer)
                || UpstreamBuildingBasicBars.showsItems(bridge, Team.crux)) {
            throw new AssertionError("Stock item bars must only show to the owning team");
        }
        if (Math.abs(UpstreamBuildingBasicBars.itemFraction(bridge) - add / (float)bridge.block.itemCapacity) > 1e-6f) {
            throw new AssertionError("Stock item bar differs");
        }
        System.out.println("UPSTREAM_STOCK_BASIC_BARS health=0.5 items=0.5 team=filtered");
        verifyBarOracle();
    }

    private static void verifyBarOracle() {
        if (!Blocks.itemBridge.hasBar("items") || Blocks.container.hasBar("items")) {
            throw new AssertionError("Stock items bar registration differs from Block.setBars");
        }
        var itemBars = Blocks.itemBridge.barNames();
        if (itemBars.indexOf("health") < 0 || itemBars.indexOf("items") <= itemBars.indexOf("health")) {
            throw new AssertionError("Stock item bar order differs: " + itemBars);
        }
        var conduitBars = Blocks.phaseConduit.barNames();
        int health = conduitBars.indexOf("health");
        int power = conduitBars.indexOf("power");
        int liquid = conduitBars.indexOf("liquid");
        if (health < 0 || power <= health || liquid <= power) {
            throw new AssertionError("Stock phase conduit bar order differs: " + conduitBars);
        }
        if (Blocks.steamGenerator.hasBar("liquid") || !Blocks.steamGenerator.hasBar("liquid-water")) {
            throw new AssertionError("Stock keyed liquid bar key differs");
        }
        if (!Blocks.conduit.hasBar("liquid")) {
            throw new AssertionError("Stock dynamic liquid bar key differs");
        }
        System.out.println("UPSTREAM_STOCK_BAR_ORACLE itemBridge=health,items phaseConduit=health,power,liquid steam=keyed conduit=dynamic");
    }

    private static void verifyBasicBarLabels(Team viewer) {
        if (!UpstreamBuildingBasicBars.healthLabel().equals(Core.bundle.get("stat.health"))) {
            throw new AssertionError("Stock health label differs");
        }
        var bridge = Blocks.itemBridge.newBuilding().create(Blocks.itemBridge, viewer);
        int add = Math.max(1, bridge.block.itemCapacity / 2);
        bridge.items.add(Items.copper, add);
        if (!UpstreamBuildingBasicBars.itemLabel(bridge).equals(Core.bundle.format("bar.items", add))) {
            throw new AssertionError("Stock item label differs");
        }
        System.out.println("UPSTREAM_STOCK_BASIC_BAR_LABELS health=stat.health items=bar.items");
    }

    private static void verifySpriteAtlas(Fi file) throws IOException {
        var stock = new TextureAtlasData(file, file.parent(), false);
        if (UpstreamTerrainDrawProbe.countAtlasRegions(file) != stock.getRegions().size) {
            throw new AssertionError("Stock atlas reservation count differs from the Arc decoder");
        }
        var atlas = UpstreamTerrainDrawProbe.readAtlas(file);
        var regions = atlas.getRegions();
        if (stock.getRegions().size != 5200 || regions.size != stock.getRegions().size) {
            throw new AssertionError("Expected 5,200 stock sprite regions");
        }
        var lookup = new HashMap<String, AtlasRegion>();
        for (int i = 0; i < regions.size; i++) {
            var expected = stock.getRegions().get(i);
            var actual = regions.get(i);
            lookup.put(expected.name, actual);
            if (!expected.name.equals(actual.name)
                    || UpstreamTerrainDrawProbe.pageIndex(actual) != stock.getPages().indexOf(expected.page, true)
                    || actual.texture.width != expected.page.width || actual.texture.height != expected.page.height
                    || actual.getX() != expected.left || actual.getY() != expected.top
                    || actual.width != expected.width || actual.height != expected.height
                    || actual.offsetX != expected.offsetX || actual.offsetY != expected.offsetY
                    || actual.originalWidth != expected.originalWidth || actual.originalHeight != expected.originalHeight
                    || !Arrays.equals(actual.splits, expected.splits) || !Arrays.equals(actual.pads, expected.pads)) {
                throw new AssertionError("Stock sprite metadata differs for " + expected.name);
            }
        }
        if (atlas.getRegionMap().size != lookup.size()) throw new AssertionError("Unexpected atlas lookup size");
        lookup.forEach((name, region) -> {
            if (atlas.find(name) != region) throw new AssertionError("Stock atlas lookup differs for " + name);
        });
        if (atlas.find("missing-port-region") != atlas.find("error")) {
            throw new AssertionError("Missing sprites should fall back to the stock error region");
        }
        System.out.println("UPSTREAM_STOCK_SPRITE_ATLAS pages=" + stock.getPages().size + " regions=" + regions.size);
    }

    private static void verifyLogicFontPixels(Fi font) {
        var texture = Fonts.logic.getRegion().texture;
        var sampled = (UpstreamLogicFramebuffer.SampledTexture)texture;
        try (var packed = new DataInputStream(font.read())) {
            // Skip the magic, size and float metrics before the glyph records.
            packed.skipNBytes(24);
            packed.skipNBytes(packed.readUnsignedShort() * 16L);
            for (int y = 0; y < texture.height; y++) {
                for (int x = 0; x < texture.width; x++) {
                    if (sampled.pixel(x, y) != packed.readInt()) {
                        throw new AssertionError("Stock Logic Display font differs at " + x + "," + y);
                    }
                }
            }
            if (packed.read() != -1) throw new AssertionError("Stock Logic Display font has extra pixels");
            System.out.println("UPSTREAM_LOGIC_FONT_REFERENCE pixels=" + texture.width * texture.height);
        } catch (IOException error) {
            throw new AssertionError("Could not verify the packed stock Logic Display font", error);
        }
    }

    private void verifyLogicDisplay(Fi tiles, Fi font, Team team) {
        var atlas = new UpstreamLogicAtlas(tiles);
        UpstreamLogicFramebuffer.atlasPixels((texture, x, y) ->
            atlas.sample(UpstreamTerrainDrawProbe.pageIndex(texture), x, y));
        UpstreamLogicFont.load(font);
        verifyLogicFontPixels(font);
        var processor = (LogicBuild)Vars.world.tile(70, 15).build;
        var displayTile = Vars.world.tile(70, 20);
        var sourceTile = Vars.world.tile(76, 15);
        displayTile.setBlock(Blocks.logicDisplay, team);
        sourceTile.setBlock(Blocks.logicDisplay, team);
        var display = (LogicDisplayBuild)displayTile.build;
        var source = (LogicDisplayBuild)sourceTile.build;
        display.ensureBuffer();
        source.ensureBuffer();
        var links = Seq.with(new LogicLink(0, 5, "display1", true), new LogicLink(6, 0, "display2", true));
        processor.configured(null, LogicBlock.compress("""
            getlink target 0
            getlink source 1
            draw clear 32 160 224 0 0 0
            drawflush source
            draw clear 16 32 64 0 0 0
            draw col %ff000080 0 0 0 0 0
            draw rect 10 10 8 8 0 0
            draw color 255 255 255 255 0 0
            draw translate 20 10 0 0 0 0
            draw rect 5 5 6 6 0 0
            draw reset 0 0 0 0 0 0
            draw image 48 30 source 8 0 0
            draw image 60 60 @copper 12 0 0
            print "A"
            draw print 30 60 @bottomLeft 0 0 0
            drawflush target
            end
            """, links));
        float oldDelta = Time.delta;
        Time.delta = 1f;
        try {
            for (int i = 0; i < 20; i++) UpstreamClientLogic.update(1f);
        } finally {
            Time.delta = oldDelta;
        }
        if (display.commands.isEmpty() || source.commands.isEmpty()) {
            throw new AssertionError("Stock drawflush did not queue both displays");
        }
        display.processCommands();
        if (!source.commands.isEmpty() || !display.commands.isEmpty()) {
            throw new AssertionError("Stock processCommands did not update the offscreen source first");
        }
        assertDisplayPixel(display, 0, 0, 0x102040ff);
        assertDisplayPixel(display, 10, 10, 0x881020ff);
        assertDisplayPixel(display, 25, 15, 0xffffffff);
        assertDisplayPixel(display, 48, 30, 0x20a0e0ff);
        if (displayPixels(display, 54, 54, 66, 66) == 0 || displayPixels(display, 30, 60, 46, 80) == 0
                || processor.executor.links[0] != display) {
            throw new AssertionError("Original copper icon, logic font or display link missing");
        }
        displayDraws.clear();
        display.draw();
        if (displayDraws.size() != 1 || displayDraws.get(0) != display.buffer.getTexture()) {
            throw new AssertionError("Original display did not submit its framebuffer texture");
        }
        var buffer = display.buffer;
        displayTile.setBlock(Blocks.air);
        if (!buffer.isDisposed()) {
            throw new AssertionError("Removed display did not dispose its framebuffer");
        }
        verifyDisplayMarkers(source);
        verifyTiledDisplay(team);
        System.out.println("UPSTREAM_LOGIC_DISPLAY_REFERENCE flush=ok clear=ok alpha=ok transform=ok offscreen=ok copper=ok font=ok tiles=ok dispose=ok");
    }

    private void verifyDisplayMarkers(LogicDisplayBuild source) {
        var marker = new TextureMarker(source, 605, 240, 16, 16);
        var quad = new QuadMarker();
        quad.texture.value = source;
        for (int i = 0; i < 4; i++) {
            quad.control(LMarkerControl.posi, i, i >= 2 ? 75 : 71, i == 1 || i == 2 ? 29 : 25);
            quad.control(LMarkerControl.uvi, i, i >= 2 ? 1 : 0, i == 1 || i == 2 ? 1 : 0);
        }
        if (quad.vertices[4] != 0f || quad.vertices[10] != 1f) {
            throw new AssertionError("Stock quad did not preserve framebuffer orientation");
        }
        Vars.state.markers.add(616, marker);
        Vars.state.markers.add(617, quad);
        source.commands.addLast(DisplayCmd.get(LogicDisplay.commandClear, 250, 86, 37, 0, 0, 0));
        displayDraws.clear();
        displayFirstPixels.clear();
        UpstreamObjectiveMarkers.draw(Vars.state.rules, 2.5f, (text, x, y, flags, size, align, lines) -> {});
        if (!displayDraws.equals(List.of(source.buffer.getTexture(), source.buffer.getTexture()))
                || !displayFirstPixels.equals(List.of(0xfa5625ff, 0xfa5625ff)) || !source.commands.isEmpty()) {
            throw new AssertionError("Offscreen display commands must finish before either marker samples its texture");
        }
        var old = source.buffer;
        source.buffer = null;
        old.dispose();
        displayDraws.clear();
        UpstreamObjectiveMarkers.draw(Vars.state.rules, 2.5f, (text, x, y, flags, size, align, lines) -> {});
        if (source.buffer == null || !displayDraws.equals(List.of(source.buffer.getTexture(), source.buffer.getTexture()))) {
            throw new AssertionError("Markers did not bind the replacement framebuffer");
        }
        Vars.state.markers.remove(616);
        Vars.state.markers.remove(617);
        System.out.println("UPSTREAM_DISPLAY_MARKERS_REFERENCE sprite=ok quad=ok deferred=ok replacement=ok");
    }

    private void verifyTiledDisplay(Team team) {
        var left = Vars.world.tile(73, 19);
        var right = Vars.world.tile(74, 19);
        left.setBlock(Blocks.tileLogicDisplay, team);
        right.setBlock(Blocks.tileLogicDisplay, team);
        var a = (TileableLogicDisplayBuild)left.build;
        var b = (TileableLogicDisplayBuild)right.build;
        a.updateTile();
        b.updateTile();
        if (a.rootDisplay != b.rootDisplay || !a.rectangular || a.tilesWidth != 2 || a.tilesHeight != 1) {
            throw new AssertionError("Original tileable displays did not form a two-tile framebuffer");
        }
        Core.graphics = new MockGraphics() {
            @Override public long getFrameId() { return 1; }
        };
        displayDraws.clear();
        Draw.sort(true);
        try {
            Draw.z(Layer.block);
            a.draw();
            Draw.z(Layer.block);
            b.draw();
        } finally {
            Draw.sort(false);
        }
        var buffer = a.rootDisplay.buffer;
        if (buffer == null || buffer.getWidth() != 52 || buffer.getHeight() != 20
                || displayDraws.size() != 2 || displayDraws.stream().anyMatch(texture -> texture != buffer.getTexture())) {
            throw new AssertionError("Original tileable texture crops used the wrong framebuffer: " +
                (buffer == null ? "none" : buffer.getWidth() + "x" + buffer.getHeight()) + ", draws=" + displayDraws.size());
        }
    }

    @Override
    public void drawLogicDisplay(RasterTexture texture, float[] vertices, int offset, Blending blending) {
        displayDraws.add(texture);
        displayFirstPixels.add(texture.pixels[0]);
    }

    private static int displayPixels(LogicDisplayBuild display, int left, int bottom, int right, int top) {
        int changed = 0;
        int[] pixels = display.buffer.getTexture().pixels;
        int width = display.buffer.getWidth();
        for (int y = bottom; y < top; y++) {
            for (int x = left; x < right; x++) {
                if (pixels[y * width + x] != 0x102040ff) changed++;
            }
        }
        return changed;
    }

    private static void assertDisplayPixel(LogicDisplayBuild display, int x, int y, int expected) {
        int rgba = display.buffer.getTexture().pixels[y * display.buffer.getWidth() + x];
        if (rgba != expected) throw new AssertionError(String.format("Logic Display pixel %d,%d: %08x != %08x", x, y, rgba, expected));
    }

    private void verifyCanvas(Team team) {
        var tile = Vars.world.tile(73, 25);
        var neighbor = Vars.world.tile(75, 25);
        var largeTile = Vars.world.tile(81, 29);
        tile.setBlock(Blocks.canvas, team);
        neighbor.setBlock(Blocks.canvas, team);
        largeTile.setBlock(Blocks.largeCanvas, team);
        var canvas = (CanvasBuild)tile.build;
        var large = (CanvasBuild)largeTile.build;
        canvas.onProximityUpdate();
        canvas.setPixel(0, 1);
        canvas.setPixel(1, 6);
        large.setPixel(23 * 24 + 23, 3);
        canvasDraws.clear();
        sprites.clear();
        canvas.draw();
        large.draw();
        if (canvas.blending == 0 || canvasDraws.size() != 2 || sprites.isEmpty()) {
            throw new AssertionError("Canvas neighborhood, stock borders or draw missing");
        }
        var smallTexture = canvasDraws.get(0);
        var largeTexture = canvasDraws.get(1);
        if (smallTexture.width != 12 || smallTexture.pixels[0] != ((CanvasBlock)Blocks.canvas).palette[1]
                || smallTexture.pixels[1] != ((CanvasBlock)Blocks.canvas).palette[6]
                || largeTexture.width != 24 || largeTexture.pixels[575] != ((CanvasBlock)Blocks.largeCanvas).palette[3]) {
            throw new AssertionError("Stock Canvas palette or row order changed");
        }
        var bytes = new ByteArrayOutputStream();
        large.write(new Writes(new DataOutputStream(bytes)));
        var restored = (CanvasBuild)Blocks.largeCanvas.newBuilding();
        restored.read(new Reads(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))), large.version());
        if (!Arrays.equals(restored.data, large.data) || restored.getPixel(575) != 3) {
            throw new AssertionError("Stock Canvas save payload did not round-trip");
        }

        var marker = new TextureMarker(canvas, 586f, 242f, 16f, 16f);
        Vars.state.markers.add(613, marker);
        canvasDraws.clear();
        UpstreamObjectiveMarkers.draw(Vars.state.rules, 2.5f, (text, x, y, flags, size, align, lines) -> {});
        if (!canvasDraws.equals(List.of(smallTexture))) throw new AssertionError("Missing stock Canvas texture marker");
        var replacement = ((CanvasBuild)neighbor.build);
        replacement.setPixel(0, 3);
        int before = smallTexture.revision;
        canvas.configured(null, replacement.data.clone());
        canvasDraws.clear();
        UpstreamObjectiveMarkers.draw(Vars.state.rules, 2.5f, (text, x, y, flags, size, align, lines) -> {});
        if (!canvasDraws.equals(List.of(smallTexture)) || smallTexture.revision <= before
                || smallTexture.pixels[0] != ((CanvasBlock)Blocks.canvas).palette[3]) {
            throw new AssertionError("Stock Canvas configuration did not update the linked marker texture"
                + " draws=" + canvasDraws.size() + " rev=" + smallTexture.revision + " before=" + before
                + " pixel=" + Integer.toHexString(smallTexture.pixels[0]));
        }
        Vars.state.markers.remove(613);
        tile.remove();
        if (!smallTexture.isDisposed()) throw new AssertionError("Canvas removal kept its texture active");
        System.out.println("UPSTREAM_CANVAS_REFERENCE small=ok large=ok palettes=ok borders=ok save=ok config=ok marker=ok disposed=ok");
        verifyCanvasQuad(large, largeTexture);
    }

    private void verifyCanvasQuad(CanvasBuild canvas, UpstreamCanvasTexture texture) {
        var quad = new QuadMarker();
        quad.texture.value = canvas;
        quad.vertices = new float[]{
            40f, 64f, Color.whiteFloatBits, 0f, 0f, Color.clearFloatBits,
            44f, 112f, Color.sky.toFloatBits(), 0f, 1f, Color.clearFloatBits,
            92f, 118f, Color.whiteFloatBits, 1f, 1f, Color.clearFloatBits,
            105f, 72f, Color.whiteFloatBits, 1f, 0f, Color.clearFloatBits
        };
        Vars.state.markers.add(614, quad);
        int before = texture.revision;
        canvas.setPixel(0, 6);
        float requestedU = 0.75f, requestedV = 0.25f;
        quad.control(LMarkerControl.uvi, 2, requestedU, requestedV);
        quad.control(LMarkerControl.posi, 2, 13, 16);
        UpstreamObjectiveMarkers.draw(Vars.state.rules, 2.5f, (text, x, y, flags, size, align, lines) -> {});
        if (canvasQuadTexture != texture || texture.revision <= before
                || texture.pixels[0] != ((CanvasBlock)Blocks.largeCanvas).palette[6]
                || !Arrays.equals(canvasQuadVertices, quad.vertices)
                || canvasQuadVertices[12] != 104f || canvasQuadVertices[13] != 128f
                || canvasQuadVertices[8] != Color.sky.toFloatBits()) {
            throw new AssertionError("Linked Canvas quad did not preserve original pixels, vertices or tint");
        }
        // Mindustry v160.8 QuadMarker.setUv inverts local V before submitting the vertex.
        float vertexV = 1f - requestedV;
        if (canvasQuadVertices[15] != requestedU || canvasQuadVertices[16] != vertexV) {
            throw new AssertionError("Linked Canvas quad did not submit the stock UV orientation");
        }
        quad.setTexture("block-router-ui");
        var router = Core.atlas.find("block-router-ui");
        float u = router.u + (router.u2 - router.u) * requestedU;
        float v = router.v + (router.v2 - router.v) * vertexV;
        if (Math.abs(quad.vertices[15] - u) > 0.00001f || Math.abs(quad.vertices[16] - v) > 0.00001f) {
            throw new AssertionError("Retargeting a Canvas quad changed its local UV");
        }
        Vars.state.markers.remove(614);
        System.out.println("UPSTREAM_CANVAS_QUAD_REFERENCE refresh=ok vertices=ok uv=ok tint=ok retarget=ok");
    }

    private static void verifyObjectiveHud() {
        var rules = Vars.state.rules;
        var collect = new ItemObjective(Items.beryllium, 60);
        var construct = new BuildCountObjective(Blocks.turbineCondenser, 1);
        var hidden = new ItemObjective(Items.copper, 50);
        hidden.hidden = true;
        rules.objectives = new MapObjectives();
        rules.objectives.add(collect.child(construct), hidden);
        rules.defaultTeam.items().set(Items.beryllium, 17);
        var rows = UpstreamObjectiveHud.collect(rules);
        if (rows.size() != 1 || !rows.get(0).text().equals("Obtain: 17/60\nBeryllium")
                || rows.get(0).icon() == null || rows.get(0).icon() != Items.beryllium.uiIcon) {
            throw new AssertionError("Incorrect stock item objective HUD: " + rows);
        }
        collect.done();
        rows = UpstreamObjectiveHud.collect(rules);
        if (rows.size() != 1 || !rows.get(0).text().equals("Build: 1x\nTurbine Condenser")
                || rows.get(0).icon() == null || rows.get(0).icon() != Blocks.turbineCondenser.uiIcon) {
            throw new AssertionError("Incorrect stock build objective HUD: " + rows);
        }
        System.out.println("UPSTREAM_OBJECTIVE_HUD_REFERENCE item=beryllium build=turbine-condenser hidden=filtered");
    }

    private void verifyErekirStarterBlocks(UpstreamBuildingLayers layers, UpstreamTerrainDrawProbe.Viewport viewport,
                                           Team viewer) {
        var duct = Vars.world.tile(48, 34);
        var wall = Vars.world.tile(49, 34);
        duct.setBlock(Blocks.duct, viewer, 1);
        wall.setBlock(Blocks.berylliumWall, viewer, 0);
        sprites.clear();
        layers.render(viewport, viewer, build -> (build == duct.build || build == wall.build)
            && UpstreamRenderedNetworkProbe.supportsBuildingDraw(build));
        requireRegion(Core.atlas.find("duct-top-0"));
        requireRegion(Blocks.berylliumWall.region);
        System.out.println("UPSTREAM_EREKIR_BUILDINGS duct=1 berylliumWall=1");
    }

    private void verifyCoreVariants(UpstreamBuildingLayers layers, UpstreamTerrainDrawProbe.Viewport viewport,
                                    Team viewer) {
        viewport.moveTo(44, 30);
        var tile = Vars.world.tile(52, 36);
        var cores = List.of(Blocks.coreShard, Blocks.coreFoundation, Blocks.coreNucleus,
            Blocks.coreBastion, Blocks.coreCitadel, Blocks.coreAcropolis);
        for (var block : cores) {
            tile.setBlock(block, viewer, 0);
            sprites.clear();
            layers.render(viewport, viewer, build -> build == tile.build
                && UpstreamRenderedNetworkProbe.supportsBuildingDraw(build));
            requireRegion(block.region);
        }
        System.out.println("UPSTREAM_CORE_VARIANTS originalRegions=" + cores.size());
    }

    private void verifyCarriedUnits(UpstreamBuildingLayers layers, UpstreamTerrainDrawProbe.Viewport viewport,
                                   Team viewer) {
        var tile = Vars.world.tile(32, 40);
        tile.setBlock(Blocks.payloadConveyor, viewer, 1);
        var belt = (PayloadConveyorBuild) tile.build;
        var conveyor = (PayloadConveyor) belt.block;
        for (var type : List.of(UnitTypes.gamma, UnitTypes.dagger)) {
            var team = type == UnitTypes.gamma ? viewer : Team.crux;
            var original = type.create(team);
            var out = new ByteArrayOutputStream();
            Payload.write(new UnitPayload(original), new Writes(new DataOutputStream(out)));
            UnitPayload cargo = Payload.read(new Reads(new DataInputStream(new ByteArrayInputStream(out.toByteArray()))));
            belt.progress = conveyor.moveTime * 0.4352753f;
            belt.handlePayload(belt, cargo);

            sprites.clear();
            layers.render(viewport, viewer, candidate -> candidate == belt
                && UpstreamRenderedNetworkProbe.supportsBuildingDraw(candidate));
            if (cargo.unit.isAdded() || cargo.unit.type() != type || cargo.unit.team() != team
                    || cargo.unit.elevation() != original.elevation() || cargo.rotation() != 90f
                    || Math.abs(cargo.x() - belt.x) > 0.001f || Math.abs(cargo.y() - belt.y + 6f) > 0.001f) {
                throw new AssertionError("Stock unit payload state differed for " + type.getClass().getSimpleName());
            }
            requireRegion(type.region);
            requireRegion(type.cellRegion);
            if (sprites.stream().anyMatch(sprite -> matchesRegion(sprite, Core.atlas.find("circle")))) {
                throw new AssertionError("Stock carried unit drew its flight engine");
            }
        }
        System.out.println("UPSTREAM_UNIT_PAYLOAD roundTrip=2 incomingOffset=6 restoresElevation=ok");
    }

    private void verifyUnits(Team viewer) {
        Vars.player = Player.create();
        Vars.player.team(viewer);
        var carrier = UnitTypes.mega.create(viewer);
        carrier.set(248f, 290f);
        ((Payloadc)carrier).payloads().add(new UnitPayload(UnitTypes.flare.create(viewer)));
        if (!UpstreamRenderedNetworkProbe.loadUnitGraphics(carrier)) {
            throw new AssertionError("Could not load the stock carrier");
        }
        sprites.clear();
        carrier.draw();
        requireRegion(UnitTypes.mega.region);
        requireRegion(UnitTypes.flare.region);
        System.out.println("UPSTREAM_LIVE_CARRIED_UNIT carrier=mega cargo=flare atlas=ok");
        var types = Vars.content.units();
        int drawn = 0;
        for (var type : types) {
            // Stock BlockUnit proxies belong to buildings and cannot be added to Groups.unit.
            if (type.sample instanceof BlockUnitc) continue;
            if (!UpstreamRenderedNetworkProbe.loadUnitGraphics(type)) {
                throw new AssertionError("Could not load stock unit " + type.getClass().getSimpleName());
            }
            var unit = type.spawn(Team.crux, 300f, 288f, 90f);
            for (var mount : unit.mounts) mount.heat = 1f;
            if (type == UnitTypes.quasar) unit.shield = 100f;
            sprites.clear();
            solidQuads.clear();
            texturedQuads = 0;
            Draw.sort(true);
            try {
                unit.draw();
                Draw.sort(false);
            } catch (IllegalStateException failure) {
                throw new AssertionError("Stock unit draw failed for " + type.name, failure);
            }
            if (type.drawBody) requireRegion(type.region);
            if (unit instanceof Crawlc) {
                for (var segment : type.segmentRegions) requireRegion(segment);
            } else if (type.drawCell) {
                requireRegion(type.cellRegion);
            }
            for (var mount : unit.mounts) {
                if (mount.weapon.region.found()) requireRegion(mount.weapon.region);
                if (mount.weapon.heatRegion.found()) requireRegion(mount.weapon.heatRegion);
            }
            if (type == UnitTypes.quasar && solidQuads.isEmpty()) {
                throw new AssertionError("Missing stock unshaded Quasar shield");
            }
            if (type.name.equals("anthicus-missile") && texturedQuads == 0) {
                throw new AssertionError("Missing original Anthicus missile quad");
            }
            unit.remove();
            drawn++;
        }
        System.out.println("UPSTREAM_UNIT_ROSTER types=" + types.size + " drawn=" + drawn
            + " quasarShield=ok anthicusQuad=ok");
        var gamma = UnitTypes.gamma.spawn(viewer, 240f, 288f, 90f);
        var dagger = UnitTypes.dagger.spawn(Team.crux, 256f, 288f, 90f);

        sprites.clear();
        Draw.sort(true);
        gamma.type().draw(gamma);
        dagger.type().draw(dagger);
        Draw.sort(false);

        for (String name : List.of("unit-gamma-full", "particle", "circle", "gamma",
                "gamma-cell", "small-mount-weapon", "small-mount-weapon-outline", "dagger-base",
                "dagger-leg", "dagger", "power-cell", "large-weapon", "large-weapon-outline")) {
            requireRegion(Core.atlas.find(name));
        }
        for (var unit : List.of(gamma, dagger)) {
            var cell = unit.type().cellRegion;
            int expected = Color.floatToIntColor(unit.team().color.toFloatBits());
            if (sprites.stream().noneMatch(sprite -> matchesRegion(sprite, cell) && sprite.color() == expected)) {
                throw new AssertionError("Missing stock team cell color for " + unit.type().name);
            }
        }
        Vars.player.unit(gamma);
        gamma.addBuild(new BuildPlan(30, 36, 0, Blocks.conveyor));
        ((Builderc) gamma).buildAlpha(1f);
        sprites.clear();
        solidQuads.clear();
        gamma.type().draw(gamma);
        if (solidQuads.size() != 2) {
            throw new AssertionError("Expected two stock construction beam lines, got " + solidQuads.size());
        }
        requireRegion(Core.atlas.white());
        gamma.clearBuilding();
        System.out.println("UPSTREAM_UNIT_DRAW gamma=shadow,engine,body,cell,weapons dagger=legs,base,body,cell,weapons");
    }

    private void verifyNavalWake(Team viewer) {
        for (int y = 35; y <= 37; y++) {
            for (int x = 28; x <= 34; x++) {
                Vars.world.tile(x, y).setFloor(Blocks.water.asFloor());
            }
        }
        var boat = (UnitWaterMove) UnitTypes.risso.spawn(viewer, 240f, 288f, 0f);
        float health = boat.health;
        Time.delta = 1f;
        for (int i = 0; i < 8; i++) {
            boat.set(240f + 2f * i, 288f);
            boat.advanceWake();
        }
        if (boat.x != 254f || boat.y != 288f || boat.health != health || !boat.vel.isZero()) {
            throw new AssertionError("Wake update changed stock ship simulation state");
        }
        sprites.clear();
        solidQuads.clear();
        Draw.sort(true);
        boat.draw();
        Draw.sort(false);
        requireRegion(boat.type.region);
        var wakeColor = Blocks.water.mapColor.cpy().mul(1.5f);
        int packedColor = Color.floatToIntColor(wakeColor.toFloatBits());
        int above = 0, below = 0;
        for (var vertices : solidQuads) {
            if (Color.floatToIntColor(vertices[2]) != packedColor) {
                throw new AssertionError("Unexpected water color in the stock Risso wake");
            }
            if (vertices[1] > boat.y) above++;
            if (vertices[1] < boat.y) below++;
        }
        if (above != 8 || below != 8) throw new AssertionError("Unexpected Risso wake: " + above + " and " + below);
        var serverBoat = UnitTypes.risso.create(viewer);
        serverBoat.set(260f, 288f);
        var snapshot = new ByteArrayOutputStream();
        serverBoat.writeSync(new Writes(new DataOutputStream(snapshot)));
        boat.readSync(new Reads(new DataInputStream(new ByteArrayInputStream(snapshot.toByteArray()))));
        boat.interpolate();
        if (boat.x != 260f || boat.y != 288f) throw new AssertionError("Stock Risso snapshot did not move the remote unit");
        System.out.println("UPSTREAM_NAVAL_WAKE port=" + above + " starboard=" + below
            + " color=" + wakeColor + " snapshot=ok");
    }

    private void verifyTankTreads(Team viewer) {
        var types = List.of(UnitTypes.stell, UnitTypes.locus, UnitTypes.precept, UnitTypes.vanquish, UnitTypes.conquer);
        for (var type : types) {
            var unit = type.spawn(viewer, 240f, 288f, 90f);
            var tank = (Tankc) unit;
            var initial = type.treadRegions[0][0];
            sprites.clear();
            unit.draw();
            requireRegion(type.treadRegion);
            requireRegion(initial);

            unit.set(243f, 292f);
            UpstreamRenderedNetworkProbe.advanceTankTreads(tank);
            UpstreamRenderedNetworkProbe.advanceTankTreads(tank);
            if (tank.treadTime() != 5f || unit.x != 243f || unit.y != 292f) {
                throw new AssertionError("Unexpected stock tread distance for " + type.getClass().getSimpleName());
            }
            sprites.clear();
            Draw.sort(true);
            unit.draw();
            Draw.sort(false);
            for (var strip : type.treadRegions) {
                var expected = strip[5 % type.treadFrames];
                if (sprites.stream().filter(sprite -> matchesRegion(sprite, expected)).count() != 2) {
                    throw new AssertionError("Missing both stock tread sides for " + type.getClass().getSimpleName());
                }
            }
            unit.remove();
        }
        System.out.println("UPSTREAM_TANK_TREADS types=" + types.size() + " movingFrame=5 idleDistance=0");
    }

    private void verifyErekirConveyorCargo(UpstreamBuildingLayers layers,
                                         UpstreamTerrainDrawProbe.Viewport viewport, Team viewer) {
        var tile = Vars.world.tile(32, 40);
        tile.setBlock(Blocks.reinforcedPayloadConveyor, viewer, 0);
        var belt = (PayloadConveyorBuild)tile.build;
        var conveyor = (PayloadConveyor)belt.block;
        var recipes = ((Constructor)Blocks.constructor).filter;
        var shadow = Core.atlas.find("square-shadow");
        int shade = Color.floatToIntColor(new Color(0f, 0f, 0f, 0.4f).toFloatBits());
        int white = Color.floatToIntColor(Color.whiteFloatBits);
        for (var block : recipes) {
            belt.progress = conveyor.moveTime * 0.5f;
            var payload = new BuildPayload(block, viewer);
            belt.handlePayload(belt, payload);
            sprites.clear();
            layers.render(viewport, viewer, candidate -> candidate == belt
                && UpstreamRenderedNetworkProbe.supportsBuildingDraw(candidate));
            if (findPayloadSprite(shadow, payload, shade) < 0
                    || findPayloadSprite(block.region, payload, white) < 0
                    || payload.x() != belt.x || payload.y() != belt.y) {
                throw new AssertionError("Missing original conveyor cargo layers for " + block.name);
            }
        }
        if (recipes.size != 7) throw new AssertionError("Stock Constructor recipes changed");
        System.out.println("UPSTREAM_EREKIR_CONVEYOR_CARGO recipes=7 sprites=original shadow=ok");
    }

    private void verifyCarriedBuildings(UpstreamBuildingLayers layers, UpstreamTerrainDrawProbe.Viewport viewport,
                                        Team viewer) {
        var source = Vars.world.tile(28, 40);
        var destination = Vars.world.tile(32, 40);
        destination.setBlock(Blocks.payloadConveyor, viewer, 0);
        var sender = (PayloadConveyorBuild) source.build;
        var receiver = (PayloadConveyorBuild) destination.build;
        var conveyor = (PayloadConveyor) sender.block;
        var blocks = List.of(Blocks.copperWallLarge, Blocks.copperWall, Blocks.mechanicalDrill,
            Blocks.conveyor, Blocks.titaniumConveyor, Blocks.armoredConveyor, Blocks.payloadConveyor,
            Blocks.payloadRouter, Blocks.reinforcedPayloadConveyor, Blocks.reinforcedPayloadRouter);
        var shadow = Core.atlas.find("square-shadow");
        int shade = Color.floatToIntColor(new Color(0f, 0f, 0f, 0.4f).toFloatBits());
        int white = Color.floatToIntColor(Color.whiteFloatBits);
        for (int i = 0; i < blocks.size(); i++) {
            var block = blocks.get(i);
            float offset = i == 0 ? -6f : 0f;
            sender.progress = conveyor.moveTime * (i == 0 ? 0.4352753f : 0.5f);
            sender.handlePayload(sender, new BuildPayload(block, viewer));
            var bytes = new ByteArrayOutputStream();
            sender.writeAll(new Writes(new DataOutputStream(bytes)));
            receiver.readAll(new Reads(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))),
                sender.version());
            sprites.clear();
            layers.render(viewport, viewer, candidate -> candidate == receiver
                && UpstreamRenderedNetworkProbe.supportsBuildingDraw(candidate));
            if (!(receiver.item instanceof BuildPayload payload) || payload.block() != block
                    || payload.build.team != viewer || payload.build.tile != Vars.emptyTile
                    || Math.abs(payload.x() - receiver.x - offset) > 0.001f || payload.y() != receiver.y) {
                throw new AssertionError("Stock payload stream lost " + block + " or its visual position");
            }

            int shadowIndex = findPayloadSprite(shadow, payload, shade);
            var expected = switch (block.name) {
                case "copper-wall", "copper-wall-large" -> List.of(block.name);
                // BuildPayload's depth transform places the drill's original after-cracks layer
                // at a lower depth than the initial draw at blockOver.
                case "mechanical-drill" -> List.of("mechanical-drill-rotator", "mechanical-drill-top", block.name);
                default -> List.of("block-" + block.name + "-full");
            };
            int previous = shadowIndex;
            for (var region : expected) {
                int index = findPayloadSprite(Core.atlas.find(region), payload, white);
                if (previous < 1 || index <= previous) {
                    throw new AssertionError("Unexpected stock payload layers for " + block + ": " + sprites);
                }
                previous = index;
            }
        }
        System.out.println("UPSTREAM_CARRIED_BUILDINGS roundTrip=" + blocks.size()
            + " positions=2 shadows=" + blocks.size());
    }

    private int findPayloadSprite(TextureRegion region, BuildPayload payload, int color) {
        for (int i = 0; i < sprites.size(); i++) {
            var sprite = sprites.get(i);
            if (Math.abs(sprite.x() - payload.x()) < 0.001f && Math.abs(sprite.y() - payload.y()) < 0.001f
                    && sprite.page() == UpstreamTerrainDrawProbe.pageIndex(region)
                    && sprite.left() == region.getX() && sprite.top() == region.getY()
                    && sprite.width() == region.width && sprite.height() == region.height
                    && sprite.color() == color) {
                return i;
            }
        }
        return -1;
    }

    private void verifyPayloadMix(UpstreamBuildingLayers layers, UpstreamTerrainDrawProbe.Viewport viewport,
                                  Team viewer) {
        var tile = Vars.world.tile(28, 40);
        tile.setBlock(Blocks.payloadConveyor, viewer, 0);
        var build = (PayloadConveyorBuild) tile.build;
        var conveyor = (PayloadConveyor) build.block;
        for (float progress : new float[]{0f, 0.4352753f, 0.5f}) {
            build.progress = conveyor.moveTime * progress;
            float glow = Math.max((0.8f - Math.abs(build.fract() - 0.5f) * 2) / 0.8f, 0);
            int expected = Color.floatToIntColor(viewer.color.cpy().a(glow).toFloatBits());
            sprites.clear();
            layers.render(viewport, viewer, candidate -> candidate == build);
            long mixed = sprites.stream().filter(sprite -> sprite.mixColor() == expected).count();
            if (sprites.isEmpty() || (glow > 0f && mixed < 2)
                    || sprites.stream().anyMatch(sprite -> sprite.width() <= 0 || sprite.height() <= 0)) {
                throw new AssertionError("Unexpected stock payload crop or mix: " + sprites);
            }
        }
        System.out.println("UPSTREAM_PAYLOAD_MIX emptyClip=ok partial=ok full=ok");
    }

    private void verifyBuildingEffects(UpstreamBuildingLayers layers, UpstreamTerrainDrawProbe.Viewport viewport,
                                       Team viewer) {
        // Fill writes to a shared float array. A later draw must not overwrite queued geometry.
        solidQuads.clear();
        Draw.sort(true);
        Draw.z(Layer.effect);
        Fill.quad(1, 2, Color.red.toFloatBits(), 1, 3, Color.green.toFloatBits(),
            2, 3, Color.blue.toFloatBits(), 2, 2, Color.whiteFloatBits);
        Draw.z(Layer.block);
        Fill.quad(4, 7, 4, 8, 5, 8, 5, 7);
        if (!solidQuads.isEmpty()) throw new AssertionError("A solid quad escaped the Arc layer queue");
        Draw.sort(false);
        if (solidQuads.size() != 2 || solidQuads.get(0)[0] != 4 || solidQuads.get(1)[0] != 1
                || solidQuads.get(1)[8] != Color.green.toFloatBits()
                || solidQuads.get(1)[14] != Color.blue.toFloatBits()) {
            throw new AssertionError("Solid quad queue lost vertex order or color");
        }

        var weaving = Vars.world.tile(31, 31);
        var overdrive = Vars.world.tile(34, 34);
        var shockwave = Vars.world.tile(37, 38);
        weaving.setBlock(Blocks.phaseWeaver, viewer, 0);
        overdrive.setBlock(Blocks.overdriveProjector, viewer, 0);
        shockwave.setBlock(Blocks.shockwaveTower, viewer, 0);
        ((GenericCrafterBuild) weaving.build).warmup = 1f;
        ((OverdriveBuild) overdrive.build).heat = 1f;
        ((ShockwaveTowerBuild) shockwave.build).heat = 0.5f;
        shockwave.build.potentialEfficiency = 1f;
        Time.setInternalTime(42);

        solidQuads.clear();
        layers.render(viewport, viewer, build -> build.block == Blocks.phaseWeaver);
        if (solidQuads.size() != 1 || solidQuads.get(0)[2] != Pal.accent.toFloatBits()) {
            throw new AssertionError("Missing original active weave line");
        }
        solidQuads.clear();
        layers.render(viewport, viewer, build -> build.block == Blocks.overdriveProjector);
        int outline = solidQuads.size();
        solidQuads.clear();
        layers.render(viewport, viewer, build -> build.block == Blocks.shockwaveTower);
        if (outline != 4 || solidQuads.isEmpty()) throw new AssertionError("Missing stock building effects");
        System.out.printf("UPSTREAM_SOLID_BUILDING_EFFECTS weave=1 overdrive=%d shockwave=%d%n",
            outline, solidQuads.size());
    }

    private void verifyLiquidBridgeTransfer(Team team) {
        float bridge = verifyBridgeTransfer(Blocks.bridgeConduit, 50, 50, 3, team);
        float phase = verifyBridgeTransfer(Blocks.phaseConduit, 56, 50, 3, team);

        // Stock links are one-way: a back-link makes linkValid() false, so the
        // pair must not transport over distance.
        var backSourceTile = Vars.world.tile(62, 50);
        var backTargetTile = Vars.world.tile(65, 50);
        backSourceTile.setBlock(Blocks.air);
        backTargetTile.setBlock(Blocks.air);
        backSourceTile.setBlock(Blocks.bridgeConduit, team, 0);
        backTargetTile.setBlock(Blocks.bridgeConduit, team, 0);
        var backSource = (mindustry.world.blocks.distribution.ItemBridge.ItemBridgeBuild)backSourceTile.build;
        var backTarget = (mindustry.world.blocks.distribution.ItemBridge.ItemBridgeBuild)backTargetTile.build;
        backSource.configure(new arc.math.geom.Point2(3, 0));
        backTarget.configure(new arc.math.geom.Point2(-3, 0));
        backSource.liquids.add(Liquids.water, backSource.block.liquidCapacity);
        float previousDelta = Time.delta;
        try {
            Time.delta = 1f;
            for (int tick = 0; tick < 120; tick++) {
                backSource.update();
                backTarget.update();
            }
        } finally {
            Time.delta = previousDelta;
        }
        if (backTarget.liquids.get(Liquids.water) > 0f) {
            throw new AssertionError("Back-linked stock bridge transported water");
        }
        backSourceTile.setBlock(Blocks.air);
        backTargetTile.setBlock(Blocks.air);

        System.out.println("UPSTREAM_LIQUID_BRIDGE_REFERENCE bridgeMilli=" + Math.round(bridge * 1000f)
            + " phaseMilli=" + Math.round(phase * 1000f) + " backLink=rejected");
    }

    private void verifyLiquidJunctionRouting(Team team) {
        var sourceTile = Vars.world.tile(71, 50);
        var junctionTile = Vars.world.tile(72, 50);
        var sinkTile = Vars.world.tile(73, 50);
        sourceTile.setBlock(Blocks.air);
        junctionTile.setBlock(Blocks.air);
        sinkTile.setBlock(Blocks.air);
        sourceTile.setBlock(Blocks.liquidRouter, team, 0);
        junctionTile.setBlock(Blocks.liquidJunction, team, 0);
        sinkTile.setBlock(Blocks.liquidRouter, team, 0);

        var junction = junctionTile.build;
        // v160.8 LiquidJunctionBuild.getLiquidDestination returns Building, not Tile.
        if (junction.acceptLiquid(sourceTile.build, Liquids.water)) {
            throw new AssertionError("Stock Liquid Junction stored liquid instead of routing it");
        }
        var destination = junction.getLiquidDestination(sourceTile.build, Liquids.water);
        if (destination != sinkTile.build) {
            throw new AssertionError("Stock Liquid Junction did not route to the far side");
        }

        sinkTile.setBlock(Blocks.air);
        destination = junction.getLiquidDestination(sourceTile.build, Liquids.water);
        if (destination != junction) {
            throw new AssertionError("Stock Liquid Junction did not stop at a dead end");
        }

        sourceTile.setBlock(Blocks.air);
        junctionTile.setBlock(Blocks.air);
        System.out.println("UPSTREAM_LIQUID_JUNCTION_REFERENCE route=far deadEnd=self");
    }

    private void verifyLiquidRouterTransfer(Team team) {
        var routerTile = Vars.world.tile(68, 50);
        var sinkTile = Vars.world.tile(69, 50);
        routerTile.setBlock(Blocks.air);
        sinkTile.setBlock(Blocks.air);
        routerTile.setBlock(Blocks.liquidRouter, team, 0);
        sinkTile.setBlock(Blocks.liquidRouter, team, 0);

        var router = routerTile.build;
        // Pinned v160.8 Blocks.liquidRouter: liquidCapacity = 120f.
        float initial = router.block.liquidCapacity;
        router.liquids.add(Liquids.water, initial);
        float previousDelta = Time.delta;
        try {
            Time.delta = 1f;
            for (int tick = 0; tick < 60; tick++) {
                router.update();
            }
        } finally {
            Time.delta = previousDelta;
        }

        float moved = sinkTile.build.liquids.get(Liquids.water);
        float remaining = router.liquids.get(Liquids.water);
        if (moved <= 0f) throw new AssertionError("Stock Liquid Router did not transfer water");
        if (moved > initial + 0.01f) {
            throw new AssertionError("Stock Liquid Router moved more than its source held");
        }
        if (Math.abs(moved + remaining - initial) > 0.01f) {
            throw new AssertionError("Stock Liquid Router lost or created liquid: "
                + moved + "+" + remaining + " != " + initial);
        }
        routerTile.setBlock(Blocks.air);
        sinkTile.setBlock(Blocks.air);

        System.out.println("UPSTREAM_LIQUID_ROUTER_REFERENCE movedMilli=" + Math.round(moved * 1000f)
            + " initialMilli=" + Math.round(initial * 1000f)
            + " remainingMilli=" + Math.round(remaining * 1000f));
    }

    private float verifyBridgeTransfer(Block block, int x, int y, int dx, Team team) {
        var sourceTile = Vars.world.tile(x, y);
        var targetTile = Vars.world.tile(x + dx, y);
        sourceTile.setBlock(Blocks.air);
        targetTile.setBlock(Blocks.air);
        sourceTile.setBlock(block, team, 0);
        targetTile.setBlock(block, team, 0);

        var source = (mindustry.world.blocks.distribution.ItemBridge.ItemBridgeBuild)sourceTile.build;
        source.configure(new arc.math.geom.Point2(dx, 0));
        source.liquids.add(Liquids.water, source.block.liquidCapacity);
        if (source.block.hasPower && source.power != null) {
            source.power.status = 1f;
        }
        float previousDelta = Time.delta;
        try {
            Time.delta = 1f;
            for (int tick = 0; tick < 120; tick++) {
                source.update();
            }
        } finally {
            Time.delta = previousDelta;
        }

        float moved = targetTile.build.liquids.get(Liquids.water);
        if (moved <= 0f) throw new AssertionError("Stock " + block.name + " did not transfer water");
        if (moved > source.block.liquidCapacity + 0.01f) {
            throw new AssertionError("Stock " + block.name + " moved more than its source held");
        }
        sourceTile.setBlock(Blocks.air);
        targetTile.setBlock(Blocks.air);
        return moved;
    }

    private void verifyTurretBarrel(UpstreamBuildingLayers layers, UpstreamTerrainDrawProbe.Viewport viewport,
                                    Team viewer) {
        var tile = Vars.world.tile(35, 36);
        tile.setBlock(Blocks.duo, viewer, 0);
        var duo = tile.build;
        var turret = (BaseTurret.BaseTurretBuild)duo;
        turret.rotation = 37f;
        sprites.clear();
        duo.block.drawBase(duo.tile);
        int baseCount = sprites.size();
        sprites.clear();
        layers.render(viewport, viewer, build -> build == duo);
        if (sprites.size() <= baseCount) {
            throw new AssertionError("Stock turret draw is missing its barrel: " + baseCount + " -> " + sprites.size());
        }
        var left = Core.atlas.find("duo-barrel-l");
        var right = Core.atlas.find("duo-barrel-r");
        requireRegion(left);
        requireRegion(right);
        boolean barrel = sprites.stream().anyMatch(sprite ->
            (matchesRegion(sprite, left) || matchesRegion(sprite, right))
                && Math.abs(sprite.rotation() - (37f - 90f)) < 0.01f);
        if (!barrel) {
            throw new AssertionError("Stock turret draw is missing the rotated duo barrels");
        }

        var heatTile = Vars.world.tile(38, 36);
        heatTile.setBlock(Blocks.lancer, viewer, 0);
        var lancer = (mindustry.world.blocks.defense.turrets.Turret.TurretBuild)heatTile.build;
        lancer.rotation = 0f;
        lancer.heat = 1f;
        sprites.clear();
        layers.render(viewport, viewer, build -> build == lancer);
        if (sprites.stream().noneMatch(sprite -> sprite.blending() == Blending.additive)) {
            throw new AssertionError("Stock turret draw is missing the heat layer");
        }
        lancer.heat = 0f;
        heatTile.setBlock(Blocks.air);

        turret.liquids.clear();
        texturedQuads = 0;
        layers.render(viewport, viewer, build -> build == duo);
        int dryQuads = texturedQuads;
        turret.liquids.set(Liquids.water, 1f);
        texturedQuads = 0;
        layers.render(viewport, viewer, build -> build == duo);
        boolean liquidDrawn = texturedQuads > dryQuads;
        turret.liquids.clear();

        tile.setBlock(Blocks.air);
        System.out.println("UPSTREAM_TURRET_DRAW base=" + baseCount + " draw=" + sprites.size()
            + " barrels=l,r heat=ok liquid=" + (liquidDrawn ? "ok" : "no-region") + " rotation=37");
    }

    private void verifyDynamicLight(UpstreamBuildingLayers layers, UpstreamTerrainDrawProbe.Viewport viewport,
                                    Team viewer) {
        var tile = Vars.world.tile(37, 34);
        tile.setBlock(Blocks.illuminator, viewer, 0);
        var light = (LightBlock.LightBuild)tile.build;
        light.color = Color.red.rgba();
        light.smoothTime = 1f;
        light.efficiency = 1f;
        light.wasVisible = true;
        var region = Core.atlas.find("circle-shadow");
        if (!region.found()) throw new AssertionError("Missing stock radial light texture");
        var rules = Vars.state.rules;
        boolean lighting = rules.lighting;
        boolean lightsEnabled = Vars.enableLight;
        Color ambient = rules.ambientLight.cpy();
        var smelterTile = Vars.world.tile(39, 34);
        smelterTile.setBlock(Blocks.siliconSmelter, viewer, 0);
        var smelter = (GenericCrafterBuild)smelterTile.build;
        try {
            Vars.enableLight = true;
            rules.ambientLight.a = 0.5f;
            rules.lighting = false;
            sprites.clear();
            layers.render(viewport, viewer, build -> build == light || build == smelter);
            if (sprites.stream().anyMatch(sprite -> sprite.blending() == Blending.additive)) {
                throw new AssertionError("The map disables building lights");
            }
            rules.lighting = true;
            sprites.clear();
            layers.render(viewport, viewer, build -> build == light || build == smelter);
            if (!hasRadialLight(light, region) || hasRadialLight(smelter, region)) {
                throw new AssertionError("Expected an illuminator light and an idle smelter");
            }
            if (port.render.UpstreamBuildingLights.coverageAt(light.x, light.y) <= 0f
                    || port.render.UpstreamBuildingLights.coverageAt(smelter.x, smelter.y) > 0f) {
                throw new AssertionError("Stock light buffer coverage does not follow the emitters");
            }
            smelter.warmup = 1f;
            sprites.clear();
            layers.render(viewport, viewer, build -> build == smelter);
            if (!hasRadialLight(smelter, region)
                    || port.render.UpstreamBuildingLights.coverageNear(smelter.x, smelter.y) <= 0f) {
                throw new AssertionError("The original smelter drawer did not emit a light after warmup");
            }
        } finally {
            rules.lighting = lighting;
            rules.ambientLight.set(ambient);
            Vars.enableLight = lightsEnabled;
            tile.setBlock(Blocks.air);
            smelterTile.setBlock(Blocks.air);
        }
        System.out.println("UPSTREAM_DYNAMIC_LIGHT emitter=illuminator additive=ok buffer=ok idle=off warm=on");
    }

    private boolean hasRadialLight(Building build, TextureRegion region) {
        return sprites.stream().anyMatch(sprite -> sprite.blending() == Blending.additive
            && sprite.page() == UpstreamTerrainDrawProbe.pageIndex(region)
            && Math.abs(sprite.x() - build.x) < 0.1f && Math.abs(sprite.y() - build.y) < 0.1f);
    }

    private void verifyShadows(UpstreamBuildingLayers layers, UpstreamTerrainDrawProbe.Viewport viewport,
                               Team viewer) {
        var tile = Vars.world.tile(30, 34);
        tile.setBlock(Blocks.air);
        tile.setBlock(Blocks.copperWall, viewer, 0);
        var wall = tile.build;
        wall.wasVisible = true;
        boolean hasShadow = Blocks.copperWall.hasShadow;
        int withShadow;
        int withoutShadow;
        sprites.clear();
        layers.render(viewport, viewer, build -> build == wall);
        withShadow = sprites.size();
        Blocks.copperWall.hasShadow = false;
        try {
            sprites.clear();
            layers.render(viewport, viewer, build -> build == wall);
            withoutShadow = sprites.size();
        } finally {
            Blocks.copperWall.hasShadow = hasShadow;
        }
        tile.setBlock(Blocks.air);
        if (withShadow != withoutShadow + 1) {
            throw new AssertionError("Stock wall shadow quad missing: with=" + withShadow
                + " without=" + withoutShadow);
        }
        System.out.println("UPSTREAM_BUILDING_SHADOWS wall=ok");
    }

    private void verifyFluidDrawing(UpstreamBuildingLayers layers, UpstreamTerrainDrawProbe.Viewport viewport,
                                    Team viewer) {
        var straight = Vars.world.tile(27, 32);
        var corner = Vars.world.tile(34, 37);
        var mirror = Vars.world.tile(37, 35);
        straight.setBlock(Blocks.conduit, viewer, 0);
        Vars.world.tile(26, 32).setBlock(Blocks.conduit, viewer, 0);
        corner.setBlock(Blocks.conduit, viewer, 0);
        Vars.world.tile(34, 36).setBlock(Blocks.conduit, viewer, 1);
        mirror.setBlock(Blocks.conduit, viewer, 0);
        Vars.world.tile(37, 36).setBlock(Blocks.conduit, viewer, 3);

        var straightBuild = (ConduitBuild) straight.build;
        var cornerBuild = (ConduitBuild) corner.build;
        var mirrorBuild = (ConduitBuild) mirror.build;
        if (straightBuild.blendbits == 1 || cornerBuild.blendbits != 1 || mirrorBuild.blendbits != 1
                || cornerBuild.yscl == mirrorBuild.yscl) {
            throw new AssertionError("Stock conduit adjacency did not produce both corner orientations: "
                + straightBuild.blendbits + "," + cornerBuild.blendbits + "," + mirrorBuild.blendbits
                + " scales=" + cornerBuild.yscl + "," + mirrorBuild.yscl);
        }
        for (var conduit : List.of(straightBuild, cornerBuild, mirrorBuild)) {
            conduit.liquids.add(Liquids.water, conduit.block.liquidCapacity);
            Time.delta = 1f;
            conduit.advanceLiquidDraw();
            if (Math.abs(conduit.smoothLiquid - 0.05f) > 1e-6f) {
                throw new AssertionError("Unexpected original smoothing rate");
            }
        }
        Time.setInternalTime(0);
        verifyWaterFrame(layers, viewport, viewer, straightBuild, cornerBuild, mirrorBuild);
        int previous = Liquids.water.getAnimationFrame();
        Time.setInternalTime(37);
        if (previous == Liquids.water.getAnimationFrame()) throw new AssertionError("Liquid frame did not advance");
        verifyWaterFrame(layers, viewport, viewer, straightBuild, cornerBuild, mirrorBuild);

        sprites.clear();
        LiquidBlock.drawTiledFrames(2, 0, 0, 2f, Liquids.nitrogen, 1f);
        var gas = Core.atlas.find("fluid-gas-" + Liquids.nitrogen.getAnimationFrame());
        if (sprites.size() != 4 || sprites.stream().noneMatch(sprite ->
                sprite.page() == UpstreamTerrainDrawProbe.pageIndex(gas)
                    && sprite.left() == gas.getX() && sprite.top() == gas.getY()
                    && sprite.width() == gas.width && sprite.height() == gas.height)
                || sprites.stream().noneMatch(sprite -> sprite.width() < gas.width || sprite.height() < gas.height)) {
            throw new AssertionError("Stock tiled gas frame did not preserve original padding: " + sprites);
        }
        System.out.println("UPSTREAM_FLUID_LAYERS straight=1 corners=2 waterFrames=2 gasTiles=4");
    }

    private void verifyWaterFrame(UpstreamBuildingLayers layers, UpstreamTerrainDrawProbe.Viewport viewport,
                                  Team viewer, ConduitBuild straight, ConduitBuild corner, ConduitBuild mirror) {
        sprites.clear();
        layers.render(viewport, viewer, build -> build.block == Blocks.conduit);
        int frame = Liquids.water.getAnimationFrame();
        var conduit = (mindustry.world.blocks.liquid.Conduit) corner.block;
        requireRegion(Core.atlas.find("fluid-liquid-" + frame));
        for (var elbow : List.of(corner, mirror)) {
            requireRegion(conduit.rotateRegions[elbow.yscl == -1 ? 3 : 0][0][frame]);
        }
        if (firstAt(straight.x, straight.y) < 0) throw new AssertionError("Straight conduit was culled");
    }

    private void requireRegion(TextureRegion region) {
        if (sprites.stream().noneMatch(sprite -> matchesRegion(sprite, region))) {
            throw new AssertionError("Missing stock region at " + region.getX() + "," + region.getY() + ": " + sprites);
        }
    }

    private void verifyAcceleratorTakeoff(UpstreamTerrainDrawProbe.Viewport viewport) {
        var block = (Accelerator)Blocks.interplanetaryAccelerator;
        var building = (AcceleratorBuild)block.newBuilding();
        building.block = block;
        building.team = Team.sharded;
        building.x = viewport.width() * Vars.tilesize / 2f;
        building.y = viewport.height() * Vars.tilesize / 2f;
        building.tile = Vars.world.tileWorld(building.x, building.y);
        building.progress = 1f;
        var shadow = Core.atlas.find("circle-shadow");
        if (!block.selectArrowRegion.found() || !block.launchBlock.region.found() || !shadow.found()) {
            throw new AssertionError("Packaged atlas is missing stock Accelerator flight assets");
        }
        var previousCamera = Core.camera;
        var previousCloudColor = Vars.state.rules.cloudColor;
        try {
            sprites.clear();
            if (!UpstreamSinglePlayerApp.supportsBuildingDraw(building)
                    || !UpstreamRenderedNetworkProbe.supportsBuildingDraw(building)) {
                throw new AssertionError("Both native world passes must draw the stock Accelerator pad");
            }
            viewport.draw(building::draw);
            requireRegion(block.region);
            requireRegion(block.arrowRegion);
            sprites.clear();
            float charge = block.chargeDuration * 0.8f;
            viewport.draw(() -> building.drawHandheldLaunch(charge, building.handheldLaunchZoom(charge)));
            requireRegion(block.selectArrowRegion);
            if (sprites.stream().anyMatch(sprite -> matchesRegion(sprite, block.launchBlock.region))) {
                throw new AssertionError("The stock core must only appear during flight");
            }
            sprites.clear();
            float flight = block.chargeDuration + block.launchDuration / 2f;
            viewport.draw(() -> building.drawHandheldLaunch(flight, building.handheldLaunchZoom(flight)));
            requireRegion(shadow);
            requireRegion(block.launchBlock.region);
            if (building.handheldLaunchZoom(0) != 1f || building.handheldLaunchZoom(charge) <= 1f
                    || building.handheldLaunchZoom(flight) >= 1f) {
                throw new AssertionError("The stock camera must move inward during charge and outward in flight");
            }
            var clouds = WeatherNoiseTexture.load("clouds");
            Core.camera = new Camera();
            Core.camera.width = 400f;
            Core.camera.height = 240f;
            Core.camera.position.set(building.x, building.y);
            Vars.state.rules.cloudColor = Color.white;
            float nearArrival = block.chargeDuration + block.launchDuration * 0.85f;
            viewport.draw(() -> building.drawHandheldLaunchClouds(clouds, nearArrival, 0.25f));
            float expectedUvSpan = 40f / CoreBlock.cloudScaling;
            if (Math.abs(cloudSpan - expectedUvSpan) > 0.0001f) {
                throw new AssertionError("Stock launch clouds did not preserve the camera UV span: " + cloudSpan);
            }
            System.out.println("UPSTREAM_ACCELERATOR_VISUALS pad=stock charge=stock core=stock camera=stock clouds=stock");
        } finally {
            Core.camera = previousCamera;
            Vars.state.rules.cloudColor = previousCloudColor;
            sprites.clear();
            solidQuads.clear();
        }
    }

    @Override
    public void drawWeatherNoise(WeatherNoiseTexture texture, float x, float y, float width, float height,
                                 float u, float v, float u2, float v2, int tint, int mix, Blending blending) {
        if (texture.index == 2 && (tint >>> 24) > 0) cloudSpan = u2 - u;
    }

    private static boolean matchesRegion(Sprite sprite, TextureRegion region) {
        return sprite.page() == UpstreamTerrainDrawProbe.pageIndex(region)
            && sprite.left() == region.getX() && sprite.top() == region.getY()
            && sprite.width() == region.width && sprite.height() == region.height;
    }

    private void verifyCrack(TextureRegion crack, mindustry.gen.Building build) {
        int color = Color.floatToIntColor(new Color(0.2f, 0.2f, 0.2f, 0.4f).toFloatBits());
        var matches = sprites.stream().filter(sprite -> sprite.x() == build.x && sprite.y() == build.y
            && sprite.page() == UpstreamTerrainDrawProbe.pageIndex(crack)
            && sprite.left() == crack.getX() && sprite.top() == crack.getY()).toList();
        if (matches.size() != 1 || matches.get(0).rotation() != build.pos() % 4 * 90
                || matches.get(0).color() != color || firstAt(build.x, build.y) == sprites.indexOf(matches.get(0))) {
            throw new AssertionError("Unexpected upstream crack draw for " + build.block + ": " + matches);
        }
    }

    private void verifyArcOrder() {
        var wall = Core.atlas.find("copper-wall-large");
        var reused = new TextureRegion(wall);
        Draw.sort(true);
        Draw.z(Layer.block);
        Draw.color(Color.orange);
        Draw.mixcol(Color.scarlet, 0.5f);
        Draw.blend(Blending.additive);
        Draw.rect(reused, 3, 1);
        reused.set(Core.atlas.find("white"));
        Draw.blend();
        Draw.reset();
        Draw.draw(Layer.block - 0.5f, () -> {
            Draw.rect(reused, 1, 1);
            Draw.draw(Layer.block + 1f, () -> Draw.rect(reused, 2, 1));
        });
        Draw.z(Layer.block);
        Draw.rect(reused, 4, 1);
        if (!sprites.isEmpty()) throw new AssertionError("Sorted draws reached the target before flush");
        Draw.sort(false);
        for (int i = 0; i < 4; i++) {
            if (sprites.size() != 4 || sprites.get(i).x() != i + 1) {
                throw new AssertionError("Unexpected Arc draw order: " + sprites);
            }
        }
        var captured = sprites.get(2);
        if (captured.left() != wall.getX() || captured.top() != wall.getY()
                || captured.page() != UpstreamTerrainDrawProbe.pageIndex(wall)
                || captured.color() != Color.floatToIntColor(Color.orange.toFloatBits())
                || captured.mixColor() != Color.floatToIntColor(Color.scarlet.cpy().a(0.5f).toFloatBits())
                || sprites.get(3).mixColor() != 0
                || captured.blending() != Blending.additive || sprites.get(3).blending() != Blending.normal) {
            throw new AssertionError("Queued draw lost its original atlas coordinates or tint");
        }
    }

    private void verifyTexturedLine() {
        var beam = Core.atlas.find("minelaser");
        if (!beam.found()) throw new AssertionError("Missing the original mining beam");
        sprites.clear();
        Draw.sort(true);
        Draw.color(Color.lightGray);
        Lines.stroke(9f);
        Lines.line(beam, 10f, 20f, 40f, 60f, false);
        Lines.stroke(1f);
        Draw.color();
        Draw.sort(false);
        if (sprites.size() != 1) throw new AssertionError("Expected one textured mining line: " + sprites);
        var drawn = sprites.get(0);
        if (drawn.page() != UpstreamTerrainDrawProbe.pageIndex(beam)
                || drawn.left() != beam.getX() || drawn.top() != beam.getY()
                || drawn.width() != beam.width || drawn.height() != beam.height
                || Math.abs(drawn.x() - 38.6f) > 0.01f || Math.abs(drawn.y() - 21.8f) > 0.01f
                || Math.abs(drawn.rotation() - 53.1301f) > 0.01f
                || drawn.color() != Color.floatToIntColor(Color.lightGray.toFloatBits())) {
            throw new AssertionError("Textured Arc line lost its atlas rect, geometry or tint: " + drawn);
        }
        System.out.println("UPSTREAM_TEXTURED_LINE minelaser=ok");
    }

    /** Stock block shadows are 1x1 overlays with the 0.71 black blend. */
    private static boolean shadow(Sprite sprite) {
        return sprite.width() == 1 && sprite.height() == 1 && sprite.color() == 0xB4000000;
    }

    private int firstAt(float x, float y) {
        for (int i = 0; i < sprites.size(); i++) {
            var sprite = sprites.get(i);
            if (sprite.x() == x && sprite.y() == y && !shadow(sprite)) return i;
        }
        return -1;
    }

    @Override
    public void draw(int page, int left, int top, int width, int height, float x, float y,
                     float originX, float originY, float drawWidth, float drawHeight, float rotation, int color, int mixColor, Blending blending) {
        sprites.add(new Sprite(x + drawWidth / 2f, y + drawHeight / 2f, page, left, top, width, height, rotation, color, mixColor, blending));
    }

    @Override
    public void drawSolidQuad(float[] vertices, int offset, Blending blending) {
        solidQuads.add(Arrays.copyOfRange(vertices, offset, offset + SpriteBatch.SPRITE_SIZE));
    }

    @Override
    public void drawCanvas(UpstreamCanvasTexture texture, float x, float y, float originX, float originY,
                           float width, float height, float rotation, int color, int mixColor, Blending blending) {
        canvasDraws.add(texture);
    }

    @Override
    public void drawTexturedQuad(int page, int pageWidth, int pageHeight, float[] vertices, int offset, Blending blending) {
        texturedQuads++;
    }

    @Override
    public void drawCanvasQuad(UpstreamCanvasTexture texture, float[] vertices, int offset, Blending blending) {
        canvasQuadTexture = texture;
        canvasQuadVertices = Arrays.copyOfRange(vertices, offset, offset + 24);
    }

    @Override public void begin(int left, int bottom, int width, int height) {}
    @Override public void end() {}
}
