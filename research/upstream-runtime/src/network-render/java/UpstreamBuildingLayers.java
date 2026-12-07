import arc.Core;
import arc.graphics.Blending;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Fill;
import arc.math.Mathf;
import arc.struct.IntSet;
import arc.struct.ObjectSet;
import arc.struct.Seq;
import java.util.function.Predicate;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.Groups;
import mindustry.gen.Puddle;
import mindustry.gen.Payloadc;
import mindustry.gen.Unit;
import mindustry.graphics.BuildingCacheLayer;
import mindustry.graphics.CacheLayer;
import mindustry.graphics.Layer;
import mindustry.graphics.Lod;
import mindustry.core.Renderer;
import mindustry.type.Category;
import mindustry.type.UnitType;
import mindustry.world.Block;
import mindustry.world.blocks.defense.turrets.BaseTurret;
import mindustry.world.blocks.heat.HeatConductor;
import mindustry.world.meta.BuildVisibility;
import mindustry.world.blocks.liquid.LiquidRouter;
import mindustry.world.blocks.distribution.Conveyor.ConveyorBuild;
import mindustry.world.blocks.payloads.BuildPayload;
import mindustry.world.blocks.payloads.Constructor;
import mindustry.world.blocks.payloads.PayloadConveyor.PayloadConveyorBuild;
import mindustry.world.blocks.payloads.UnitPayload;
import mindustry.world.blocks.power.BeamNode.BeamNodeBuild;
import mindustry.world.blocks.power.LightBlock;
import mindustry.world.blocks.power.PowerBlock;
import mindustry.world.blocks.power.PowerDiode;
import mindustry.world.blocks.production.BeamDrill;
import mindustry.world.blocks.production.Drill;
import mindustry.world.blocks.production.GenericCrafter;
import mindustry.world.blocks.production.Pump;
import mindustry.world.blocks.production.Separator;
import mindustry.world.blocks.production.WallCrafter;
import mindustry.world.blocks.storage.StorageBlock;
import mindustry.world.blocks.units.UnitFactory.UnitFactoryBuild;
import port.render.UpstreamBuildingLights;

/** Arc draw commands for the cached and dynamic passes in upstream BlockRenderer. */
final class UpstreamBuildingLayers {
    private final Seq<Building> visible = new Seq<>();
    private final IntSet visited = new IntSet();
    private final ObjectSet<UnitType> factoryGraphics = new ObjectSet<>();

    static boolean supportsPowerDraw(Block block) {
        return block instanceof PowerBlock || block instanceof PowerDiode || block instanceof LightBlock;
    }

    static boolean supportsDistributionDraw(Block block) {
        // Uncatalogued blocks also default to the distribution category.
        return block.category == Category.distribution && block.buildVisibility != BuildVisibility.hidden;
    }

    static boolean supportsMaterialDraw(Block block) {
        return block instanceof GenericCrafter || block instanceof HeatConductor || block instanceof Separator
            || block instanceof Pump || block instanceof LiquidRouter || block instanceof StorageBlock;
    }

    static boolean supportsExtractorDraw(Block block) {
        return block instanceof Drill || block instanceof BeamDrill || block instanceof WallCrafter;
    }

    static boolean supportsPayloadConveyorDraw(PayloadConveyorBuild conveyor) {
        if (!(conveyor.item instanceof BuildPayload payload)) {
            return conveyor.item == null || conveyor.item instanceof UnitPayload;
        }
        var block = payload.block();
        return ((Constructor)Blocks.constructor).filter.contains(block, true)
            || block == Blocks.copperWall || block == Blocks.copperWallLarge
            || block == Blocks.mechanicalDrill || payload.build instanceof ConveyorBuild
            || payload.build instanceof PayloadConveyorBuild;
    }

