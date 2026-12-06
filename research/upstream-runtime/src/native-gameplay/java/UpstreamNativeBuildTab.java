import arc.Core;
import arc.Settings;
import arc.struct.Seq;
import mindustry.Vars;
import mindustry.type.Category;
import mindustry.world.Block;
import port.input.SelectGesture;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

/** Twelve visible cells per page of the stock placement catalogue. */
final class UpstreamNativeBuildTab {
    private static final int cells = 12, detailPageSize = 4;
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7, xButton = 1 << 10;
    private static final int stylus = 1 << 20;
    private static final int[] slots = {0, 38, 88, 163, 234, 284, 320};
    private static final String favouritesKey = "native-build-favourites";
    private final UpstreamPlacementCatalog catalog = new UpstreamPlacementCatalog();
    private final Seq<Block> entries = new Seq<>();
    private final int[] iconIds = new int[cells];
    private final LinkedHashSet<String> favourites = new LinkedHashSet<>();
    private Settings loaded;
    private Category category = Category.distribution;
    private int focus, blocksFocus, favouritesFocus, stick;
    private int categoryFocus = -1, footerFocus = -1;
    private boolean favouriteShelf, schematicRequest;
    private Block details;
    private List<String> stats = List.of();
    private int detailFocus, detailPage;

    boolean detailsOpen() { return details != null; }

    void closeDetails() {
        details = null;
        stats = List.of();
    }

    boolean takeSchematicRequest() {
        boolean requested = schematicRequest;
        schematicRequest = false;
        return requested;
    }

    Block input(SelectGesture.Sample input, int touch, int nextStick) {
        int buttons = input.pressed();
        if ((buttons & stylus) == 0) touch = -1;
        if (detailsOpen()) return detailInput(buttons, touch);
        if ((buttons & SelectGesture.L) != 0) changeCategory(-1);
        if ((buttons & SelectGesture.R) != 0) changeCategory(1);
        refreshEntries();
        clamp();
        if (Math.abs(nextStick) >= 55 && Math.abs(stick) <= 20) movePage(nextStick > 0 ? -1 : 1);
        stick = nextStick;
        if ((buttons & xButton) != 0) {
            showDetails();
            return null;
        }
        if ((buttons & b) != 0) {
            categoryFocus = footerFocus = -1;
            if (favouriteShelf) showShelf(false);
            return null;
        }
        navigate(buttons);
        if ((buttons & a) != 0) {
            if (footerFocus >= 0) footer(footerFocus);
            else if (categoryFocus >= 0) changeCategory(categoryFocus == 0 ? -1 : 1);
            else return choose(current());
            return null;
        }
        if (touch < 0) return null;
        int x = touch & 0xffff, y = touch >>> 16;
        if (y >= 26 && y < 52 && !favouriteShelf && x >= 8 && x < 312 && (x < 48 || x >= 272)) {
            changeCategory(x < 48 ? -1 : 1);
        } else if (y >= 216 && x < 320) {
            for (int i = 0; i + 1 < slots.length; i++) {
                if (x >= slots[i] && x < slots[i + 1]) {
                    categoryFocus = -1;
                    footerFocus = i;
                    footer(i);
                    break;
                }
            }
        } else if (x >= 8 && x < 312 && y >= 56 && y < 164) {
            int column = (x - 8) / 76, row = (y - 56) / 36;
            if ((x - 8) % 76 >= 73 || (y - 56) % 36 >= 33) return null;
            int index = focus / cells * cells + row * 4 + column;
            if (index < entries.size) {
                boolean alreadyFocused = categoryFocus < 0 && footerFocus < 0 && focus == index;
                categoryFocus = footerFocus = -1;
                focus = index;
                if (alreadyFocused) return choose(current());
            }
        }
        return null;
    }

