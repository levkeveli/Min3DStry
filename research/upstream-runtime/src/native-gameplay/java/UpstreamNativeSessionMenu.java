import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import mindustry.gen.Player;
import mindustry.net.Administration.TraceInfo;

/** Bottom session navigation. The owning offline or live runtime executes its actions. */
final class UpstreamNativeSessionMenu {
    enum Action {
        RESUME("Resume"), SAVE("Save game"), LOAD("Load game"), RESEARCH("Research"),
        CAMPAIGN("Planet map"), SETTINGS("Settings"), DATABASE("Core database"),
        HOST("Host game"), STOP_HOST("Stop hosting"), CHAT("Chat"), PLAYERS("Players"),
        RESPAWN("Respawn"), ADVANCED("Advanced"), QUIT("Save and quit"), DISCONNECT("Disconnect");

        final String label;

        Action(String label) {
            this.label = label;
        }
    }

    private static final int pageSize = 6, rowTop = 54, rowHeight = 26;
    private final List<Action> actions = new ArrayList<>();
    private final UpstreamNativePlayerMenu players;
    private Action pending, confirming;
    private UpstreamLinkedFrameLog frameLog;
    private int selected;
    private boolean opened, multiplayer, hosting, confirmFocus, showingAdvanced;
    private String notice = "";

    UpstreamNativeSessionMenu() {
        this((title, value, limit, multiline, done) -> {}, player -> {});
    }

    UpstreamNativeSessionMenu(UpstreamNativeTextEntry.Editor editor, Consumer<Player> view) {
        players = new UpstreamNativePlayerMenu(editor, view);
    }

    void show(boolean multiplayer, boolean campaign, boolean canHost, boolean hosting) {
        this.multiplayer = multiplayer;
        this.hosting = hosting;
        actions.clear();
        actions.add(Action.RESUME);
        if (multiplayer) {
            actions.add(Action.CHAT);
            actions.add(Action.PLAYERS);
            actions.add(Action.RESPAWN);
            if (frameLog != null) actions.add(Action.ADVANCED);
            actions.add(Action.DISCONNECT);
        } else {
            actions.add(Action.SAVE);
            if (!hosting) actions.add(Action.LOAD);
            actions.add(Action.SETTINGS);
            actions.add(Action.DATABASE);
            if (campaign) {
                actions.add(Action.RESEARCH);
                actions.add(Action.CAMPAIGN);
            }
            if (canHost) actions.add(hosting ? Action.STOP_HOST : Action.HOST);
            if (hosting) actions.add(Action.PLAYERS);
            actions.add(Action.RESPAWN);
            if (frameLog != null) actions.add(Action.ADVANCED);
            actions.add(Action.QUIT);
        }
        selected = 0;
        notice = "";
        confirming = pending = null;
        confirmFocus = showingAdvanced = false;
        players.close();
        opened = true;
    }

    boolean open() {
        return opened;
    }

    void frameLog(UpstreamLinkedFrameLog log) {
        frameLog = log;
    }

    void notice(String message) {
        notice = message;
    }

    Action takeAction() {
        Action action = pending;
        pending = null;
        return action;
    }

    void close() {
        confirming = pending = null;
        confirmFocus = showingAdvanced = false;
        players.close();
        opened = false;
    }

    void receiveTrace(Player player, TraceInfo info) {
        players.receiveTrace(player, info);
    }

    void resume() {
        finish(Action.RESUME);
    }

    void input(int pressed, int touch) {
        int x = touch & 0xffff, y = touch >>> 16;
        boolean back = (pressed & (2 | (1 << 3))) != 0 || (touch >= 0 && y >= 216 && x >= 80 && x < 240);
        if (showingAdvanced) {
            if (back) showingAdvanced = false;
            else if ((pressed & 1) != 0 || touch >= 0 && x >= 8 && x < 312 && y >= rowTop && y < rowTop + 24) {
                frameLog.toggle();
            }
            return;
        }
        if (players.open()) {
            players.input(pressed, touch);
            return;
        }
        if (confirming != null) {
            if ((pressed & (1 << 5)) != 0) confirmFocus = false;
            if ((pressed & (1 << 4)) != 0) confirmFocus = true;
            boolean tapped = touch >= 0 && y >= 110 && y < 150;
            if (back || (tapped && x < 160)) {
                confirming = null;
            } else if ((pressed & 1) != 0 || tapped) {
                var action = confirming;
                confirming = null;
                if (confirmFocus || tapped) finish(action);
            }
            return;
        }
        if (back) {
            finish(Action.RESUME);
            return;
        }
        int page = selected / pageSize;
        if (touch >= 0 && x >= 8 && x < 312 && y >= rowTop && y < rowTop + pageSize * rowHeight
                && (y - rowTop) % rowHeight < 24) {
            int row = page * pageSize + (y - rowTop) / rowHeight;
            if (row < actions.size()) {
                selected = row;
                activate();
            }
            return;
        }
        int step = ((pressed & (1 << 7)) != 0 ? 1 : 0) - ((pressed & (1 << 6)) != 0 ? 1 : 0);
        if (step != 0) selected = Math.floorMod(selected + step, actions.size());
        if ((pressed & (1 << 5)) != 0 || (touch >= 0 && y >= 216 && x < 80)) {
            selected = Math.max(0, (page - 1) * pageSize);
        }
        if ((pressed & (1 << 4)) != 0 || (touch >= 0 && y >= 216 && x >= 240)) {
            selected = Math.min((page + 1) * pageSize, ((actions.size() - 1) / pageSize) * pageSize);
        }
        if ((pressed & 1) != 0) activate();
    }

    private void activate() {
        var action = actions.get(selected);
        switch (action) {
            case QUIT, DISCONNECT, RESPAWN -> {
                if (action == Action.RESPAWN && !UpstreamPlayerControl.canRespawn()) {
                    notice = "No eligible core or dock";
                    return;
                }
                confirming = action;
                confirmFocus = false;
            }
            case PLAYERS -> players.show();
            case ADVANCED -> {
                showingAdvanced = true;
                System.out.println("UPSTREAM_NATIVE_ADVANCED frame_cadence=" + frameLog.enabled());
            }
            default -> finish(action);
        }
    }

    private void finish(Action action) {
        if (action != Action.SAVE) close();
        pending = action;
    }

    void draw(UpstreamTerrainRenderProbe target, boolean paused) {
        if (players.open()) {
            players.draw(target);
            return;
        }
        if (showingAdvanced) {
            target.linkedSession(List.of("Frame cadence / " + (frameLog.enabled() ? "On" : "Off"),
                    UpstreamLinkedFrameLog.fileName),
                "Advanced", frameLog.notice(), 0, false, false, "", false, 1);
            return;
        }
        int start = selected / pageSize * pageSize;
        var labels = new ArrayList<String>(pageSize);
        int enabled = -1;
        for (int i = start; i < actions.size() && i < start + pageSize; i++) {
            var action = actions.get(i);
            if (action == Action.RESPAWN && !UpstreamPlayerControl.canRespawn()) {
                enabled &= ~(1 << (i - start));
                labels.add("Respawn unavailable");
            } else {
                labels.add(action.label);
            }
        }
        String heading = paused ? "Session paused" : multiplayer || hosting ? "Multiplayer is live" : "Session";
        target.linkedSession(labels, heading, notice, selected - start,
            start > 0, start + pageSize < actions.size(), confirming == null ? "" : confirming.label + "?",
            confirmFocus, enabled);
    }
}
