import arc.Core;
import arc.struct.IntSeq;
import arc.util.Strings;
import mindustry.Vars;
import mindustry.gen.Payloadc;

import java.util.ArrayList;
import java.util.List;

/** Stock mission, unit, inventory and alert information on the lower screen. */
final class UpstreamNativeStatusTab {
    enum Link {
        MAP("Map"),
        RESEARCH("Research"),
        CAMPAIGN("Planet map"),
        DATABASE("Core Database"),
        PLAYERS("Players");

        final String label;

        Link(String label) {
            this.label = label;
        }
    }

    private enum Entry {
        WAVES, MISSION, HEALTH, RESOURCES, CARRIED, PAYLOAD, ALERTS
    }

    private static final Entry[] entries = Entry.values();
    private static final Link[] links = Link.values();
    private static final int rowsPerPage = 6, rowTop = 54, rowHeight = 26;
    private static final int a = 1, b = 2, start = 1 << 3, right = 1 << 4, left = 1 << 5;
    private static final int up = 1 << 6, down = 1 << 7, x = 1 << 10, y = 1 << 11;
    private final UpstreamNativeWaveMenu waves = new UpstreamNativeWaveMenu();
    private final UpstreamNativeAlerts alerts = new UpstreamNativeAlerts();
    private final IntSeq resourceCounts = new IntSeq();
    private int focus, moreFocus, detailPage;
    private Entry details;
    private boolean resources, more;

    UpstreamNativeWaveMenu waves() {
        return waves;
    }

    UpstreamNativeAlerts alerts() {
        return alerts;
    }

    boolean panelOpen() {
        return waves.open() || alerts.open() || details != null || more;
    }

    boolean submenuOpen() {
        return more || details != null;
    }

    void showMore() {
        more = true;
        System.out.println("UPSTREAM_NATIVE_STATUS_TOOLS open=true");
    }

    void resetPanels() {
        waves.close();
        alerts.close();
        more = false;
        details = null;
    }

    Link input(int pressed, int touch, boolean multiplayer) {
        int tx = touch & 0xffff, ty = touch >>> 16;
        boolean footer = touch >= 0 && ty >= 216;
        boolean back = (pressed & (b | start)) != 0 || footer && tx >= 80 && tx < (resources ? 188 : 240);
        if (more) {
            if (back) {
                more = false;
                return null;
            }
            moreFocus = Math.floorMod(moreFocus + vertical(pressed), links.length);
            int row = hitRow(touch);
            if (row >= 0 && row < links.length) moreFocus = row;
            if ((pressed & a) != 0 || row >= 0 && row < links.length) {
                Link link = links[moreFocus];
                if (unavailable(link, multiplayer) == null) {
                    more = false;
                    System.out.println("UPSTREAM_NATIVE_STATUS_LINK action=" + link.name());
                    return link;
                }
            }
            return null;
        }
        int pageStep = ((pressed & right) != 0 || footer && tx >= 240 ? 1 : 0)
            - ((pressed & left) != 0 || footer && tx < 80 ? 1 : 0);
        if (details != null) {
            if (back) details = null;
            else detailPage = clampPage(detailPage + pageStep, detailRows(details).size());
            return null;
        }
        if (resources) {
            if (back || (pressed & a) != 0) {
                resources = false;
                System.out.println("UPSTREAM_NATIVE_STATUS resources=false");
            }
            return null;
        }
        boolean header = touch >= 0 && ty >= 28 && ty < 52;
        if ((pressed & y) != 0 || header && tx >= 212 && tx < 312) {
            showMore();
            return null;
        }
        if (footer && tx >= 80 && tx < 188) {
            showResources();
            return null;
        }
        if (pageStep != 0) focus = clampPage(focus / rowsPerPage + pageStep, entries.length) * rowsPerPage;
        focus = Math.floorMod(focus + vertical(pressed), entries.length);
        int row = hitRow(touch);
        int tapped = focus / rowsPerPage * rowsPerPage + row;
        if (row >= 0 && tapped < entries.length) {
            focus = tapped;
            activate(entries[focus]);
        } else if ((pressed & (a | x)) != 0 || header && tx >= 112 && tx < 212) {
            activate(entries[focus]);
        }
        return null;
    }

    private void activate(Entry entry) {
        switch (entry) {
            case WAVES -> waves.show();
            case ALERTS -> alerts.show();
            case RESOURCES -> showResources();
            default -> {
                details = entry;
                detailPage = 0;
            }
        }
    }

    private void showResources() {
        resources = true;
        System.out.println("UPSTREAM_NATIVE_STATUS resources=true");
    }

