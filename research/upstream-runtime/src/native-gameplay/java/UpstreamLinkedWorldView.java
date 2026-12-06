
import java.util.function.Consumer;
import java.util.function.Supplier;

import arc.Core;
import arc.files.Fi;
import arc.math.Mathf;
import arc.struct.IntSeq;
import arc.struct.Seq;
import mindustry.Vars;
import mindustry.entities.units.BuildPlan;
import mindustry.gen.Building;
import mindustry.gen.Groups;
import mindustry.gen.Player;
import mindustry.gen.Unit;
import mindustry.net.Administration.TraceInfo;
import mindustry.world.Block;
import mindustry.world.Build;
import mindustry.world.Tiles;
import mindustry.world.blocks.defense.turrets.Turret;
import mindustry.world.blocks.distribution.Conveyor.ConveyorBuild;
import mindustry.world.blocks.distribution.Duct.DuctBuild;
import port.input.Arm11HidInput;
import port.input.GameplayTabs;
import port.input.LinkedWorldCamera;
import port.input.LeftHandedStylus;
import port.input.PilotCommand;
import port.input.PilotContact;
import port.input.SelectGesture;
import port.input.WorldDraftGesture;
import port.render.UpstreamWorldLabel;

/** Linked camera during the staged native UI rollout. */
final class UpstreamLinkedWorldView {
    private static final String zoomSetting = "new3ds-world-magnification";
    private static final int right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private static final int dpad = left | right | up | down;
    private static final int stylus = 1 << 20;
    enum WorldAction {
        INSPECT(UpstreamNativeDraftPlanner.Tool.INSPECT),
        PLACE_LAST(UpstreamNativeDraftPlanner.Tool.SINGLE, true),
        REMOVE(UpstreamNativeDraftPlanner.Tool.REMOVE),
        COPY(null), COMMAND(null), PILOT(UpstreamNativeDraftPlanner.Tool.PILOT), CAMERA(null), QUEUE(null),
        LINE(UpstreamNativeDraftPlanner.Tool.LINE, true),
        DIAGONAL(UpstreamNativeDraftPlanner.Tool.DIAGONAL, true),
        AREA(UpstreamNativeDraftPlanner.Tool.AREA, true),
        SCHEMATICS(null), REBUILD(UpstreamNativeDraftPlanner.Tool.REBUILD), INSPECT_HERE(null);

        final UpstreamNativeDraftPlanner.Tool tool;
        final boolean needsRecipe;

        WorldAction(UpstreamNativeDraftPlanner.Tool tool) {
            this(tool, false);
        }

        WorldAction(UpstreamNativeDraftPlanner.Tool tool, boolean needsRecipe) {
            this.tool = tool;
            this.needsRecipe = needsRecipe;
        }
    }

    private static final WorldAction[] mainWorldActions = {
        WorldAction.INSPECT, WorldAction.PLACE_LAST, WorldAction.REMOVE, WorldAction.COPY,
        WorldAction.COMMAND, WorldAction.PILOT, WorldAction.CAMERA, WorldAction.QUEUE
    };
    private static final WorldAction[] moreWorldActions = {
        WorldAction.LINE, WorldAction.DIAGONAL, WorldAction.AREA, WorldAction.SCHEMATICS,
        WorldAction.REBUILD, WorldAction.INSPECT_HERE
    };
    private final SelectGesture select = new SelectGesture();
    private final LeftHandedStylus handedness = new LeftHandedStylus();
    private LeftHandedStylus.Sample movement;
    private final LinkedWorldCamera camera = new LinkedWorldCamera(Vars.tilesize);
    private final UpstreamNativeTextEntry keyboard = new UpstreamNativeTextEntry();
    private final UpstreamNativeBindings.Router buttons = new UpstreamNativeBindings.Router();
    private final UpstreamNativeChat chat = new UpstreamNativeChat(keyboard::request);
    private final UpstreamLinkedMap map;
    private final UpstreamWorldPings pings = new UpstreamWorldPings();
    private final UpstreamNativeStatusTab status = new UpstreamNativeStatusTab();
    private boolean returnToStatusTools;
    private final UpstreamNativeBuildTab build = new UpstreamNativeBuildTab();
    private final WorldDraftGesture draft = new WorldDraftGesture();
    private final UpstreamNativePlanQueue planQueue = new UpstreamNativePlanQueue();
    private final UpstreamNativeSessionMenu sessionMenu = new UpstreamNativeSessionMenu(keyboard::request, this::viewPlayer);
    private final UpstreamNativeCameraMenu cameraMenu = new UpstreamNativeCameraMenu();
    private final UpstreamNativeInspectMenu inspectMenu;

    UpstreamNativeAcceleratorMenu.Request takeAcceleratorRequest() {
        return inspectMenu.takeAcceleratorRequest();
    }
    private final UpstreamNativeSchematics schematics;
    private final UpstreamNativeCommand command = new UpstreamNativeCommand();
    private Supplier<String> worldControlGroups;
    private final UpstreamNativeLinkTarget link = new UpstreamNativeLinkTarget();
    private UpstreamNativePayloadMenu.DropTarget dropTarget;
    private final PilotContact pilotContact = new PilotContact();
    private PilotCommand pilot = PilotCommand.IDLE;
    private final boolean multiplayer;
    private boolean canHost, hosting;
    private final IntSeq preview = new IntSeq();
    private final IntSeq constructionResources = new IntSeq();
    private WorldDraftGesture.Endpoints previewEndpoints;
    private UpstreamNativeDraftPlanner.Tool previewTool;
    private Block previewRecipe;
    private int previewRotation, previewTiles, previewFloors;
    private Seq<BuildPlan> previewPlans = new Seq<>();
    private UpstreamNativeDraftPlanner.Tool tool = UpstreamNativeDraftPlanner.Tool.INSPECT;
    private GameplayTabs tab = GameplayTabs.WORLD;
    private Block recipe;
    private int rotation;
    private boolean tools;
    private boolean resumeFollow;
    private int toolFocus;
    private boolean secondToolPage;
    private boolean previousTools;
    private boolean recipeOpenedWorld;
    private boolean restored;
    private boolean previousPanel;
    private boolean previousMap;
    private final UpstreamLinkedFramePacing framePacing = new UpstreamLinkedFramePacing();
    private final UpstreamLinkedFrameLog frameLog = new UpstreamLinkedFrameLog(new Fi("/3ds/min3dstry"));
    private boolean reportedFrame;
    private float presentedZoom;
    private boolean requireNeutralStick;
    private boolean requireNeutralPad;
    private long previousInputTime, previousPingFrame;
    private long zoomHintUntil;
    private long nextCursorRepeat;
    private int heldCursorDirections;
    private int suppressedCursorDirections;
    private int focusEpoch;
    private LinkedWorldCamera.View drawn;
    private Tiles worldTiles;
    private int cursorX = -1, cursorY = -1, targetReturnX, targetReturnY;

