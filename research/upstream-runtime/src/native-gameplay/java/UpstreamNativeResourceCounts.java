import arc.struct.IntSeq;
import mindustry.Vars;
import mindustry.gen.Unit;
import mindustry.world.modules.ItemModule;

/** Live allied-core counts for the stocked Status grid and the current stock build plan. */
final class UpstreamNativeResourceCounts {
    static final int noCore = -1, infinite = -2;

    private UpstreamNativeResourceCounts() {}

    static void stocked(ItemModule items, IntSeq result) {
        result.clear();
        if (items == null) return;
        for (var item : Vars.content.items()) {
            int amount = items.get(item.id);
            if (amount > 0) result.add(item.id, amount);
        }
    }

    static void construction(Unit unit, ItemModule items, boolean unlimited, IntSeq result) {
        result.clear();
        if (unit == null || !unit.activelyBuilding()) return;
        var plan = unit.buildPlan();
        if (plan == null || plan.breaking || plan.block == null || plan.isDone()) return;
        for (var requirement : plan.block.requirements) {
            if (Math.round(requirement.amount * Vars.state.rules.buildCostMultiplier) <= 0) continue;
            int id = requirement.item.id;
            result.add(id, count(items, unlimited, id));
        }
    }

    private static int count(ItemModule items, boolean unlimited, int id) {
        return unlimited ? infinite : items == null ? noCore : items.get(id);
    }
}