    void render(UpstreamTerrainDrawProbe.Viewport viewport, Team viewer, Predicate<Building> supported) {
        applyStockOpacities();
        int right = Math.min(viewport.left + viewport.width(), Vars.world.width());
        int top = Math.min(viewport.bottom + viewport.height(), Vars.world.height());
        boolean live = Vars.net != null && Vars.net.client();
        for (int y = viewport.bottom; y < top; y++) {
            for (int x = viewport.left; x < right; x++) {
                var build = Vars.world.tile(x, y).build;
                if (build == null || !visited.add(build.pos())) continue;
                if (!build.inFogTo(viewer)) {
                    // The stock draw pass records revealed buildings. Beam nodes consult
                    // this state on the destination building before drawing a connection.
                    build.visibleFlags |= 1L << viewer.id;
                    build.wasVisible = true;
                }
                var block = build.block;
                boolean hasMapSprite = block.minfo.asset != null && block.region != null && block.region.found();
                if (build.wasVisible && (supported.test(build) || hasMapSprite)) {
                    visible.add(build);
                    // The live snapshot does not carry BeamNode's cached endpoints.
                    // Refresh them using the stock tile-change and link rules.
                    if (live && build instanceof BeamNodeBuild beam) beam.updateTile();
                    if (build instanceof PayloadConveyorBuild conveyor && conveyor.item instanceof UnitPayload payload) {
                        loadCarriedUnitGraphics(payload.unit);
                    }
                    if (build instanceof UnitFactoryBuild factory) {
                        loadFactoryGraphics(factory.unit());
                        if (factory.getPayload() instanceof UnitPayload payload) {
                            loadFactoryGraphics(payload.unit.type());
                        }
                    }
                }
            }
        }
        visited.clear();
        Draw.sort(true);
        try {
            drawShadows(visible);
            drawPuddles(viewport);
            for (var layer : BuildingCacheLayer.all) {
                Draw.draw(layer.layer, () -> drawCached(layer, viewer));
            }
            for (var build : visible) {
                var block = build.block;
                if (block.drawDynamic && block.cacheLayer == CacheLayer.normal) {
                    // Streamed conveyors carry progress and rotation. Reconstruct cargo geometry before drawing.
                    if (build instanceof PayloadConveyorBuild conveyor) conveyor.updatePayload();
                    Draw.z(Layer.block);
                    block.drawBase(build.tile);
                    Draw.reset();
                    drawCracks(build);
                    Draw.z(Layer.block);
                    if (build.team != viewer && block.drawTeamOverlay) build.drawTeam();
                }
                Draw.reset();
            }
            for (var build : visible) {
                if (!build.block.drawDynamic) drawCracks(build);
            }
            drawTurrets(visible);
            drawStockStatus(visible, viewport, viewer);
            drawLights(visible, viewport);
        } finally {
            try {
                Draw.sort(false);
            } finally {
                visible.clear();
            }
        }
    }

    private static void applyStockOpacities() {
        var settings = Core.settings;
        if (settings == null) return;
        Renderer.laserOpacity = settings.getInt("lasersopacity", 100) / 100f;
        Renderer.unitLaserOpacity = settings.getInt("unitlaseropacity", 100) / 100f;
        Renderer.bridgeOpacity = settings.getInt("bridgeopacity", 100) / 100f;
    }

    static float stockStatusAlpha(float pixelsPerWorldUnit) {
        // Same second level of detail as the pinned upstream Lod.update().
        return Lod.disable ? 1f : Mathf.clamp((pixelsPerWorldUnit - 0.8f) / 0.2f);
    }

    private static void drawStockStatus(Seq<Building> visible, UpstreamTerrainDrawProbe.Viewport viewport, Team viewer) {
        if (Core.settings == null || !Core.settings.getBool("blockstatus", false)) return;
        float alpha = stockStatusAlpha(viewport.pixelsPerWorldUnit());
        if (alpha < 1f / 255f) return;
        float previous = Lod.alpha2;
        Lod.alpha2 = alpha;
        try {
            // The upstream BlockRenderer puts only the player's consumer buildings in this pass.
            for (var build : visible) {
                if (build.team == viewer && build.block.hasConsumers && !build.inFogTo(viewer)) {
                    build.drawStatus();
                }
            }
        } finally {
            Lod.alpha2 = previous;
            Draw.reset();
        }
    }

