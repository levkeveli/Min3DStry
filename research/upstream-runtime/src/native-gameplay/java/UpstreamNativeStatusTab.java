import mindustry.Vars;
import mindustry.gen.Payloadc;

import java.util.ArrayList;
import java.util.List;

/** Pages the original HUD and local team's inventory. */
final class UpstreamNativeStatusTab {
    private static final int rowsPerPage = 6;
    private boolean resources;
    private int page;
    private int overviewPage;

    void input(int pressed, int touch) {
        int x = touch & 0xffff, y = touch >>> 16;
        if ((pressed & 1) != 0 || (touch >= 0 && y >= 216 && x >= 80 && x < 188)) {
            resources = !resources;
            System.out.println("UPSTREAM_NATIVE_STATUS resources=" + resources);
            return;
        }
        if ((pressed & 2) != 0 && resources) {
            resources = false;
            return;
        }
        int step = ((pressed & ((1 << 4) | (1 << 7))) != 0 ? 1 : 0)
            - ((pressed & ((1 << 5) | (1 << 6))) != 0 ? 1 : 0);
        if (touch >= 0 && y >= 216) {
            if (x < 80) step = -1;
            else if (x >= 240) step = 1;
        }
        if (resources) page = Math.max(0, page + step);
        else overviewPage = Math.max(0, overviewPage + step);
    }

    void draw(UpstreamTerrainRenderProbe target, float zoom) {
        List<String> rows = resources ? resourceRows() : overviewRows();
        int pages = Math.max(1, (rows.size() + rowsPerPage - 1) / rowsPerPage);
        page = resources ? Math.min(pages - 1, page) : page;
        overviewPage = resources ? overviewPage : Math.min(pages - 1, overviewPage);
        int shown = resources ? page : overviewPage;
        int start = shown * rowsPerPage;
        target.linkedStatusTab(rows.subList(start, Math.min(start + rowsPerPage, rows.size())), resources,
            shown + 1, pages, zoom);
    }

    private List<String> overviewRows() {
        var rows = new ArrayList<String>();
        for (var objective : UpstreamObjectiveHud.collect(Vars.state.rules)) {
            for (String line : objective.text().split("\n")) rows.add(line);
        }
        for (var status : UpstreamStatusHud.collect()) rows.add(status.text());
        var unit = Vars.player.unit();
        if (unit != null && unit.stack().amount > 0) {
            rows.add("Carried  " + unit.stack().item.localizedName + "  " + unit.stack().amount);
        } else {
            rows.add("Carried  empty");
        }
        if (unit instanceof Payloadc payload && payload.hasPayload()) {
            rows.add("Payload  " + payload.payloads().size);
        } else {
            rows.add("Payload  empty");
        }
        return rows;
    }

    private List<String> resourceRows() {
        var rows = new ArrayList<String>();
        var core = Vars.player.team().core();
        if (core == null) {
            rows.add("No allied core");
        } else {
            for (var item : Vars.content.items()) {
                rows.add(item.localizedName + "  " + core.items.get(item));
            }
        }
        return rows;
    }
}
