import arc.struct.Seq;
import mindustry.Vars;
import mindustry.entities.units.BuildPlan;
import mindustry.gen.Unit;
import port.input.SelectGesture;

import java.util.ArrayList;

/** Tracks pending stock plan identities and routes explicit queue actions. */
final class UpstreamNativePlanQueue {
    private static final int rows = 6;
    private static final int left = 1 << 5, right = 1 << 4, up = 1 << 6, down = 1 << 7;
    private static final int a = 1, b = 2, stylus = 1 << 20;
    private final Seq<BuildPlan> last = new Seq<>();
    private final BuildPlan[] visible = new BuildPlan[rows];
    private Unit lastOwner;
    private Unit displayedOwner;
    private BuildPlan selected;
    private int page, rowFocus, actionFocus = -1;
    private boolean opened, confirmingAll, confirmFocused;
    private String notice = "";

    boolean open() {
        return opened;
    }

    void show() {
        opened = true;
        confirmingAll = confirmFocused = false;
        notice = "";
    }

    void reset() {
        opened = false;
        confirmingAll = confirmFocused = false;
        displayedOwner = lastOwner = null;
        selected = null;
        page = rowFocus = 0;
        actionFocus = -1;
        last.clear();
    }

    void remember(Unit unit, Seq<BuildPlan> plans) {
        if (plans.isEmpty()) return;
        lastOwner = unit;
        last.clear();
        last.addAll(plans);
    }

    int cancelLast(Unit unit) {
        if (unit == null || unit != lastOwner) return 0;
        int removed = 0;
        for (var plan : last) if (unit.plans().remove(plan, true)) removed++;
        last.clear();
        return removed;
    }

    static boolean toggleBuilder(Unit unit) {
        if (unit == null || !unit.canBuild()) return false;
        unit.updateBuilding(!unit.updateBuilding());
        return true;
    }

    private void updateOwner(Unit unit) {
        if (displayedOwner == unit) return;
        displayedOwner = unit;
        selected = null;
        page = rowFocus = 0;
        actionFocus = -1;
        confirmFocused = confirmingAll = false;
    }

    void input(int pressed, int touch) {
        // A coordinate can still be available on held frames. Only contact start can activate an action.
        if ((pressed & stylus) == 0) touch = -1;
        var unit = Vars.player.unit();
        updateOwner(unit);
        int x = touch & 0xffff, y = touch >>> 16;
        if (confirmingAll) {
            if ((pressed & (left | right)) != 0) confirmFocused = (pressed & right) != 0;
            boolean tapped = touch >= 0 && y >= 110 && y < 150;
            if ((pressed & b) != 0 || (tapped && x < 160)) confirmingAll = false;
            else if ((pressed & a) != 0 || tapped) {
                if ((confirmFocused || tapped) && unit != null) {
                    int count = unit.plans().size;
                    unit.clearBuilding();
                    selected = null;
                    page = rowFocus = 0;
                    if (lastOwner == unit) {
                        last.clear();
                        lastOwner = null;
                    }
                    notice = "Cancelled " + count + " pending plans";
                    System.out.println("UPSTREAM_NATIVE_QUEUE cancelled=all count=" + count);
                }
                confirmingAll = false;
            }
            return;
        }
        if ((pressed & b) != 0) {
            opened = false;
            return;
        }
        if (touch >= 0 && y >= 54 && y < 198) {
            int slot = (y - 54) / 24;
            if (visible[slot] != null && unit != null && unit.plans().indexOf(visible[slot], true) >= 0) {
                selected = visible[slot];
                rowFocus = slot;
                actionFocus = -1;
            }
            return;
        }
        if (touch >= 0 && y >= 216 && x < 320) {
            activate(unit, x / 64);
            return;
        }
        int count = unit == null ? 0 : unit.plans().size;
        if ((pressed & SelectGesture.L) != 0) page = Math.max(0, page - 1);
        if ((pressed & SelectGesture.R) != 0) page = Math.min(Math.max(0, count - 1) / rows, page + 1);
        int step = ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0);
        if (step != 0 && count > 0) {
            int index = Math.max(0, Math.min(page * rows + rowFocus + step, count - 1));
            page = index / rows;
            rowFocus = index % rows;
            selected = unit.plans().get(index);
            actionFocus = -1;
        }
        if ((pressed & (left | right)) != 0) {
            actionFocus = Math.max(0, Math.min(4, actionFocus + ((pressed & right) != 0 ? 1 : -1)));
        }
        if ((pressed & a) != 0) {
            if (actionFocus >= 0) activate(unit, actionFocus);
            else if (unit != null && page * rows + rowFocus < count) selected = unit.plans().get(page * rows + rowFocus);
        }
    }

    private void activate(Unit unit, int action) {
        if (action == 4) {
            opened = false;
            return;
        }
        if (unit == null || !unit.canBuild()) return;
        switch (action) {
            case 0 -> {
                toggleBuilder(unit);
                System.out.println("UPSTREAM_NATIVE_QUEUE paused=" + !unit.updateBuilding());
            }
            case 1 -> {
                boolean removed = selected != null && unit.plans().remove(selected, true);
                notice = removed ? "Cancelled 1 pending plan" : "Select a pending plan";
                selected = null;
                System.out.println("UPSTREAM_NATIVE_QUEUE cancelled=selected count=" + (removed ? 1 : 0));
            }
            case 2 -> {
                int count = cancelLast(unit);
                notice = "Cancelled " + count + " remaining plans in the last stroke";
                System.out.println("UPSTREAM_NATIVE_QUEUE cancelled=last count=" + count);
            }
            case 3 -> {
                confirmingAll = !unit.plans().isEmpty();
                confirmFocused = false;
            }
            default -> {}
        }
    }

    void draw(UpstreamTerrainRenderProbe target) {
        var unit = Vars.player.unit();
        updateOwner(unit);
        int size = unit == null ? 0 : unit.plans().size;
        page = Math.min(page, Math.max(0, size - 1) / rows);
        var labels = new ArrayList<String>(rows);
        int highlighted = -1;
        for (int i = 0; i < rows; i++) {
            int index = page * rows + i;
            visible[i] = index < size ? unit.plans().get(index) : null;
            var plan = visible[i];
            if (plan == null) continue;
            if (plan == selected || (selected == null && rowFocus == i && actionFocus == -1)) highlighted = i;
            String action = plan.breaking ? "Remove" : plan.block.localizedName;
            labels.add(action + "  " + plan.x + ", " + plan.y);
        }
        boolean builder = unit != null && unit.canBuild();
        boolean paused = builder && !unit.updateBuilding();
        String title = builder ? (paused ? "Builder paused" : "Builder running") : "No builder in control";
        target.linkedPlanQueue(labels, title + "  /  " + size + " pending", notice, highlighted, actionFocus,
            paused, builder, confirmingAll, confirmFocused);
    }

}
