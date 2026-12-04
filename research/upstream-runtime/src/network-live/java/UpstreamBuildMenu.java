import arc.Core;
import arc.struct.Seq;
import java.nio.charset.StandardCharsets;
import mindustry.type.Category;
import mindustry.world.Block;

/** Touch navigation for the catalog supplied by upstream PlacementFragment. */
final class UpstreamBuildMenu {
    static final int ROWS = 6;
    static final int ROW_TOP = 44;
    static final int ROW_HEIGHT = 25;
    static final int FOOTER_TOP = 200;

    private final UpstreamPlacementCatalog source = new UpstreamPlacementCatalog();
    private Category category = Category.distribution;
    private Seq<Block> entries;
    private boolean open;
    private int page;
    private byte[] labels;
    private final int[] iconIds = new int[ROWS];

    void open(Block selected) {
        open = true;
        category = selected.category;
        entries = new Seq<>(source.getUnlockedByCategory(category));
        page = Math.max(0, entries.indexOf(selected, true)) / ROWS;
        refreshLabels();
    }

    void openPaged(Block selected, int pageSize) {
        open = true;
        category = selected.category;
        entries = new Seq<>(source.getUnlockedByCategory(category));
        int size = Math.max(1, pageSize);
        page = Math.max(0, entries.indexOf(selected, true)) / size;
        System.out.println("UPSTREAM_CATALOG_PAGE category=" + category.name()
            + " page=" + (page + 1) + " pages=" + pageCount(size) + " entries=" + entries.size);
    }

    Category category() {
        return category;
    }

    Seq<Block> entries() {
        if (entries == null) entries = new Seq<>(source.getUnlockedByCategory(category));
        return entries;
    }

    Seq<Category> availableCategories() {
        var list = new Seq<Category>();
        for (var cat : Category.all) {
            if (!source.getUnlockedByCategory(cat).isEmpty()) list.add(cat);
        }
        return list;
    }

    void setCategory(Category next, int pageSize) {
        category = next;
        entries = new Seq<>(source.getUnlockedByCategory(category));
        page = 0;
        System.out.println("UPSTREAM_CATALOG_PAGE category=" + category.name()
            + " page=1 pages=" + pageCount(pageSize) + " entries=" + entries.size);
    }

    void stepCategory(int advance, int pageSize) {
        if (advance == 0) return;
        for (int attempt = 0; attempt < Category.all.length; attempt++) {
            category = advance < 0 ? category.prev() : category.next();
            entries = new Seq<>(source.getUnlockedByCategory(category));
            if (!entries.isEmpty()) break;
        }
        page = 0;
        System.out.println("UPSTREAM_CATALOG_PAGE category=" + category.name()
            + " page=1 pages=" + pageCount(pageSize) + " entries=" + entries.size);
    }

    int page() {
        return page;
    }

    int pageCount(int pageSize) {
        int size = Math.max(1, pageSize);
        int count = entries().size;
        return Math.max(1, (count + size - 1) / size);
    }

    void setPage(int nextPage, int pageSize) {
        int total = pageCount(pageSize);
        page = Math.max(0, Math.min(total - 1, nextPage));
        System.out.println("UPSTREAM_CATALOG_PAGE category=" + category.name()
            + " page=" + (page + 1) + " pages=" + total + " entries=" + entries().size);
    }

    Block tap(int x, int y) {
        if (y < ROW_TOP) {
            if (x < 64 || x >= 256) {
                int advance = x < 64 ? -1 : 1;
                for (int attempt = 0; attempt < Category.all.length; attempt++) {
                    category = advance < 0 ? category.prev() : category.next();
                    entries = new Seq<>(source.getUnlockedByCategory(category));
                    if (!entries.isEmpty()) break;
                }
                page = 0;
                refreshLabels();
            }
        } else if (y >= FOOTER_TOP) {
            if (x < 100 && previousPage()) {
                page--;
                refreshLabels();
            } else if (x >= 220 && nextPage()) {
                page++;
                refreshLabels();
            } else if (x >= 100 && x < 220) {
                open = false;
            }
        } else if (y < ROW_TOP + ROWS * ROW_HEIGHT && x >= 8 && x < 312) {
            int slot = page * ROWS + (y - ROW_TOP) / ROW_HEIGHT;
            if (slot < entries.size) {
                open = false;
                return entries.get(slot);
            }
        }
        return null;
    }

    private void refreshLabels() {
        int pages = Math.max(1, (entries.size + ROWS - 1) / ROWS);
        var pageLabels = new StringBuilder(Core.bundle.get("database-tag." + category.name(), category.name())).append("  ")
            .append(page + 1).append('/').append(pages).append('\0');
        for (int row = 0; row < ROWS; row++) {
            int index = page * ROWS + row;
            if (index < entries.size) {
                var block = entries.get(index);
                pageLabels.append(block.localizedName == null ? block.name : block.localizedName);
                iconIds[row] = block.id;
            } else {
                iconIds[row] = -1;
            }
            pageLabels.append('\0');
        }
        labels = pageLabels.toString().getBytes(StandardCharsets.UTF_8);
        System.out.println("UPSTREAM_CATALOG_PAGE category=" + category.name()
            + " page=" + (page + 1) + " pages=" + pages + " entries=" + entries.size);
    }

    void close() { open = false; }
    boolean isOpen() { return open; }
    byte[] labels() { return labels; }
    int[] iconIds() { return iconIds; }
    boolean previousPage() { return page > 0; }
    boolean nextPage() { return (page + 1) * ROWS < entries.size; }
    int selectedRow(Block block) { return entries.indexOf(block, true) - page * ROWS; }
}