    private UpstreamLinkedWorldView(boolean multiplayer) {
        this.multiplayer = multiplayer;
        sessionMenu.frameLog(frameLog);
        UpstreamNativeTextEntry.Editor editor = keyboard::request;
        map = new UpstreamLinkedMap(editor);
        inspectMenu = new UpstreamNativeInspectMenu(editor);
        schematics = new UpstreamNativeSchematics(editor);
    }

    private static boolean unifiedLaunch;

    static void useUnifiedLayout() {
        unifiedLaunch = true;
    }

    static boolean useLinkedLayout(Fi appDirectory, boolean unified) {
        var legacy = appDirectory.child("legacy-view.txt");
        if (legacy.exists() && !legacy.isDirectory()) return false;
        var flag = appDirectory.child("native-view.txt");
        return unified || (flag.exists() && !flag.isDirectory());
    }

    static UpstreamLinkedWorldView activate(boolean multiplayer) {
        return useLinkedLayout(new Fi("/3ds/min3dstry"), unifiedLaunch)
            ? new UpstreamLinkedWorldView(multiplayer) : null;
    }

    void showChat(java.util.function.Consumer<String> send) {
        chat.show(send);
    }

    void receiveChat(String message) {
        chat.receive(message);
    }

    void receiveTrace(Player player, TraceInfo info) {
        sessionMenu.receiveTrace(player, info);
    }

    private void viewPlayer(Player player) {
        camera.viewLocation(player.x, player.y);
        resumeFollow = false;
        requireNeutralStick = true;
        sessionMenu.resume();
    }

    void resetChat() {
        chat.reset();
        keyboard.dismiss();
    }

    void hostingOptions(boolean canHost, boolean hosting) {
        this.canHost = canHost;
        this.hosting = hosting;
    }

    private boolean editorPlaytest;

    void editorPlaytest() {
        editorPlaytest = true;
    }

    boolean sessionOpen() {
        return sessionMenu.open();
    }

    boolean leftHandedControls() {
        return sessionMenu.controls().leftHanded();
    }

    UpstreamNativeSessionMenu.Action sessionAction() {
        return sessionMenu.takeAction();
    }

    private void statusLink(UpstreamNativeStatusTab.Link link) {
        if (link == null) return;
        returnToStatusTools = true;
        if (link == UpstreamNativeStatusTab.Link.MAP) {
            if (Vars.player != null) {
                map.open(Vars.player.x(), Vars.player.y());
                drawn = null;
            }
            return;
        }
        var action = switch (link) {
            case RESEARCH -> UpstreamNativeSessionMenu.Action.RESEARCH;
            case CAMPAIGN -> UpstreamNativeSessionMenu.Action.CAMPAIGN;
            case DATABASE -> UpstreamNativeSessionMenu.Action.DATABASE;
            case PLAYERS -> UpstreamNativeSessionMenu.Action.PLAYERS;
            case MAP -> throw new IllegalStateException("World map uses the linked map");
        };
        sessionMenu.openShortcut(action, multiplayer, Vars.state.isCampaign(), canHost, hosting);
        if (!sessionMenu.open()) restoreStatusTools();
    }

    private void restoreStatusTools() {
        if (!returnToStatusTools) return;
        returnToStatusTools = false;
        status.showMore();
    }

    void sessionSaveContext(Fi currentSave, boolean campaign) {
        sessionMenu.saveContext(currentSave, campaign);
    }

    String takeNamedSessionSave() {
        return sessionMenu.takeNamedSave();
    }

    UpstreamNativeSaveSlots.Load takeSessionSaveLoad() {
        return sessionMenu.takeSaveLoad();
    }

    boolean takeResearchChange() {
        return sessionMenu.takeResearchChange();
    }

    void sessionNotice(String text) {
        sessionMenu.notice(text);
    }

    private void interruptWorldContact(boolean touching) {
        draft.interrupt(touching);
        schematics.interrupt(touching);
        command.interrupt(touching);
        pilotContact.interrupt(touching);
    }

