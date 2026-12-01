import arc.Core;
import arc.struct.Seq;
import mindustry.Vars;
import mindustry.type.Category;
import mindustry.world.Block;
import port.input.Arm11HidInput;
import port.input.SelectGesture;

import java.util.Arrays;

/** Twelve visible cells per page of the stock placement catalogue. */
final class UpstreamNativeBuildTab {
    private static final int cells = 12;
    private final UpstreamPlacementCatalog catalog = new UpstreamPlacementCatalog();
    private final Seq<Block> entries = new Seq<>();
    private final int[] iconIds = new int[cells];
    private Category category = Category.distribution;
    private int focus;
    private int stick;

    Block input(SelectGesture.Sample input, int touch) {
        int buttons = input.pressed();
        if ((buttons & SelectGesture.L) != 0) changeCategory(-1);
        if ((buttons & SelectGesture.R) != 0) changeCategory(1);
        refreshEntries();
        clamp(entries.size);
        int nextStick = (byte)(Arm11HidInput.axes() >> 24);
        if (Math.abs(nextStick) >= 55 && Math.abs(stick) <= 20) {
            movePage(nextStick > 0 ? -1 : 1, entries.size);
        }
        stick = nextStick;
        int step = ((buttons >> 4) & 1) - ((buttons >> 5) & 1)
            + 4 * (((buttons >> 7) & 1) - ((buttons >> 6) & 1));
        if (step != 0) {
            focus += step;
            clamp(entries.size);
        }
        if ((buttons & 1) != 0) return entries.isEmpty() ? null : choose(entries.get(focus));
        if (touch < 0) return null;
        int x = touch & 0xffff, y = touch >>> 16;
        if (y >= 24 && y < 54 && (x < 48 || x >= 272)) {
            changeCategory(x < 48 ? -1 : 1);
        } else if (y >= 216 && (x < 80 || x >= 240)) {
            movePage(x < 80 ? -1 : 1, entries.size);
        } else if (x >= 8 && x < 312 && y >= 56 && y < 164) {
            int index = (focus / cells) * cells + (y - 56) / 36 * 4 + (x - 8) / 76;
            if (index < entries.size) {
                focus = index;
                return choose(entries.get(index));
            }
        }
        return null;
    }

    void draw(UpstreamTerrainRenderProbe target, float zoom) {
        refreshEntries();
        clamp(entries.size);
        int page = focus / cells;
        int start = page * cells;
        int pages = Math.max(1, (entries.size + cells - 1) / cells);
        Arrays.fill(iconIds, -1);
        for (int i = 0; i < cells && start + i < entries.size; i++) iconIds[i] = entries.get(start + i).id;
        var block = entries.isEmpty() ? null : entries.get(focus);
        String categoryName = Core.bundle.get("database-tag." + category.name(), category.name())
            + "  " + (page + 1) + "/" + pages;
        String name = block == null ? "No available recipes" : block.localizedName;
        var costs = new StringBuilder();
        String unavailable = unavailable(block);
        if (unavailable != null) {
            costs.append(unavailable);
        } else if (block != null) {
            var core = Vars.player.team().core();
            for (var requirement : block.requirements) {
                if (!costs.isEmpty()) costs.append("  ");
                int amount = Math.round(requirement.amount * Vars.state.rules.buildCostMultiplier);
                costs.append(requirement.item.localizedName).append(' ').append(amount);
                if (!Vars.state.rules.isInfiniteResources(Vars.player.team())
                    && (core == null || core.items.get(requirement.item) < amount)) {
                    costs.append(" short");
                }
            }
        }
        target.linkedBuildTab(iconIds, block == null ? -1 : focus % cells, categoryName, name, costs.toString(),
            page + 1, pages, zoom);
    }

    private void refreshEntries() {
        entries.clear();
        entries.addAll(catalog.getUnlockedByCategory(category));
        for (var block : Vars.content.blocks()) {
            if (block.category == category && block.isVisible() && !catalog.unlocked(block)) entries.add(block);
        }
    }

    private Block choose(Block block) {
        return unavailable(block) == null ? block : null;
    }

    private String unavailable(Block block) {
        if (block == null) return null;
        if (!block.unlockedNowHost()) return "Research required";
        if (!block.environmentBuildable() || !block.supportsEnv(Vars.state.rules.env)) {
            return "Unavailable in this environment";
        }
        if (!block.placeablePlayer || !block.isPlaceable()) return "Placement unavailable under current rules";
        return null;
    }

    private void changeCategory(int step) {
        category = step < 0 ? category.prev() : category.next();
        focus = 0;
    }

    private void movePage(int direction, int count) {
        int maxPage = Math.max(0, count - 1) / cells;
        focus = Math.max(0, Math.min(focus / cells + direction, maxPage)) * cells;
    }

    private void clamp(int count) {
        focus = Math.max(0, Math.min(focus, count - 1));
    }
}
