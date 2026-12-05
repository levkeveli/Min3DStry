import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

import arc.Core;
import arc.Events;
import arc.util.Strings;
import mindustry.Vars;
import mindustry.game.EventType.AdminRequestEvent;
import mindustry.game.Team;
import mindustry.gen.Call;
import mindustry.gen.Groups;
import mindustry.gen.Player;
import mindustry.net.Administration.TraceInfo;
import mindustry.net.Packets.AdminAction;

/** Native roster and dispatch for the stock Players actions. */
final class UpstreamNativePlayerMenu {
    enum Action { VIEW, KICK, BAN, TRACE, TEAM, GRANT, REVOKE, VOTE }
    private enum Page { ROSTER, PLAYER, TEAM, TRACE }

    private static final int pageSize = 6, rowTop = 54, rowPitch = 26, rowHeight = 24;
    private static final int a = 1, b = 2, start = 1 << 3, right = 1 << 4, left = 1 << 5;
    private static final int up = 1 << 6, down = 1 << 7;
    private record Choice(String label, Runnable pick) {}

    private final UpstreamNativeTextEntry.Editor editor;
    private final Consumer<Player> view;
    private Page page = Page.ROSTER;
    private Player selected, traceTarget;
    private TraceInfo trace;
    private int focus, rosterFocus;
    private Action confirming;
    private boolean open, confirmFocus;
    private String notice = "";

    UpstreamNativePlayerMenu(UpstreamNativeTextEntry.Editor editor, Consumer<Player> view) {
        this.editor = editor;
        this.view = view;
    }

    boolean open() { return open; }

    void show() {
        close();
        open = true;
    }

    void close() {
        open = confirmFocus = false;
        confirming = null;
        selected = traceTarget = null;
        trace = null;
        page = Page.ROSTER;
        focus = rosterFocus = 0;
        notice = "";
    }

    static boolean available(Action action, Player target) {
        var host = Vars.player;
        if (Vars.net == null || host == null || target == null || Groups.player.getByID(target.id) != target) return false;
        boolean localServer = Vars.net.server();
        boolean live = localServer || Vars.net.client();
        if (!live || localServer && target != host && target.con == null) return false;
        if (action == Action.VIEW) {
            return !target.dead() && !(Vars.state.rules.fog && Vars.state.rules.pvp && host.team() != target.team());
        }
        boolean admin = localServer || host.admin() && (!target.admin() || target == host);
        if (action == Action.VOTE) {
            return !admin && Vars.net.client() && !target.isLocal() && !target.admin()
                && host.team() == target.team() && Groups.player.size() >= 3;
        }
        if (!admin) return false;
        return switch (action) {
            case TEAM -> !Vars.state.isCampaign() && (Vars.state.rules.pvp || Vars.state.rules.infiniteResources);
            case GRANT, REVOKE -> localServer && !target.isLocal() && Vars.netServer != null
                && target.admin() == (action == Action.REVOKE);
            default -> target != host;
        };
    }

    private void refresh() {
        if (selected != null && Groups.player.getByID(selected.id) != selected) {
            selected = null;
            confirming = null;
            page = Page.ROSTER;
            focus = rosterFocus;
            notice = "Player left the session";
        }
        if (traceTarget != null && !available(Action.TRACE, traceTarget)) {
            traceTarget = null;
            trace = null;
            if (page == Page.TRACE) {
                page = Page.PLAYER;
                focus = 0;
            }
        }
    }