    SelectGesture.Sample input(boolean panel, int touch, long now) {
        if (panel && frameLog.enabled()) framePacing.reset();
        pilot = PilotCommand.IDLE;
        status.alerts().update(now);
        boolean mapOpen = map.open();
        int pressed = Arm11HidInput.pressed();
        int held = Arm11HidInput.held();
        int currentFocusEpoch = Arm11HidInput.focusEpoch();
        boolean focusChanged = currentFocusEpoch != focusEpoch;
        focusEpoch = currentFocusEpoch;
        boolean touching = (held & stylus) != 0;
        if (focusChanged) {
            interruptWorldContact(false);
            touch = -1;
        } else if (!touching) {
            if (draft.captured()) System.out.println("UPSTREAM_NATIVE_DRAFT release=staged");
            draft.release();
            schematics.release();
            command.release();
            pilotContact.release();
        }
        if (draft.blocked() || command.blocked()) touch = -1;
        boolean startPressed = (pressed & (1 << 3)) != 0;
        if (startPressed && !panel && !localPanelOpen()) {
            sessionMenu.show(multiplayer, Vars.state.isCampaign(), canHost, hosting, editorPlaytest);
        }
        boolean localPanel = localPanelOpen();
        GameplayTabs next = panel || mapOpen || localPanel ? tab : tab.navigate(pressed, touch);
        boolean modalChanged = previousPanel != panel || previousMap != mapOpen || previousTools != localPanel;
        boolean changed = focusChanged || modalChanged || next != tab || recipeOpenedWorld;
        if (modalChanged || focusChanged) requireNeutralPad = true;
        recipeOpenedWorld = false;
        setTab(next);
        movement = handedness.route(held, pressed, leftHandedControls()
            && !panel && !localPanel && !mapOpen && tab == GameplayTabs.WORLD);
        var result = select.update(movement.held(), movement.pressed(), Arm11HidInput.released(),
            !panel && !localPanel && !map.optionsOpen(), changed, draft.captured() || pilotContact.captured() || schematics.captured() || command.captured());
        result = buttons.route(sessionMenu.controls().bindings(), bindingContext(panel, localPanel, mapOpen),
            result, changed);
        if (result.dragBlocksZoom()) {
            zoomHintUntil = now + 1_300_000_000L;
            System.out.println("UPSTREAM_NATIVE_DRAFT zoom=blocked");
        }
        if (changed && !focusChanged) interruptWorldContact(touching);
        previousPanel = panel;
        previousMap = mapOpen;
        previousTools = localPanel;
        float seconds = Math.min(0.05f, Math.max(0f, (now - previousInputTime) / 1_000_000_000f));
        previousInputTime = now;
        if (changed || panel || mapOpen) {
            drawn = null;
            requireNeutralStick = true;
            heldCursorDirections = 0;
            suppressedCursorDirections = result.held() & dpad;
        }
        if (panel || changed) inspectMenu.endPointer();
        if (panel) return result;
        if (keyboard.open()) {
            if (!changed) keyboard.input(result.pressed(), touch);
            return result;
        }
        if (chat.open()) {
            if (!changed) chat.input(result.pressed(), touch, Vars.player != null && Vars.player.admin());
            return result;
        }
        if (sessionMenu.open()) {
            if (!changed) sessionMenu.input(result.pressed(), touch);
            if (!sessionMenu.open()) restoreStatusTools();
            return result;
        }
        if (status.waves().open()) {
            if (!changed) status.waves().input(result.pressed(), touch);
            return result;
        }
        if (status.alerts().open()) {
            if (!changed) status.alerts().input(result.pressed(), touch);
            return result;
        }
        if (status.submenuOpen()) {
            if (!changed) statusLink(status.input(result.pressed(), touch, multiplayer));
            return result;
        }
        if (result.toggleMap() && Vars.player != null) {
            draft.interrupt(touching);
            schematics.interrupt(touching);
            command.interrupt(touching);
            pilotContact.interrupt(touching);
            if (mapOpen) {
                map.close();
                reportMapReturn();
            } else {
                map.open(Vars.player.x(), Vars.player.y());
            }
            drawn = null;
            return result;
        }
        if (mapOpen) {
            if (!changed) map.input(result, touch, seconds, camera);
            if (!map.open()) reportMapReturn();
            return result;
        }
        if (changed) return result;

        int direction = result.zoomStep();
        if (build.detailsOpen()) {
            Block chosen = build.input(result, touch, 0);
            if (chosen != null) selectRecipe(chosen);
            return result;
        }
        if (targetActive()) {
            targetInput(result, touch, seconds);
            return result;
        }
        if (command.panelOpen()) {
            command.input(result.pressed(), touch, drawn);
            return result;
        }
        if (schematics.panelOpen()) {
            schematics.input(result.pressed(), touch);
            if (schematics.takePlacementEntry()) {
                command.leave();
                setTab(GameplayTabs.WORLD);
                recipeOpenedWorld = true;
            }
            return result;
        }
        if (inspectMenu.open()) {
            int pointer = touching ? Arm11HidInput.touch() : -1;
            var picked = inspectMenu.input(result.pressed(), touch, pointer, draft.endpoints() != null, now);
            if (picked != null) {
                picked.select();
                selectRecipe(picked.block());
            }
            var source = inspectMenu.takeLinkSource();
            if (source != null) {
                beginTarget(touching);
                link.begin(source);
            }
            dropTarget = inspectMenu.takeDropTarget();
            if (dropTarget != null) beginTarget(touching);
            return result;
        }
        if (cameraMenu.open()) {
            var action = cameraMenu.input(result.pressed(), touch);
            if (action != null) cameraAction(action);
            return result;
        } else if (planQueue.open()) {
            planQueue.input(result.pressed(), touch);
            return result;
        } else if (tools) {
            worldToolsInput(result.pressed(), touch);
            return result;
        } else if (tab == GameplayTabs.STATUS) {
            statusLink(status.input(result.pressed(), touch, multiplayer));
            if (status.panelOpen()) return result;
        } else if (tab == GameplayTabs.BUILD) {
            if ((result.pressed() & (1 << 11)) != 0) {
                schematics.showLibrary();
                return result;
            }
            Block block = build.input(result, touch, (byte)(Arm11HidInput.axes() >>> 24));
            if (build.takeSchematicRequest()) schematics.showLibrary();
            else if (block != null) selectRecipe(block);
        } else if (command.active() && drawn != null) {
            commandInput(result, touch, seconds, touching);
            return result;
        } else if (schematics.worldActive() && drawn != null) {
            schematicInput(result, touch, seconds, touching);
            return result;
        } else if (drawn != null && (result.pressed() & (1 << 10)) != 0 && cursorX >= 0) {
            inspectMenu.show(cursorX, cursorY);
            return result;
        } else if (!pilotContact.captured() && draft.captured() && drawn != null) {
            var picked = pick(Arm11HidInput.touch());
            if (picked != null) {
                setCursor(picked.x(), picked.y());
                draft.extend(cursorX, cursorY);
            }
        } else if (!pilotContact.captured() && touch >= 0 && drawn != null) {
            int x = touch & 0xffff;
            int y = touch >>> 16;
            if (y >= 216) {
                worldFooter(x);
                if (inspectMenu.open()) return result;
            } else if (y >= 192 && x < 80) {
                camera.follow();
                resumeFollow = true;
                requireNeutralStick = true;
            } else if (y >= 192 && y < 216 && x >= 232) {
                if (direction == 0 && x < 256) direction = -1;
                if (direction == 0 && x >= 296) direction = 1;
            } else if (direction == 0 && !result.toggleMap()) {
                var picked = pick(touch);
                if (picked != null) {
                    setCursor(picked.x(), picked.y());
                    if (tool == UpstreamNativeDraftPlanner.Tool.PILOT) pilotContact.press(true);
                    else if (usesDraft()) {
                        draft.beginTouch(cursorX, cursorY);
                        resumeFollow = false;
                        System.out.println("UPSTREAM_NATIVE_DRAFT capture=" + tool);
                    }
                }
            }
        }
        if (direction != 0) {
            changeZoom(direction);
        }
        if (tab == GameplayTabs.WORLD && !tools && !recipeOpenedWorld && drawn != null) {
            if (tool != UpstreamNativeDraftPlanner.Tool.PILOT) panFromStick(seconds);
            if (!draft.captured()) moveCursor(result, now);
            if ((result.pressed() & (1 << 11)) != 0) {
                draft.interrupt(touching);
                pilotContact.interrupt(touching);
                showWorldTools();
            }
            if ((result.pressed() & (1 << 1)) != 0) {
                draft.interrupt(touching);
                pilotContact.interrupt(touching);
                cancelPlacement();
            }
            if (usesDraft() && !tools && !draft.captured()) {
                if ((result.pressed() & SelectGesture.L) != 0) rotate(-1);
                if ((result.pressed() & SelectGesture.R) != 0) rotate(1);
                if ((result.pressed() & 1) != 0) primaryAction();
            }
        }
        boolean pilotTool = tab == GameplayTabs.WORLD && tool == UpstreamNativeDraftPlanner.Tool.PILOT;
        if (!blocksGameplay() && (tab == GameplayTabs.STATUS || pilotTool)) {
            pilot = pilotInput(result, pilotTool);
        }
        return result;
    }

