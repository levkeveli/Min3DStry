import arc.struct.IntSeq;
import mindustry.Vars;
import mindustry.gen.Payloadc;

import java.util.ArrayList;
import java.util.List;

/** Pages the original HUD and local team's inventory. */
final class UpstreamNativeStatusTab {
    private static final int rowsPerPage = 6;
    private final UpstreamNativeWaveMenu waves = new UpstreamNativeWaveMenu();
    private final UpstreamNativeAlerts alerts = new UpstreamNativeAlerts();
    private boolean resources;
    private final IntSeq resourceCounts = new IntSeq();
    private int overviewPage;

    UpstreamNativeWaveMenu waves() {
        return waves;
    }

    UpstreamNativeAlerts alerts() {
        return alerts;
    }

    boolean panelOpen() {
        return waves.open() || alerts.open();
    }

    void input(int pressed, int touch) {
        int x = touch & 0xffff, y = touch >>> 16;
        boolean header = !resources && touch >= 0 && y >= 28 && y < 52;
        if (!resources && ((pressed & (1 << 10)) != 0 || (header && x >= 112 && x < 212))) {
            waves.show();
            return;
        }
        if (!resources && ((pressed & (1 << 11)) != 0 || (header && x >= 212 && x < 312))) {
            alerts.show();
            return;
        }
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

    void draw(UpstreamTerrainRenderProbe target, float zoom, UpstreamNativeBindings bindings) {
        if (resources) {
            var team = Vars.player.team();
            var core = team.core();
            UpstreamNativeResourceCounts.stocked(core == null ? null : core.items, resourceCounts);
            String heading = "Resources";
            if (core == null) heading += "  /  No allied core";
            else if (resourceCounts.isEmpty()) heading += "  /  Core empty";
            target.linkedResourceGrid(resourceCounts.items, resourceCounts.size / 2, heading, zoom,
                bindings.actionLabel(UpstreamNativeBindings.Context.STATUS, 0, "Overview"));
            return;
        }
        List<String> rows = overviewRows();
        int pages = Math.max(1, (rows.size() + rowsPerPage - 1) / rowsPerPage);
        overviewPage = Math.min(pages - 1, overviewPage);
        int start = overviewPage * rowsPerPage;
        target.linkedStatusTab(rows.subList(start, Math.min(start + rowsPerPage, rows.size())),
            overviewPage + 1, pages, zoom, bindings.actionLabel(UpstreamNativeBindings.Context.STATUS, 0, "Resources"));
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