    private void navigate(int pressed) {
        int dx = ((pressed & right) != 0 ? 1 : 0) - ((pressed & left) != 0 ? 1 : 0);
        if (categoryFocus >= 0) {
            categoryFocus = Math.max(0, Math.min(categoryFocus + dx, 1));
            if ((pressed & down) != 0) categoryFocus = -1;
            return;
        }
        if (footerFocus >= 0) {
            footerFocus = Math.floorMod(footerFocus + dx, slots.length - 1);
            if ((pressed & up) != 0) footerFocus = -1;
            return;
        }
        int start = focus / cells * cells, local = focus - start;
        int last = Math.min(cells, entries.size - start) - 1;
        if ((pressed & up) != 0 && local < 4 && !favouriteShelf) {
            categoryFocus = local % 4 < 2 ? 0 : 1;
        } else if ((pressed & down) != 0 && (last < 0 || local / 4 >= last / 4)) {
            footerFocus = 1;
        } else {
            focus += dx + ((pressed & down) != 0 ? 4 : 0) - ((pressed & up) != 0 ? 4 : 0);
            clamp();
        }
    }

    private void footer(int action) {
        switch (action) {
            case 0 -> movePage(-1);
            case 1 -> showShelf(false);
            case 2 -> schematicRequest = true;
            case 3 -> showShelf(true);
            case 4 -> showDetails();
            case 5 -> movePage(1);
        }
    }

    private Block current() {
        return entries.isEmpty() ? null : entries.get(focus);
    }

    private void showShelf(boolean favouritesOnly) {
        if (favouriteShelf == favouritesOnly) return;
        if (favouriteShelf) favouritesFocus = focus;
        else blocksFocus = focus;
        favouriteShelf = favouritesOnly;
        focus = favouriteShelf ? favouritesFocus : blocksFocus;
        refreshEntries();
        clamp();
    }

    private void readFavourites() {
        if (loaded == Core.settings) return;
        loaded = Core.settings;
        favourites.clear();
        if (loaded == null) return;
        for (String name : loaded.getString(favouritesKey, "").split(",")) {
            if (!name.isEmpty()) favourites.add(name);
        }
    }

    private void toggleFavourite(Block block) {
        readFavourites();
        if (!favourites.remove(block.name)) favourites.add(block.name);
        if (loaded != null) {
            loaded.put(favouritesKey, String.join(",", favourites));
            loaded.forceSave();
        }
        System.out.println("UPSTREAM_NATIVE_BUILD_FAVOURITE block=" + block.name + " saved=" + favourites.contains(block.name));
    }

    private void showDetails() {
        details = current();
        if (details == null) return;
        detailFocus = detailPage = 0;
        stats = UpstreamCoreDatabaseStats.describe(details);
        System.out.println("UPSTREAM_NATIVE_BUILD_DETAIL block=" + details.name);
    }

    private Block detailInput(int pressed, int touch) {
        int tx = touch & 0xffff, ty = touch >>> 16;
        boolean footer = touch >= 0 && ty >= 216;
        if ((pressed & b) != 0 || footer && tx >= 80 && tx < 240) {
            closeDetails();
            return null;
        }
        int step = ((pressed & right) != 0 || footer && tx >= 240 ? 1 : 0)
            - ((pressed & left) != 0 || footer && tx < 80 ? 1 : 0);
        if (step != 0) detailPage = Math.max(0, Math.min(detailPage + step, detailPageCount() - 1));
        if ((pressed & up) != 0) detailFocus = 0;
        if ((pressed & down) != 0 && unavailable(details) == null) detailFocus = 1;
        if (touch >= 0 && tx >= 8 && tx < 312 && ty >= 54 && ty < 104 && (ty - 54) % 26 < 24) {
            detailFocus = (ty - 54) / 26;
        } else if ((pressed & a) == 0) {
            return null;
        }
        if (detailFocus == 0) toggleFavourite(details);
        else {
            Block chosen = choose(details);
            if (chosen != null) closeDetails();
            return chosen;
        }
        return null;
    }

