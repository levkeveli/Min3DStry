import arc.math.geom.Rect;
import mindustry.Vars;
import mindustry.gen.BlockUnitc;
import mindustry.gen.Building;
import mindustry.gen.Call;
import mindustry.gen.Groups;
import mindustry.gen.Unit;
import mindustry.logic.Ranged;
import mindustry.world.blocks.ControlBlock;
import mindustry.world.blocks.storage.CoreBlock;

/** Maps grid targets to the pinned InputHandler possession and release actions. */
final class UpstreamPlayerControl {
    private final Rect hitbox = new Rect();

    boolean take(int tileX, int tileY) {
        var player = Vars.player;
        var tile = Vars.world.tile(tileX, tileY);
        if (tile == null || player.dead() || Vars.state.isPaused() || !Vars.state.rules.possessionAllowed) return false;
        var building = tile.build;
        var selected = targetAt(tile.worldx(), tile.worldy(), building);
        if (selected != null) return take(selected);
        if (building == null || building.team != player.team()) return false;
        if (building.canControlSelect(player.unit())) {
            Call.buildingControlSelect(player, building);
            System.out.println("UPSTREAM_CONTROL_SELECT_BUILDING block=" + building.block.name
                + " x=" + tileX + " y=" + tileY);
            return true;
        }
        return false;
    }

    Unit targetAt(float x, float y, Building building) {
        var player = Vars.player;
        if (player == null || player.dead() || Vars.state.isPaused() || !Vars.state.rules.possessionAllowed) return null;
        Unit closest = null;
        float distance = 40f * 40f;
        for (Unit unit : Groups.unit) {
            if (unit.team() != player.team() || !unit.isValid() || !unit.isAI() || !unit.playerControllable()) continue;
            float next = unit.dst2(x, y);
            if (next < distance) {
                closest = unit;
                distance = next;
            }
        }
        if (closest != null) {
            closest.hitbox(hitbox);
            if (hitbox.grow(6f).contains(x, y)) return closest;
        }
        if (building instanceof ControlBlock control && building.team == player.team() && control.canControl()) {
            Unit unit = control.unit();
            if (unit != player.unit() && unit.isAI() && unit.playerControllable()) return unit;
        }
        return null;
    }

    static boolean take(Unit unit) {
        Call.unitControl(Vars.player, unit);
        System.out.println("UPSTREAM_CONTROL_TAKE target=" + name(unit) + " x=" + unit.x() + " y=" + unit.y());
        return true;
    }

    void release() {
        if (Vars.player.dead() || Vars.state.isPaused()) return;
        Call.unitClear(Vars.player);
        System.out.println("UPSTREAM_CONTROL_RELEASE");
    }

    static boolean canLeavePossession() {
        var player = Vars.player;
        return player != null && !player.dead() && !player.unit().spawnedByCore
            && !Vars.state.isPaused() && Vars.state.rules.possessionAllowed;
    }

    static boolean leavePossession() {
        if (!canLeavePossession()) return false;
        // Clear the player's controller through the stock control call. Normal spawn timing still applies.
        Call.unitControl(Vars.player, null);
        System.out.println("UPSTREAM_NATIVE_POSSESSION_RELEASE");
        return true;
    }

    static boolean canRespawn() {
        var player = Vars.player;
        if (player == null) return false;
        if (!player.dead() && !player.unit().spawnedByCore && player.unit().dockedType != null
            && player.unit().dockedType.coreUnitDock) return true;
        var core = player.bestCore();
        return core != null && core.isValid() && ((CoreBlock)core.block).allowSpawn
            && ((CoreBlock)core.block).unitType.supportsEnv(Vars.state.rules.env);
    }

    static void respawn() {
        if (!canRespawn()) return;
        Call.unitClear(Vars.player);
        System.out.println("UPSTREAM_NATIVE_RESPAWN_REQUEST");
    }

    static String localizedName(Unit unit) {
        return unit instanceof BlockUnitc block ? block.tile().block.localizedName : unit.type().localizedName;
    }

    static float aimDistance(Unit unit) {
        if (unit instanceof BlockUnitc block && block.tile() instanceof Ranged turret) return turret.range();
        return Math.max(unit.type().range, unit.type().aimDst);
    }

    static String name(Unit unit) {
        return unit instanceof BlockUnitc block ? block.tile().block.name : unit.type().name;
    }
}
