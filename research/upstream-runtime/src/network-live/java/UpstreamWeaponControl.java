import arc.math.geom.Vec2;
import mindustry.Vars;
import mindustry.gen.BlockUnitc;
import mindustry.gen.Mechc;
import mindustry.gen.Unit;
import port.input.PilotCommand;

/** Translates a handheld heading and trigger to upstream player and unit input state. */
final class UpstreamWeaponControl {
    private final Vec2 heading = new Vec2();
    private final Vec2 pilotDirection = new Vec2();
    private Unit currentUnit;
    private boolean aimed;

    void update(Unit unit, Vec2 direction, boolean aiming, boolean trigger) {
        Vars.player.boosting = false;
        updateHeading(unit, direction, aiming, trigger);
    }

    private void updateHeading(Unit unit, Vec2 direction, boolean aiming, boolean trigger) {
        beginUnit(unit);
        if (aiming) {
            heading.set(direction).nor();
            aimed = true;
        }
        if (!aimed) heading.trns(unit.rotation(), 1f);
        float distance = UpstreamPlayerControl.aimDistance(unit);
        aimAt(unit, unit.x() + heading.x * distance, unit.y() + heading.y * distance, trigger);
    }

    void updatePilot(Unit unit, PilotCommand command) {
        Vars.player.boosting = command.boost() && unit.type().canBoost;
        var target = command.target();
        if (target == null) {
            pilotDirection.set(command.directionX(), command.directionY());
            updateHeading(unit, pilotDirection, !pilotDirection.isZero(), command.fire());
        } else {
            beginUnit(unit);
            heading.set(target.x() - unit.x(), target.y() - unit.y());
            if (!heading.isZero()) {
                heading.nor();
                aimed = true;
            }
            aimAt(unit, target.x(), target.y(), command.fire());
        }
    }

    private void beginUnit(Unit unit) {
        if (currentUnit != unit) {
            currentUnit = unit;
            aimed = false;
        }
    }

    private void aimAt(Unit unit, float x, float y, boolean trigger) {
        unit.aim(x, y, true);
        var player = Vars.player;
        // PlayerComp.afterSync restores the local pointer from these fields.
        player.mouseX = unit.aimX();
        player.mouseY = unit.aimY();
        player.shooting = trigger && (unit.type().hasWeapons() || unit instanceof BlockUnitc)
            && !unit.activelyBuilding() && !unit.mining() && !(unit instanceof Mechc && unit.isFlying());
        unit.controlWeapons(true, player.shooting);
    }
}
