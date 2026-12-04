import arc.struct.IntSeq;
import mindustry.Vars;
import mindustry.gen.Payloadc;

import java.util.ArrayList;
import java.util.List;

/** Pages the original HUD and local team's inventory. */
final class UpstreamNativeStatusTab {
    private static final int rowsPerPage = 6;
    private boolean resources;
    private final IntSeq resourceCounts = new IntSeq();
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
        if (!resources) overviewPage = Math.max(0, overviewPage + step);
    }

    void draw(UpstreamTerrainRenderProbe target, float zoom) {
        if (resources) {
            var team = Vars.player.team();
            var core = team.core();
            boolean unlimited = Vars.state.rules.isInfiniteResources(team);
            UpstreamNativeResourceCounts.all(core == null ? null : core.items, unlimited, resourceCounts);
            String heading = core == null && !unlimited ? "Resources  /  No allied core" : "Resources";
            target.linkedResourceGrid(resourceCounts.items, resourceCounts.size / 2, heading, zoom);
            return;
        }
        List<String> rows = overviewRows();
        int pages = Math.max(1, (rows.size() + rowsPerPage - 1) / rowsPerPage);
        overviewPage = Math.min(pages - 1, overviewPage);
        int start = overviewPage * rowsPerPage;
        target.linkedStatusTab(rows.subList(start, Math.min(start + rowsPerPage, rows.size())),
            overviewPage + 1, pages, zoom);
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
}
