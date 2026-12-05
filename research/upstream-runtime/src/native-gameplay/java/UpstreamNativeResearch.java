import arc.Core;
import arc.math.Mathf;
import java.util.ArrayList;
import java.util.List;
import mindustry.Vars;
import mindustry.content.TechTree;
import mindustry.content.TechTree.TechNode;

/** Focusable Native Session view of the stock campaign tech tree. */
final class UpstreamNativeResearch {
    record Page(List<String> rows, String title, int focus, boolean previous, boolean next, boolean research) {}

    private static final int a = 1, back = 2 | (1 << 3), right = 1 << 4, left = 1 << 5;
    private static final int up = 1 << 6, down = 1 << 7, xButton = 1 << 10, yButton = 1 << 11;
    private static final int rowsPerPage = 6, rowTop = 54, rowHeight = 26;

    private TechNode preferred, root, detail;
    private UpstreamCampaignResearch research;
    private UpstreamCampaignResearchTree tree;
    private int selected, detailPage;
    private boolean changed, databaseRequested;

    boolean open() {
        return root != null;
    }

    void show(TechNode initialRoot) {
        if (initialRoot == null) return;
        preferred = initialRoot;
        selectRoot(initialRoot);
        System.out.println("UPSTREAM_NATIVE_RESEARCH open=true root=" + root.name);
    }

    void close() {
        root = preferred = detail = null;
        research = null;
        tree = null;
        databaseRequested = changed = false;
    }

    boolean takeChange() {
        boolean result = changed;
        changed = false;
        return result;
    }

    boolean takeDatabaseRequest() {
        boolean result = databaseRequested;
        databaseRequested = false;
        return result;
    }

    private void selectRoot(TechNode next) {
        root = next;
        research = new UpstreamCampaignResearch(root);
        tree = new UpstreamCampaignResearchTree(root);
        selected = detailPage = 0;
        detail = null;
    }

    private boolean availableRoot(TechNode node) {
        return node == preferred || !node.requiresUnlock || node.content.unlockedHost();
    }

    private boolean canSwitch() {
        return TechTree.roots.count(this::availableRoot) > 1;
    }

    private boolean canResearch() {
        return detail != null && (!Vars.net.active() || Vars.net.server())
            && !detail.content.unlockedHost() && research.selectable(detail);
    }

    void input(int pressed, int touch) {
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        if ((pressed & back) != 0 || (footer && x >= 56 && x < 152)) {
            if (detail != null) detail = null;
            else close();
            return;
        }

        boolean action = footer && x >= 152 && x < 264;
        int step = ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0);
        int page = ((pressed & right) != 0 || (footer && x >= 264) ? 1 : 0)
            - ((pressed & left) != 0 || (footer && x < 56) ? 1 : 0);
        if (detail != null) {
            if (step + page != 0) detailPage = Mathf.clamp(detailPage + step + page, 0, lastPage(detailRows().size()));
            if (((pressed & a) != 0 || action) && canResearch()) {
                // Re-read the stock sector inventories at confirmation, including a live hosted campaign.
                research = new UpstreamCampaignResearch(root);
                if (research.spend(detail)) {
                    var previous = tree.visible.get(selected);
                    tree.refresh();
                    int updated = tree.visible.indexOf(previous, true);
                    selected = updated >= 0 ? updated : Math.max(0, Math.min(selected, tree.visible.size - 1));
                    changed = true;
                    System.out.println("UPSTREAM_NATIVE_RESEARCH node=" + detail.content.name
                        + " unlocked=" + detail.content.unlockedHost());
                }
            }
            return;
        }
        if ((pressed & yButton) != 0 || action) {
            databaseRequested = true;
            return;
        }
        if (((pressed & xButton) != 0 || (touch >= 0 && x >= 216 && x < 312 && y >= 27 && y < 51))
                && canSwitch()) {
            int index = TechTree.roots.indexOf(root, true);
            TechNode next;
            do {
                index = (index + 1) % TechTree.roots.size;
                next = TechTree.roots.get(index);
            } while (!availableRoot(next));
            selectRoot(next);
            return;
        }

        if (tree.visible.isEmpty()) return;
        int first = selected / rowsPerPage * rowsPerPage;
        if (page != 0) {
            int nextPage = Mathf.clamp(first / rowsPerPage + page, 0, lastPage(tree.visible.size));
            if (nextPage != first / rowsPerPage) selected = nextPage * rowsPerPage;
            return;
        }
        selected = Mathf.clamp(selected + step, 0, tree.visible.size - 1);
        int offset = y - rowTop;
        int row = first + offset / rowHeight;
        boolean tapped = touch >= 0 && x >= 8 && x < 312 && offset >= 0
            && offset < rowsPerPage * rowHeight && offset % rowHeight < 24 && row < tree.visible.size;
        if (tapped) selected = row;
        if (tapped || (pressed & a) != 0) {
            detail = tree.visible.get(selected).tech;
            detailPage = 0;
            research = new UpstreamCampaignResearch(root);
            System.out.println("UPSTREAM_NATIVE_RESEARCH detail=" + detail.content.name);
        }
    }

    private static int lastPage(int size) {
        return Math.max(0, (size - 1) / rowsPerPage);
    }

    private List<String> detailRows() {
        var rows = new ArrayList<String>();
        if (detail.parent != null) {
            rows.add((detail.parent.content.unlockedHost() ? "[x] " : "[ ] ") + detail.parent.content.localizedName);
        }
        for (var objective : detail.objectives) {
            UpstreamCoreDatabaseStats.wrap(rows, (objective.complete() ? "[x] " : "[ ] ") + objective.display());
        }
        for (int i = 0; i < detail.requirements.length; i++) {
            var request = detail.requirements[i];
            rows.add(request.item.localizedName + "  " + detail.finishedRequirements[i].amount + " / "
                + request.amount + "  (+" + research.available(request.item) + ")");
        }
        if (detail.content.unlockedHost()) {
            UpstreamCoreDatabaseStats.wrap(rows, Core.bundle.format("researched", detail.content.localizedName));
        } else if (!research.selectable(detail)) rows.add(Core.bundle.get("locked", "Locked"));
        return rows;
    }

    Page page() {
        if (detail != null) {
            var rows = detailRows();
            detailPage = Mathf.clamp(detailPage, 0, lastPage(rows.size()));
            int first = detailPage * rowsPerPage;
            int end = Math.min(first + rowsPerPage, rows.size());
            String title = research.selectable(detail) ? detail.content.localizedName : "???";
            return new Page(rows.subList(first, end), title, -1, first > 0, end < rows.size(), canResearch());
        }
        if (tree.visible.isEmpty()) return new Page(List.of(), root.localizedName(), -1, false, false, false);
        int first = selected / rowsPerPage * rowsPerPage;
        int end = Math.min(first + rowsPerPage, tree.visible.size);
        var rows = new ArrayList<String>(end - first);
        for (int i = first; i < end; i++) {
            var node = tree.visible.get(i).tech;
            rows.add(research.selectable(node) ? node.content.localizedName : "???");
        }
        return new Page(rows, root.localizedName(), selected - first, first > 0, end < tree.visible.size, false);
    }

    void draw(UpstreamTerrainRenderProbe target) {
        var page = page();
        target.linkedResearch(page.rows(), page.title(), page.focus(), page.previous(), page.next(),
            detail == null, canSwitch(), page.research());
    }
}