    private void commandInput(SelectGesture.Sample input, int touch, float seconds, boolean touching) {
        int pressed = input.pressed();
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        if ((pressed & 2) != 0 || (footer && x >= 240)) {
            command.interrupt(touching);
            command.back();
            if (!command.active()) selectTool(UpstreamNativeDraftPlanner.Tool.INSPECT);
            return;
        }
        if ((pressed & (1 << 10)) != 0 || (footer && x >= 128)) {
            command.interrupt(touching);
            command.showMenu();
            return;
        }
        if ((pressed & (1 << 11)) != 0) {
            command.interrupt(touching);
            tools = true;
            return;
        }
        panFromStick(seconds);
        if (input.zoomStep() != 0) changeZoom(input.zoomStep());
        if (command.captured()) {
            var picked = pick(Arm11HidInput.touch());
            if (picked != null) {
                setCursor(picked.x(), picked.y());
                command.extend(cursorX, cursorY);
            }
            return;
        }
        moveCursor(input, previousInputTime);
        command.extend(cursorX, cursorY);
        if (touch >= 0 && y < 192) {
            var picked = pick(touch);
            if (picked != null) {
                setCursor(picked.x(), picked.y());
                command.worldPress(cursorX, cursorY);
            }
            return;
        }
        if ((pressed & 1) != 0 || (footer && x < 128)) command.primary(cursorX, cursorY);
    }

    private void schematicInput(SelectGesture.Sample input, int touch, float seconds, boolean touching) {
        int pressed = input.pressed();
        if ((pressed & 2) != 0) {
            schematics.interrupt(touching);
            schematics.backWorld();
            return;
        }
        if ((pressed & (1 << 10)) != 0 && cursorX >= 0) {
            inspectMenu.show(cursorX, cursorY);
            schematics.interrupt(touching);
            return;
        }
        if ((pressed & (1 << 11)) != 0) {
            if (schematics.copying()) tools = true;
            else schematics.transformMenu();
            schematics.interrupt(touching);
            return;
        }
        panFromStick(seconds);
        if (input.zoomStep() != 0) changeZoom(input.zoomStep());
        if (schematics.captured()) {
            var selected = pick(Arm11HidInput.touch());
            if (selected != null) {
                setCursor(selected.x(), selected.y());
                schematics.extend(cursorX, cursorY);
            }
            return;
        }
        moveCursor(input, previousInputTime);
        int x = touch & 0xffff, y = touch >>> 16;
        if (touch >= 0 && y >= 216) {
            if (schematics.copying()) {
                if (x < 160) applySchematicAction();
                else schematics.backWorld();
            } else {
                switch (x / 64) {
                    case 0 -> schematics.rotate(1);
                    case 1 -> schematics.rotate(-1);
                    case 2 -> schematics.transformMenu();
                    case 3 -> applySchematicAction();
                    case 4 -> schematics.backWorld();
                    default -> {}
                }
            }
            return;
        }
        if (touch >= 0 && y < 192) {
            var selected = pick(touch);
            if (selected != null) {
                setCursor(selected.x(), selected.y());
                schematics.beginTouch(cursorX, cursorY);
            }
            return;
        }
        if ((pressed & SelectGesture.L) != 0) schematics.rotate(1);
        if ((pressed & SelectGesture.R) != 0) schematics.rotate(-1);
        if ((pressed & 1) != 0) applySchematicAction();
    }

    private void applySchematicAction() {
        var unit = Vars.player == null ? null : Vars.player.unit();
        if (cursorX < 0 || cursorY < 0) return;
        var queued = schematics.worldAction(unit, cursorX, cursorY);
        if (!queued.isEmpty()) planQueue.remember(unit, queued);
    }

    private boolean targetActive() {
        return link.active() || dropTarget != null;
    }

    private void beginTarget(boolean touching) {
        targetReturnX = cursorX;
        targetReturnY = cursorY;
        draft.interrupt(touching);
        requireNeutralStick = true;
    }

    private void closeTarget() {
        link.close();
        dropTarget = null;
        setCursor(targetReturnX, targetReturnY);
    }

    private void targetInput(SelectGesture.Sample input, int touch, float seconds) {
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        if ((input.pressed() & 2) != 0 || (footer && x >= 160)) {
            closeTarget();
            return;
        }
        if (drawn == null) return;
        panFromStick(seconds);
        int oldX = cursorX, oldY = cursorY;
        moveCursor(input, previousInputTime);
        if (touch >= 0 && y < 192) {
            var selected = pick(touch);
            if (selected != null) setCursor(selected.x(), selected.y());
            return;
        }
        if (oldX != cursorX || oldY != cursorY || ((input.pressed() & 1) == 0 && !(footer && x < 160))) return;
        boolean confirmed = dropTarget != null ? dropTarget.confirm(Vars.world.tile(cursorX, cursorY))
            : link.confirm(linkTarget());
        if (confirmed) closeTarget();
    }