    private static int vertical(int pressed) {
        return ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0);
    }

    private static int hitRow(int touch) {
        int tx = touch & 0xffff, ty = touch >>> 16;
        int row = (ty - rowTop) / rowHeight;
        return touch >= 0 && tx >= 8 && tx < 312 && ty >= rowTop
            && row < rowsPerPage && ty < rowTop + row * rowHeight + 24 ? row : -1;
    }

    private static int clampPage(int page, int count) {
        return Math.max(0, Math.min((Math.max(1, count) - 1) / rowsPerPage, page));
    }

    static String unavailable(Link link, boolean multiplayer) {
        return switch (link) {
            case MAP, DATABASE -> null;
            case CAMPAIGN -> !multiplayer && Vars.state.isCampaign() ? null : "Campaign host only";
            case RESEARCH -> !multiplayer && Vars.state.isCampaign() && Vars.state.rules.sector.planet.techTree != null
                ? null : "No campaign research here";
            case PLAYERS -> multiplayer ? null : "Multiplayer only";
        };
    }

    void drawSubmenu(UpstreamTerrainRenderProbe target, boolean multiplayer) {
        if (more) {
            var labels = new ArrayList<String>(links.length);
            int enabled = 0;
            for (int i = 0; i < links.length; i++) {
                Link link = links[i];
                String reason = unavailable(link, multiplayer);
                labels.add(reason == null ? link.label : link.label + " / " + reason);
                if (reason == null) enabled |= 1 << i;
            }
            target.linkedSession(labels, "Status tools", "", moreFocus, false, false, "", false, enabled);
        } else if (details != null) {
            var rows = detailRows(details);
            detailPage = clampPage(detailPage, rows.size());
            int first = detailPage * rowsPerPage;
            target.linkedSession(rows.subList(first, Math.min(first + rowsPerPage, rows.size())),
                title(details), "", -1, detailPage > 0, first + rowsPerPage < rows.size(), "", false);
        }
    }

    void draw(UpstreamTerrainRenderProbe target, float zoom, UpstreamNativeBindings bindings) {
        if (resources) {
            var core = Vars.player == null ? null : Vars.player.team().core();
            UpstreamNativeResourceCounts.stocked(core == null ? null : core.items, resourceCounts);
            String heading = "Resources";
            if (core == null) heading += "  /  No allied core";
            else if (resourceCounts.isEmpty()) heading += "  /  Core empty";
            target.linkedResourceGrid(resourceCounts.items, resourceCounts.size / 2, heading, zoom,
                bindings.actionLabel(UpstreamNativeBindings.Context.STATUS, 0, "Overview"));
            return;
        }
        int page = focus / rowsPerPage;
        int first = page * rowsPerPage;
        var rows = new ArrayList<String>(rowsPerPage);
        for (int i = first; i < Math.min(first + rowsPerPage, entries.length); i++) {
            Entry entry = entries[i];
            rows.add(switch (entry) {
                case WAVES -> UpstreamNativeWaveMenu.waveRows().get(0);
                case MISSION, HEALTH, CARRIED, PAYLOAD -> title(entry) + " / " + detailRows(entry).get(0);
                default -> title(entry);
            });
        }
        target.linkedStatusTab(rows, page + 1, (entries.length + rowsPerPage - 1) / rowsPerPage,
            focus - first, zoom, bindings.buttonLabel(UpstreamNativeBindings.Context.STATUS, 2, "Details"),
            bindings.buttonLabel(UpstreamNativeBindings.Context.STATUS, 3, "More"));
    }

    private static String title(Entry entry) {
        return switch (entry) {
            case WAVES -> "Waves";
            case MISSION -> "Mission";
            case HEALTH -> "Player";
            case RESOURCES -> "Resources";
            case CARRIED -> "Carried";
            case PAYLOAD -> "Payload";
            case ALERTS -> "Alerts";
        };
    }

    private static List<String> detailRows(Entry entry) {
        var unit = Vars.player == null ? null : Vars.player.unit();
        return switch (entry) {
            case MISSION -> {
                var rows = new ArrayList<String>();
                for (var objective : UpstreamObjectiveHud.collect(Vars.state.rules)) {
                    rows.addAll(List.of(objective.text().split("\n")));
                }
                if (Vars.state.map != null) rows.add(Strings.stripColors(Vars.state.map.name()));
                if (rows.isEmpty()) rows.add("No active mission objectives");
                yield rows;
            }
            case HEALTH -> {
                if (unit == null) yield List.of("No active unit");
                var rows = UpstreamStatusRows.unitRows(Core.bundle,
                    Math.round(unit.health), Math.round(unit.maxHealth()),
                    Math.round(unit.ammof() * 100), unit.type.ammoCapacity);
                rows.add(unit.type.localizedName);
                rows.add(unit.team().localized());
                yield rows;
            }
            case CARRIED -> unit == null || unit.stack().amount <= 0 ? List.of("Empty")
                : List.of(unit.stack().item.localizedName + " " + unit.stack().amount);
            case PAYLOAD -> unit instanceof Payloadc payload && payload.hasPayload()
                ? List.of(Integer.toString(payload.payloads().size)) : List.of("Empty");
            default -> throw new IllegalArgumentException("Entry uses a dedicated panel: " + entry);
        };
    }
}
