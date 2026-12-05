import arc.struct.IntSeq;
import mindustry.Vars;
import mindustry.gen.Unit;
import mindustry.world.modules.ItemModule;

/** Live allied-core counts for the stocked Status grid and the current stock build plan. */
final class UpstreamNativeResourceCounts {
    private UpstreamNativeResourceCounts() {}

    static void stocked(ItemModule items, IntSeq result) {
        result.clear();
        if (items == null) return;
        for (var item : Vars.content.items()) {
            int amount = items.get(item.id);
            if (amount > 0) result.add(item.id, amount);
        }
    }

    static void construction(Unit unit, ItemModule items, IntSeq result) {
        result.clear();
        if (unit == null || items == null || !unit.activelyBuilding()) return;
        var plan = unit.buildPlan();
        if (plan == null || plan.breaking || plan.block == null || plan.isDone()) return;
        for (var requirement : plan.block.requirements) {
            if (Math.round(requirement.amount * Vars.state.rules.buildCostMultiplier) <= 0) continue;
            int id = requirement.item.id;
            int amount = items.get(id);
            if (amount > 0) result.add(id, amount);
        }
    }
}