    private Building linkTarget() {
        return UpstreamNativeInspectMenu.visibleBuilding(Vars.world.tile(cursorX, cursorY));
    }

    private void cameraAction(UpstreamNativeCameraMenu.Action action) {
        switch (action) {
            case ZOOM_OUT -> changeZoom(-1);
            case ZOOM_IN -> changeZoom(1);
            case RESET -> {
                restore();
                camera.restoreZoom(1f);
                saveZoom();
            }
            case FOLLOW -> {
                camera.follow();
                resumeFollow = true;
                requireNeutralStick = true;
            }
            case CORE -> UpstreamNativeCameraMenu.centreOnCore(camera);
            case FACTOR -> {}
        }
        var endpoints = draft.endpoints();
        String staged = endpoints == null ? "none"
            : endpoints.startX() + "," + endpoints.startY() + "-" + endpoints.endX() + "," + endpoints.endY();
        System.out.println("UPSTREAM_NATIVE_CAMERA action=" + action + " factor=" + camera.zoom()
            + " follow=" + camera.following() + " draft=" + staged);
    }

    private void changeZoom(int direction) {
        restore();
        camera.stepZoom(direction);
        saveZoom();
        var view = camera.snapshot();
        System.out.println("UPSTREAM_LINKED_WORLD_ZOOM factor=" + camera.zoom()
            + " span=" + view.width() / Vars.tilesize + "x" + view.height() / Vars.tilesize);
    }

    private void saveZoom() {
        if (Core.settings != null && Core.settings.getFloat(zoomSetting, 1f) != camera.zoom()) {
            Core.settings.put(zoomSetting, camera.zoom());
            Core.settings.forceSave();
        }
    }

    PilotCommand pilotCommand() {
        return blocksGameplay() ? PilotCommand.IDLE : pilot;
    }

    private PilotCommand pilotInput(SelectGesture.Sample buttons, boolean stylusAim) {
        var aim = stylusAim && pilotContact.captured() && drawn != null
            ? aimPoint(Arm11HidInput.touch()) : null;
        int axes = Arm11HidInput.axes() >>> 16;
        int x = (byte)axes, y = (byte)(axes >> 8);
        if (x * x + y * y <= 20 * 20) {
            requireNeutralStick = false;
            x = y = 0;
        } else if (requireNeutralStick) {
            x = y = 0;
        }
        boolean fire = aim != null || (buttons.held() & SelectGesture.R) != 0;
        boolean boost = (buttons.held() & SelectGesture.L) != 0;
        if (aim == null && x == 0 && y == 0 && !fire && !boost) return PilotCommand.IDLE;
        return new PilotCommand(x / 127f, y / 127f, aim, fire, boost);
    }

    private LinkedWorldCamera.WorldPoint aimPoint(int packedTouch) {
        if (pick(packedTouch) == null) return null;
        return drawn.touchWorld(packedTouch & 0xffff, packedTouch >>> 16);
    }

    private boolean usesDraft() {
        return tool != UpstreamNativeDraftPlanner.Tool.INSPECT && tool != UpstreamNativeDraftPlanner.Tool.PILOT;
    }

    private LinkedWorldCamera.TileTarget pick(int packedTouch) {
        if (packedTouch < 0) return null;
        int x = packedTouch & 0xffff, y = packedTouch >>> 16;
        if (y >= 192 && (x < 80 || x >= 232)) return null;
        return drawn.touchTile(x, y, Vars.world.width(), Vars.world.height());
    }

    private void setTab(GameplayTabs next) {
        if (next == tab) return;
        tab = next;
        System.out.println("UPSTREAM_NATIVE_TAB tab=" + tab);
    }

    private void worldFooter(int x) {
        if (tool == UpstreamNativeDraftPlanner.Tool.INSPECT) {
            if (x < 128 && cursorX >= 0) inspectMenu.show(cursorX, cursorY);
            if (x >= 128 && x < 192) showWorldTools();
            return;
        }
        if (tool == UpstreamNativeDraftPlanner.Tool.PILOT) {
            if (x >= 128 && x < 192) showWorldTools();
            if (x >= 256) selectTool(UpstreamNativeDraftPlanner.Tool.INSPECT);
            return;
        }
        switch (x / 64) {
            case 0 -> rotate(-1);
            case 1 -> rotate(1);
            case 2 -> showWorldTools();
            case 3 -> {
                if (draft.endpoints() == null && cursorX >= 0) anchor();
                else primaryAction();
            }
            case 4 -> cancelPlacement();
            default -> {}
        }
    }

    private void showWorldTools() {
        tools = true;
        secondToolPage = false;
        toolFocus = 0;
        System.out.println("UPSTREAM_NATIVE_WORLD_TOOLS open=true page=primary");
    }

    private void worldToolsInput(int pressed, int touch) {
        int y = touch >>> 16;
        if ((pressed & (SelectGesture.L | SelectGesture.R)) != 0 || (touch >= 0 && y >= 216)) {
            secondToolPage = !secondToolPage;
            toolFocus = 0;
            return;
        }
        int dx = ((pressed & right) != 0 ? 1 : 0) - ((pressed & left) != 0 ? 1 : 0);
        int dy = ((pressed & down) != 0 ? 2 : 0) - ((pressed & up) != 0 ? 2 : 0);
        int count = secondToolPage ? moreWorldActions.length : mainWorldActions.length;
        toolFocus = Mathf.clamp(toolFocus + dx + dy, 0, count - 1);
        if ((pressed & ((1 << 1) | (1 << 11))) != 0) {
            tools = false;
            return;
        }
        var action = worldToolSelection(secondToolPage, toolFocus, pressed, touch);
        if (action == null || (action.needsRecipe && recipe == null)) return;
        switch (action) {
            case CAMERA -> cameraMenu.show();
            case COPY -> {
                if (!Vars.state.rules.schematicsAllowed) return;
                command.leave();
                schematics.beginCopy();
            }
            case SCHEMATICS -> schematics.showLibrary();
            case COMMAND -> {
                schematics.leaveWorld();
                draft.cancel();
                command.enter();
            }
            case INSPECT_HERE -> {
                if (cursorX < 0 || cursorY < 0) return;
                inspectMenu.show(cursorX, cursorY);
            }
            case QUEUE -> planQueue.show();
            default -> selectTool(action.tool);
        }
        tools = false;
    }

