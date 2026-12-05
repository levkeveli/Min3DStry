import arc.files.Fi;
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
        RESPAWN("Respawn"), ADVANCED("Advanced"), CONTROLS("Controls"), NEW_SAVE("New named save"), QUIT("Save and quit"), DISCONNECT("Disconnect"), RETURN_EDITOR("Return to editor");

        final String label;

        Action(String label) {
            this.label = label;
        }
    }

    private static final int pageSize = 6, rowTop = 54, rowHeight = 26;
    private enum ControlPage { SETTINGS, CONTEXTS, BINDINGS }
    private final List<Action> actions = new ArrayList<>();
    private final UpstreamNativeControlSettings controls = new UpstreamNativeControlSettings();
    private final UpstreamNativeTextEntry.Editor editor;
    private final UpstreamNativePlayerMenu players;
    private final UpstreamNativeDatabase database;
    private final UpstreamNativeSessionSettings preferences = new UpstreamNativeSessionSettings();
    private final UpstreamNativeResearch research = new UpstreamNativeResearch();
    private final UpstreamNativeSaveSlots saveSlots = new UpstreamNativeSaveSlots();
    private UpstreamNativeSaveSlots.Load pendingLoad;
    private String namedSave;
    private Fi currentSave;
    private boolean campaignSave;
    private Action pending, confirming;
    private UpstreamLinkedFrameLog frameLog;
    private int selected;
    private boolean opened, multiplayer, hosting, confirmFocus, showingAdvanced, showingControls;
    private int controlFocus;
    private boolean shortcut;
    private String notice = "";
    private ControlPage controlPage = ControlPage.SETTINGS;
    private UpstreamNativeBindings.Context bindingContext;

    UpstreamNativeSessionMenu(UpstreamNativeTextEntry.Editor editor) {
        this(editor, player -> {});
    }

    UpstreamNativeSessionMenu(UpstreamNativeTextEntry.Editor editor, Consumer<Player> view) {
        this.editor = editor;
        players = new UpstreamNativePlayerMenu(editor, view);
        database = new UpstreamNativeDatabase(editor);
    }

    void show(boolean multiplayer, boolean campaign, boolean canHost, boolean hosting) {
        show(multiplayer, campaign, canHost, hosting, false);
    }

    void show(boolean multiplayer, boolean campaign, boolean canHost, boolean hosting, boolean editorPlaytest) {
        closeSubmenus();
        this.multiplayer = multiplayer;
        this.hosting = hosting;
        actions.clear();
        actions.add(Action.RESUME);
        if (editorPlaytest) {
            actions.add(Action.RESPAWN);
            actions.add(Action.RETURN_EDITOR);
        } else if (multiplayer) {
            actions.add(Action.CHAT);
            actions.add(Action.PLAYERS);
            actions.add(Action.RESPAWN);
            actions.add(Action.DATABASE);
            actions.add(Action.SETTINGS);
            actions.add(Action.CONTROLS);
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
            actions.add(Action.CONTROLS);
            if (!campaign) actions.add(Action.NEW_SAVE);
            if (frameLog != null) actions.add(Action.ADVANCED);
            actions.add(Action.QUIT);
        }
        shortcut = false;
        selected = 0;
        notice = "";
        confirming = pending = null;
        pendingLoad = null;
        namedSave = null;
        confirmFocus = showingAdvanced = showingControls = false;
        opened = true;
    }

    void openShortcut(Action action, boolean multiplayer, boolean campaign, boolean canHost, boolean hosting) {
        show(multiplayer, campaign, canHost, hosting);
        int index = actions.indexOf(action);
        if (index < 0) {
            close();
            return;
        }
        shortcut = true;
        selected = index;
        activate();
    }

    boolean open() {
        return opened;
    }

    void frameLog(UpstreamLinkedFrameLog log) {
        frameLog = log;
    }

    UpstreamNativeControlSettings controls() {
        return controls;
    }

    void notice(String message) {
        notice = message;
    }

    Action takeAction() {
        Action action = pending;
        pending = null;
        return action;
    }

    String takeNamedSave() {
        String name = namedSave;
        namedSave = null;
        return name;
    }

    void saveContext(Fi currentSave, boolean campaign) {
        this.currentSave = currentSave;
        campaignSave = campaign;
    }

    UpstreamNativeSaveSlots.Load takeSaveLoad() {
        var result = pendingLoad;
        pendingLoad = null;
        return result;
    }

    boolean takeResearchChange() {
        return research.takeChange();
    }

    void closeSubmenus() {
        database.close();
        preferences.close();
        research.close();
        saveSlots.close();
        players.close();
    }

    void close() {
        closeSubmenus();
        confirming = pending = null;
        confirmFocus = showingAdvanced = showingControls = false;
        opened = false;
    }

    void receiveTrace(Player player, TraceInfo info) {
        players.receiveTrace(player, info);
    }

    void resume() {
        finish(Action.RESUME);
    }

    void input(int pressed, int touch) {
        if (database.open()) {
            database.input(pressed, touch);
            if (shortcut && !database.open()) close();
            return;
        }
        if (preferences.open()) {
            preferences.input(pressed, touch);
            return;
        }
        if (research.open()) {
            research.input(pressed, touch);
            if (shortcut && !research.open()) close();
            if (research.takeDatabaseRequest()) database.show();
            return;
        }
        if (saveSlots.open()) {
            var load = saveSlots.input(pressed, touch);
            if (load != null) {
                close();
                pendingLoad = load;
            }
            return;
        }
        int x = touch & 0xffff, y = touch >>> 16;
        boolean backButton = (pressed & (2 | (1 << 3))) != 0;
        boolean back = backButton || (touch >= 0 && y >= 216 && x >= 80 && x < 240);
        if (showingAdvanced) {
            if (back) showingAdvanced = false;
            else if ((pressed & 1) != 0 || touch >= 0 && x >= 8 && x < 312 && y >= rowTop && y < rowTop + 24) {
                frameLog.toggle();
            }
            return;
        }
        if (showingControls) {
            if (back) {
                switch (controlPage) {
                    case SETTINGS -> showingControls = false;
                    case CONTEXTS -> {
                        controlPage = ControlPage.SETTINGS;
                        controlFocus = 4;
                    }
                    case BINDINGS -> {
                        controlPage = ControlPage.CONTEXTS;
                        controlFocus = bindingContext.ordinal();
                    }
                }
                return;
            }
            int delta = ((pressed & (1 << 7)) != 0 ? 1 : 0) - ((pressed & (1 << 6)) != 0 ? 1 : 0);
            int count = controlPage == ControlPage.CONTEXTS ? UpstreamNativeBindings.Context.values().length : 5;
            controlFocus = Math.floorMod(controlFocus + delta, count);
            int row = (y - rowTop) / rowHeight;
            boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= rowTop
                && row < count && y < rowTop + row * rowHeight + 24;
            if (hit) controlFocus = row;
            if (hit || (pressed & 1) != 0) activateControl();
            return;
        }
        if (players.open()) {
            players.input(pressed, touch);
            if (shortcut && !players.open()) close();
            return;
        }
        if (confirming != null) {
            if ((pressed & (1 << 5)) != 0) confirmFocus = false;
            if ((pressed & (1 << 4)) != 0) confirmFocus = true;
            boolean tapped = touch >= 0 && y >= 110 && y < 150;
            if (backButton || (tapped && x < 160)) {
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
            case QUIT, DISCONNECT, RESPAWN, RETURN_EDITOR -> {
                if (action == Action.RESPAWN && !UpstreamPlayerControl.canRespawn()) {
                    notice = "No eligible core or dock";
                    return;
                }
                confirming = action;
                confirmFocus = false;
            }
            case NEW_SAVE -> {
                editor.request("New save name", "", 30, false, name -> {
                    if (!opened) return;
                    if (name.isBlank() || name.length() > 30) notice = "Enter a save name";
                    else namedSave = name;
                });
                System.out.println("UPSTREAM_NATIVE_SAVE_NAME open=true");
            }
            case SETTINGS -> preferences.show(arc.Core.settings);
            case LOAD -> saveSlots.show(mindustry.Vars.saveDirectory, currentSave, campaignSave);
            case RESEARCH -> {
                var sector = mindustry.Vars.state.rules.sector;
                if (sector != null) research.show(sector.planet.techTree);
            }
            case CONTROLS -> {
                showingControls = true;
                controlFocus = 0;
                controlPage = ControlPage.SETTINGS;
            }
            case DATABASE -> database.show();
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

    private void activateControl() {
        switch (controlPage) {
            case SETTINGS -> {
                if (controlFocus < 4) controls.activate(controlFocus);
                else {
                    controlPage = ControlPage.CONTEXTS;
                    controlFocus = 0;
                }
            }
            case CONTEXTS -> {
                bindingContext = UpstreamNativeBindings.Context.values()[controlFocus];
                controlPage = ControlPage.BINDINGS;
                controlFocus = 0;
            }
            case BINDINGS -> controls.bindings().activate(bindingContext, controlFocus);
        }
    }

    void draw(UpstreamTerrainRenderProbe target, boolean paused) {
        if (database.open()) {
            database.draw(target);
            return;
        }
        if (preferences.open()) {
            preferences.draw(target);
            return;
        }

        if (research.open()) {
            research.draw(target);
            return;
        }
        if (saveSlots.open()) {
            saveSlots.draw(target);
            return;
        }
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
        if (showingControls) {
            switch (controlPage) {
                case SETTINGS ->
                    target.linkedSession(controls.rows(), "Controls", "", controlFocus, false, false, "", false, 31);
                case CONTEXTS ->
                    target.linkedSession(UpstreamNativeBindings.contextRows(), "Button bindings", "", controlFocus,
                        false, false, "", false);
                case BINDINGS ->
                    target.linkedSession(controls.bindings().rows(bindingContext), bindingContext.label + " / Face buttons",
                        "", controlFocus, false, false, "", false, 31);
            }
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