    private static void drawTurrets(Seq<Building> visible) {
        for (var build : visible) {
            if (!(build.block instanceof BaseTurret)) continue;
            build.wasVisible = true;
            Draw.z(Layer.turret);
            build.draw();
            Draw.reset();
        }
    }

    /**
     * Stock block shadow pass: tiles whose block displays a shadow multiply the
     * floor by blendShadowColor (white lerped 0.71 toward black). An immediate
     * black overlay with alpha 0.71 is the same composite without the
     * world-sized shadow texture.
     */
    private static void drawShadows(Seq<Building> visible) {
        float layer = Layer.block - 1f;
        for (var build : visible) {
            var block = build.block;
            if (!block.hasShadow || !block.displayShadow(build.tile)) continue;
            Draw.z(layer);
            Draw.blend(Blending.normal);
            Draw.color(0f, 0f, 0f, 0.71f);
            float size = block.size * Vars.tilesize;
            Fill.rect(build.x, build.y, size, size);
            Draw.color();
        }
        Draw.blend();
    }

    private static void drawLights(Seq<Building> visible, UpstreamTerrainDrawProbe.Viewport viewport) {
        var rules = Vars.state.rules;
        if (!Vars.enableLight || !rules.lighting || rules.ambientLight.a <= 0.0001f) return;
        boolean owned = !UpstreamBuildingLights.active();
        if (owned) {
            UpstreamBuildingLights.begin(viewport.left, viewport.bottom, viewport.width(), viewport.height());
        }
        try {
            for (var build : visible) {
                if (build.block.emitLight || build.block.drawLiquidLight) build.drawLight();
            }
        } finally {
            if (owned) UpstreamBuildingLights.end();
        }
    }

    private static void drawPuddles(UpstreamTerrainDrawProbe.Viewport viewport) {
        float left = (viewport.left - 0.5f) * Vars.tilesize;
        float bottom = (viewport.bottom - 0.5f) * Vars.tilesize;
        float right = left + viewport.width() * Vars.tilesize;
        float top = bottom + viewport.height() * Vars.tilesize;
        for (var entity : Groups.draw) {
            if (!(entity instanceof Puddle puddle) || puddle.tile == null || puddle.liquid == null) continue;
            float radius = puddle.clipSize() / 2f;
            if (puddle.x + radius < left || puddle.x - radius > right
                    || puddle.y + radius < bottom || puddle.y - radius > top) continue;
            // Stock cell liquid places some of its geometry above the host building.
            puddle.draw();
            Draw.reset();
        }
    }

    private void loadCarriedUnitGraphics(Unit unit) {
        loadFactoryGraphics(unit.type());
        while (unit instanceof Payloadc carrier && carrier.hasPayload()
                && carrier.payloads().first() instanceof UnitPayload nested) {
            unit = nested.unit;
            loadFactoryGraphics(unit.type());
        }
    }

    private void loadFactoryGraphics(UnitType type) {
        if (type == null || !factoryGraphics.add(type)) return;
        // Resolve regions in the loaded stock atlas before submitting building draws.
        type.loadIcon();
        type.load();
    }

    private static void drawCracks(Building build) {
        if (!build.damaged()) return;
        Draw.z(Layer.blockCracks);
        build.drawCracks();
        Draw.reset();
    }

    private void drawCached(BuildingCacheLayer layer, Team viewer) {
        for (var build : visible) {
            var block = build.block;
            if (block.drawCached && block.buildingCacheLayer == layer) {
                block.drawBaseCached(build.tile);
                Draw.reset();
                if (build.team != viewer && block.drawTeamOverlay) build.drawTeam();
            }
        }
        Draw.reset();
    }
}