    static WorldAction worldToolSelection(boolean secondPage, int focus, int pressed, int touch) {
        var actions = secondPage ? moreWorldActions : mainWorldActions;
        if (touch >= 0) {
            int x = touch & 0xffff, y = (touch >>> 16) - 52;
            if (x < 320 && y >= 0 && y < 40 * (actions.length / 2)) {
                return actions[y / 40 * 2 + x / 160];
            }
            return null;
        }
        return (pressed & 1) != 0 && focus >= 0 && focus < actions.length ? actions[focus] : null;
    }

    private void selectRecipe(Block block) {
        recipe = block;
        rotation = block.planRotation(rotation);
        selectTool(UpstreamNativeDraftPlanner.Tool.SINGLE);
        draft.cancel();
        setTab(GameplayTabs.WORLD);
        recipeOpenedWorld = true;
        System.out.println("UPSTREAM_NATIVE_RECIPE name=" + block.name + " staged=false");
    }

    private void selectTool(UpstreamNativeDraftPlanner.Tool next) {
        schematics.leaveWorld();
        command.leave();
        if (tool != next) {
            tool = next;
            draft.cancel();
            pilotContact.interrupt((Arm11HidInput.held() & stylus) != 0);
            System.out.println("UPSTREAM_NATIVE_TOOL name=" + tool);
        }
    }

    private void cancelPlacement() {
        if (draft.endpoints() != null) draft.cancel();
        else selectTool(UpstreamNativeDraftPlanner.Tool.INSPECT);
    }

    private void rotate(int step) {
        if (tool != UpstreamNativeDraftPlanner.Tool.REMOVE && tool != UpstreamNativeDraftPlanner.Tool.REBUILD
                && recipe != null && recipe.rotate) {
            rotation = Math.floorMod(rotation + step, 4);
        }
    }

    private boolean eligible(Unit unit, BuildPlan plan) {
        return unit != null && unit.canBuild()
            && (plan.breaking ? Build.validBreak(unit.team(), plan.x, plan.y) : plan.placeable(unit.team()));
    }

    private void primaryAction() {
        if (cursorX < 0 || draft.captured()) return;
        if (draft.endpoints() == null) {
            anchor();
            if (tool != UpstreamNativeDraftPlanner.Tool.SINGLE) return;
        }
        var unit = Vars.player.unit();
        var plans = UpstreamNativeDraftPlanner.plans(tool, recipe, rotation, draft.endpoints());
        var added = new Seq<BuildPlan>();
        for (var plan : plans) {
            if (!eligible(unit, plan)) continue;
            if (!plan.breaking) plan.block.onNewPlan(plan);
            UpstreamLiveBuildControls.queuePlan(unit, plan, plan.breaking ? Vars.player.selectedBlock : plan.block, plan.rotation);
            added.add(plan);
        }
        System.out.println("UPSTREAM_NATIVE_DRAFT submit=" + tool + " plans=" + added.size);
        if (!added.isEmpty()) {
            planQueue.remember(unit, added);
            draft.cancel();
        }
    }

    private void anchor() {
        draft.anchor(cursorX, cursorY);
        resumeFollow = false;
    }

    private void reportMapReturn() {
        restoreStatusTools();
        System.out.println("UPSTREAM_LINKED_MAP_RETURN worldFactor=" + camera.zoom());
    }

    private void panFromStick(float seconds) {
        int axes = Arm11HidInput.axes();
        float x = (byte)(axes >> 16) / 127f;
        float y = (byte)(axes >> 24) / 127f;
        float length = (float)Math.sqrt(x * x + y * y);
        float deadZone = sessionMenu.controls().stickDeadZone();
        if (length <= deadZone) {
            requireNeutralStick = false;
            return;
        }
        if (requireNeutralStick) return;
        float speed = 160f * seconds * (Math.min(1f, length) - deadZone) / ((1f - deadZone) * length);
        camera.pan(x * speed, y * speed, Vars.world.width(), Vars.world.height());
    }

    private void moveCursor(SelectGesture.Sample input, long now) {
        suppressedCursorDirections &= input.held();
        int held = input.held() & dpad & ~suppressedCursorDirections;
        int pressed = input.pressed() & dpad & ~suppressedCursorDirections;
        int move = 0;
        if (held != heldCursorDirections) {
            heldCursorDirections = held;
            nextCursorRepeat = now + sessionMenu.controls().repeatDelay();
            move = pressed;
        } else if (held != 0 && now >= nextCursorRepeat) {
            nextCursorRepeat = now + sessionMenu.controls().repeatInterval();
            move = held;
        }
        int dx = ((move & right) != 0 ? 1 : 0) - ((move & left) != 0 ? 1 : 0);
        int dy = ((move & up) != 0 ? 1 : 0) - ((move & down) != 0 ? 1 : 0);
        if (dx != 0 || dy != 0) {
            setCursor(Mathf.clamp(cursorX + dx, 0, Vars.world.width() - 1),
                Mathf.clamp(cursorY + dy, 0, Vars.world.height() - 1));
            if (!targetActive()) {
                if (schematics.worldActive()) schematics.extend(cursorX, cursorY);
                else draft.extend(cursorX, cursorY);
            }
        }
    }

    private void setCursor(int x, int y) {
        if (cursorX == x && cursorY == y) return;
        cursorX = x;
        cursorY = y;
        System.out.println("UPSTREAM_LINKED_WORLD_CURSOR x=" + x + " y=" + y + " factor=" + camera.zoom());
    }

    void controlGroupSave(Supplier<String> load, Consumer<String> save) {
        worldControlGroups = load;
        command.groupChanges(save);
    }

