import arc.Core;
import mindustry.Vars;
import mindustry.ai.BlockIndexer;
import mindustry.content.Blocks;
import mindustry.content.Items;
import mindustry.content.UnitTypes;
import mindustry.entities.units.BuildPlan;
import mindustry.game.Team;
import mindustry.game.Teams.BlockPlan;
import mindustry.gen.Player;
import port.input.WorldDraftGesture.Endpoints;
import port.input.LinkedWorldCamera.WorldPoint;
import port.input.LinkedWorldCamera;
import port.input.PilotCommand;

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
        verifyQueue();
        verifySessionMenu();
        verifyPilot();
        verifyResourceCounts();
        verifyCameraMenu();
    }

    private static void verifyQueue() {
        var unit = UnitTypes.gamma.create(Team.sharded);
        Vars.player = Player.create();
        Vars.player.team(Team.sharded);
        Vars.player.unit(unit);
        var queue = new UpstreamNativePlanQueue();
        var plans = new arc.struct.Seq<BuildPlan>();
        var earlier = new BuildPlan(79, 31, 2, Blocks.conveyor);
        var completed = new BuildPlan(80, 31, 2, Blocks.conveyor);
        var pending = new BuildPlan(81, 31, 2, Blocks.conveyor);

        require(UpstreamNativePlanQueue.toggleBuilder(unit) && !unit.updateBuilding(), "Pause the builder");
        unit.addBuild(earlier);
        unit.addBuild(completed);
        unit.addBuild(pending);
        plans.add(completed, pending);
        queue.remember(unit, plans);
        require(unit.plans().size == 3 && !unit.updateBuilding()
            && !UpstreamLiveNetworkProbe.builderActive(unit), "Pending plans do not resume a paused builder");
        var pausedSnapshot = UpstreamLiveNetworkProbe.playerSnapshot(unit, 6,
            UpstreamLiveNetworkProbe.builderActive(unit));
        require(!pausedSnapshot.building && pausedSnapshot.plans == unit.plans() && pausedSnapshot.plans.size == 3,
            "Paused stock snapshot transmits pending plans without activating the server builder");
        var payload = new java.io.ByteArrayOutputStream();
        pausedSnapshot.write(new arc.util.io.Writes(new java.io.DataOutputStream(payload)));
        byte[] bytes = payload.toByteArray();
        var received = new mindustry.gen.ClientSnapshotCallPacket();
        received.read(new arc.util.io.Reads(new java.io.DataInputStream(new java.io.ByteArrayInputStream(bytes))),
            bytes.length);
        received.handled();
        require(!received.building && received.plans != null && received.plans.size == 3
                && received.plans.first().x == earlier.x && received.plans.first().y == earlier.y,
            "The stock wire serializer retains the paused queue and false building flag");
        unit.plans().remove(completed, true);
        Vars.world.tile(completed.x, completed.y).setBlock(Blocks.conveyor, Team.sharded);
        require(queue.cancelLast(unit) == 1 && unit.plans().first() == earlier && unit.plans().size == 1
                && Vars.world.tile(completed.x, completed.y).block() == Blocks.conveyor,
            "Cancel only pending identities in the last stroke and preserve completed work");
        require(UpstreamNativePlanQueue.toggleBuilder(unit) && UpstreamLiveNetworkProbe.builderActive(unit),
            "Resuming a builder sends the remaining plans");
        var snapshot = UpstreamLiveNetworkProbe.playerSnapshot(unit, 7, UpstreamLiveNetworkProbe.builderActive(unit));
        require(snapshot.building && snapshot.plans == unit.plans(), "Resume uses the stock snapshot queue");
        queue.show();
        queue.input(1, -1);
        queue.input(1 << 20, touch(100, 222));
        require(unit.plans().isEmpty(), "Cancel the selected pending plan by identity");
        unit.addBuild(earlier);
        unit.addBuild(pending);
        queue.input(1 << 20, touch(31, 222));
        queue.input(0, touch(31, 222));
        queue.input(0, touch(31, 222));
        require(!unit.updateBuilding(), "Holding Pause does not toggle the builder again");
        queue.input(1 << 20, touch(31, 222));
        require(unit.updateBuilding(), "A new stylus press can resume the builder");
        queue.input(1 << 20, touch(221, 222));
        queue.input(1, -1);
        require(unit.plans().size == 2, "Default confirmation keeps pending plans");
        queue.input(1 << 20, touch(221, 222));
        queue.input(1 << 20, touch(220, 121));
        require(unit.plans().isEmpty() && Vars.world.tile(completed.x, completed.y).block() == Blocks.conveyor,
            "Cancel all only clears pending builder work");

        unit.set(84 * Vars.tilesize, 30 * Vars.tilesize);
        unit.add();
        var sorter = Vars.world.tile(84, 32);
        sorter.setFloor(Blocks.stone.asFloor());
        sorter.setBlock(Blocks.sorter, Team.sharded, 2);
        sorter.build.configureAny(Items.lead);
        sorter.build.killed();
        var ghosts = Team.sharded.data().plans;
        require(sorter.block() == Blocks.air && !ghosts.isEmpty() && ghosts.first().block == Blocks.sorter && !ghosts.first().removed,
            "The stock building-destruction event creates an active ghost");
        var deleted = new BlockPlan(84, 33, (short)2, Blocks.conveyor, null);
        deleted.removed = true;
        ghosts.add(deleted);

        var derelict = Vars.world.tile(86, 33);
        derelict.setFloor(Blocks.stone.asFloor());
        derelict.setBlock(Blocks.conveyor, Team.derelict, 2);
        var rebuild = UpstreamNativeDraftPlanner.plans(UpstreamNativeDraftPlanner.Tool.REBUILD,
            null, 3, new Endpoints(83, 30, 86, 33));
        require(rebuild.size == 2 && rebuild.first().block == Blocks.sorter
            && rebuild.first().rotation == Blocks.sorter.planRotation(2) && rebuild.first().config == Items.lead
            && rebuild.peek().x == derelict.x && rebuild.peek().y == derelict.y
            && rebuild.peek().block == Blocks.conveyor && rebuild.peek().rotation == 2,
            "Axis-aligned rebuild includes actual ghosts and stock derelict repair, excluding deleted ghosts: " + rebuild);

        Vars.state.rules.derelictRepair = false;
        require(UpstreamNativeDraftPlanner.plans(UpstreamNativeDraftPlanner.Tool.REBUILD,
            null, 1, new Endpoints(86, 33, 83, 30)).size == 1, "The stock rules can disable derelict repairs");
        System.out.println("UPSTREAM_NATIVE_PLAN_QUEUE pause=ok identities=ok completed=preserved "
            + "snapshot=ok rebuild=stock-destruction,derelict removed-ghost=excluded");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static int touch(int x, int y) {
        return x | (y << 16);
    }

    private static void verifySessionMenu() {
        var menu = new UpstreamNativeSessionMenu();
        menu.show(false, false, false, false);
        menu.input(0, touch(120, 90));
        require(menu.open() && menu.takeAction() == UpstreamNativeSessionMenu.Action.SAVE, "Save stays in the session");
        menu.input(2, -1);
        require(!menu.open() && menu.takeAction() == UpstreamNativeSessionMenu.Action.RESUME, "Back resumes");
        menu.show(true, false, false, false);
        menu.input(1 << 6, -1);
        menu.input(1, -1);
        menu.input(1, -1);
        require(menu.open() && menu.takeAction() == null, "Default confirmation keeps the connection");
        menu.input(1, -1);
        menu.input(1 << 4, -1);
        menu.input(1, -1);
        require(!menu.open() && menu.takeAction() == UpstreamNativeSessionMenu.Action.DISCONNECT, "Confirm disconnect");
        menu.show(true, false, false, false);
        menu.input(0, touch(120, 90));
        require(menu.takeAction() == UpstreamNativeSessionMenu.Action.CHAT, "Live Chat opens the stock composer");
        System.out.println("UPSTREAM_NATIVE_SESSION_MENU save=ok resume=ok disconnect=confirmed chat=ok");
    }
    private static void verifyPilot() {
        var unit = UnitTypes.nova.create(Team.sharded);
        unit.set(648f, 208f);
        Vars.player.unit(unit);
        var weapons = new UpstreamWeaponControl();
        weapons.updatePilot(unit, new PilotCommand(0, 0, new WorldPoint(768f, 276f), true, true));
        require(Vars.player.shooting && Vars.player.boosting && unit.aimX() == 768f && unit.aimY() == 276f,
            "Stock weapons aim at the drawn world point and publish boost");
        var snapshot = UpstreamLiveNetworkProbe.playerSnapshot(unit, 8, false);
        require(snapshot.boosting && snapshot.shooting && snapshot.pointerX == unit.aimX(),
            "The stock multiplayer snapshot sends fire, aim and boost");
        weapons.updatePilot(unit, PilotCommand.IDLE);
        require(!Vars.player.shooting && !Vars.player.boosting, "Releasing stops fire and boost");
        weapons.updatePilot(unit, new PilotCommand(0, 1, null, false, false));
        require(unit.aimX() == unit.x() && unit.aimY() > unit.y(), "C-stick direction sets an independent aim");
        weapons.updatePilot(unit, new PilotCommand(0, 1, null, false, true));
        require(Vars.player.boosting, "Directional aim preserves stock Pilot boost");
        weapons.update(unit, new arc.math.geom.Vec2(), false, false);
        require(!Vars.player.boosting, "Returning to the legacy weapon route releases Pilot boost");
        var dagger = UnitTypes.dagger.create(Team.sharded);
        weapons.updatePilot(dagger, new PilotCommand(0, 0, null, false, true));
        require(!Vars.player.boosting, "A unit without stock boost cannot boost");
        System.out.println("UPSTREAM_NATIVE_PILOT aim=stock stick=independent release=ok boost=stock snapshot=ok");
    }

    private static void verifyResourceCounts() {
        var items = new mindustry.world.modules.ItemModule();
        items.set(Items.copper, 1207);
        items.set(Items.lead, 802);
        items.set(Items.graphite, 95);
        var counts = new arc.struct.IntSeq();
        UpstreamNativeResourceCounts.stocked(items, counts);
        require(counts.size == 6 && resourceCount(counts, Items.copper.id) == 1207
            && resourceCount(counts, Items.lead.id) == 802 && resourceCount(counts, Items.graphite.id) == 95,
            "Status shows only stocked items with exact counts");
        items.set(Items.graphite, 0);
        UpstreamNativeResourceCounts.stocked(items, counts);
        require(counts.size == 4 && resourceCount(counts, Items.graphite.id) == Integer.MIN_VALUE,
            "A depleted item disappears without leaving an empty slot");
        UpstreamNativeResourceCounts.stocked(null, counts);
        require(counts.isEmpty(), "A missing core yields no item entries");
        UpstreamNativeResourceCounts.stocked(new mindustry.world.modules.ItemModule(), counts);
        require(counts.isEmpty(), "An empty core yields no item entries");
        items.set(Items.graphite, 95);

        var unit = UnitTypes.gamma.create(Team.sharded);
        var tile = Vars.world.tile(90, 29);
        var oldBlock = tile.block();
        unit.set(tile.worldx(), tile.worldy());
        var block = Vars.content.blocks().find(candidate -> candidate.requirements.length == 3
            && java.util.Arrays.stream(candidate.requirements).allMatch(req ->
                req.item == Items.copper || req.item == Items.lead || req.item == Items.graphite));
        require(block != null, "The stock catalogue has a copper, lead and graphite recipe");
        var plan = new BuildPlan(tile.x, tile.y, 0, block);
        unit.updateBuilding(true);
        UpstreamNativeResourceCounts.construction(unit, items, counts);
        require(counts.isEmpty(), "A preview off the queue never shows the top HUD");
        unit.plans().add(plan);
        UpstreamNativeResourceCounts.construction(unit, items, counts);
        require(counts.size == 6 && resourceCount(counts, Items.graphite.id) == 95
            && resourceCount(counts, Items.lead.id) == 802 && resourceCount(counts, Items.copper.id) == 1207,
            "Only the three required materials and live totals appear during construction");
        items.remove(Items.copper, 11);
        UpstreamNativeResourceCounts.construction(unit, items, counts);
        require(resourceCount(counts, Items.copper.id) == 1196, "Changing stock inventory updates the amount");
        items.set(Items.graphite, 0);
        UpstreamNativeResourceCounts.construction(unit, items, counts);
        require(counts.size == 4 && resourceCount(counts, Items.graphite.id) == Integer.MIN_VALUE,
            "A depleted construction material disappears without leaving an empty slot");
        UpstreamNativeResourceCounts.construction(unit, new mindustry.world.modules.ItemModule(), counts);
        require(counts.isEmpty(), "With no stocked recipe materials the active HUD is hidden");
        UpstreamNativeResourceCounts.construction(unit, null, counts);
        require(counts.isEmpty(), "With no allied core the active HUD is hidden");
        unit.updateBuilding(false);
        UpstreamNativeResourceCounts.construction(unit, items, counts);
        require(counts.isEmpty(), "Paused builder hides the active HUD");
        unit.updateBuilding(true);
        tile.setBlock(block, Team.sharded);
        try {
            UpstreamNativeResourceCounts.construction(unit, items, counts);
            require(counts.isEmpty(), "Completing a tile hides the HUD before the stock queue is cleaned up");
        } finally {
            tile.setBlock(oldBlock);
        }
        unit.plans().clear();
        UpstreamNativeResourceCounts.construction(unit, items, counts);
        require(counts.isEmpty(), "Cancellation also clears the HUD");
        System.out.println("UPSTREAM_NATIVE_RESOURCE_COUNTS items=" + Vars.content.items().size
            + " grid=positive-only construction=positive-only required=3 finished=hidden canceled=hidden");
    }

    private static int resourceCount(arc.struct.IntSeq data, int item) {
        for (int i = 0; i < data.size; i += 2) {
            if (data.get(i) == item) return data.get(i + 1);
        }
        return Integer.MIN_VALUE;
    }

    private static void verifyCameraMenu() {
        var menu = new UpstreamNativeCameraMenu();
        menu.show();
        require(menu.input(1, -1) == UpstreamNativeCameraMenu.Action.FACTOR, "Zoom readout has button focus");
        require(menu.input((1 << 7) | 1, -1) == UpstreamNativeCameraMenu.Action.ZOOM_OUT,
            "D-pad and A select zoom out");
        require(menu.input(0, touch(1, 143)) == null && menu.input(0, touch(150, 156)) == null,
            "Touch outside the camera buttons does not activate a control");
        require(menu.input(0, touch(150, 143)) == UpstreamNativeCameraMenu.Action.RESET,
            "Touch selects Reset 1x");
        var camera = new LinkedWorldCamera(Vars.tilesize);
        camera.restoreZoom(0.25f);
        require(UpstreamNativeCameraMenu.centreOnCore(camera), "Centre on the stock allied core");
        var core = Vars.player.team().core();
        var view = camera.snapshot();
        require(!camera.following() && camera.zoom() == 0.25f && view.bottomX(core.x) == 160f
            && view.bottomY(core.y) == 120f, "Recentring preserves magnification and enters Free");
        menu.input(2, -1);
        require(!menu.open(), "Back closes Camera");
        System.out.println("UPSTREAM_NATIVE_CAMERA_MENU focus=ok reset=ok core=stock zoom=preserved back=ok");
    }
}
