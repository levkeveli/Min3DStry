import arc.Core;
import mindustry.Vars;
import mindustry.ai.BlockIndexer;
import mindustry.content.Blocks;
import mindustry.game.Team;
import port.input.WorldDraftGesture.Endpoints;

public final class UpstreamNativeDraftReference {
    public static void main(String[] args) throws Exception {
        UpstreamWorldLoadProbe.load(args, () -> Vars.indexer = new BlockIndexer());
        var line = UpstreamNativeDraftPlanner.plans(UpstreamNativeDraftPlanner.Tool.LINE,
            Blocks.conveyor, 1, new Endpoints(84, 25, 87, 25));
        require(line.size == 4, "line count");
        for (int i = 0; i < 4; i++) {
            var plan = line.get(i);
            require(plan.x == 84 + i && plan.y == 25 && plan.rotation == 0, "eastbound conveyor");
        }
        Core.settings.put("conveyorpathfinding", true);
        var diagonal = UpstreamNativeDraftPlanner.plans(UpstreamNativeDraftPlanner.Tool.DIAGONAL,
            Blocks.conveyor, 0, new Endpoints(84, 25, 87, 27));
        require(diagonal.size > 1 && diagonal.first().x == 84 && diagonal.first().y == 25,
            "original diagonal route start");
        require(diagonal.peek().x == 87 && diagonal.peek().y == 27, "original diagonal route end");

        var area = UpstreamNativeDraftPlanner.plans(UpstreamNativeDraftPlanner.Tool.AREA,
            Blocks.copperWall, 0, new Endpoints(85, 23, 87, 24));
        require(area.size == 6, "stock area count");
        for (var plan : area) {
            require(plan.x >= 85 && plan.x <= 87 && plan.y >= 23 && plan.y <= 24, "stock area bounds");
        }
        Vars.world.tile(86, 25).setBlock(Blocks.copperWallLarge, Team.sharded);
        var removal = UpstreamNativeDraftPlanner.plans(UpstreamNativeDraftPlanner.Tool.REMOVE,
            null, 0, new Endpoints(87, 26, 86, 25));
        require(removal.size == 1 && removal.first().breaking && removal.first().x == 86 && removal.first().y == 25,
            "one removal for the four cells of a multiblock");
        System.out.println("UPSTREAM_NATIVE_DRAFT_PLANNER straight=4 diagonal=stock area=6 removal=one-multiblock");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