    LinkedWorldCamera.View view(float x, float y) {
        restore();
        long now = System.nanoTime();
        float elapsed = previousPingFrame == 0 ? 1f : Math.min(Vars.maxDeltaClient, (now - previousPingFrame) * 60e-9f);
        previousPingFrame = now;
        UpstreamWorldPings.advance(elapsed);
        if (worldTiles != Vars.world.tiles) {
            worldTiles = Vars.world.tiles;
            framePacing.reset();
            if (map.open()) map.close();
            link.close();
            dropTarget = null;
            inspectMenu.reset();
            keyboard.dismiss();
            sessionMenu.closeSubmenus();
            status.resetPanels();
            returnToStatusTools = false;
            schematics.reset();
            build.closeDetails();
            command.reset();
            if (worldControlGroups != null) command.restoreGroups(worldControlGroups.get());
            camera.follow();
            cursorX = cursorY = -1;
            selectTool(UpstreamNativeDraftPlanner.Tool.INSPECT);
            planQueue.reset();
        }
        if (!command.staged() && (draft.endpoints() == null || resumeFollow)) camera.followPlayer(x, y);
        if (cursorX < 0 || cursorX >= Vars.world.width() || cursorY >= Vars.world.height()) {
            cursorX = Mathf.clamp(Math.round(x / Vars.tilesize), 0, Vars.world.width() - 1);
            cursorY = Mathf.clamp(Math.round(y / Vars.tilesize), 0, Vars.world.height() - 1);
        }
        drawn = camera.snapshot();
        return drawn;
    }

    float zoom() {
        return camera.zoom();
    }

    private boolean localPanelOpen() {
        return keyboard.open() || chat.open() || build.detailsOpen() || tools || planQueue.open() || sessionMenu.open()
            || status.panelOpen() || cameraMenu.open() || inspectMenu.open() || schematics.panelOpen() || command.panelOpen();
    }

    private UpstreamNativeBindings.Context bindingContext(boolean panel, boolean localPanel, boolean mapOpen) {
        if (panel || localPanel || map.optionsOpen()) return null;
        if (mapOpen) return UpstreamNativeBindings.Context.MAP;
        return switch (tab) {
            case WORLD -> UpstreamNativeBindings.Context.WORLD;
            case BUILD -> UpstreamNativeBindings.Context.BUILD;
            case STATUS -> UpstreamNativeBindings.Context.STATUS;
        };
    }

    boolean blocksGameplay() {
        return map.open() || localPanelOpen();
    }

    int movementAxes() {
        int axes = Arm11HidInput.axes() & 0xffff;
        if (!requireNeutralPad) return movement == null ? axes : movement.movementAxes(axes);
        int x = (byte)axes, y = (byte)(axes >> 8);
        if (x * x + y * y <= 20 * 20) requireNeutralPad = false;
        return 0;
    }

    boolean worldVisibleBelow() {
        return tab == GameplayTabs.WORLD && (targetActive() || !blocksGameplay());
    }

    void drawSelectionRange() {
        if (tool == UpstreamNativeDraftPlanner.Tool.INSPECT && tab == GameplayTabs.WORLD && !blocksGameplay()
                && !targetActive() && !schematics.worldActive() && !command.active()) {
            UpstreamNativeRangeOverlay.draw(Vars.world.tile(cursorX, cursorY));
        }
    }

    void drawConstructionResources(UpstreamTerrainRenderProbe target) {
        if (Vars.player == null) return;
        var team = Vars.player.team();
        var core = team.core();
        UpstreamNativeResourceCounts.construction(Vars.player.unit(), core == null ? null : core.items,
            constructionResources);
        if (constructionResources.size != 0) {
            target.linkedConstructionResources(constructionResources.items, constructionResources.size / 2);
        }
    }

    void drawControls(UpstreamTerrainRenderProbe target, UpstreamWorldLabel.Target worldLabel) {
        drawControlsPane(target, worldLabel);
        String alert = status.alerts().active(previousInputTime);
        if (alert != null) target.linkedAlert(alert, worldVisibleBelow() && !targetActive());
    }

    private void drawControlsPane(UpstreamTerrainRenderProbe target, UpstreamWorldLabel.Target worldLabel) {
        if (keyboard.open()) {
            target.linkedKeyboard(keyboard.labels(), keyboard.focus(), keyboard.fits());
            return;
        }
        if (chat.open()) {
            chat.draw(target);
            return;
        }
        if (build.detailsOpen()) {
            build.drawDetails(target);
            target.linkedTabs(-1);
            return;
        }
        if (worldVisibleBelow() && drawn != null) pings.draw(0f, 192f / drawn.height(), worldLabel);
        if (targetActive()) {
            target.linkedWorldControls(zoom(), camera.following(), cursorX * Vars.tilesize,
                cursorY * Vars.tilesize, Vars.tilesize, false);
            if (dropTarget != null) {
                String reason = dropTarget.unavailable(Vars.world.tile(cursorX, cursorY));
                String label = "Drop " + dropTarget.cargo().content().localizedName + "  /  " + cursorX + ", " + cursorY;
                target.linkedTargetFooter(reason == null ? label : reason, "Drop", reason == null);
            } else {
                var other = linkTarget();
                String reason = link.unavailable(other);
                target.linkedTargetFooter(reason == null ? link.label(other) : reason,
                    reason == null ? link.action(other) : "Link", reason == null);
            }
            target.linkedTabs(-1);
            return;
        }
        if (command.panelOpen()) {
            command.drawPanel(target, drawn);
            target.linkedTabs(-1);
            return;
        }
        if (schematics.panelOpen()) {
            schematics.draw(target);
            target.linkedTabs(-1);
            return;
        }
        if (inspectMenu.open()) {
            inspectMenu.draw(target, draft.endpoints() != null, previousInputTime);
            target.linkedTabs(-1);
            return;
        }
        if (cameraMenu.open()) {
            cameraMenu.draw(target, camera);
            target.linkedTabs(-1);
            return;
        }
        if (sessionMenu.open()) {
            sessionMenu.draw(target, !multiplayer && !hosting && Vars.state.isPaused());
            target.linkedTabs(-1);
            return;
        }
        if (status.waves().open()) {
            status.waves().draw(target);
            target.linkedTabs(-1);
            return;
        }
        if (status.alerts().open()) {
            status.alerts().draw(target);
            target.linkedTabs(-1);
            return;
        }
        if (status.submenuOpen()) {
            status.drawSubmenu(target, multiplayer);
            target.linkedTabs(-1);
            return;
        }
        if (map.open()) {
            map.draw(target);
            if (!map.optionsOpen()) drawBindingHint(target, UpstreamNativeBindings.Context.MAP, 26);
            return;
        }
        if (planQueue.open()) {
            planQueue.draw(target);
            target.linkedTabs(-1);
            return;
        }
        switch (tab) {
            case STATUS -> status.draw(target, zoom(), sessionMenu.controls().bindings());
            case BUILD -> build.draw(target, zoom());
            case WORLD -> {
                if (!tools && command.active() && drawn != null) {
                    command.drawWorld(target, drawn, cursorX, cursorY, zoom(), camera.following());
                } else if (!tools && schematics.worldActive() && drawn != null) {
                    schematics.drawWorld(target, drawn, Vars.player.unit(), cursorX, cursorY, camera.following(), zoom());
                } else {
                    int eligible = tools ? 0 : drawWorldControls(target);
                    target.linkedWorldFooter(tool.ordinal(), draft.endpoints() != null, eligible, tools,
                        recipe != null, toolFocus, previousInputTime < zoomHintUntil, secondToolPage,
                        Vars.state.rules.schematicsAllowed);
                }
            }
        }
        target.linkedTabs(tools ? -1 : tab.ordinal());
        if (!tools && !schematics.worldActive() && tab != GameplayTabs.STATUS) {
            drawBindingHint(target, bindingContext(false, false, false), tab == GameplayTabs.BUILD ? 201 : 26);
        }
    }

