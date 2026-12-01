import arc.math.Mathf;
import arc.struct.Seq;
import mindustry.Vars;
import mindustry.core.World;
import mindustry.entities.units.BuildPlan;

/** The pinned InputHandler rotatePlans and flipPlans transforms at a relative origin of zero. */
final class UpstreamSchematicTransforms {
    static void rotate(Seq<BuildPlan> plans, int direction) {
        for (var plan : plans) {
            float off = plan.block.size % 2 == 0 ? -0.5f : 0f;
            plan.pointConfig(p -> {
                float x = p.x + off, y = p.y + off;
                p.set(Mathf.floor((direction > 0 ? -y : y) - off), Mathf.floor((direction > 0 ? x : -x) - off));
            });
            float offset = plan.block.offset;
            float x = plan.x * Vars.tilesize + offset, y = plan.y * Vars.tilesize + offset;
            plan.x = World.toTile((direction > 0 ? -y : y) - offset);
            plan.y = World.toTile((direction > 0 ? x : -x) - offset);
            plan.rotation = plan.block.planRotation(Math.floorMod(plan.rotation + direction, 4));
        }
    }

    static void mirror(Seq<BuildPlan> plans, boolean horizontal) {
        for (var plan : plans) {
            float offset = plan.block.offset;
            float value = -((horizontal ? plan.x : plan.y) * Vars.tilesize + offset);
            int reflected = (int)((value - offset) / Vars.tilesize);
            if (horizontal) plan.x = reflected;
            else plan.y = reflected;
            plan.pointConfig(point -> {
                int evenOffset = plan.block.size % 2 == 0 ? 1 : 0;
                if (horizontal) point.x = -(point.x - evenOffset);
                else point.y = -(point.y - evenOffset);
            });
            plan.block.flipRotation(plan, horizontal);
        }
    }

    private UpstreamSchematicTransforms() {}
}