    private List<Choice> choices() {
        var result = new ArrayList<Choice>();
        switch (page) {
            case ROSTER -> {
                var roster = new ArrayList<Player>();
                for (var player : Groups.player) roster.add(player);
                roster.sort(Comparator.comparingInt((Player player) -> player.team().id)
                    .thenComparing(player -> !player.admin()).thenComparingInt(player -> player.id));
                for (var player : roster) result.add(new Choice(name(player) + " / " + player.team().localized(), () -> {
                    if (Groups.player.getByID(player.id) != player) return;
                    selected = player;
                    rosterFocus = focus;
                    page = Page.PLAYER;
                    focus = 0;
                    notice = "";
                }));
                if (roster.isEmpty()) result.add(new Choice(Core.bundle.get("players.notfound"), null));
            }
            case PLAYER -> {
                result.add(new Choice(Core.bundle.get("player.team") + " / " + selected.team().localized(), null));
                addAction(result, Action.VIEW, "View player");
                addAction(result, Action.KICK, Core.bundle.get("player.kick"));
                addAction(result, Action.BAN, Core.bundle.get("player.ban"));
                addAction(result, Action.TRACE, Core.bundle.get("player.trace"));
                addAction(result, Action.TEAM, Core.bundle.get("player.team"));
                addAction(result, Action.GRANT, "Grant admin");
                addAction(result, Action.REVOKE, "Revoke admin");
                addAction(result, Action.VOTE, "Vote kick");
            }
            case TEAM -> {
                for (var team : Team.baseTeams) {
                    result.add(new Choice(team.localized(), () -> {
                        if (available(Action.TEAM, selected)) Call.adminRequest(selected, AdminAction.switchTeam, team);
                        back();
                    }));
                }
            }
            case TRACE -> {
                addTrace(result, "Address", trace.ip);
                addTrace(result, "UUID", trace.uuid);
                addTrace(result, "Locale", trace.locale);
                addTrace(result, "Modded / mobile", trace.modded + " / " + trace.mobile);
                addTrace(result, "Joins / kicks", trace.timesJoined + " / " + trace.timesKicked);
                if (trace.names != null) for (String value : trace.names) addTrace(result, "Name", value);
                if (trace.ips != null) for (String value : trace.ips) addTrace(result, "Previous address", value);
            }
        }
        return result;
    }

    private static void addTrace(List<Choice> rows, String title, String value) {
        if (value == null || value.isEmpty()) return;
        for (String line : UpstreamNativeChat.wrap(title + " / " + Strings.stripColors(value))) {
            rows.add(new Choice(line, null));
        }
    }

    private void addAction(List<Choice> options, Action action, String label) {
        if (available(action, selected)) options.add(new Choice(label, () -> activate(action)));
    }

    private void activate(Action action) {
        if (!available(action, selected)) return;
        switch (action) {
            case KICK, BAN, GRANT, REVOKE -> {
                confirming = action;
                confirmFocus = false;
                System.out.println("UPSTREAM_NATIVE_PLAYER_CONFIRM action=" + action);
            }
            case VIEW -> view.accept(selected);
            case TRACE -> requestTrace();
            case TEAM -> {
                traceTarget = null;
                notice = "";
                page = Page.TEAM;
                focus = 0;
            }
            case VOTE -> {
                Player target = selected;
                String prefix = "/votekick #" + target.id + " ";
                System.out.println("UPSTREAM_NATIVE_PLAYER_VOTE_REASON");
                editor.request(Core.bundle.get("votekick.reason"), "", Vars.maxTextLength - prefix.length(),
                    false, reason -> {
                        if (open && selected == target && available(Action.VOTE, target) && !reason.isBlank()) {
                            Call.sendChatMessage(prefix + reason.strip());
                        }
                    });
            }
        }
    }

    private void requestTrace() {
        traceTarget = selected;
        if (Vars.net.client()) {
            notice = "Waiting for server trace";
            Call.adminRequest(selected, AdminAction.trace, null);
            return;
        }
        // Stock NetServer would open a desktop dialog for the local host.
        Events.fire(new AdminRequestEvent(Vars.player, selected, AdminAction.trace));
        var connection = selected.con;
        var stats = Vars.netServer.admins.getInfo(selected.uuid());
        receiveTrace(selected, new TraceInfo(connection.address, selected.uuid(), selected.locale,
            connection.modclient, connection.mobile, stats.timesJoined, stats.timesKicked,
            stats.ips.toArray(String.class), stats.names.toArray(String.class)));
    }

    void receiveTrace(Player player, TraceInfo info) {
        if (!open || page != Page.PLAYER || confirming != null || traceTarget != player
                || selected != player || info == null || !available(Action.TRACE, player)) return;
        trace = info;
        page = Page.TRACE;
        focus = 0;
        notice = "";
        System.out.println("UPSTREAM_NATIVE_PLAYER_TRACE_OPEN");
    }

