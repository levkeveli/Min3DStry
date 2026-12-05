import arc.math.Angles;
import arc.math.geom.Point2;
import arc.math.geom.Rect;
import arc.struct.IntSet;
import arc.struct.Seq;
import mindustry.Vars;
import mindustry.entities.units.BuildPlan;
import mindustry.game.Team;
import mindustry.input.Placement;
import mindustry.world.Block;
import mindustry.world.Build;
import mindustry.world.Tile;
import mindustry.world.blocks.distribution.ChainedBuilding;
import port.input.WorldDraftGesture.Endpoints;

/** Uses the same path builders as the v160.8 InputHandler. */
final class UpstreamNativeDraftPlanner {
    enum Tool { INSPECT, SINGLE, LINE, DIAGONAL, AREA, REMOVE, REBUILD, PILOT }

    private static final int maxLength = 100; // Pinned InputHandler removal limit.

    static Seq<BuildPlan> plans(Tool tool, Block block, int rotation, Endpoints points) {
        var plans = new Seq<BuildPlan>();
        if (points == null) return plans;
        int x1 = points.startX(), y1 = points.startY(), x2 = points.endX(), y2 = points.endY();
        if (tool == Tool.REBUILD) {
            rebuildPlans(plans, x1, y1, x2, y2);
            return plans;
        }
        if (tool == Tool.REMOVE) {
            var area = Placement.normalizeArea(x1, y1, x2, y2, 0, false, maxLength);
            var used = new IntSet();
            for (int y = area.y; y <= area.y2; y++) {
                for (int x = area.x; x <= area.x2; x++) {
                    Tile tile = Vars.world.tileBuilding(x, y);
                    if (tile != null && tile.build != null && used.add(tile.pos())) {
                        plans.add(new BuildPlan(tile.x, tile.y));
                    }
                }
            }
            return plans;
        }
        if (block == null || tool == Tool.INSPECT || tool == Tool.PILOT) return plans;
        if (tool == Tool.SINGLE) {
            plans.add(new BuildPlan(x2, y2, rotation, block, block.nextConfig()));
            return plans;
        }

        boolean diagonal = (tool == Tool.DIAGONAL) != block.swapDiagonalPlacement && block.allowDiagonal;
        var start = Vars.world.build(x1, y1);
        var end = Vars.world.build(x2, y2);
        var path = diagonal ? start instanceof ChainedBuilding && end instanceof ChainedBuilding
            && block.canReplace(start.block) && block.canReplace(end.block)
                ? Placement.upgradeLine(block, x1, y1, x2, y2)
                : Placement.pathfindLine(block, block.conveyorPlacement, x1, y1, x2, y2)
            : tool == Tool.AREA || block.allowRectanglePlacement
                ? Placement.normalizeRectangle(x1, y1, x2, y2, block.size)
                : Placement.normalizeLine(x1, y1, x2, y2);
        int endRotation = -1;
        if (path.size > 1 && end instanceof ChainedBuilding) {
            var previous = path.get(path.size - 2);
            if (!(Vars.world.build(previous.x, previous.y) instanceof ChainedBuilding)) endRotation = end.rotation;
        }
        int direction = x1 == x2 && y1 == y2 ? rotation : ((int)((Angles.angle(x1, y1, x2, y2) + 45f) / 90f)) % 4;
        block.changePlacementPath(path, rotation, diagonal);
        var previousBounds = new Rect(-1, -1, 0, 0);
        var bounds = new Rect();
        for (int i = 0; i < path.size; i++) {
            var point = path.get(i);
            bounds.setSize(block.size * Vars.tilesize)
                .setCenter(point.x * Vars.tilesize + block.offset, point.y * Vars.tilesize + block.offset);
            if (bounds.overlaps(previousBounds)) continue;
            int nextRotation = -1;
            if (i < path.size - 1) {
                var next = path.get(i + 1);
                nextRotation = Tile.relativeTo(point.x, point.y, next.x, next.y);
            } else if (endRotation != -1) {
                nextRotation = endRotation;
            } else if (block.conveyorPlacement && i > 0) {
                var previous = path.get(i - 1);
                nextRotation = Tile.relativeTo(previous.x, previous.y, point.x, point.y);
            }
            if (nextRotation >= 0) direction = nextRotation;
            plans.add(new BuildPlan(point.x, point.y, direction, block, block.nextConfig()));
            previousBounds.set(bounds);
        }
        return plans;
    }

    private static void rebuildPlans(Seq<BuildPlan> plans, int x1, int y1, int x2, int y2) {
        var player = Vars.player;
        if (player == null) return;
        var team = player.team();
        var area = Placement.normalizeArea(x1, y1, x2, y2, 0, false, 0);
        var selected = new Rect(area.x * Vars.tilesize, area.y * Vars.tilesize,
            (area.x2 - area.x) * Vars.tilesize, (area.y2 - area.y) * Vars.tilesize);
        var bounds = new Rect();
        for (var plan : team.data().plans) {
            // Stock destruction creates an unmarked ghost. Deleting it marks it removed.
            if (!plan.removed && plan.block.bounds(plan.x, plan.y, bounds).overlaps(selected)) {
                plans.add(new BuildPlan(plan.x, plan.y, plan.rotation, plan.block, plan.config));
            }
        }
        if (player.dead() || Vars.state.rules.editor || !Vars.state.rules.derelictRepair || team == Team.derelict) return;

        var repairCenters = new IntSet();
        var repairs = new Seq<BuildPlan>();
        for (int x = area.x; x <= area.x2; x++) {
            for (int y = area.y; y <= area.y2; y++) {
                var tile = Vars.world.tileBuilding(x, y);
                if (tile == null || tile.build == null || tile.build.team != Team.derelict
                    || repairCenters.contains(tile.pos())) continue;
                var building = tile.build;
                if (tile.block().unlockedNowHost() && Build.validPlace(tile.block(), team,
                    tile.x, tile.y, building.rotation)) {
                    repairCenters.add(tile.pos());
                    repairs.add(new BuildPlan(tile.x, tile.y, building.rotation, tile.block(), building.config()));
                }
            }
        }
        if (!repairs.isEmpty()) {
            // Stock InputHandler adds repairs last, replacing any queued ghost at the same tile.
            plans.removeAll(plan -> repairCenters.contains(Point2.pack(plan.x, plan.y)));
            plans.addAll(repairs);
        }
    }

    private UpstreamNativeDraftPlanner() {}
}
