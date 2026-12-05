import arc.Core;
import java.util.ArrayList;
import java.util.List;
import mindustry.content.Planets;
import mindustry.ctype.UnlockableContent;

/** Session-owned view of the stock catalogue and its stock content details. */
final class UpstreamNativeDatabase {
    private record Row(String label, UpstreamCoreDatabase.Entry entry) {}
    record Page(List<String> labels, String heading, int focus, boolean previous, boolean next, int enabled) {}

    private static final int a = 1, b = 2, start = 1 << 3, right = 1 << 4, left = 1 << 5;
    private static final int up = 1 << 6, down = 1 << 7, r = 1 << 8, l = 1 << 9, xButton = 1 << 10;
    private static final int rowsPerPage = 6, rowTop = 54, rowHeight = 26;
    private final UpstreamCoreDatabase database = new UpstreamCoreDatabase();
    private final UpstreamNativeTextEntry.Editor editor;
    private List<UnlockableContent> tabs = List.of();
    private List<Row> rows = List.of();
    private UnlockableContent selectedContent;
    private List<String> details = List.of();
    private String query = "";
    private int tab, focus, detailPage;
    private boolean open;

    UpstreamNativeDatabase(UpstreamNativeTextEntry.Editor editor) {
        this.editor = editor;
    }

    void show() {
        tabs = database.tabs();
        tab = tabs.indexOf(database.initialTab(tabs));
        selectedContent = null;
        query = "";
        open = true;
        refresh();
        System.out.println("UPSTREAM_NATIVE_DATABASE open=true tab=" + tabs.get(tab).name);
    }

    void close() {
        if (open) System.out.println("UPSTREAM_NATIVE_DATABASE open=false");
        open = false;
        selectedContent = null;
        rows = List.of();
        details = List.of();
    }

    boolean open() {
        return open;
    }

    void input(int pressed, int touch) {
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        if ((pressed & (b | start)) != 0 || (footer && x >= 80 && x < 240)) {
            if (selectedContent != null) {
                selectedContent = null;
                details = List.of();
            } else {
                close();
            }
            return;
        }

        int pageStep = ((pressed & right) != 0 || (footer && x >= 240) ? 1 : 0)
            - ((pressed & left) != 0 || (footer && x < 80) ? 1 : 0);
        int rowStep = ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0);
        if (selectedContent != null) {
            detailPage = Math.max(0, Math.min(lastPage(details.size()), detailPage + pageStep + rowStep));
            return;
        }

        boolean heading = touch >= 0 && y >= 27 && y < 51 && x >= 8 && x < 312;
        if ((pressed & xButton) != 0 || (heading && x >= 240)) {
            editor.request(Core.bundle.get("players.search"), query, 64, false, answer -> {
                query = answer;
                refresh();
                System.out.println("UPSTREAM_NATIVE_DATABASE search results=" + rows.stream().filter(row -> row.entry() != null).count());
            });
            return;
        }
        int tabStep = ((pressed & r) != 0 || (heading && x >= 200 && x < 240) ? 1 : 0)
            - ((pressed & l) != 0 || (heading && x < 48) ? 1 : 0);
        if (tabStep != 0) {
            tab = Math.floorMod(tab + tabStep, tabs.size());
            refresh();
            System.out.println("UPSTREAM_NATIVE_DATABASE tab=" + tabs.get(tab).name);
            return;
        }

        if (rows.isEmpty()) return;
        int page = focus / rowsPerPage;
        if (pageStep != 0) {
            int nextPage = Math.max(0, Math.min(lastPage(rows.size()), page + pageStep));
            if (nextPage != page) focus = firstEntry(nextPage * rowsPerPage);
            return;
        }
        if (rowStep != 0) {
            for (int next = focus + rowStep; next >= 0 && next < rows.size(); next += rowStep) {
                if (rows.get(next).entry() != null) {
                    focus = next;
                    break;
                }
            }
        }
        if (touch >= 0 && x >= 8 && x < 312 && y >= rowTop) {
            int relative = y - rowTop;
            int row = page * rowsPerPage + relative / rowHeight;
            if (relative < rowsPerPage * rowHeight && relative % rowHeight < 24
                    && row < rows.size() && rows.get(row).entry() != null) {
                focus = row;
                openDetails();
            }
            return;
        }
        if ((pressed & a) != 0) openDetails();
    }

    private int firstEntry(int first) {
        int end = Math.min(rows.size(), first + rowsPerPage);
        for (int i = first; i < end; i++) {
            if (rows.get(i).entry() != null) return i;
        }
        return first;
    }

    private static int lastPage(int count) {
        return Math.max(0, (count - 1) / rowsPerPage);
    }

    private void openDetails() {
        var entry = rows.get(focus).entry();
        if (entry == null || !entry.unlocked()) return;
        selectedContent = entry.content();
        details = UpstreamCoreDatabaseStats.describe(selectedContent);
        detailPage = 0;
        System.out.println("UPSTREAM_NATIVE_DATABASE detail=" + selectedContent.name + " rows=" + details.size());
    }

    private void refresh() {
        var result = new ArrayList<Row>();
        for (var group : database.groups(tabs.get(tab), query)) {
            String category = Core.bundle.get("database-category." + group.category(), group.category());
            String label = group.tag().equals("default") ? category
                : category + " / " + Core.bundle.get("database-tag." + group.tag(), group.tag());
            result.add(new Row(label, null));
            for (var entry : group.entries()) {
                String name = entry.unlocked() ? entry.content().localizedName : Core.bundle.get("unlock.incampaign");
                result.add(new Row(name, entry));
            }
        }
        rows = result;
        focus = firstEntry(0);
    }

    Page page() {
        if (selectedContent != null) {
            int first = detailPage * rowsPerPage;
            return new Page(details.subList(first, Math.min(first + rowsPerPage, details.size())),
                selectedContent.localizedName, -1, detailPage > 0, detailPage < lastPage(details.size()), -1);
        }
        var planet = tabs.get(tab);
        String title = planet == Planets.sun ? Core.bundle.get("all") : planet.localizedName;
        if (!query.isEmpty()) title += " / " + query;
        if (rows.isEmpty()) return new Page(List.of(Core.bundle.get("none.found")), title, -1, false, false, 0);
        int first = focus / rowsPerPage * rowsPerPage;
        var labels = new ArrayList<String>(rowsPerPage);
        int enabled = 0;
        for (int i = first; i < Math.min(first + rowsPerPage, rows.size()); i++) {
            var row = rows.get(i);
            labels.add(row.label());
            if (row.entry() != null && row.entry().unlocked()) enabled |= 1 << (i - first);
        }
        return new Page(labels, title, focus - first, first > 0, first + rowsPerPage < rows.size(), enabled);
    }

    void draw(UpstreamTerrainRenderProbe target) {
        Page page = page();
        target.linkedDatabase(page.labels(), page.heading(), page.focus(), page.previous(), page.next(),
            page.enabled(), selectedContent == null);
    }
}