    private void confirmed(Action action) {
        if (!available(action, selected)) {
            notice = "Action is no longer available";
            return;
        }
        switch (action) {
            case KICK -> Call.adminRequest(selected, AdminAction.kick, null);
            case BAN -> Call.adminRequest(selected, AdminAction.ban, null);
            case GRANT -> {
                Vars.netServer.admins.adminPlayer(selected.uuid(), selected.usid());
                selected.admin(true);
            }
            case REVOKE -> {
                Vars.netServer.admins.unAdminPlayer(selected.uuid());
                selected.admin(false);
            }
            default -> throw new IllegalArgumentException("Unexpected player confirmation " + action);
        }
    }

    private void back() {
        notice = "";
        if (page == Page.ROSTER) close();
        else if (page == Page.PLAYER) {
            selected = traceTarget = null;
            trace = null;
            page = Page.ROSTER;
            focus = rosterFocus;
        } else {
            traceTarget = null;
            trace = null;
            page = Page.PLAYER;
            focus = 0;
        }
    }

    void input(int pressed, int touch) {
        refresh();
        int x = touch & 0xffff, y = touch >>> 16;
        boolean actualTouch = touch >= 0 && x < 320 && y < 240;
        boolean footer = actualTouch && y >= 216;
        boolean cancel = (pressed & (b | start)) != 0 || footer && x >= 80 && x < 240;
        if (confirming != null) {
            if ((pressed & left) != 0) confirmFocus = false;
            if ((pressed & right) != 0) confirmFocus = true;
            boolean choice = actualTouch && y >= 110 && y < 150;
            if (cancel || choice && x < 160 || (pressed & a) != 0 && !confirmFocus) {
                confirming = null;
            } else if (choice || (pressed & a) != 0) {
                var action = confirming;
                confirming = null;
                confirmed(action);
            }
            return;
        }
        if (cancel) {
            back();
            return;
        }
        var options = choices();
        if (options.isEmpty()) return;
        focus = Math.min(focus, options.size() - 1);
        int first = focus / pageSize * pageSize;
        int direction = ((pressed & right) != 0 || footer && x >= 240 ? 1 : 0)
            - ((pressed & left) != 0 || footer && x < 80 ? 1 : 0);
        if (direction != 0) {
            int end = (options.size() - 1) / pageSize * pageSize;
            focus = Math.max(0, Math.min(first + direction * pageSize, end));
            return;
        }
        int step = ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0);
        focus = Math.floorMod(focus + step, options.size());
        int offset = y - rowTop;
        boolean rowTouch = actualTouch && x >= 8 && x < 312 && offset >= 0
            && offset / rowPitch < pageSize && offset % rowPitch < rowHeight;
        if (rowTouch) {
            int row = first + offset / rowPitch;
            if (row >= options.size()) return;
            focus = row;
        }
        if ((rowTouch || (pressed & a) != 0) && options.get(focus).pick() != null) options.get(focus).pick().run();
    }

    void draw(UpstreamTerrainRenderProbe renderer) {
        refresh();
        var options = choices();
        focus = Math.max(0, Math.min(focus, options.size() - 1));
        int first = focus / pageSize * pageSize;
        var rows = new ArrayList<String>(pageSize);
        int enabled = 0;
        for (int i = first; i < Math.min(first + pageSize, options.size()); i++) {
            var choice = options.get(i);
            rows.add(choice.label());
            if (choice.pick() != null) enabled |= 1 << (i - first);
        }
        String title = switch (page) {
            case ROSTER -> Core.bundle.format("players", Groups.player.size());
            case PLAYER -> name(selected);
            case TEAM -> Core.bundle.get("player.team");
            case TRACE -> Core.bundle.get("player.trace");
        };
        String confirmation = confirming == null ? "" : Strings.stripColors(Core.bundle.format(switch (confirming) {
            case BAN -> "confirmban";
            case KICK -> "confirmkick";
            case GRANT -> "confirmadmin";
            case REVOKE -> "confirmunadmin";
            default -> throw new IllegalStateException("Unexpected player confirmation");
        }, name(selected)));
        int focused = page == Page.TRACE ? -1 : focus - first;
        renderer.linkedSession(rows, title, notice, focused, first > 0, first + pageSize < options.size(),
            confirmation, confirmFocus, enabled);
    }

    private static String name(Player player) {
        return Strings.stripColors(player.name()).replace('\n', ' ').replace('\r', ' ').replace('\0', ' ');
    }
}