    private int detailPageCount() {
        int count = stats.size() + Math.max(1, details.requirements.length);
        return (count + detailPageSize - 1) / detailPageSize;
    }

    void drawDetails(UpstreamTerrainRenderProbe target) {
        var rows = new ArrayList<String>();
        rows.add(favourites.contains(details.name) ? "Remove favourite" : "Add favourite");
        String reason = unavailable(details);
        rows.add(reason == null ? "Place preview" : reason);
        var data = new ArrayList<>(costRows(details));
        data.addAll(stats);
        int start = detailPage * detailPageSize;
        rows.addAll(data.subList(start, Math.min(start + detailPageSize, data.size())));
        target.linkedSession(rows, details.localizedName, "", detailFocus, detailPage > 0,
            detailPage + 1 < detailPageCount(), "", false, reason == null ? 3 : 1);
    }

    void draw(UpstreamTerrainRenderProbe target, float zoom) {
        refreshEntries();
        clamp();
        int page = focus / cells;
        int start = page * cells;
        int pages = Math.max(1, (entries.size + cells - 1) / cells);
        Arrays.fill(iconIds, -1);
        for (int i = 0; i < cells && start + i < entries.size; i++) iconIds[i] = entries.get(start + i).id;
        var block = current();
        String categoryName = (favouriteShelf ? "Favourites" : Core.bundle.get("database-tag." + category.name(), category.name()))
            + "  " + (page + 1) + "/" + pages;
        String name = block == null ? favouriteShelf ? "No favourites yet" : "No available recipes" : block.localizedName;
        String reason = unavailable(block);
        target.linkedBuildTab(iconIds, categoryFocus < 0 && footerFocus < 0 && block != null ? focus % cells : -1,
            categoryName, name, reason == null ? requirements(block) : reason, page + 1, pages, zoom,
            categoryFocus, footerFocus, favouriteShelf);
    }

    private static String requirements(Block block) {
        return block == null ? "" : String.join("  ", costRows(block));
    }

    private static List<String> costRows(Block block) {
        if (block.requirements.length == 0) return List.of("No item requirements");
        var costs = new ArrayList<String>(block.requirements.length);
        var core = Vars.player.team().core();
        boolean infinite = Vars.state.rules.isInfiniteResources(Vars.player.team());
        for (var requirement : block.requirements) {
            int amount = Math.round(requirement.amount * Vars.state.rules.buildCostMultiplier);
            boolean shortfall = !infinite && (core == null || core.items.get(requirement.item) < amount);
            costs.add(requirement.item.localizedName + " " + amount + (shortfall ? " short" : ""));
        }
        return costs;
    }

    private void refreshEntries() {
        readFavourites();
        entries.clear();
        if (!favouriteShelf) entries.addAll(catalog.getUnlockedByCategory(category));
        for (var block : Vars.content.blocks()) {
            if (favouriteShelf ? favourites.contains(block.name) && block.isVisible()
                : block.category == category && block.isVisible() && !catalog.unlocked(block)) entries.add(block);
        }
    }

    private static Block choose(Block block) {
        return block != null && unavailable(block) == null ? block : null;
    }

    private static String unavailable(Block block) {
        if (block == null) return null;
        if (!block.unlockedNowHost()) return "Research required";
        if (!block.environmentBuildable() || !block.supportsEnv(Vars.state.rules.env)) {
            return "Unavailable in this environment";
        }
        if (!block.placeablePlayer || !block.isPlaceable()) return "Placement unavailable under current rules";
        return null;
    }

    private void changeCategory(int step) {
        showShelf(false);
        category = step < 0 ? category.prev() : category.next();
        focus = 0;
    }

    private void movePage(int direction) {
        int maxPage = Math.max(0, entries.size - 1) / cells;
        focus = Math.max(0, Math.min(focus / cells + direction, maxPage)) * cells;
    }

    private void clamp() {
        focus = Math.max(0, Math.min(focus, entries.size - 1));
    }
}