    private void drawBindingHint(UpstreamTerrainRenderProbe target, UpstreamNativeBindings.Context context, int top) {
        var controls = sessionMenu.controls();
        String hint = controls.bindings().hint(context, tab == GameplayTabs.WORLD && !map.open() && controls.leftHanded(),
            tool == UpstreamNativeDraftPlanner.Tool.INSPECT, command.active());
        if (!hint.isEmpty()) target.linkedBindingHint(hint, top);
    }

    private int drawWorldControls(UpstreamTerrainRenderProbe target) {
        int count = 0;
        var unit = Vars.player.unit();
        preview.clear();
        refreshPreview();
        for (var plan : previewPlans) {
            boolean allowed = eligible(unit, plan);
            if (allowed) count++;
            if (plan.breaking && !allowed) continue;
            var block = plan.breaking ? Vars.world.tile(plan.x, plan.y).block() : plan.block;
            int x = Math.round(plan.x * Vars.tilesize + block.offset);
            int y = Math.round(plan.y * Vars.tilesize + block.offset);
            int radius = block.size * Vars.tilesize / 2;
            if (x + radius < drawn.left() || x - radius >= drawn.left() + drawn.width()
                || y + radius < drawn.bottom() || y - radius >= drawn.bottom() + drawn.height()) continue;
            preview.add(x);
            preview.add(y);
            preview.add(block.size * Vars.tilesize);
            preview.add(plan.breaking ? 2 : allowed ? 1 : 0);
        }
        if (preview.size > 0) target.linkedDraft(preview.items, preview.size / 4);
        boolean placing = usesDraft()
            && tool != UpstreamNativeDraftPlanner.Tool.REMOVE && tool != UpstreamNativeDraftPlanner.Tool.REBUILD;
        float offset = placing && recipe != null ? recipe.offset : 0f;
        int size = placing && recipe != null ? recipe.size : 1;
        target.linkedWorldControls(zoom(), camera.following(), cursorX * Vars.tilesize + offset,
            cursorY * Vars.tilesize + offset, size * Vars.tilesize);
        return count;
    }

    private void refreshPreview() {
        var endpoints = draft.endpoints();
        if (endpoints == null) {
            previewEndpoints = null;
            previewPlans.clear();
            return;
        }
        int tiles = Vars.world.tileChanges, floors = Vars.world.floorChanges;
        if (endpoints.equals(previewEndpoints) && tool == previewTool && recipe == previewRecipe
                && rotation == previewRotation && tiles == previewTiles && floors == previewFloors) return;
        previewPlans = UpstreamNativeDraftPlanner.plans(tool, recipe, rotation, endpoints);
        previewEndpoints = endpoints;
        previewTool = tool;
        previewRecipe = recipe;
        previewRotation = rotation;
        previewTiles = tiles;
        previewFloors = floors;
    }

    void frameDrawn() {
        if (!reportedFrame) {
            reportedFrame = true;
            System.out.println("UPSTREAM_LINKED_WORLD_READY top=400x240 bottom=320x192 factor=" + camera.zoom());
        }
        if (presentedZoom != camera.zoom()) {
            presentedZoom = camera.zoom();
            System.out.println("UPSTREAM_LINKED_WORLD_PRESENT factor=" + presentedZoom);
        }
        if (frameLog.enabled()) sampleFramePacing();
    }

    private void sampleFramePacing() {
        if (!worldVisibleBelow() || !Vars.state.isGame() || Vars.state.isPaused() || Vars.state.gameOver) {
            framePacing.reset();
            return;
        }
        String mode = Vars.net.client() ? "client" : Vars.net.server() ? "host" : "offline";
        var sample = framePacing.frame(zoom(), mode, System.nanoTime(), UpstreamTerrainRenderProbe.linearFreeBytes());
        if (sample == null) return;

        int turrets = 0, loadedBelts = 0;
        for (var building : Groups.build) {
            if (building.block instanceof Turret) turrets++;
            if ((building instanceof ConveyorBuild conveyor && conveyor.len > 0)
                    || (building instanceof DuctBuild duct && duct.current != null)) loadedBelts++;
        }
        frameLog.append("UPSTREAM_LINKED_PERF mode=" + mode + " zoom=" + zoom()
            + " frames=" + UpstreamLinkedFramePacing.windowSize + " fps_milli=" + sample.fpsMilli()
            + " elapsed_us=" + sample.elapsedNanos() / 1000 + " p95_us=" + sample.p95Nanos() / 1000
            + " max_us=" + sample.maxNanos() / 1000 + " min_linear_free=" + sample.minLinearBytes()
            + " camera=" + (int)drawn.left() + "," + (int)drawn.bottom()
            + " wave=" + Vars.state.wave + " enemies=" + Vars.state.enemies + " units=" + Groups.unit.size()
            + " buildings=" + Groups.build.size() + " turrets=" + turrets + " loaded_belts=" + loadedBelts);
    }

    private void restore() {
        if (!restored && Core.settings != null) {
            camera.restoreZoom(Core.settings.getFloat(zoomSetting, 1f));
            restored = true;
        }
    }
}
