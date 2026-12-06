import port.input.LinkedWorldCamera;
import port.input.Arm11HidInput;
import port.input.SelectGesture;
import port.input.PilotCommand;
import port.render.UpstreamCrackAtlas;
import port.render.UpstreamFluidAtlas;
import port.render.UpstreamLabelText;
import port.render.UpstreamWorldLabel;
import arc.Core;
import arc.Events;
import arc.Settings;
import arc.audio.Audio;
import arc.files.Fi;
import arc.graphics.Camera;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.math.Mathf;
import arc.math.geom.Vec2;
import arc.mock.MockAudio;
import arc.struct.IntSet;
import arc.struct.ObjectSet;
import arc.struct.Seq;
import arc.util.Time;
import arc.util.Strings;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntFunction;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.content.Items;
import mindustry.content.Planets;
import mindustry.content.TechTree;
import mindustry.content.TechTree.TechNode;
import mindustry.core.UI;
import mindustry.core.GameState.State;
import mindustry.core.World;
import mindustry.entities.bullet.BulletType;
import mindustry.game.EventType.BlockBuildEndEvent;
import mindustry.game.EventType.Trigger;
import mindustry.game.EventType.ResetEvent;
import mindustry.game.EventType.WaveEvent;
import mindustry.game.Gamemode;
import mindustry.graphics.Layer;
import mindustry.graphics.Pal;
import mindustry.maps.Map;
import mindustry.gen.BlockUnitc;
import mindustry.gen.Building;
import mindustry.gen.Groups;
import mindustry.gen.Payloadc;
import mindustry.gen.Tankc;
import mindustry.gen.Unit;
import mindustry.gen.UnitWaterMove;
import mindustry.type.ItemSeq;
import mindustry.type.Planet;
import mindustry.type.Sector;
import mindustry.type.UnitType;
import mindustry.type.Category;
import mindustry.world.Block;
import mindustry.world.blocks.ConstructBlock.ConstructBuild;
import mindustry.world.blocks.defense.Wall;
import mindustry.world.blocks.defense.turrets.BaseTurret;
import mindustry.world.blocks.logic.CanvasBlock.CanvasBuild;
import mindustry.world.blocks.logic.LogicDisplay.LogicDisplayBuild;
import mindustry.world.blocks.payloads.UnitPayload;
import mindustry.world.blocks.payloads.PayloadConveyor.PayloadConveyorBuild;
import mindustry.world.blocks.units.UnitFactory;

/** Graphical offline single-player Mindustry v160.8 ARM11 entry point on Ground Zero. */
public final class UpstreamSinglePlayerApp {
    private static final long FRAME_NS = 16_666_667L;
    private static final float DEAD_ZONE = 20f / 127f;
    private static final float STOP_SPEED = 0.03f;
    private static final int CAMPAIGN_ROWS = 6;
    private static final int CAMPAIGN_RIGHT = 1 << 4, CAMPAIGN_LEFT = 1 << 5;
    private static final int CAMPAIGN_UP = 1 << 6, CAMPAIGN_DOWN = 1 << 7;
    private static final Gamemode[] CUSTOM_MODES = {
        Gamemode.survival, Gamemode.sandbox, Gamemode.attack, Gamemode.pvp
    };
    private static final LinkedWorldCamera.View CAMPAIGN_MENU_VIEW = new LinkedWorldCamera.View(
        0, 0, 20 * Vars.tilesize, 12 * Vars.tilesize, Vars.tilesize);
    private static final LinkedWorldCamera.View TITLE_VIEW = new LinkedWorldCamera.View(
        0, 0, 20 * Vars.tilesize, 12 * Vars.tilesize, Vars.tilesize);
    private final AudioHooks audio;
    private final UpstreamTerrainRenderProbe target = new UpstreamTerrainRenderProbe(false, true);
    private final UpstreamWorldMessageHud worldMessages = new UpstreamWorldMessageHud();
    private final UpstreamBuildingLayers buildingLayers = new UpstreamBuildingLayers();
    private final UpstreamBuildingPowerHud buildingPowerHud = new UpstreamBuildingPowerHud();
    private final UpstreamBuildingLiquidHud buildingLiquidHud = new UpstreamBuildingLiquidHud();
    private final UpstreamBuildingBasicBars buildingBasicBars = new UpstreamBuildingBasicBars();
    private final UpstreamBuildingSpecificBars buildingSpecificBars = new UpstreamBuildingSpecificBars();
    private final UpstreamAssemblerInspection assemblerInspection = new UpstreamAssemblerInspection();
    private UpstreamLiveBuildControls buildingControls = createBuildControls();
    private final UpstreamWeatherLayers weatherLayers = new UpstreamWeatherLayers();
    private final Runnable drawWeatherUnder = weatherLayers::drawUnder;
    private final Runnable drawEntities = this::drawEntities;
    private final Runnable drawLinkedWorld = () -> drawEntities(false);
    private UpstreamLinkedWorldView linkedView = UpstreamLinkedWorldView.activate(false);
    private boolean nativePauseOwned;
    private final Runnable drawLinkedControls = this::drawLinkedControls;
    private final Runnable drawLinkedTopOverlay = this::drawLinkedTopOverlay;
    private final UpstreamWorldLabel.Target worldLabel = this::drawWorldLabel;
    private final Vec2 moveInput = new Vec2();
    private final UpstreamOfflineWeaponInput weaponInput = new UpstreamOfflineWeaponInput();
    private Unit reportedControl;
    private final ObjectSet<UnitType> loadedUnitGraphics = new ObjectSet<>();
    private final ObjectSet<BulletType> loadedBulletGraphics = new ObjectSet<>();

    private UpstreamSinglePlayerSession session;
    private UpstreamTerrainDrawProbe.Viewport viewport;
    private boolean rendererReady;
    private boolean buildingBarResetInstalled;
    private boolean interfaceGraphicsReady;
    private Unit controlled;
    private Fi campaignSlot;
    private UpstreamAcceleratorFlight acceleratorFlight;
    private boolean pickerExitRequested;
    private boolean returnToTitleRequested;
    private boolean editorPlaytesting, returnToEditorRequested;
    private int draws;
    private long previousVisualFrame;
    private float frameSeconds = 1f / 60f;
    private int lastLeft = -1, lastBottom = -1;
    private int lastCopper = -1;
    private boolean moving;
    private boolean reportedMinimap;
    private int minimapFrame;
    private final UpstreamMinimapView minimapView = new UpstreamMinimapView();
    private byte[] minimapViewTitle;
    private int[] minimapViewTitleCharacters;
    private byte[] minimapViewBack;
    private int[] minimapViewBackCharacters;
    private String inputDevice;
    private UpstreamLabelText.Label encodedLabel;
    private int[] encodedCharacters;
    private byte[] lastMenu;
    private Block lastPrimaryShortcut;
    private List<UpstreamObjectiveHud.Row> lastStatus;
    private int lastCoreItemCount = -1;
    private int lastCoreItemDrawn = -1;
    private final UpstreamCoreItems.Tracker coreItemTracker = new UpstreamCoreItems.Tracker();
    private final UpstreamPauseMenu pauseMenu = new UpstreamPauseMenu();
    private boolean pauseOpen;
    private boolean pausePlanetMapRequested;
    private int pauseAxis;
    private Fi sourceMap;
    private final UpstreamSettingsMenu settingsMenu = new UpstreamSettingsMenu();
    private boolean settingsOpen;
    private byte[][] statusLabels = new byte[0][];
    private int[][] statusCharacters = new int[0][];
    private List<UpstreamObjectiveHud.Row> lastObjectives;
    private byte[][] objectiveLabels = new byte[0][];
    private int[][] objectiveCharacters = new int[0][];
    private String lastBossText;
    private byte[] bossLabel = new byte[0];
    private int[] bossCharacters = new int[0];
    private String lastPositionText;
    private byte[] positionLabel = new byte[0];
    private int[] positionCharacters = new int[0];
    private final IntSet reportedEnemies = new IntSet();

    interface AudioHooks {
        default Audio open() { return new MockAudio(); }
        default void prepareWorld() {}
        default void leaveWorld() {}
        default void update(long now) {}
    }

    interface TitleJoin {
        boolean open(UpstreamWorldLoadProbe.ProbeApplication app, boolean atlasReady, Settings settings,
                     UpstreamSinglePlayerApp menus) throws IOException;
    }

    interface SessionHooks {
        default void open() throws IOException {}
        default void tick() {}
        default void beginWorldTransition() {}
        default void endWorldTransition() {}
        default void close() {}
        default boolean canHost() { return false; }
        default boolean hosting() { return false; }
        default void toggleHosting() throws IOException {}
    }

    private final SessionHooks sessionHooks;

    private UpstreamSinglePlayerApp(AudioHooks audio, SessionHooks sessionHooks) {
        this.audio = audio;
        this.sessionHooks = sessionHooks;
    }

    public static void main(String[] args) throws IOException {
        run(args, new AudioHooks() {});
    }

    static void run(String[] args, AudioHooks audio) throws IOException {
        run(args, audio, null, new SessionHooks() {});
    }

    static void run(String[] args, AudioHooks audio, TitleJoin join, SessionHooks hooks) throws IOException {
        try {
            new UpstreamSinglePlayerApp(audio, hooks).run(args, join);
        } catch (IOException | RuntimeException failure) {
            System.out.println("UPSTREAM_SP_ERROR " + failure.getClass().getName() + ": " + failure.getMessage());
            if (hooks.canHost()) failure.printStackTrace(System.out);
            throw failure;
        }
    }

    private void run(String[] args, TitleJoin join) throws IOException {
        int language = target.mountAssets();
        int bootInput = UpstreamSinglePlayerInput.poll();
        boolean customRequested = args.length == 0 && bootInput >= 0
            && (bootInput & UpstreamSinglePlayerInput.L_HELD) != 0;
        boolean editorRequested = customRequested && (bootInput & UpstreamSinglePlayerInput.CAMPAIGN_HELD) != 0;
        editorRequested |= args.length > 0 && args[0].equals("--editor");
        boolean databaseRequested = args.length > 0 && args[0].equals("--database");
        boolean titleRequested = args.length > 0 && args[0].equals("--title");
        boolean loadRequested = false;
        boolean campaignRequested = args.length == 0 && bootInput >= 0
            && (bootInput & UpstreamSinglePlayerInput.CAMPAIGN_HELD) != 0 && !customRequested;
        Fi mapFile = !editorRequested && !databaseRequested && !titleRequested && args.length >= 1
            ? new Fi(args[0]) : firstExisting("/romfs/maps/groundZero.msav", "/3ds/min3dstry/groundZero.msav");
        sourceMap = mapFile;
        Fi saveFile = !editorRequested && !databaseRequested && !titleRequested && args.length >= 2
            ? new Fi(args[1]) : new Fi("/3ds/min3dstry/singleplayer-save.msav");
        Fi atlas = firstExisting("/romfs/sprites.aatls", "/3ds/min3dstry/sprites.aatls");
        Fi mapDir = saveFile.parent() != null ? saveFile.parent() : new Fi("/3ds/min3dstry");
        var settings = UpstreamSinglePlayerSession.loadSettings(mapDir);
        // Upstream title services such as ServerGroup read these preferences before a world opens.
        Core.settings = settings;
        Fi preference = new Fi("/3ds/min3dstry/locale.txt");
        String requested = requestedLocale(preference, settings);

        Core.bundle = UpstreamInterfaceLocale.loadForStockClient(new Fi("/romfs/bundles/bundle"), language, requested);
        UI.loadColors();
        var locale = Core.bundle.getLocale();
        String bundleTag = locale.getLanguage().isEmpty() ? "en" : locale.toString();
        System.out.println("UPSTREAM_INTERFACE_LOCALE system=" + language + " bundle=" + bundleTag
            + " router=" + Core.bundle.get("block.router.name") + " copper=" + Core.bundle.get("item.copper.name"));

        UpstreamTerrainRenderProbe.installMapAtlas(() -> UpstreamTerrainDrawProbe.ensureAtlas(atlas, UpstreamFluidAtlas::load));
        try {
            Fi customSave = mapDir.child("custom-game-save.msav");
            Fi defaultSave = saveFile;
            while (true) {
                saveFile = defaultSave;
                if (titleRequested) {
                    var selection = chooseTitleAction(atlas, saveFile, () -> prepareSession(mapDir, bundleTag, settings), join, settings);
                    if (selection == null) return;
                    campaignRequested = selection.action() == TitleAction.campaign;
                    customRequested = selection.action() == TitleAction.custom;
                    editorRequested = selection.action() == TitleAction.editor;
                    loadRequested = selection.action() == TitleAction.load;
                    if (loadRequested) {
                        saveFile = selection.save();
                        System.out.println("UPSTREAM_TITLE_LOAD_SELECTED file=" + saveFile.name());
                    }
                }
                prepareSession(mapDir, bundleTag, settings);
                if (databaseRequested) {
                    loadInterfaceGraphics(atlas);
                    new UpstreamCoreDatabaseMenu(target).run();
                    return;
                }
                if (editorRequested) {
                    if (titleRequested && usesNativeUi()) {
                        if (!runTitleEditor(atlas, mapDir.child("maps"))) return;
                        continue;
                    }
                    var source = !titleRequested && args.length >= 2 ? new Fi(args[1]) : mapDir.child("editor-map.msav");
                    var output = !titleRequested && args.length >= 3 ? new Fi(args[2]) : null;
                    var editor = new UpstreamMapEditorApp(target, source, output, mapDir.child("maps"), usesNativeUi(),
                        linkedView == null ? null : this::runEditorPlaytest);
                    editor.open();
                    loadInterfaceGraphics(atlas);
                    editor.run(viewport);
                    return;
                }
                CustomGame custom = null;
                if (customRequested) {
                    var maps = UpstreamCustomGameMaps.discover(new Fi("/romfs/maps/default"), mapDir.child("maps"));
                    var saves = UpstreamCustomGameSaves.discover(Vars.saveDirectory, customSave);
                    if (!maps.isEmpty() || !saves.isEmpty()) {
                        loadInterfaceRenderer();
                        custom = chooseCustomGame(maps, saves);
                        if (custom == null) {
                            if (titleRequested && !pickerExitRequested) continue;
                            return;
                        }
                    } else if (titleRequested) {
                        if (chooseTitleRow(Core.bundle.get("maps.none"), "back") == -2) return;
                        continue;
                    }
                }
                List<UpstreamSinglePlayerSession.SectorSlot> sectorSaves =
                    args.length < 2 && custom == null && !loadRequested ? session.sectorSaves() : List.of();
                UpstreamCampaignResearch.installAutoUnlocks();
                boolean showCampaign = campaignRequested
                    || sectorSaves.stream().anyMatch(UpstreamSinglePlayerSession::needsCampaignRetry);
                if (showCampaign) sectorSaves = session.campaignSlots(sectorSaves);
                CampaignGame campaign = null;
                if (sectorSaves.size() == 1 && !showCampaign) {
                    var selected = sectorSaves.get(0);
                    System.out.println("UPSTREAM_CAMPAIGN_SELECTED slot=" + selected.file.name() + " source=single name=" + selected.sector.name());
                    campaign = new CampaignGame(selected, null);
                } else if (!sectorSaves.isEmpty()) {
                    campaign = chooseCampaign(sectorSaves, mapDir.child("campaign-select.txt"), atlas, null);
                    if (campaign == null) {
                        if (titleRequested && !pickerExitRequested) continue;
                        return;
                    }
                }
                try {
                    playWorld(atlas, loadRequested ? null : mapFile, saveFile, customSave, custom, campaign);
                } finally {
                    if (acceleratorFlight != null) {
                        acceleratorFlight.close();
                        acceleratorFlight = null;
                    }
                    sessionHooks.close();
                }
                if (!titleRequested || !returnToTitleRequested) return;
                returnToTitleRequested = false;
                campaignSlot = null;
                returnToTitle();
            }
        } finally {
            if (campaignSlot != null && !Vars.state.gameOver) {
                try {
                    session.save(campaignSlot);
                    System.out.println("UPSTREAM_CAMPAIGN_SAVED slot=" + campaignSlot.name());
                } catch (Throwable failure) {
                    System.out.println("UPSTREAM_CAMPAIGN_SAVE_ERROR "
                        + failure.getClass().getName() + ": " + failure.getMessage());
                }
            }
            try {
                if (session != null) session.shutdown();
            } finally {
                port.render.NativeMapAtlas.uninstall();
            }
            System.out.println("UPSTREAM_SP_EXIT");
        }
    }

    private void playWorld(Fi atlas, Fi mapFile, Fi saveFile, Fi customSave, CustomGame custom,
                           CampaignGame campaign) throws IOException {
        // Load the initial world before initializing world sprites to keep peak TeaVM heap bounded.
        if (campaign != null) {
            saveFile = openCampaign(campaign);
        } else if (custom == null) {
            session.start(mapFile, saveFile, null);
        } else {
            if (custom.map == null) {
                saveFile = custom.save;
                System.out.println("UPSTREAM_CUSTOM_GAME_SELECTED source=save file=" + saveFile.name());
                session.start(null, saveFile, "customgame-save");
            } else {
                saveFile = customSave;
                System.out.println("UPSTREAM_CUSTOM_GAME_SELECTED map=" + custom.map.file.name()
                    + " mode=" + custom.mode.name());
                Gamemode mode = session.startCustomGame(custom.map, custom.mode);
                System.out.println("UPSTREAM_CUSTOM_GAME_STARTED map=" + custom.map.file.name() + " mode=" + mode.name());
            }
        }
        loadInterfaceGraphics(atlas);
        weatherLayers.load();
        reportWeather();
        uploadMinimap();
        session.ensurePlayerSpawn();
        sessionHooks.open();
        campaignLoop:
        while (runMainLoop(saveFile)) {
            var origin = Vars.state.rules.sector;
            boolean defeated = Vars.state.gameOver;
            Sector globeFocus = pausePlanetMapRequested && target.campaignPlanetAvailable() ? origin : null;
            pausePlanetMapRequested = false;
            if (defeated) {
                session.saveCampaignDefeat(campaignSlot);
            } else {
                session.save(campaignSlot);
            }
            if (acceleratorFlight != null) {
                var flight = acceleratorFlight;
                flight.close();
                acceleratorFlight = null;
                campaignSlot = null;
                Sector destination = flight.destination();
                drawCampaignRows(Strings.stripColors(Core.bundle.get("loading")),
                    List.of(Strings.stripColors(destination.name())),
                    -1, false, false);
                sessionHooks.beginWorldTransition();
                try {
                    saveFile = session.landAccelerator(flight.request.source(), destination, flight.cargo);
                } finally {
                    sessionHooks.endWorldTransition();
                }
                campaignSlot = saveFile;
                resetWorldInput();
                previousVisualFrame = 0;
                weatherLayers.reset();
                reportWeather();
                System.out.println("UPSTREAM_ACCELERATOR_ARRIVAL planet=" + destination.planet.name
                    + " sector=" + destination.id);
                continue;
            }
            CampaignGame next;
            do {
                if (defeated && !showCampaignDefeat(origin)) break campaignLoop;
                System.out.println("UPSTREAM_CAMPAIGN_WORLD_MENU sector=" + origin.id);
                next = chooseCampaign(session.campaignSlots(session.sectorSaves(), origin), null, atlas, globeFocus);
                if (pickerExitRequested) break campaignLoop;
            } while (defeated && next == null);
            // Opening the selector replaces the bottom-screen labels even if the player returns to this sector.
            lastPrimaryShortcut = null;
            previousVisualFrame = 0;
            if (next == null || !defeated && next.slot().sector == origin) {
                if (globeFocus != null) System.out.println("UPSTREAM_CAMPAIGN_WORLD_RESUME sector=" + origin.id);
                continue;
            }
            saveFile = openCampaign(next);
            resetWorldInput();
            weatherLayers.reset();
            reportWeather();
        }
    }

    private void returnToTitle() {
        resetAfterWorld();
        System.out.println("UPSTREAM_TITLE_RETURN");
    }

    private boolean runEditorPlaytest(Map map, Gamemode requested) throws IOException {
        var editorView = linkedView;
        linkedView = UpstreamLinkedWorldView.activate(false);
        if (linkedView == null) {
            linkedView = editorView;
            throw new IOException("Native editor playtest is unavailable");
        }
        linkedView.editorPlaytest();
        editorPlaytesting = true;
        returnToEditorRequested = false;
        try {
            Gamemode mode = session.startCustomGame(map, requested);
            resetWorldInput();
            weatherLayers.load();
            reportWeather();
            uploadMinimap();
            System.out.println("UPSTREAM_EDITOR_PLAYTEST_START mode=" + mode.name());
            runMainLoop(null);
            return returnToEditorRequested;
        } finally {
            linkedView = editorView;
            nativePauseOwned = editorPlaytesting = false;
            resetAfterWorld();
        }
    }

    private void resetAfterWorld() {
        // A map editor started from the title may have no local player.
        if (Vars.player != null) Vars.player.clearUnit();
        resetWorldInput();
        pauseAxis = 0;
        previousVisualFrame = 0;
        weatherLayers.reset();
        UpstreamNotification.clear();
        audio.leaveWorld();
        Vars.logic.reset();
        session.application().runPosted();
    }

    private boolean runTitleEditor(Fi atlas, Fi mapsDirectory) throws IOException {
        var packagedMaps = UpstreamCustomGameMaps.discover(new Fi("/romfs/maps/default"), null);
        var picker = new UpstreamNativeEditorPicker(new Fi("/"), mapsDirectory, packagedMaps);
        System.out.println("UPSTREAM_NATIVE_EDITOR_PICKER bundled=" + packagedMaps.size());
        while (true) {
            port.input.Arm11HidInput.poll();
            while (picker.open()) {
                long nextFrame = System.nanoTime() + FRAME_NS;
                if (port.input.Arm11HidInput.poll() < 0) return false;
                int pressed = port.input.Arm11HidInput.pressed();
                int touch = (pressed & (1 << 20)) != 0 ? port.input.Arm11HidInput.touch() : -1;
                picker.input(pressed, touch);
                if (!picker.open()) break;
                target.beginLinked(TITLE_VIEW);
                try {
                    target.beginLinkedBottom();
                    picker.draw(target);
                } finally {
                    target.end();
                }
                while (System.nanoTime() < nextFrame) Thread.yield();
            }

            var selected = picker.choice();
            if (selected == null) return true;
            var previousEditor = Vars.editor;
            try {
                var editor = new UpstreamMapEditorApp(target, selected.source(), null, mapsDirectory, true, this::runEditorPlaytest);
                try {
                    if (selected.source() != null && !selected.source().exists()) throw new IOException("Map no longer exists");
                    editor.open();
                } catch (IOException | RuntimeException failure) {
                    System.out.println("UPSTREAM_NATIVE_EDITOR_OPEN_FAILED " + failure.getMessage());
                    picker.failedToOpen();
                    returnToTitle();
                    continue;
                }
                loadInterfaceGraphics(atlas);
                if (!editor.run(viewport)) return false;
                returnToTitle();
                return true;
            } finally {
                Vars.editor = previousEditor;
                Vars.state.data.unload();
            }
        }
    }

    private void prepareSession(Fi mapDir, String bundleTag, Settings settings) {
        if (session != null) return;
        session = UpstreamSinglePlayerSession.create(mapDir, bundleTag, new Fi("/romfs/planets"), settings,
            new Fi("/romfs/maps"), audio.open());
        if (linkedView != null) linkedView.controlGroupSave(session::controlGroups, session::controlGroups);
        Core.camera = new Camera();
        audio.prepareWorld();
        Events.on(BlockBuildEndEvent.class, event -> {
            if (event.tile == null) return;
            if (!event.breaking && event.tile.build != null) {
                System.out.println("UPSTREAM_SP_BUILT block=" + event.tile.block().name
                    + " x=" + event.tile.x + " y=" + event.tile.y
                    + " rotation=" + event.tile.build.rotation);
            } else if (event.breaking && event.tile.block() == Blocks.air) {
                System.out.println("UPSTREAM_SP_REMOVED x=" + event.tile.x + " y=" + event.tile.y);
            }
        });
        port.logic.UpstreamWorldMessages.install();
        UpstreamSectorCapture.install();
        if (!buildingBarResetInstalled) {
            buildingBarResetInstalled = true;
            Events.on(ResetEvent.class, event -> buildingSpecificBars.clear());
        }
        Events.on(WaveEvent.class, event -> {
            String warning = UpstreamGuardianWarning.find(Vars.state.rules, Vars.state.wave);
            if (warning != null) UpstreamNotification.show(warning, 5f);
        });
        Events.run(Trigger.teamCoreDamage, () ->
            UpstreamNotification.show(Core.bundle.get("coreattack"), 4f));
    }

    static String requestedLocale(Fi preference, Settings settings) {
        if (preference.exists() && !preference.isDirectory() && preference.length() <= 16) {
            String override = preference.readString("UTF-8").trim();
            if (!override.isEmpty()) return override;
        }
        return settings.get("locale", "") instanceof String locale ? locale : "";
    }

    private static Fi firstExisting(String primary, String fallback) {
        var first = new Fi(primary);
        return first.exists() ? first : new Fi(fallback);
    }

    private record CustomGame(Map map, Gamemode mode, Fi save) {}

    private record CampaignGame(UpstreamSinglePlayerSession.SectorSlot slot, UpstreamCampaignLoadout loadout) {}

    private CampaignGame chooseCampaign(List<UpstreamSinglePlayerSession.SectorSlot> slots, Fi automatic, Fi atlas,
                                        Sector globeFocus) throws IOException {
        if (slots.isEmpty()) return null;
        loadInterfaceRenderer();
        if (linkedView != null && (automatic == null || !automatic.exists())) {
            return chooseNativeCampaign(slots, atlas, globeFocus);
        }
        if (globeFocus != null) target.buildLabels(new byte[UpstreamTerrainRenderProbe.PALETTE_LABEL_COUNT]);
        while (!pickerExitRequested) {
            var selected = globeFocus == null ? chooseSector(slots, automatic, atlas)
                : chooseSectorOnGlobe(slots, globeFocus, atlas);
            if (selected == null) return null;
            if (selected.origin == null || selected.origin == selected.sector) return new CampaignGame(selected, null);
            var loadout = confirmLaunch(selected);
            if (loadout != null) return new CampaignGame(selected, loadout);
            automatic = null;
        }
        return null;
    }

    private Fi openCampaign(CampaignGame choice) throws IOException {
        var slot = choice.slot();
        // A failed load must never save the partially loaded world over the origin.
        campaignSlot = null;
        if (slot.origin != null) {
            String loading = Core.bundle.get("loading");
            String sector = Strings.stripColors(slot.sector.name());
            if (linkedView != null) drawCampaignRows(loading, List.of(sector), -1, false, false);
            else drawMenuRows(encodeMenuRows(new String[]{loading, sector}));
            System.out.println("UPSTREAM_CAMPAIGN_GENERATING planet=" + slot.sector.planet.name
                + " sector=" + slot.sector.id);
            long started = System.nanoTime();
            if (slot.timestamp < 0) {
                session.launchNewSector(slot.origin, slot.sector, slot.file, choice.loadout());
            } else {
                session.retryCampaignSector(slot, choice.loadout());
            }
            System.out.println("UPSTREAM_CAMPAIGN_GENERATION_DONE planet=" + slot.sector.planet.name
                + " sector=" + slot.sector.id + " elapsedMs=" + (System.nanoTime() - started) / 1_000_000);
        } else if (!session.start(null, slot.file, "campaign", slot.sector)) {
            throw new IOException("Unable to load campaign slot " + slot.file.name());
        }
        campaignSlot = slot.file;
        return campaignSlot;
    }

    private static UpstreamLiveBuildControls createBuildControls() {
        var controls = new UpstreamLiveBuildControls();
        controls.schematics().nameCapturesWith(UpstreamTerrainRenderProbe::readSchematicName,
            UpstreamTerrainRenderProbe::confirmSchematicReplacement);
        controls.schematics().editWith(UpstreamTerrainRenderProbe::editSchematicName,
            UpstreamTerrainRenderProbe::editSchematicDescription);
        controls.buildingConfig().editProcessorsWith(
            code -> UpstreamTerrainRenderProbe.editProcessorText(code, UpstreamProcessorConfiguration.APPLET_CHARACTERS),
            new Fi("/3ds/min3dstry/logic-clipboard.mlog"));
        return controls;
    }

    private void resetWorldInput() {
        buildingControls = createBuildControls();
        controlled = null;
        reportedControl = null;
        moving = false;
        inputDevice = null;
        minimapView.reset();
        lastLeft = lastBottom = -1;
        lastMenu = null;
        lastStatus = null;
        lastObjectives = null;
        lastBossText = null;
        lastPositionText = null;
        lastCoreItemCount = -1;
        lastCoreItemDrawn = -1;
        coreItemTracker.reset();
        reportedEnemies.clear();
        loadedUnitGraphics.clear();
        loadedBulletGraphics.clear();
    }

    private void reportWeather() {
        for (var state : Groups.weather) {
            System.out.println("UPSTREAM_SP_WEATHER name=" + state.weather().name);
        }
    }

    private record MenuRows(byte[][] labels, int[][] characters) {}

    private CustomGame chooseCustomGame(List<Map> maps, List<UpstreamCustomGameSaves.Slot> saves) {
        if (usesNativeUi()) return chooseNativeCustomGame(maps, saves);
        var modes = CUSTOM_MODES;
        int firstMap = saves.size();
        int count = firstMap + maps.size();
        int selected = 0, mode = 0, lastX = 0, lastY = 0, renderedRow = -1, renderedMode = -1;
        MenuRows rows = null;
        target.buildLabels(new byte[UpstreamTerrainRenderProbe.PALETTE_LABEL_COUNT]);
        System.out.println("UPSTREAM_CUSTOM_GAME_MENU maps=" + maps.size() + " saves=" + firstMap);
        // Consume the launcher's button edges before accepting menu input.
        UpstreamSinglePlayerInput.poll();
        while (true) {
            long nextFrame = System.nanoTime() + FRAME_NS;
            int input = UpstreamSinglePlayerInput.poll();
            if (input < 0 || (input & UpstreamSinglePlayerInput.B_PRESSED) != 0) {
                if (input < 0) pickerExitRequested = true;
                System.out.println("UPSTREAM_CUSTOM_GAME_CANCEL input=" + input);
                return null;
            }
            int x = (byte)input;
            int y = (byte)(input >> 8);
            if (y > 60 && lastY <= 20) selected = Math.max(0, selected - 1);
            if (y < -60 && lastY >= -20) selected = Math.min(count - 1, selected + 1);
            if (x > 60 && lastX <= 20) mode = (mode + 1) % modes.length;
            if (x < -60 && lastX >= -20) mode = (mode + modes.length - 1) % modes.length;
            lastX = x;
            lastY = y;
            if ((input & (1 << 17)) != 0) {
                return selected < firstMap ? new CustomGame(null, modes[mode], saves.get(selected).file())
                    : new CustomGame(maps.get(selected - firstMap), modes[mode], null);
            }
            if (selected != renderedRow || mode != renderedMode) {
                rows = encodeMenuRows(customGameCaptions(maps, saves, selected, modes[mode]));
                renderedRow = selected;
                renderedMode = mode;
            }
            drawMenuRows(rows);
            while (System.nanoTime() < nextFrame) Thread.yield();
        }
    }

    private CustomGame chooseNativeCustomGame(List<Map> maps, List<UpstreamCustomGameSaves.Slot> saves) {
        int firstMap = saves.size(), selected = 0;
        System.out.println("UPSTREAM_NATIVE_CUSTOM_GAME_MENU maps=" + maps.size() + " saves=" + firstMap);
        while (!pickerExitRequested) {
            selected = chooseTitlePagedRow(Core.bundle.get("customgame"), firstMap + maps.size(), selected,
                index -> index < firstMap ? saves.get(index).title() : maps.get(index - firstMap).name());
            if (selected < 0) {
                pickerExitRequested = selected == -2;
                return null;
            }
            if (selected < firstMap) return new CustomGame(null, Gamemode.survival, saves.get(selected).file());

            Map map = maps.get(selected - firstMap);
            Gamemode mode = chooseNativeCustomMode(map);
            if (mode != null) return new CustomGame(map, mode, null);
        }
        return null;
    }

    private Gamemode chooseNativeCustomMode(Map map) {
        List<Gamemode> modes;
        try {
            modes = UpstreamCustomGameMaps.playableModes(map);
        } catch (IOException | RuntimeException invalidMap) {
            modes = List.of();
        }
        if (modes.isEmpty()) {
            System.out.println("UPSTREAM_CUSTOM_GAME_REJECTED file=" + map.file.name());
            pickerExitRequested = chooseTitleRow(Core.bundle.get("map.invalid"), "back") == -2;
            return null;
        }
        int play = modes.size();
        var options = new String[play + 1];
        for (int i = 0; i < play; i++) options[i] = modes.get(i).toString();
        options[play] = Core.bundle.get("play");
        int mode = 0, focus = 0;
        System.out.println("UPSTREAM_NATIVE_CUSTOM_GAME_MODES map=" + map.file.name());
        while (true) {
            String title = Core.bundle.get("customgame") + " / " + options[mode];
            int action = chooseTitleRow(title, focus, options, map.name());
            if (action < 0) {
                pickerExitRequested = action == -2;
                return null;
            }
            if (action == play) return modes.get(mode);
            mode = action;
            focus = play;
        }
    }

    static String[] customGameCaptions(List<Map> maps, List<UpstreamCustomGameSaves.Slot> saves,
                                      int selected, Gamemode mode) {
        int firstMap = saves.size();
        int first = (selected / 6) * 6;
        int end = Math.min(first + 6, firstMap + maps.size());
        String[] captions = new String[1 + end - first];
        String title = Core.bundle.get("customgame");
        captions[0] = selected < firstMap ? title : title + " / " + mode;
        for (int i = first; i < end; i++) {
            String label = i < firstMap ? saves.get(i).title() : maps.get(i - firstMap).name();
            label = Strings.stripColors(label);
            captions[1 + i - first] = (i == selected ? "> " : "  ") + label;
        }
        return captions;
    }

    private static MenuRows encodeMenuRows(String[] captions) {
        byte[][] labels = new byte[captions.length][];
        int[][] characters = new int[captions.length][];
        for (int i = 0; i < captions.length; i++) {
            var caption = captions[i];
            labels[i] = (caption + "\0").getBytes(StandardCharsets.UTF_8);
            characters[i] = encodePlainMenuLabel(caption);
        }
        return new MenuRows(labels, characters);
    }

    static int[] encodePlainMenuLabel(String caption) {
        int[] glyphs = new int[caption.codePointCount(0, caption.length()) * 7];
        int slot = 0;
        for (int offset = 0; offset < caption.length();) {
            int code = caption.codePointAt(offset);
            glyphs[slot] = code;
            glyphs[slot + 1] = -1;
            glyphs[slot + 2] = -1;
            slot += 7;
            offset += Character.charCount(code);
        }
        return glyphs;
    }

    private void drawMenuRows(MenuRows rows) {
        drawMenuRows(rows, null);
    }

    private void drawMenuRows(MenuRows rows, byte[] titleControls) {
        drawMenuRows(rows, titleControls, 2);
    }

    private void drawMenuRows(MenuRows rows, byte[] titleControls, int controlRows) {
        target.begin(0, 0, UpstreamTerrainDrawProbe.VIEW_WIDTH, UpstreamTerrainDrawProbe.VIEW_HEIGHT);
        try {
            float rowY = 6f;
            for (int i = 0; i < rows.labels.length; i++) {
                rowY = target.drawObjective(rows.labels[i], rows.characters[i], null, rowY);
            }
            if (titleControls != null) target.drawMenuHelp(titleControls, controlRows);
        } finally {
            target.end();
        }
    }

    private enum TitleAction { campaign, custom, load, editor }

    private record TitleSelection(TitleAction action, Fi save) {}

    private TitleSelection chooseTitleAction(Fi atlas, Fi defaultSave, Runnable prepare, TitleJoin join, Settings settings) throws IOException {
        loadInterfaceRenderer();
        while (true) {
            switch (chooseTitleRow("Mindustry", "play", "database.button", "editor", "settings", "mods", "quit")) {
                case 0 -> {
                    var playKeys = join == null ? new String[]{"campaign", "customgame", "loadgame"}
                        : new String[]{"campaign", "joingame", "customgame", "loadgame"};
                    int route = chooseTitleRow(Core.bundle.get("play"), playKeys);
                    if (route == 0) return new TitleSelection(TitleAction.campaign, null);
                    if (route == 1 && join != null) {
                        if (join.open(session == null ? null : session.application(), interfaceGraphicsReady, settings, this)
                                || pickerExitRequested) return null;
                        continue;
                    }
                    if (route > 0 && join != null) route--;
                    if (route == 1) return new TitleSelection(TitleAction.custom, null);
                    if (route == 2) {
                        prepare.run();
                        var customSave = defaultSave.parent().child("custom-game-save.msav");
                        var saves = UpstreamCustomGameSaves.discoverForTitle(Vars.saveDirectory, defaultSave, customSave);
                        if (saves.isEmpty()) {
                            if (chooseTitleRow(Core.bundle.get("save.none"), "back") == -2) return null;
                        } else {
                            int selected = chooseTitlePagedRow(Core.bundle.get("loadgame"), saves.size(), 0,
                                index -> saves.get(index).title());
                            if (selected == -2) return null;
                            if (selected >= 0) return new TitleSelection(TitleAction.load, saves.get(selected).file());
                        }
                    }
                    if (route == -2) return null;
                }
                case 1 -> {
                    int route = chooseTitleRow(Core.bundle.get("database.button"), "database", "about.button", "schematics");
                    if (route == -2) return null;
                    if (route == 0) {
                        prepare.run();
                        loadInterfaceGraphics(atlas);
                        if (!chooseTitleDatabase()) return null;
                    } else if (route == 1 && !chooseTitleAbout()) {
                        return null;
                    } else if (route == 2) {
                        prepare.run();
                        if (!chooseTitleSchematics(new UpstreamSchematicPlacement(Vars.schematicDirectory))) return null;
                    }
                }
                case 2 -> { return new TitleSelection(TitleAction.editor, null); }
                case 3 -> {
                    if (!chooseTitleSettings(settings)) return null;
                }
                case 4 -> showTitleMods();
                default -> { return null; }
            }
        }
    }

    /** Stock mobile Mods list: the loaded mods in Mods.list() order, with their versions. */
    private void showTitleMods() {
        var mods = Vars.mods == null ? new arc.struct.Seq<mindustry.mod.Mods.LoadedMod>() : Vars.mods.list();
        System.out.println("UPSTREAM_TITLE_MODS count=" + mods.size);
        if (mods.isEmpty()) {
            chooseTitleRow(Core.bundle.get("mods"), "back");
            return;
        }
        int selected = 0;
        while (selected >= 0) {
            selected = chooseTitlePagedRow(Core.bundle.get("mods"), mods.size, selected,
                index -> mods.get(index).meta.displayName + "  " + mods.get(index).meta.version);
        }
    }

    private boolean chooseTitleSchematics(UpstreamSchematicPlacement library) {
        int selected = 0;
        String title = Core.bundle.get("schematics");
        System.out.println("UPSTREAM_TITLE_SCHEMATICS files=" + library.libraryFiles().length);
        while (true) {
            Fi[] files = library.libraryFiles();
            selected = chooseTitlePagedRow(title, files.length + 1, Math.min(selected, files.length), index -> {
                if (index == files.length) return Core.bundle.get("editor.import");
                String name = UpstreamSchematicPlacement.readDisplayName(files[index]);
                return name != null ? name : files[index].nameWithoutExtension();
            });
            if (selected < 0) return selected == -1;
            Fi file;
            if (selected == files.length) {
                try {
                    file = library.importClipboard();
                } catch (IOException | RuntimeException failure) {
                    System.out.println("UPSTREAM_SCHEMATIC_CLIPBOARD_ERROR import " + failure.getMessage());
                    if (chooseTitleRow(Core.bundle.get("error"), "back") == -2) return false;
                    continue;
                }
            } else {
                file = files[selected];
            }
            if (!showTitleSchematic(library, file)) return false;
        }
    }

    private boolean showTitleSchematic(UpstreamSchematicPlacement library, Fi file) {
        try {
            var schematic = UpstreamSchematicPlacement.readSchematic(file);
            System.out.println("UPSTREAM_TITLE_SCHEMATIC file=" + file.name() + " blocks=" + schematic.tiles.size);
            var details = Core.bundle.format("schematic.info", schematic.width, schematic.height, schematic.tiles.size);
            int action = chooseTitleRow(schematic.name(), 0,
                new String[]{Core.bundle.get("schematic.edit"), Core.bundle.get("back"), Core.bundle.get("editor.export")},
                details, schematic.description());
            if (action == 0) {
                library.editMetadata(file, UpstreamTerrainRenderProbe::editSchematicName,
                    UpstreamTerrainRenderProbe::editSchematicDescription);
            } else if (action == 2) {
                library.exportClipboard(file);
                return chooseTitleRow(Core.bundle.get("copied"), "back") != -2;
            }
            return action != -2;
        } catch (IOException | RuntimeException failure) {
            System.out.println("UPSTREAM_TITLE_SCHEMATIC_ERROR file=" + file.name());
            return chooseTitleRow(Core.bundle.get("error"), "back") != -2;
        }
    }

    private boolean chooseTitleAbout() {
        var links = mindustry.ui.Links.getLinks();
        System.out.println("UPSTREAM_TITLE_ABOUT links=" + links.length);
        return browseTitlePages(Core.bundle.get("about.button"), links.length + 1,
            index -> index == 0 ? Core.bundle.get("credits") : links[index - 1].title,
            index -> {
                if (index == 0) return showTitleCredits();
                var link = links[index - 1];
                return chooseTitleRow(link.title, 0, new String[]{Core.bundle.get("back")},
                    link.description, link.link) != -2;
            });
    }

    private boolean browseTitlePages(String title, int count, java.util.function.IntFunction<String> option,
                                     java.util.function.IntPredicate choose) {
        if (count == 0) return chooseTitleRow(title, "back") != -2;
        int selected = 0;
        while (true) {
            selected = chooseTitlePagedRow(title, count, selected, option);
            if (selected < 0) return selected == -1;
            if (!choose.test(selected)) return false;
        }
    }

    int chooseTitlePagedRow(String title, int count, int selected, java.util.function.IntFunction<String> option) {
        if (usesNativeUi()) {
            String[] labels = new String[count];
            for (int i = 0; i < count; i++) labels[i] = option.apply(i);
            return chooseTitleRow(title, selected, labels);
        }
        while (true) {
            var page = UpstreamSavePicker.page(count, selected);
            var labels = new java.util.ArrayList<String>(page.end() - page.first());
            for (int index = page.first(); index < page.end(); index++) labels.add(option.apply(index));
            int row = chooseTitleRow(title, UpstreamSavePicker.highlight(page, selected),
                UpstreamSavePicker.rows(labels, page));
            if (row < 0) return row;
            int index = UpstreamSavePicker.choose(page, row);
            if (index >= 0) return index;
            selected = UpstreamSavePicker.next(page, row);
        }
    }

    private boolean showTitleCredits() {
        var credits = new Fi("/romfs/contributors").readString("UTF-8").split("\n");
        System.out.println("UPSTREAM_TITLE_CREDITS contributors=" + credits.length);
        final int pageSize = 7;
        for (int start = 0; ; ) {
            int end = Math.min(start + pageSize, credits.length);
            boolean previous = start > 0, next = end < credits.length;
            var names = new String[2 + end - start];
            names[0] = Strings.stripColors(Core.bundle.get("credits.text"));
            names[1] = Core.bundle.get("contributors");
            for (int i = start; i < end; i++) names[2 + i - start] = credits[i].strip();
            var actions = new String[(previous ? 1 : 0) + (next ? 1 : 0) + 1];
            int back = actions.length - 1;
            if (previous) actions[0] = "<";
            if (next) actions[back - 1] = ">";
            actions[back] = Core.bundle.get("back");
            int row = chooseTitleRow(Core.bundle.get("credits"), Math.max(0, back - 1), actions, names);
            if (row < 0 || row == back) return row != -2;
            start += previous && row == 0 ? -pageSize : pageSize;
        }
    }

    private boolean chooseTitleSettings(Settings settings) {
        openHudSettings(settings);
        System.out.println("UPSTREAM_TITLE_SETTINGS coreitems=" + settingsMenu.coreItems());
        while (true) {
            int row = chooseTitleRow(Core.bundle.get("settings"), settingsMenu.selected(), hudSettingsRows());
            if (row < 0) return row == -1;
            settingsMenu.move(row - settingsMenu.selected());
            if (settingsMenu.backSelected()) return true;
            String category = settingsMenu.categorySelected();
            if (category != null) {
                if (!chooseStockSettings(settings, category)) return false;
                openHudSettings(settings);
            } else {
                toggleHudSetting(settings);
                settings.manualSave();
            }
        }
    }

    private int chooseTitleRow(String title, String... optionKeys) {
        var captions = new String[optionKeys.length];
        for (int i = 0; i < optionKeys.length; i++) captions[i] = Core.bundle.get(optionKeys[i]);
        return chooseTitleRow(title, 0, captions);
    }

    void requestTitleExit() {
        pickerExitRequested = true;
    }

    boolean titleExitRequested() {
        return pickerExitRequested;
    }

    boolean usesNativeUi() {
        return linkedView != null;
    }

    private boolean chooseTitleDatabase() {
        if (!usesNativeUi()) return new UpstreamCoreDatabaseMenu(target).run();
        var keyboard = new UpstreamNativeTextEntry();
        var database = new UpstreamNativeDatabase(keyboard::request);
        database.show();
        port.input.Arm11HidInput.poll();
        while (database.open()) {
            long nextFrame = System.nanoTime() + FRAME_NS;
            if (port.input.Arm11HidInput.poll() < 0) {
                keyboard.dismiss();
                database.close();
                requestTitleExit();
                return false;
            }
            int pressed = port.input.Arm11HidInput.pressed();
            int touch = (pressed & (1 << 20)) != 0 ? port.input.Arm11HidInput.touch() : -1;
            if (keyboard.open()) keyboard.input(pressed, touch);
            else database.input(pressed, touch);
            if (!database.open()) break;
            target.beginLinked(TITLE_VIEW);
            try {
                target.beginLinkedBottom();
                if (keyboard.open()) drawTitleKeyboard(keyboard);
                else database.draw(target);
            } finally {
                target.end();
            }
            while (System.nanoTime() < nextFrame) Thread.yield();
        }
        return true;
    }

    private void drawTitleKeyboard(UpstreamNativeTextEntry keyboard) {
        target.linkedKeyboard(keyboard.labels(), keyboard.focus(), keyboard.fits());
    }

    String editTitleText(String title, String original, int limit) {
        var keyboard = new UpstreamNativeTextEntry();
        var result = new String[1];
        keyboard.request(title, original, limit, false, accepted -> result[0] = accepted);
        Arm11HidInput.poll();
        while (keyboard.open()) {
            long nextFrame = System.nanoTime() + FRAME_NS;
            if (Arm11HidInput.poll() < 0) {
                keyboard.dismiss();
                requestTitleExit();
                return null;
            }
            int pressed = Arm11HidInput.pressed();
            int touchscreen = (pressed & (1 << 20)) != 0 ? Arm11HidInput.touch() : -1;
            keyboard.input(pressed, touchscreen);
            if (!keyboard.open()) break;
            target.beginLinked(TITLE_VIEW);
            try {
                target.beginLinkedBottom();
                drawTitleKeyboard(keyboard);
            } finally {
                target.end();
            }
            while (System.nanoTime() < nextFrame) Thread.yield();
        }
        return result[0];
    }

    void showTitleStatus(String message) {
        if (usesNativeUi()) {
            drawNativeTitleMenu(Core.bundle.get("loading"),
                new UpstreamNativeTitleMenu(new String[]{message}, new String[0], 0));
        } else {
            drawMenuRows(encodeMenuRows(new String[]{Strings.stripColors(message)}));
        }
    }

    int chooseTitleRow(String title, int selected, String[] options, String... headings) {
        if (usesNativeUi()) return chooseNativeTitleRow(title, selected, options, headings);
        int previousY = 0, drawn = -1;
        MenuRows rows = null;
        byte[] controls = ("A  " + Core.bundle.get("ok") + "\0B  " + Core.bundle.get("back") + "\0")
            .getBytes(StandardCharsets.UTF_8);
        UpstreamSinglePlayerInput.poll();
        while (true) {
            long nextFrame = System.nanoTime() + FRAME_NS;
            int input = UpstreamSinglePlayerInput.poll();
            if (input < 0) return -2;
            int touch = UpstreamTerrainRenderProbe.menuHelpAction(UpstreamSinglePlayerInput.touch(), 2);
            if ((input & UpstreamSinglePlayerInput.B_PRESSED) != 0 || touch == 1) return -1;
            int y = (byte)(input >> 8);
            if (y > 60 && previousY <= 20) selected = Math.floorMod(selected - 1, options.length);
            if (y < -60 && previousY >= -20) selected = (selected + 1) % options.length;
            previousY = y;
            if ((input & UpstreamSinglePlayerInput.A_PRESSED) != 0 || touch == 0) return selected;
            if (drawn != selected) {
                var captions = new String[options.length + headings.length + 1];
                captions[0] = title;
                System.arraycopy(headings, 0, captions, 1, headings.length);
                for (int i = 0; i < options.length; i++) {
                    captions[i + headings.length + 1] = (selected == i ? "> " : "  ") + options[i];
                }
                rows = encodeMenuRows(captions);
                drawn = selected;
            }
            drawMenuRows(rows, controls);
            while (System.nanoTime() < nextFrame) Thread.yield();
        }
    }

    private int chooseNativeTitleRow(String title, int selected, String[] options, String[] headings) {
        var menu = new UpstreamNativeTitleMenu(headings, options, selected);
        if (Arm11HidInput.poll() < 0) return -2;
        int previousY = (byte)(Arm11HidInput.axes() >> 8);
        System.out.println("UPSTREAM_NATIVE_TITLE_MENU options=" + options.length + " pages=" + menu.pageCount());
        while (true) {
            long nextFrame = System.nanoTime() + FRAME_NS;
            if (Arm11HidInput.poll() < 0) return -2;
            int pressed = Arm11HidInput.pressed();
            if ((pressed & (1 << 3)) != 0) return -2;
            if ((pressed & (1 << 1)) != 0) return UpstreamNativeTitleMenu.back;
            int y = (byte)(Arm11HidInput.axes() >> 8);
            boolean up = (pressed & (1 << 6)) != 0 || y > 60 && previousY <= 20;
            boolean down = (pressed & (1 << 7)) != 0 || y < -60 && previousY >= -20;
            if (up != down) menu.move(up ? -1 : 1);
            previousY = y;
            if ((pressed & ((1 << 5) | (1 << 9))) != 0) menu.turnPage(-1);
            if ((pressed & ((1 << 4) | (1 << 8))) != 0) menu.turnPage(1);
            boolean touch = (pressed & (1 << 20)) != 0;
            int action = touch ? menu.touch(Arm11HidInput.touch())
                : (pressed & 1) != 0 ? menu.action() : UpstreamNativeTitleMenu.noAction;
            if (action != UpstreamNativeTitleMenu.noAction) {
                System.out.println("UPSTREAM_NATIVE_TITLE_ACTION row=" + action + " input=" + (touch ? "touch" : "button"));
                return action;
            }
            drawNativeTitleMenu(title, menu);
            while (System.nanoTime() < nextFrame) Thread.yield();
        }
    }

    private void drawNativeTitleMenu(String title, UpstreamNativeTitleMenu menu) {
        target.beginLinked(TITLE_VIEW);
        try {
            target.beginLinkedBottom();
            target.linkedSession(menu.labels(), Strings.stripColors(title), "", menu.focusOnPage(),
                menu.previousPage(), menu.nextPage(), "", false, menu.enabledRows());
        } finally {
            target.end();
        }
    }

    private void loadInterfaceGraphics(Fi atlas) {
        if (interfaceGraphicsReady) return;
        System.out.println("UPSTREAM_INTERFACE_GRAPHICS atlas");
        UpstreamTerrainDrawProbe.ensureAtlas(atlas, UpstreamFluidAtlas::load);
        UpstreamLogicGraphics.load(new Fi("/romfs"));
        Vars.content.loadColors(new Fi("/romfs/block_colors.png"));
        UpstreamCrackAtlas.load();
        viewport = UpstreamTerrainDrawProbe.liveViewport(target);
        loadInterfaceRenderer();
        interfaceGraphicsReady = true;
        System.out.println("UPSTREAM_INTERFACE_GRAPHICS ready");
    }

    private void loadInterfaceRenderer() {
        if (rendererReady) return;
        target.initialize();
        target.buildLabels(new byte[8]);
        var locale = Core.bundle.getLocale();
        boolean stock = target.loadStockFont(locale.getLanguage().equals("ja"));
        rendererReady = true;
        System.out.println("UPSTREAM_INTERFACE_FONT source=" + (stock ? "v160.8" : "system"));
    }

    private UpstreamSinglePlayerSession.SectorSlot chooseSector(
            List<UpstreamSinglePlayerSession.SectorSlot> slots, Fi automatic, Fi atlas) throws IOException {
        int selected = UpstreamSinglePlayerSession.lastSectorRow(slots);
        final boolean globeAvailable = target.campaignPlanetAvailable();
        int lastAxis = 0;
        System.out.println("UPSTREAM_CAMPAIGN_MENU slots=" + slots.size() + " selected=" + slots.get(selected).file.name());
        if (automatic != null && automatic.exists() && !automatic.isDirectory() && automatic.length() <= 16) {
            try {
                int index = Integer.parseInt(automatic.readString("UTF-8").trim());
                if (index >= 0 && index < slots.size()) {
                    var slot = slots.get(index);
                    System.out.println("UPSTREAM_CAMPAIGN_SELECTED slot=" + slot.file.name() + " source=auto name=" + slot.sector.name());
                    return slot;
                }
            } catch (NumberFormatException ignored) {
                // Invalid selection files leave the controller menu available.
            }
        }
        int renderedRow = -1;
        MenuRows rows = null;
        target.buildLabels(new byte[UpstreamTerrainRenderProbe.PALETTE_LABEL_COUNT]);
        if (pollCampaignInput() == -1) return null;
        while (true) {
            long nextFrame = System.nanoTime() + FRAME_NS;
            int input = pollCampaignInput();
            if (input == -1 || (input & (1 << 19)) != 0) {
                System.out.println("UPSTREAM_CAMPAIGN_CANCEL");
                return null;
            }
            int axis = (byte)((input >> 8) & 0xff);
            if (axis > 60 && lastAxis <= 20 && selected > 0) {
                selected--;
            } else if (axis < -60 && lastAxis >= -20 && selected + 1 < slots.size()) {
                selected++;
            }
            lastAxis = axis;
            if ((input & (1 << 17)) != 0) {
                var slot = slots.get(selected);
                System.out.println("UPSTREAM_CAMPAIGN_SELECTED slot=" + slot.file.name() + " name=" + slot.sector.name());
                return slot;
            }
            if (renderedRow != selected) {
                var captions = campaignCaptions(slots, selected);
                if (globeAvailable) {
                    captions = Arrays.copyOf(captions, captions.length + 1);
                    captions[captions.length - 1] = "X " + Core.bundle.get("planet", "Planet Map");
                }
                rows = encodeMenuRows(captions);
                renderedRow = selected;
            }
            if (globeAvailable && (input & UpstreamSinglePlayerInput.X_PRESSED) != 0) {
                Sector from = slots.get(selected).sector;
                var slot = chooseSectorOnGlobe(slots, from, atlas);
                if (slot != null || pickerExitRequested) return slot;
                selected = UpstreamSinglePlayerSession.lastSectorRow(slots);
                for (int i = 0; i < slots.size(); i++) {
                    if (slots.get(i).sector == from) {
                        selected = i;
                        break;
                    }
                }
                renderedRow = -1;
                continue;
            }
            drawMenuRows(rows);
            while (System.nanoTime() < nextFrame) Thread.yield();
        }
    }

    private UpstreamSinglePlayerSession.SectorSlot chooseSectorOnGlobe(
            List<UpstreamSinglePlayerSession.SectorSlot> slots, Sector initial, Fi atlas) throws IOException {
        Vars.universe.updateGlobal();
        if (initial.planet != Planets.erekir && initial.planet != Planets.serpulo) {
            initial = Planets.serpulo.getStartSector();
        }
        var globe = new UpstreamCampaignGlobe(initial);
        boolean nativeMenu = linkedView != null;
        var research = new UpstreamNativeResearch();
        var researchKeyboard = new UpstreamNativeTextEntry();
        var researchDatabase = new UpstreamNativeDatabase(researchKeyboard::request);
        boolean waitForGlobeAxes = false;
        int globeFocus = 0;
        List<String> globeRows = List.of();
        var overlay = new UpstreamCampaignSectorOverlay();
        var grid = new UpstreamCampaignGrid();
        var arcs = new UpstreamCampaignArcs();
        var markers = new UpstreamCampaignMarkers();
        UpstreamCampaignSurface surface = null;
        boolean checkedSurface = false;
        boolean liveSurface = false;
        long openedAt = System.nanoTime();
        float cursorX = 200, cursorY = 120;
        MenuRows rows = null;
        Sector previous = null;
        Sector previousSelection = null;
        UpstreamSinglePlayerSession.SectorSlot preview = null;
        Planet previousPlanet = null;
        boolean gridLogged = false, arcsLogged = false;
        int stableFrames = 0;
        long previousFrame = openedAt;

        try {
            while (true) {
                long frame = System.nanoTime();
                long nextFrame = frame + FRAME_NS;
                // Match the 60 Hz rotation rate across slower draw frames without a large jump after a stall.
                float rotationTicks = Math.min(8f, (frame - previousFrame) / (float)FRAME_NS);
                previousFrame = frame;
                boolean researching = research.open();
                int input = researching ? UpstreamSinglePlayerInput.pollSession() : pollCampaignInput();
                if (input == -1) {
                    pickerExitRequested = true;
                    return null;
                }
                int touch = UpstreamSinglePlayerInput.touch();
                int globeAxes = nativeMenu ? Arm11HidInput.axes() : input;
                boolean returnFromResearch = false;
                if (researching) {
                    int pressed = Arm11HidInput.pressed();
                    if (researchKeyboard.open()) researchKeyboard.input(pressed, touch);
                    else if (researchDatabase.open()) researchDatabase.input(pressed, touch);
                    else {
                        research.input(pressed, touch);
                        if (research.takeDatabaseRequest()) researchDatabase.show();
                        if (research.takeChange()) {
                            if (!Vars.state.gameOver && campaignSlot != null) session.save(campaignSlot);
                            else Core.settings.manualSave();
                        }
                    }
                    returnFromResearch = !research.open();
                    input = 0;
                    globeAxes = 0;
                    touch = -1;
                } else if (waitForGlobeAxes) {
                    waitForGlobeAxes = Math.abs((byte)globeAxes) > 20 || Math.abs((byte)(globeAxes >> 8)) > 20;
                    if (waitForGlobeAxes) globeAxes = 0;
                }
                int choice = -1;
                if (nativeMenu && !researching) {
                    int step = campaignDirection(Arm11HidInput.pressed(), CAMPAIGN_UP, CAMPAIGN_DOWN);
                    globeFocus = Math.floorMod(globeFocus + step, 4);
                    if ((input & UpstreamSinglePlayerInput.A_PRESSED) != 0) choice = globeFocus;
                    int touchY = touch >>> 16;
                    int touchedRow = campaignRowAt(touch, 4);
                    if (touchedRow >= 0) globeFocus = choice = touchedRow;
                    if (touch >= 0 && touchY >= 216 && (touch & 0xffff) >= 80 && (touch & 0xffff) < 240) {
                        input |= UpstreamSinglePlayerInput.B_PRESSED;
                    }
                    if (choice == 1) return null;
                }
                if ((input & UpstreamSinglePlayerInput.B_PRESSED) != 0) {
                    if (preview == null) return null;
                    preview = null;
                }
                if (choice == 2 || (input & UpstreamSinglePlayerInput.WAVE_PRESSED) != 0) {
                    preview = null;
                    globe.switchPlanet();
                    cursorX = 200;
                    cursorY = 120;
                }
                if ((input & UpstreamSinglePlayerInput.X_PRESSED) != 0) {
                    Planet chosen = chooseCampaignSystem(globe.planet());
                    if (pickerExitRequested) return null;
                    if (nativeMenu) {
                        waitForGlobeAxes = true;
                        globeAxes = 0;
                    }
                    if (chosen != null) {
                        globe.focus(chosen.getStartSector());
                        preview = null;
                        cursorX = 200;
                        cursorY = 120;
                    }
                    stableFrames = 0;
                    previousFrame = System.nanoTime();
                }
                TechNode researchRoot = globe.planet().techTree;
                if (researchRoot != null && (choice == 3 || (input & UpstreamSinglePlayerInput.R_PRESSED) != 0)) {
                    loadInterfaceGraphics(atlas);
                    System.out.println("UPSTREAM_CAMPAIGN_GLOBE_RESEARCH planet=" + globe.planet().name);
                    if (nativeMenu) {
                        research.show(researchRoot);
                        input = 0;
                        globeAxes = 0;
                        touch = -1;
                    } else {
                        if (!openResearch(researchRoot, Vars.state.gameOver ? null : campaignSlot)) {
                            pickerExitRequested = true;
                            return null;
                        }
                        returnFromResearch = true;
                    }
                }
                if (returnFromResearch) {
                    var updated = session.campaignSlots(session.sectorSaves(), Vars.state.getSector());
                    slots.clear();
                    slots.addAll(updated);
                    if (preview != null) {
                        Sector activePreview = preview.sector;
                        preview = null;
                        for (var slot : slots) {
                            if (slot.sector == activePreview) {
                                preview = slot;
                                break;
                            }
                        }
                    }
                    rows = null;
                    globeRows = List.of();
                    stableFrames = 0;
                    if (nativeMenu) {
                        waitForGlobeAxes = true;
                        System.out.println("UPSTREAM_NATIVE_GLOBE_RESEARCH_BACK planet=" + globe.planet().name
                            + " focus=" + globeFocus + " selection=" + (preview == null ? -1 : preview.sector.id));
                    }
                    continue;
                }
                if ((input & (1 << 26)) != 0) globe.zoom(0.9f);
                if ((input & (1 << 27)) != 0) globe.zoom(1 / 0.9f);
                globe.rotate((byte)globeAxes, (byte)(globeAxes >> 8), rotationTicks);
                if (!nativeMenu && touch != -1) {
                    cursorX = (touch & 0xffff) * 400f / 320f;
                    cursorY = touch >>> 16;
                }

                Sector sector = globe.update(cursorX, cursorY);
                UpstreamSinglePlayerSession.SectorSlot hovered = null;
                for (var slot : slots) {
                    if (slot.sector == sector) {
                        hovered = slot;
                        break;
                    }
                }
                if (nativeMenu ? choice == 0 : (input & UpstreamSinglePlayerInput.A_PRESSED) != 0) {
                    if (preview != null && (hovered == null || hovered == preview)) {
                        System.out.println("UPSTREAM_CAMPAIGN_SELECTED slot=" + preview.file.name()
                            + " name=" + preview.sector.name() + " source=planet-map");
                        return preview;
                    }
                    if (hovered != null) {
                        preview = hovered;
                        System.out.println("UPSTREAM_CAMPAIGN_GLOBE_PREVIEW planet=" + preview.sector.planet.name
                            + " sector=" + preview.sector.id + " resume=" + (preview.origin == null));
                    }
                }
                Sector selectedSector = preview == null ? null : preview.sector;
                boolean planetChanged = previousPlanet != globe.planet();
                if (planetChanged) gridLogged = arcsLogged = false;
                if ((nativeMenu ? globeRows.isEmpty() : rows == null)
                        || previous != sector || previousSelection != selectedSector || planetChanged) {
                    stableFrames = 0;
                    Sector labelSector = selectedSector == null ? sector : selectedSector;
                    String label = labelSector == null ? "" : " / " + Strings.stripColors(labelSector.name());
                    String action = preview != null
                        ? (hovered != null && hovered != preview ? "sectors.select"
                            : preview.origin == null ? "sectors.resume" : "sectors.launch")
                        : hovered == null ? null : "sectors.select";
                    if (nativeMenu) {
                        globeRows = List.of(action == null ? "No available sector here" : Core.bundle.get(action) + label,
                            "Sector list", "Switch planet", Core.bundle.get("techtree"));
                    }
                    rows = nativeMenu ? null : encodeMenuRows(new String[]{
                        globe.planet().localizedName + label,
                        "X " + Core.bundle.get("planets", "Planets") + "   Y "
                            + Core.bundle.get("planet", "Planet") + "   B "
                            + Core.bundle.get(preview == null ? "back" : "cancel"),
                        action == null ? "" : "A " + Core.bundle.get(action),
                        researchRoot == null ? "" : "R " + Core.bundle.get("techtree"),
                    });
                    previous = sector;
                    previousSelection = selectedSector;
                    previousPlanet = globe.planet();
                    if (sector != null) {
                        System.out.println("UPSTREAM_CAMPAIGN_GLOBE planet=" + globe.planet().name
                            + " sector=" + sector.id + " available=" + (hovered != null));
                    }
                }
                float ticks = (System.nanoTime() - openedAt) * (60f / 1_000_000_000f);
                Sector active = Vars.state.getSector();
                if (globe.planet() == Planets.serpulo) {
                    if (!checkedSurface) {
                        checkedSurface = true;
                        try {
                            surface = UpstreamCampaignSurface.open(Planets.serpulo,
                                new Fi("/romfs/planet-meshes/serpulo.m3ps"));
                            if (surface != null) Vars.content.loadColors(new Fi("/romfs/block_colors.png"));
                        } catch (IOException | RuntimeException failure) {
                            System.out.println("UPSTREAM_CAMPAIGN_SURFACE_ERROR " + failure.getMessage());
                        }
                    }
                    if (surface != null) surface.update(192);
                }
                int[] surfaceFaces = UpstreamCampaignSurface.packedFaces(
                    globe.planet() == Planets.serpulo ? surface : null);
                boolean updatedSurface = surfaceFaces.length != 0;
                if (liveSurface != updatedSurface) {
                    liveSurface = updatedSurface;
                    stableFrames = 0;
                }
                overlay.update(globe.planet(), active, sector, selectedSector, ticks);
                int sectorVertices = overlay.vertices.size / UpstreamCampaignSectorOverlay.FLOATS_PER_VERTEX;
                int gridEdges = grid.append(globe.planet(), globe.projection, globe.gridCursor, overlay.vertices);
                int gridVertices = overlay.vertices.size / UpstreamCampaignSectorOverlay.FLOATS_PER_VERTEX - sectorVertices;
                int routeCount = arcs.append(globe.planet(), active, sector, selectedSector,
                    ticks, globe.projection, overlay.vertices);
                int overlayVertices = overlay.vertices.size / UpstreamCampaignSectorOverlay.FLOATS_PER_VERTEX;
                markers.update(globe, sector, ticks);
                // The 20x12 framing gives the globe the full 400x240 top screen.
                if (nativeMenu) target.beginLinked(CAMPAIGN_MENU_VIEW);
                else target.begin(0, 0, 20, 12);
                try {
                    target.drawCampaignSkybox(globe.camera);
                    if (!target.drawCampaignPlanet(globe.meshIndex(), globe.projection.val, globe.lighting,
                            overlay.vertices.items, overlayVertices, sectorVertices, surfaceFaces)) {
                        System.out.println("UPSTREAM_CAMPAIGN_GLOBE_ERROR planet=" + globe.planet().name);
                        return null;
                    }
                    if (!target.drawCampaignAtmosphere(globe.meshIndex(), globe.planet(), globe.camera)) {
                        System.out.println("UPSTREAM_CAMPAIGN_ATMOSPHERE_ERROR planet=" + globe.planet().name);
                    }
                    target.drawCampaignMarkers(globe.meshIndex(), globe.camera.combined.val,
                        markers.ids.items, markers.planes.items, markers.ids.size / 2);
                    if (planetChanged) {
                        System.out.println("UPSTREAM_CAMPAIGN_SECTOR_OVERLAY planet=" + globe.planet().name
                            + " vertices=" + sectorVertices + " shadowed=" + overlay.shadowed
                            + " outlined=" + overlay.outlined + " marked=" + overlay.marked);
                    }
                    if (!gridLogged && gridEdges > 0) {
                        gridLogged = true;
                        System.out.println("UPSTREAM_CAMPAIGN_SECTOR_GRID planet=" + globe.planet().name
                            + " edges=" + gridEdges + " vertices=" + gridVertices);
                    }
                    if (!arcsLogged && routeCount > 0) {
                        arcsLogged = true;
                        System.out.println("UPSTREAM_CAMPAIGN_SECTOR_ARCS planet=" + globe.planet().name
                            + " routes=" + routeCount);
                    }
                    if (nativeMenu) {
                        target.beginLinkedBottom();
                        int enabled = (hovered == null && preview == null ? 0 : 1) | 6 | (researchRoot == null ? 0 : 8);
                        if (researchKeyboard.open()) drawTitleKeyboard(researchKeyboard);
                        else if (researchDatabase.open()) researchDatabase.draw(target);
                        else if (research.open()) research.draw(target);
                        else target.linkedSession(globeRows, globe.planet().localizedName, "", globeFocus,
                            false, false, "", false, enabled);
                    } else {
                        target.hudPanel(cursorX - 4, cursorY, 9, 1, -1);
                        target.hudPanel(cursorX, cursorY - 4, 1, 9, -1);
                        target.drawObjective(rows.labels[0], rows.characters[0], null, 6);
                        target.drawObjective(rows.labels[1], rows.characters[1], null, 210);
                        if (rows.characters[2].length > 0) target.drawObjective(rows.labels[2], rows.characters[2], null, 192);
                        if (rows.characters[3].length > 0) target.drawObjective(rows.labels[3], rows.characters[3], null, 174);
                    }
                } finally {
                    target.end();
                }
                if (stableFrames < 3 && ++stableFrames == 3) {
                    // FrameBegin has synchronized earlier draws in this same selection state.
                    System.out.println("UPSTREAM_CAMPAIGN_GLOBE_FRAME planet=" + globe.planet().name
                        + " sector=" + (sector == null ? -1 : sector.id)
                        + " selection=" + (selectedSector == null ? -1 : selectedSector.id) + " surface=" + liveSurface);
                }
                while (System.nanoTime() < nextFrame) Thread.yield();
            }
        } finally {
            target.releaseCampaignPlanet();
        }
    }

    private Planet chooseCampaignSystem(Planet current) {
        var system = new UpstreamCampaignSystem(current);
        boolean nativeMenu = linkedView != null;
        try {
            system.loadClouds(new Fi("/romfs/planet-meshes"));
        } catch (IOException failure) {
            System.out.println("UPSTREAM_CAMPAIGN_SYSTEM_ERROR " + failure.getMessage());
            return null;
        }
        int previousDirection = 0, frames = 0;
        Planet previous = null;
        MenuRows rows = null;
        UpstreamCampaignSystem.BodyDrawer draw = target::drawCampaignBody;
        UpstreamCampaignSystem.AtmosphereDrawer atmosphere = target::drawCampaignAtmosphere;
        try {
            while (true) {
                long nextFrame = System.nanoTime() + FRAME_NS;
                int input = pollCampaignInput();
                int touch = UpstreamSinglePlayerInput.touch();
                int footerX = touch & 0xffff;
                boolean back = nativeMenu && touch >= 0 && touch >>> 16 >= 216 && footerX >= 80 && footerX < 240;
                if (input == -1 || back || (input & UpstreamSinglePlayerInput.B_PRESSED) != 0) return null;
                if (nativeMenu) {
                    int direction = campaignDirection(Arm11HidInput.pressed(), CAMPAIGN_LEFT | CAMPAIGN_UP,
                        CAMPAIGN_RIGHT | CAMPAIGN_DOWN);
                    if (direction != 0) system.select(direction);
                } else {
                    int x = (byte)input;
                    int direction = x > 60 ? 1 : x < -60 ? -1 : 0;
                    if (direction != 0 && direction != previousDirection) system.select(direction);
                    previousDirection = direction;
                }
                if ((input & UpstreamLiveBuildControls.ZOOM_IN_PRESSED) != 0) system.zoom(0.9f);
                if ((input & UpstreamLiveBuildControls.ZOOM_OUT_PRESSED) != 0) system.zoom(1 / 0.9f);
                system.update();
                int planetRow = nativeMenu ? campaignRowAt(touch, system.selectable.size) : -1;
                if (!nativeMenu && touch != -1) system.pick((touch & 0xffff) * 400f / 320f, touch >>> 16);
                if (planetRow >= 0) system.select(planetRow - system.selectable.indexOf(system.selected(), true));
                Planet selected = system.selected();
                if (planetRow >= 0 || (input & UpstreamSinglePlayerInput.A_PRESSED) != 0) {
                    System.out.println("UPSTREAM_CAMPAIGN_SYSTEM_SELECTED planet=" + selected.name);
                    return selected;
                }
                if (selected != previous) {
                    rows = encodeMenuRows(new String[]{selected.localizedName,
                        "A " + Core.bundle.get("sectors.select") + "   B " + Core.bundle.get("back")});
                    previous = selected;
                    frames = 0;
                }
                if (nativeMenu) target.beginLinked(CAMPAIGN_MENU_VIEW);
                else target.begin(0, 0, 20, 12);
                try {
                    target.drawCampaignSkybox(system.camera);
                    system.updateOrbits();
                    if (!system.drawBodies(draw, atmosphere) || !target.drawCampaignOrbits(system.camera.combined.val,
                            system.orbits.items, system.orbits.size / UpstreamCampaignSectorOverlay.FLOATS_PER_VERTEX)) {
                        System.out.println("UPSTREAM_CAMPAIGN_SYSTEM_ERROR");
                        return null;
                    }
                    if (nativeMenu) {
                        target.beginLinkedBottom();
                        var planets = new ArrayList<String>(system.selectable.size);
                        for (Planet planet : system.selectable) planets.add(planet.localizedName);
                        target.linkedSession(planets, Core.bundle.get("planets", "Planets"), "",
                            system.selectable.indexOf(selected, true), false, false, "", false);
                    } else {
                        var point = system.selectedPoint();
                        float sy = 240 - point.y;
                        int accent = Integer.reverseBytes(Pal.accent.rgba8888());
                        target.hudPanel(point.x - 9, sy - 9, 19, 1, accent);
                        target.hudPanel(point.x - 9, sy + 9, 19, 1, accent);
                        target.hudPanel(point.x - 9, sy - 8, 1, 17, accent);
                        target.hudPanel(point.x + 9, sy - 8, 1, 17, accent);
                        target.drawObjective(rows.labels[0], rows.characters[0], null, 6);
                        target.drawObjective(rows.labels[1], rows.characters[1], null, 210);
                    }
                } finally {
                    target.end();
                }
                if (frames < 3 && ++frames == 3) {
                    System.out.println("UPSTREAM_CAMPAIGN_SYSTEM_FRAME bodies=" + system.bodies.size
                        + " selected=" + selected.name + " orbits=" + system.orbits.size
                            / UpstreamCampaignSectorOverlay.FLOATS_PER_VERTEX);
                }
                while (System.nanoTime() < nextFrame) Thread.yield();
            }
        } finally {
            target.releaseCampaignPlanet();
        }
    }

    private UpstreamCampaignLoadout confirmLaunch(UpstreamSinglePlayerSession.SectorSlot selected) {
        var choices = UpstreamCampaignLoadout.choices(selected.origin, selected.sector);
        int schematic = choices.selected();
        boolean maximumCargo = Core.settings.getBool("maxresources", true);
        var requestedCargo = Vars.universe.getLaunchResources().copy();
        var deployment = UpstreamCampaignLoadout.prepare(selected.origin, selected.sector, choices, schematic, maximumCargo, requestedCargo);
        System.out.println("UPSTREAM_CAMPAIGN_LOADOUT sector=" + selected.sector.id
            + " origin=" + selected.origin.id + " affordable=" + deployment.affordable());
        var cost = deployment.cost().toArray();
        int page = 0;
        int lastAxis = 0;
        int lastHorizontal = 0;
        int rendered = -1;
        MenuRows rows = null;
        if (pollCampaignInput() == -1) return null;
        while (true) {
            long nextFrame = System.nanoTime() + FRAME_NS;
            int input = pollCampaignInput();
            if (input == -1 || (input & (1 << 19)) != 0) return null;
            int horizontal = (byte) (input & 0xff);
            int previous = schematic;
            if (horizontal > 60 && lastHorizontal <= 20 && schematic + 1 < choices.options().size) schematic++;
            if (horizontal < -60 && lastHorizontal >= -20 && schematic > 0) schematic--;
            lastHorizontal = horizontal;
            boolean toggleCargo = selected.sector.allowLaunchLoadout() && (input & UpstreamSinglePlayerInput.X_PRESSED) != 0;
            if (toggleCargo) maximumCargo = !maximumCargo;
            boolean edit = selected.sector.allowLaunchLoadout() && !maximumCargo
                && (input & UpstreamSinglePlayerInput.WAVE_PRESSED) != 0;
            if (edit && !editLaunchCargo(selected.origin.planet, requestedCargo,
                    UpstreamCampaignLoadout.cargoCapacity(selected.origin, choices.options().get(schematic)))) return null;
            if (schematic != previous || toggleCargo || edit) {
                deployment = UpstreamCampaignLoadout.prepare(selected.origin, selected.sector, choices, schematic, maximumCargo, requestedCargo);
                cost = deployment.cost().toArray();
                page = 0;
                rendered = -1;
            }
            if ((input & (1 << 17)) != 0 && deployment.affordable()) return deployment;
            int axis = (byte) ((input >> 8) & 0xff);
            if (axis > 60 && lastAxis <= 20 && page > 0) page--;
            if (axis < -60 && lastAxis >= -20 && (page + 1) * 4 < cost.length) page++;
            lastAxis = axis;
            if (rendered != page) {
                int count = Math.min(4, cost.length - page * 4);
                String[] captions = new String[count + 3];
                captions[0] = selected.sector.name();
                captions[1] = Strings.stripColors(Core.bundle.format("launch.from", selected.origin.name()))
                    + " / " + Strings.stripColors(deployment.schematic().name());
                for (int i = 0; i < count; i++) {
                    var stack = cost[page * 4 + i];
                    captions[i + 2] = stack.item.localizedName + "  " + stack.amount;
                }
                captions[count + 2] = Strings.stripColors(Core.bundle.get(deployment.affordable() ? "launch.text" : "sector.missingresources"));
                if (selected.sector.allowLaunchLoadout() && maximumCargo) captions[count + 2] += " / " + Core.bundle.get("resources.max");
                rows = encodeMenuRows(captions);
                rendered = page;
            }
            drawMenuRows(rows);
            while (System.nanoTime() < nextFrame) Thread.yield();
        }
    }

    private boolean editLaunchCargo(Planet planet, ItemSeq requested, int capacity) {
        var items = Vars.content.items().select(item -> item.isOnPlanet(planet)
            && (requested.get(item) > 0 || item.unlocked() && !item.isHidden()));
        if (items.isEmpty()) return true;
        requested.min(capacity);
        int selected = 0, lastVertical = 0, lastHorizontal = 0;
        MenuRows rows = null;
        while (true) {
            long nextFrame = System.nanoTime() + FRAME_NS;
            int input = pollCampaignInput();
            if (input == -1) return false;
            if ((input & ((1 << 17) | (1 << 19))) != 0) return true;
            int vertical = (byte) ((input >> 8) & 0xff);
            int horizontal = (byte) (input & 0xff);
            int previous = selected;
            if (vertical > 60 && lastVertical <= 20 && selected > 0) selected--;
            if (vertical < -60 && lastVertical >= -20 && selected + 1 < items.size) selected++;
            int direction = horizontal > 60 && lastHorizontal <= 20 ? 1
                : horizontal < -60 && lastHorizontal >= -20 ? -1 : 0;
            lastVertical = vertical;
            lastHorizontal = horizontal;
            if (direction != 0) {
                var item = items.get(selected);
                boolean fine = (input & UpstreamSinglePlayerInput.CAMPAIGN_HELD) != 0;
                int amount = UpstreamCampaignLoadout.adjustCargo(requested.get(item), direction, capacity, fine);
                requested.set(item, amount);
                System.out.println("UPSTREAM_CAMPAIGN_CARGO item=" + item.name + " amount=" + amount);
            }
            if (rows == null || selected != previous || direction != 0) {
                int first = (selected / 5) * 5, end = Math.min(first + 5, items.size);
                String[] captions = new String[1 + end - first];
                captions[0] = Core.bundle.get("resources");
                for (int i = first; i < end; i++) {
                    var item = items.get(i);
                    captions[1 + i - first] = (i == selected ? "> " : "  ") + item.localizedName + "  " + requested.get(item);
                }
                rows = encodeMenuRows(captions);
            }
            drawMenuRows(rows);
            while (System.nanoTime() < nextFrame) Thread.yield();
        }
    }

    static String[] campaignCaptions(List<UpstreamSinglePlayerSession.SectorSlot> slots, int selected) {
        int first = (selected / 6) * 6;
        int end = Math.min(first + 6, slots.size());
        String[] captions = new String[1 + end - first];
        captions[0] = Core.bundle.get("campaign");
        for (int i = first; i < end; i++) {
            var slot = slots.get(i);
            var sector = slot.sector;
            String caption = sector.planet.localizedName + " / " + sector.name();
            if (slot.timestamp < 0) caption += " / " + Core.bundle.get("newgame");
            else if (slot.origin != null) caption += " / " + Core.bundle.get("sector.curlost");
            captions[1 + i - first] = (i == selected ? "> " : "  ") + caption;
        }
        return captions;
    }

    private void loadUnitGraphics(Unit unit) {
        UnitType type = unit.type();
        if (loadedUnitGraphics.add(type)) {
            type.loadIcon();
            type.load();
            System.out.println("UPSTREAM_SP_UNIT_ART type=" + type.name);
        }
        // Upstream UnitType.drawPayload draws only the first carried payload.
        if (unit instanceof Payloadc carrier && carrier.hasPayload()
                && carrier.payloads().first() instanceof UnitPayload payload) {
            loadUnitGraphics(payload.unit);
        }
    }

    private void loadBulletGraphics(BulletType type) {
        if (!loadedBulletGraphics.add(type)) return;
        boolean wasHeadless = Vars.headless;
        Vars.headless = false;
        try {
            type.load();
        } finally {
            Vars.headless = wasHeadless;
        }
    }

    private int pollCampaignInput() {
        int input = UpstreamSinglePlayerInput.poll();
        if (input == -1) pickerExitRequested = true;
        return input;
    }

    private CampaignGame chooseNativeCampaign(List<UpstreamSinglePlayerSession.SectorSlot> slots, Fi atlas,
                                              Sector active) throws IOException {
        Sector focused = active == null ? slots.get(UpstreamSinglePlayerSession.lastSectorRow(slots)).sector : active;
        Planet planet = focused.planet;
        boolean globeAvailable = target.campaignPlanetAvailable();
        boolean openGlobe = false;
        while (!pickerExitRequested) {
            UpstreamSinglePlayerSession.SectorSlot slot;
            if (openGlobe) {
                target.buildLabels(new byte[UpstreamTerrainRenderProbe.PALETTE_LABEL_COUNT]);
                slot = chooseSectorOnGlobe(slots, focused, atlas);
                openGlobe = false;
                if (slot == null) continue;
            } else {
                var visible = new ArrayList<UpstreamSinglePlayerSession.SectorSlot>();
                int selected = 0;
                for (var candidate : slots) {
                    if (candidate.sector.planet != planet) continue;
                    if (candidate.sector == focused) selected = visible.size();
                    visible.add(candidate);
                }
                int firstSector = globeAvailable ? 2 : 1;
                int row = chooseCampaignRow(planet.localizedName, visible.size() + firstSector,
                    visible.isEmpty() ? 0 : selected + firstSector,
                    index -> index == 0 ? Core.bundle.get("planets", "Planets")
                        : index < firstSector ? Core.bundle.get("planetmap")
                        : campaignSlotLabel(visible.get(index - firstSector)));
                if (row < 0) return null;
                if (row == 0) {
                    var planets = List.of(Planets.serpulo, Planets.erekir);
                    int choice = chooseCampaignRow(Core.bundle.get("planets", "Planets"), planets.size(),
                        planets.indexOf(planet), index -> planets.get(index).localizedName);
                    if (choice >= 0) {
                        planet = planets.get(choice);
                        focused = planet.getStartSector();
                    }
                    continue;
                }
                if (row < firstSector) {
                    openGlobe = true;
                    continue;
                }
                slot = visible.get(row - firstSector);
            }
            focused = slot.sector;
            planet = focused.planet;
            System.out.println("UPSTREAM_NATIVE_CAMPAIGN_INSPECT planet=" + planet.name + " sector=" + focused.id);
            if (slot.origin == null || slot.origin == slot.sector) {
                String action = Core.bundle.get(slot.origin == null ? "sectors.resume" : "sectors.launch");
                String name = Strings.stripColors(slot.sector.name() + "  /  " + slot.sector.displayThreat());
                var actions = new ArrayList<>(List.of(action, Core.bundle.get("back")));
                if (slot.sector.hasBase()) actions.add(Core.bundle.get("sector.abandon"));
                int selection = chooseCampaignRow(name, actions.size(), 1, actions::get);
                if (selection == 0) return new CampaignGame(slot, null);
                if (selection == 2) {
                    String warning = Core.bundle.get("sector.abandon.confirm").replace('\n', ' ');
                    var choices = List.of(Core.bundle.get("sector.abandon"), Core.bundle.get("cancel"));
                    System.out.println("UPSTREAM_NATIVE_CAMPAIGN_ABANDON_CONFIRM sector=" + focused.id);
                    if (chooseCampaignRow(warning, choices.size(), 1, choices::get) == 0) {
                        boolean wasActive = slot.sector.isBeingPlayed();
                        if (UpstreamSinglePlayerSession.abandonCampaignSector(slot.sector)) {
                            System.out.println("UPSTREAM_NATIVE_CAMPAIGN_ABANDON planet=" + planet.name
                                + " sector=" + focused.id + " current=" + wasActive);
                            if (wasActive) return null;
                            var updated = session.campaignSlots(session.sectorSaves(), active);
                            slots.clear();
                            slots.addAll(updated);
                        }
                    }
                }
            } else {
                var loadout = chooseNativeLaunch(slot);
                if (loadout != null) return new CampaignGame(slot, loadout);
            }
        }
        return null;
    }

    private static String campaignSlotLabel(UpstreamSinglePlayerSession.SectorSlot slot) {
        String action = Core.bundle.get(slot.origin == null ? "sectors.resume" : "sectors.launch");
        return Strings.stripColors(slot.sector.name()) + "  /  " + action;
    }

    private UpstreamCampaignLoadout chooseNativeLaunch(UpstreamSinglePlayerSession.SectorSlot slot) {
        var choices = UpstreamCampaignLoadout.choices(slot.origin, slot.sector);
        int schematic = choices.selected();
        boolean maximum = Core.settings.getBool("maxresources", true);
        var cargo = Vars.universe.getLaunchResources().copy();
        boolean canEditCargo = slot.sector.allowLaunchLoadout();
        String source = Strings.stripColors(slot.origin.name());
        String destination = Strings.stripColors(slot.sector.name());
        String heading = source + "  >  " + destination;
        int focus = 0;
        while (!pickerExitRequested) {
            var loadout = UpstreamCampaignLoadout.prepare(slot.origin, slot.sector, choices, schematic, maximum, cargo);
            var rows = new ArrayList<String>();
            rows.add(loadout.affordable() ? Core.bundle.get("sectors.launch")
                : Strings.stripColors(Core.bundle.get("sector.missingresources")));
            rows.add("Loadout  /  " + Strings.stripColors(loadout.schematic().name()));
            rows.add("Launch cost");
            if (canEditCargo) {
                rows.add("Maximum cargo  /  " + Core.bundle.get(maximum ? "yes" : "no"));
                if (!maximum) rows.add("Edit cargo");
            }
            focus = chooseCampaignRow(heading, rows.size(), focus, rows::get);
            if (focus < 0) return null;
            switch (focus) {
                case 0 -> {
                    if (loadout.affordable() && chooseCampaignRow("Launch " + destination + "?", 2, 1,
                            index -> Core.bundle.get(index == 0 ? "sectors.launch" : "back")) == 0) {
                        var confirmed = UpstreamCampaignLoadout.prepare(
                            slot.origin, slot.sector, choices, schematic, maximum, cargo);
                        if (confirmed.affordable()) {
                            System.out.println("UPSTREAM_NATIVE_CAMPAIGN_LAUNCH from=" + slot.origin.id
                                + " to=" + slot.sector.id + " planet=" + slot.sector.planet.name);
                            return confirmed;
                        }
                    }
                }
                case 1 -> {
                    int row = chooseCampaignRow("Loadout", choices.options().size, schematic,
                        index -> Strings.stripColors(choices.options().get(index).name()));
                    if (row >= 0) schematic = row;
                }
                case 2 -> {
                    var materials = loadout.cost().toArray();
                    var stock = slot.origin.items();
                    int back = materials.length;
                    chooseCampaignRow("Launch cost  /  Required and available", back + 1, back, index -> {
                        if (index == back) return Core.bundle.get("back");
                        var material = materials[index];
                        return material.item.localizedName + "  " + material.amount + " / " + stock.get(material.item);
                    });
                }
                case 3 -> maximum = !maximum;
                case 4 -> {
                    int capacity = UpstreamCampaignLoadout.cargoCapacity(slot.origin, choices.options().get(schematic));
                    cargo = chooseNativeCargo(slot.origin.planet, cargo, capacity);
                }
                default -> throw new IllegalStateException("Unknown campaign launch action");
            }
        }
        return null;
    }

    private ItemSeq chooseNativeCargo(Planet planet, ItemSeq original, int capacity) {
        var cargo = original.copy();
        cargo.min(capacity);
        var items = Vars.content.items().select(item -> item.isOnPlanet(planet)
            && (cargo.get(item) > 0 || item.unlocked() && !item.isHidden()));
        int focus = 0;
        while (!pickerExitRequested) {
            focus = chooseCampaignRow("Launch cargo", items.size + 1, focus, index -> index == 0 ? "Apply cargo"
                : items.get(index - 1).localizedName + "  " + cargo.get(items.get(index - 1)));
            if (focus < 0) return original;
            if (focus == 0) return cargo;
            var item = items.get(focus - 1);
            int amount = cargo.get(item);
            int adjustment = 0;
            var options = List.of("Add 1", "Remove 1", "Add stack", "Remove stack", Core.bundle.get("back"));
            while (adjustment >= 0 && adjustment < options.size() - 1) {
                adjustment = chooseCampaignRow(item.localizedName + "  " + amount + " / " + capacity,
                    options.size(), adjustment, options::get);
                if (adjustment >= 0 && adjustment < options.size() - 1) {
                    amount = UpstreamCampaignLoadout.adjustCargo(amount, adjustment % 2 == 0 ? 1 : -1,
                        capacity, adjustment < 2);
                    cargo.set(item, amount);
                }
            }
        }
        return original;
    }

    private int chooseCampaignRow(String title, int count, int selected, IntFunction<String> label) {
        if (count == 0 || pollCampaignInput() == -1) return -1;
        selected = Math.max(0, Math.min(count - 1, selected));
        int drawnPage = -1;
        var rows = new ArrayList<String>(CAMPAIGN_ROWS);
        while (true) {
            long nextFrame = System.nanoTime() + FRAME_NS;
            int input = pollCampaignInput();
            if (input == -1 || (input & UpstreamSinglePlayerInput.B_PRESSED) != 0) return -1;
            int pressed = Arm11HidInput.pressed();
            int horizontal = campaignDirection(pressed, CAMPAIGN_LEFT | SelectGesture.L, CAMPAIGN_RIGHT | SelectGesture.R);
            int vertical = campaignDirection(pressed, CAMPAIGN_UP, CAMPAIGN_DOWN);
            int touch = UpstreamSinglePlayerInput.touch();
            int touchX = touch & 0xffff, touchY = touch >>> 16;
            int first = selected / CAMPAIGN_ROWS * CAMPAIGN_ROWS;
            if (touch >= 0 && touchY >= 216) {
                if (touchX >= 80 && touchX < 240) return -1;
                horizontal = touchX < 80 ? -1 : 1;
            }
            if (horizontal != 0) {
                int last = (count - 1) / CAMPAIGN_ROWS * CAMPAIGN_ROWS;
                int next = Math.max(0, Math.min(last, first + horizontal * CAMPAIGN_ROWS));
                if (next != first) selected = next;
            }
            selected = Math.floorMod(selected + vertical, count);
            first = selected / CAMPAIGN_ROWS * CAMPAIGN_ROWS;
            int end = Math.min(first + CAMPAIGN_ROWS, count);
            int touchedRow = campaignRowAt(touch, end - first);
            if (touchedRow >= 0) return first + touchedRow;
            if ((input & UpstreamSinglePlayerInput.A_PRESSED) != 0) return selected;
            if (drawnPage != first) {
                rows.clear();
                for (int row = first; row < end; row++) rows.add(label.apply(row));
                drawnPage = first;
            }
            drawCampaignRows(title, rows, selected - first, first > 0, end < count);
            while (System.nanoTime() < nextFrame) Thread.yield();
        }
    }

    private static int campaignDirection(int pressed, int previous, int next) {
        return ((pressed & next) != 0 ? 1 : 0) - ((pressed & previous) != 0 ? 1 : 0);
    }

    static int campaignRowAt(int touch, int visibleRows) {
        if (touch < 0) return -1;
        int x = touch & 0xffff, y = (touch >>> 16) - 54;
        if (x < 8 || x >= 312 || y < 0 || y >= visibleRows * 26 || y % 26 >= 24) return -1;
        return y / 26;
    }

    private void drawCampaignRows(String title, List<String> rows, int focus, boolean previous, boolean next) {
        target.beginLinked(CAMPAIGN_MENU_VIEW);
        try {
            target.beginLinkedBottom();
            target.linkedSession(rows, title, "", focus, previous, next, "", false);
        } finally {
            target.end();
        }
    }

    private boolean showCampaignDefeat(Sector sector) {
        String loss = Strings.stripColors(Core.bundle.format("sector.lost", sector.name()));
        String proceed = Core.bundle.get("continue");
        if (linkedView != null) return showNativeCampaignDefeat(sector, loss, proceed);
        MenuRows rows = encodeMenuRows(new String[]{loss, "A " + proceed});
        while (true) {
            long nextFrame = System.nanoTime() + FRAME_NS;
            int input = pollCampaignInput();
            if (input == -1) return false;
            if ((input & UpstreamSinglePlayerInput.A_PRESSED) != 0) return true;
            drawMenuRows(rows);
            while (System.nanoTime() < nextFrame) Thread.yield();
        }
    }

    private boolean showNativeCampaignDefeat(Sector sector, String loss, String proceed) {
        String title = Core.bundle.get("campaign");
        var camera = Core.camera;
        var view = new LinkedWorldCamera.View(camera.position.x - camera.width / 2f,
            camera.position.y - camera.height / 2f, camera.width, camera.height, Vars.tilesize);
        Runnable panel = () -> target.linkedCampaignDefeat(title, loss, proceed);
        boolean displayed = false;
        while (true) {
            long nextFrame = System.nanoTime() + FRAME_NS;
            int input = pollCampaignInput();
            if (input == -1) return false;
            if (displayed && campaignDefeatAccepted(input, UpstreamSinglePlayerInput.touch())) {
                String route = (input & UpstreamSinglePlayerInput.A_PRESSED) != 0 ? "button" : "touch";
                System.out.println("UPSTREAM_NATIVE_CAMPAIGN_DEFEAT_CONTINUE sector=" + sector.id + " via=" + route);
                return true;
            }
            draws = 0;
            viewport.drawLinked(view, drawWeatherUnder, drawLinkedWorld, false, panel);
            if (!displayed) {
                displayed = true;
                System.out.println("UPSTREAM_NATIVE_CAMPAIGN_DEFEAT_OPEN sector=" + sector.id);
            }
            while (System.nanoTime() < nextFrame) Thread.yield();
        }
    }

    static boolean campaignDefeatAccepted(int input, int touch) {
        int y = touch >>> 16;
        return (input & UpstreamSinglePlayerInput.A_PRESSED) != 0
            || (touch & 0xffff) < 320 && y >= 216 && y < 240;
    }

    private boolean openResearch(TechNode root, Fi saveFile) throws IOException {
        TechNode preferred = root;
        boolean multipleTrees = TechTree.roots.count(candidate ->
            !candidate.requiresUnlock || candidate.content.unlockedHost()) > 1;
        var research = new UpstreamCampaignResearch(root);
        var tree = new UpstreamCampaignResearchTree(root);
        var nodes = tree.visible;
        int selected = 0, page = 0, lastAxis = 0, lastHorizontal = 0;
        boolean detail = false, drewTree = false;
        float zoom = 1f;
        MenuRows rows = null;
        int databaseRow = multipleTrees ? 3 : 2;
        int graphControlCount = databaseRow + 3;
        String treeSwitch = multipleTrees ? "X " + Core.bundle.get("techtree.select") + "\0" : "";
        String zoomLabel = Core.bundle.get("zoom", "Zoom");
        byte[] graphControls = ("A " + Core.bundle.get("info.title") + "\0B "
            + Core.bundle.get("back") + "\0" + treeSwitch + "Y " + Core.bundle.get("database")
            + "\0" + zoomLabel + " +\0" + zoomLabel + " -\0").getBytes(StandardCharsets.UTF_8);
        byte[] researchControls = ("A " + Core.bundle.get("research") + "\0B "
            + Core.bundle.get("back") + "\0").getBytes(StandardCharsets.UTF_8);
        byte[] backControl = ("B " + Core.bundle.get("back") + "\0").getBytes(StandardCharsets.UTF_8);
        System.out.println("UPSTREAM_CAMPAIGN_RESEARCH_OPEN tree=" + root.name + " visible=" + nodes.size);
        while (true) {
            long nextFrame = System.nanoTime() + FRAME_NS;
            int input = UpstreamSinglePlayerInput.poll();
            if (input == -1) return false;

            var selectedNode = nodes.get(selected);
            TechNode node = selectedNode.tech;
            boolean backOnly = detail && (!research.selectable(node) || node.content.unlockedHost());
            boolean switchable = !detail && multipleTrees;
            int controlCount = detail ? (backOnly ? 1 : 2) : graphControlCount;
            int touch = UpstreamTerrainRenderProbe.menuHelpAction(UpstreamSinglePlayerInput.touch(), controlCount);
            if (!detail && ((input & UpstreamSinglePlayerInput.WAVE_PRESSED) != 0 || touch == databaseRow)) {
                return new UpstreamCoreDatabaseMenu(target).run();
            }
            if (!detail) {
                boolean closer = (input & UpstreamLiveBuildControls.ZOOM_IN_PRESSED) != 0 || touch == databaseRow + 1;
                boolean farther = (input & UpstreamLiveBuildControls.ZOOM_OUT_PRESSED) != 0 || touch == databaseRow + 2;
                float nextZoom = UpstreamCampaignResearchTree.scrollZoom(zoom, (farther ? 1 : 0) - (closer ? 1 : 0));
                if (nextZoom != zoom) {
                    zoom = nextZoom;
                    System.out.println("UPSTREAM_CAMPAIGN_RESEARCH_ZOOM tree=" + root.name
                        + " percent=" + Math.round(zoom * 100f));
                }
            }
            if (switchable && ((input & UpstreamSinglePlayerInput.X_PRESSED) != 0 || touch == 2)) {
                int index = TechTree.roots.indexOf(root, true);
                do {
                    index = (index + 1) % TechTree.roots.size;
                    root = TechTree.roots.get(index);
                } while (root != preferred && root.requiresUnlock && !root.content.unlockedHost());
                research = new UpstreamCampaignResearch(root);
                tree = new UpstreamCampaignResearchTree(root);
                nodes = tree.visible;
                selected = page = lastAxis = lastHorizontal = 0;
                zoom = 1f;
                drewTree = false;
                rows = null;
                System.out.println("UPSTREAM_CAMPAIGN_RESEARCH_SWITCH tree=" + root.name);
                continue;
            }
            if (backOnly && touch == 0) touch = 1;
            if ((input & UpstreamSinglePlayerInput.B_PRESSED) != 0 || touch == 1) {
                if (!detail) return true;
                detail = false;
                rows = null;
            } else if ((input & UpstreamSinglePlayerInput.A_PRESSED) != 0 || touch == 0) {
                if (!detail) {
                    detail = true;
                    page = 0;
                    rows = null;
                    System.out.println("UPSTREAM_CAMPAIGN_RESEARCH_SELECTED node=" + node.content.name
                        + " selectable=" + research.selectable(node));
                } else if (research.spend(node)) {
                    if (saveFile != null) session.save(saveFile);
                    else Core.settings.manualSave();
                    tree.refresh();
                    selected = nodes.indexOf(selectedNode, true);
                    rows = null;
                    System.out.println("UPSTREAM_CAMPAIGN_RESEARCH_CHANGED node=" + node.content.name
                        + " unlocked=" + node.content.unlockedHost());
                }
            }

            int axis = (byte)(input >> 8);
            int direction = axis > 60 && lastAxis <= 20 ? -1 : axis < -60 && lastAxis >= -20 ? 1 : 0;
            lastAxis = axis;
            int horizontal = (byte)input;
            int branch = horizontal > 60 && lastHorizontal <= 20 ? 1
                : horizontal < -60 && lastHorizontal >= -20 ? -1 : 0;
            lastHorizontal = horizontal;
            if (direction != 0) {
                if (detail) {
                    int lastPage = Math.max(0, (node.requirements.length + node.objectives.size - 1) / 4);
                    page = Mathf.clamp(page + direction, 0, lastPage);
                } else {
                    selected = Mathf.clamp(selected + direction, 0, nodes.size - 1);
                }
                rows = null;
            } else if (!detail && branch != 0) {
                int next = tree.horizontalIndex(selectedNode, branch);
                if (next >= 0) {
                    selected = next;
                    rows = null;
                }
            }
            if (detail) {
                if (rows == null) rows = encodeMenuRows(researchDetail(node, research, page));
                boolean canResearch = research.selectable(node) && !node.content.unlockedHost();
                drawMenuRows(rows, canResearch ? researchControls : backControl, canResearch ? 2 : 1);
            } else {
                selectedNode = nodes.get(selected);
                if (rows == null) {
                    String title = research.selectable(selectedNode.tech)
                        ? selectedNode.tech.content.localizedName : "???";
                    rows = encodeMenuRows(new String[]{root.localizedName(), title});
                }
                drawResearchTree(tree, selectedNode, research, rows, graphControls, graphControlCount, zoom);
                if (!drewTree) {
                    drewTree = true;
                    System.out.println("UPSTREAM_CAMPAIGN_RESEARCH_TREE_FRAME tree=" + root.name + " visible=" + nodes.size);
                }
            }
            while (System.nanoTime() < nextFrame) Thread.yield();
        }
    }

    private void drawResearchTree(UpstreamCampaignResearchTree tree, UpstreamCampaignResearchTree.Node selected,
                                  UpstreamCampaignResearch research, MenuRows caption, byte[] controls,
                                  int controlCount, float zoom) {
        float scale = 0.55f * zoom, size = selected.width * scale, half = size / 2f;
        float border = 2f * zoom;
        float offsetX = 200f - selected.x * scale, offsetY = 120f + selected.y * scale;
        int accent = Integer.reverseBytes(Pal.accent.rgba8888());
        int gray = Integer.reverseBytes(Pal.gray.rgba8888());
        int available = Integer.reverseBytes(Color.gray.rgba8888());
        // This graph uses the whole 400×240 top screen for both panels and sprites.
        target.begin(0, 0, 20, 12);
        try {
            for (var node : tree.visible) {
                if (node.parent == null) continue;
                float x = offsetX + node.x * scale, y = offsetY - node.y * scale;
                float px = offsetX + node.parent.x * scale, py = offsetY - node.parent.y * scale;
                if ((x < 0f && px < 0f) || (x > 400f && px > 400f)
                        || (y < 0f && py < 0f) || (y > 240f && py > 240f)) continue;
                int color = node.tech.content.unlockedHost() ? accent : gray;
                if (Mathf.equal(Math.abs(x - px), Math.abs(y - py), scale)
                        && Mathf.dstm(x, y, px, py) <= size * 3f) {
                    target.hudLine(px, py, x, y, 4f * scale, color);
                } else {
                    target.hudLine(px, py, x, py, 4f * scale, color);
                    target.hudLine(x, py, x, y, 4f * scale, color);
                }
            }
            for (var node : tree.visible) {
                float x = offsetX + node.x * scale - half, y = offsetY - node.y * scale - half;
                if (x + size <= 0f || x >= 400f || y + size <= 0f || y >= 240f) continue;
                target.hudPanel(x, y, size, size, node == selected ? accent : gray);
                target.hudPanel(x + border, y + border, size - 2f * border, size - 2f * border, 0xff292525);
                var content = node.tech.content;
                boolean selectable = research.selectable(node.tech);
                if (selectable && content.uiIcon == null) content.loadIcon();
                var icon = selectable ? content.uiIcon : Core.atlas.find("lock-small");
                if (icon != null && icon.found()) {
                    int tint = content.unlockedHost() ? -1 : selectable ? available : gray;
                    float iconScale = (size - 4f * border) / Math.max(icon.width, icon.height);
                    float width = icon.width * iconScale, height = icon.height * iconScale;
                    target.hudSprite(icon, 0, 0, icon.width, icon.height,
                        x + half - width / 2f, y + half - height / 2f, width, height, tint);
                }
            }
            target.drawObjective(caption.labels[0], caption.characters[0], null, 6f);
            target.drawObjective(caption.labels[1], caption.characters[1], null, 24f);
            target.drawMenuHelp(controls, controlCount);
        } finally {
            target.end();
        }
    }

    private static String[] researchDetail(TechNode node, UpstreamCampaignResearch research, int page) {
        int first = page * 4, end = Math.min(first + 4, node.requirements.length + node.objectives.size);
        String[] captions = new String[2 + end - first];
        captions[0] = research.selectable(node) ? node.content.localizedName : "???";
        for (int i = first; i < end; i++) {
            if (i < node.objectives.size) {
                var objective = node.objectives.get(i);
                captions[i - first + 1] = (objective.complete() ? "[x] " : "[ ] ")
                    + Strings.stripColors(objective.display()).replace('\n', ' ');
            } else {
                int index = i - node.objectives.size;
                var requirement = node.requirements[index];
                captions[i - first + 1] = requirement.item.localizedName + "  "
                    + node.finishedRequirements[index].amount + " / " + requirement.amount
                    + "  (+" + research.available(requirement.item) + ")";
            }
        }
        String status = node.content.unlockedHost() ? Strings.stripColors(Core.bundle.format("researched", node.content.localizedName))
            : research.selectable(node) ? "A " + Core.bundle.get("research") : Core.bundle.get("locked");
        captions[captions.length - 1] = status + "   B " + Core.bundle.get("back");
        return captions;
    }

    private boolean runMainLoop(Fi saveFile) throws IOException {
        var unit = session.ensurePlayerSpawn();
        UpstreamHudFixture.apply();
        lastCopper = session.coreCopper();
        if (unit != null) {
            System.out.println("UPSTREAM_SP_READY unit=" + unit.id() + " x=" + unit.x() + " y=" + unit.y()
                + " copper=" + lastCopper + " wave=" + Vars.state.wave);
        }

        long previousTime = System.nanoTime();
        session.beginPlaytimeInterval(previousTime);
        long accumulator = 0L;
        while (true) {
            UpstreamNotification.update(1f / 60f);
            int input = linkedView == null ? UpstreamSinglePlayerInput.poll() : UpstreamSinglePlayerInput.pollSession();
            long now = System.nanoTime();
            session.updatePlaytime(now);
            if (input == -1) return false;
            if (acceleratorFlight == null && campaignSlot != null && (input & UpstreamSinglePlayerInput.CAMPAIGN_HELD) != 0
                    && (input & UpstreamSinglePlayerInput.SAVE_PRESSED) != 0) return true;
            int touch = UpstreamSinglePlayerInput.touch();
            boolean linkedOverlayOwnsFrame = false;
            if (acceleratorFlight != null) {
                linkedOverlayOwnsFrame = true;
            } else if (linkedView != null) {
                boolean panel = pauseOpen || buildingControls.blocksWeaponInput();
                linkedView.hostingOptions(sessionHooks.canHost(), sessionHooks.hosting());
                linkedView.sessionSaveContext(saveFile, campaignSlot != null);
                boolean sessionWasOpen = linkedView.sessionOpen();
                linkedOverlayOwnsFrame = linkedView.blocksGameplay();
                SelectGesture.Sample cameraInput = linkedView.input(panel, touch, now);
                var launch = linkedView.takeAcceleratorRequest();
                if (launch != null && !Vars.state.isPaused()) {
                    acceleratorFlight = UpstreamAcceleratorFlight.start(launch);
                    if (acceleratorFlight != null) {
                        if (campaignSlot == null) campaignSlot = saveFile;
                        System.out.println("UPSTREAM_ACCELERATOR_DEPARTURE planet=" + launch.origin().planet.name
                            + " sector=" + launch.origin().id + " cargo=" + acceleratorFlight.cargo.total);
                    }
                }
                if (sessionWasOpen != linkedView.sessionOpen()) syncNativePause(linkedView.sessionOpen());
                linkedOverlayOwnsFrame |= linkedView.blocksGameplay();
                if (linkedView.takeResearchChange() && saveFile != null) session.save(saveFile);
                var load = linkedView.takeSessionSaveLoad();
                if (load != null && saveFile != null) {
                    unit = null;
                    loadPauseSave(new PauseLoad(load.file(), load.picked(), load.saveCount(), false));
                    if (load.picked()) saveFile = load.file();
                    previousTime = System.nanoTime();
                    accumulator = 0L;
                    continue;
                }
                String newSaveName = linkedView.takeNamedSessionSave();
                if (newSaveName != null && saveFile != null) {
                    try {
                        saveFile = session.createNamedOfflineSave(newSaveName);
                        linkedView.sessionNotice("Saved " + newSaveName);
                        System.out.println("UPSTREAM_NATIVE_NAMED_SAVE file=" + saveFile.name());
                    } catch (IOException | RuntimeException failure) {
                        linkedView.sessionNotice("Could not create save");
                        System.out.println("UPSTREAM_NATIVE_NAMED_SAVE failed=" + failure.getMessage());
                    }
                }
                var sessionAction = linkedView.sessionAction();
                if (sessionAction != null) {
                    switch (sessionAction) {
                        case RESPAWN -> UpstreamPlayerControl.respawn();
                        case SAVE -> {
                            if (saveFile == null) break;
                            session.save(saveFile);
                            linkedView.sessionNotice("Saved " + saveFile.name());
                            System.out.println("UPSTREAM_NATIVE_SESSION saved=true");
                        }
                        case CAMPAIGN -> {
                            if (campaignSlot != null) {
                                pausePlanetMapRequested = true;
                                return true;
                            }
                        }
                        case HOST, STOP_HOST -> {
                            try {
                                sessionHooks.toggleHosting();
                            } catch (IOException failure) {
                                System.out.println("UPSTREAM_HOST_ERROR " + failure.getMessage());
                                UpstreamNotification.show(Core.bundle.get("server.error"), 4f);
                            }
                        }
                        case QUIT -> {
                            if (saveFile != null) session.save(saveFile);
                            returnToTitleRequested = true;
                            return false;
                        }
                        case RETURN_EDITOR -> {
                            returnToEditorRequested = true;
                            return false;
                        }
                        default -> {}
                    }
                }
                input &= ~(UpstreamSinglePlayerInput.SAVE_PRESSED | (3 << 26));
                if ((cameraInput.held() & SelectGesture.L) == 0) input &= ~UpstreamSinglePlayerInput.L_HELD;
                if ((cameraInput.pressed() & SelectGesture.R) == 0) input &= ~UpstreamSinglePlayerInput.R_PRESSED;
                if ((cameraInput.held() & SelectGesture.R) == 0) input &= ~UpstreamSinglePlayerInput.CAMPAIGN_HELD;
                if (!panel && !linkedOverlayOwnsFrame) {
                    input = UpstreamSinglePlayerInput.linkedWorldInput(input, linkedView.movementAxes(), linkedView.leftHandedControls());
                    touch = -1;
                }
            }

            var sector = Vars.state.rules.sector;
            int researchKeys = UpstreamSinglePlayerInput.L_HELD | UpstreamSinglePlayerInput.SAVE_PRESSED;
            if (acceleratorFlight == null && sector != null && sector.planet.techTree != null
                    && (input & researchKeys) == researchKeys) {
                if (!openResearch(sector.planet.techTree, saveFile)) return false;
                previousTime = System.nanoTime();
                session.beginPlaytimeInterval(previousTime);
                accumulator = 0L;
                continue;
            }

            int axis = (byte)(input >> 8);
            int direction = axis > 60 && pauseAxis <= 20 ? -1 : axis < -60 && pauseAxis >= -20 ? 1 : 0;
            pauseAxis = axis;
            if (linkedOverlayOwnsFrame) {
                moveInput.setZero();
                if (unit != null) weaponInput.updatePilot(unit, PilotCommand.IDLE);
            } else if (pauseOpen) {
                if (settingsOpen) {
                    if (direction != 0) settingsMenu.move(direction);
                    if ((input & UpstreamSinglePlayerInput.A_PRESSED) != 0) {
                        if (settingsMenu.backSelected()) {
                            settingsOpen = false;
                        } else {
                            String category = settingsMenu.categorySelected();
                            if (category != null) {
                                if (!chooseStockSettings(Core.settings, category)) return false;
                                openHudSettings(Core.settings);
                                previousTime = System.nanoTime();
                            } else {
                                toggleHudSetting(Core.settings);
                            }
                        }
                    } else if ((input & (UpstreamSinglePlayerInput.B_PRESSED
                            | UpstreamSinglePlayerInput.X_PRESSED)) != 0) {
                        settingsOpen = false;
                    }
                    moveInput.setZero();
                } else {
                    if (sessionHooks.canHost() && !pauseMenu.confirmingQuit()
                            && (input & UpstreamSinglePlayerInput.R_PRESSED) != 0) {
                        try {
                            sessionHooks.toggleHosting();
                            closePauseMenu();
                        } catch (IOException failure) {
                            System.out.println("UPSTREAM_HOST_ERROR " + failure.getMessage());
                            UpstreamNotification.show(Core.bundle.get("server.error"), 4f);
                            closePauseMenu();
                        }
                        previousTime = System.nanoTime();
                        accumulator = 0L;
                        continue;
                    }
                    if ((input & UpstreamSinglePlayerInput.WAVE_PRESSED) != 0 && !pauseMenu.confirmingQuit()) {
                        if (!new UpstreamCoreDatabaseMenu(target).run()) return false;
                        previousTime = System.nanoTime();
                        accumulator = 0L;
                        continue;
                    }
                    if (direction != 0) {
                        pauseMenu.move(direction);
                        if (pauseMenu.actionAt(pauseMenu.selected()) == UpstreamPauseMenu.Action.PLANET_MAP) {
                            System.out.println("UPSTREAM_PAUSE_MENU selected=planetmap");
                        }
                    }
                    if ((input & UpstreamSinglePlayerInput.A_PRESSED) != 0) {
                        var action = pauseMenu.activate();
                        if (action == UpstreamPauseMenu.Action.RESUME) {
                            closePauseMenu();
                        } else if (action == UpstreamPauseMenu.Action.LOAD && saveFile != null) {
                            var choice = choosePauseSave(saveFile);
                            if (choice.exit()) return false;
                            if (choice.file() != null) {
                                closePauseMenu();
                                unit = null;
                                loadPauseSave(choice);
                            }
                            previousTime = System.nanoTime();
                            accumulator = 0L;
                            continue;
                        } else if (action == UpstreamPauseMenu.Action.RESEARCH) {
                            closePauseMenu();
                            var researchSector = Vars.state.rules.sector;
                            if (researchSector == null || researchSector.planet == null
                                    || researchSector.planet.techTree == null
                                    || !openResearch(researchSector.planet.techTree, saveFile)) return false;
                            previousTime = System.nanoTime();
                            accumulator = 0L;
                            continue;
                        } else if (action == UpstreamPauseMenu.Action.PLANET_MAP && campaignSlot != null) {
                            pausePlanetMapRequested = true;
                            closePauseMenu();
                            System.out.println("UPSTREAM_PAUSE_MENU planetmap=true sector=" + Vars.state.rules.sector.id);
                            return true;
                        } else if (action == UpstreamPauseMenu.Action.SETTINGS) {
                            settingsOpen = true;
                            openHudSettings(Core.settings);
                            System.out.println("UPSTREAM_PAUSE_MENU settings=true");
                        } else if (action == UpstreamPauseMenu.Action.SAVE && saveFile != null) {
                            session.save(saveFile);
                            System.out.println("UPSTREAM_PAUSE_MENU save=true");
                        } else if (action == UpstreamPauseMenu.Action.QUIT) {
                            pauseOpen = false;
                            if (saveFile != null) session.save(saveFile);
                            returnToTitleRequested = true;
                            System.out.println("UPSTREAM_PAUSE_MENU quit=true");
                            return false;
                        }
                    } else if ((input & (UpstreamSinglePlayerInput.B_PRESSED
                            | UpstreamSinglePlayerInput.X_PRESSED)) != 0) {
                        if (pauseMenu.cancel() == UpstreamPauseMenu.Action.RESUME) closePauseMenu();
                    }
                    moveInput.setZero();
                }
            } else {
                moveInput.set((byte)input / 127f, (byte)(input >>> 8) / 127f);
                if (moveInput.len2() < DEAD_ZONE * DEAD_ZONE) {
                    moveInput.setZero();
                } else {
                    moveInput.limit(1f);
                }
                boolean mapWasOpen = minimapView.open();
                boolean toggleMap = linkedView == null && (input & UpstreamSinglePlayerInput.R_PRESSED) != 0
                    && (mapWasOpen || !buildingControls.blocksWeaponInput());
                if (toggleMap) {
                    if (mapWasOpen) {
                        minimapView.close();
                    } else {
                        boolean useCamera = unit == null || unit.dead();
                        float focusX = useCamera ? Core.camera.position.x : unit.x();
                        float focusY = useCamera ? Core.camera.position.y : unit.y();
                        minimapView.openView(Vars.world.width(), Vars.world.height(),
                            focusX / Vars.tilesize, focusY / Vars.tilesize);
                        minimapFrame = 0;
                        uploadMinimap();
                    }
                    System.out.println("UPSTREAM_MINIMAP_VIEW open=" + minimapView.open());
                }
                if (minimapView.open()) {
                    if ((input & UpstreamSinglePlayerInput.B_PRESSED) != 0) {
                        minimapView.close();
                        System.out.println("UPSTREAM_MINIMAP_VIEW open=false");
                    }
                    if ((input & UpstreamSinglePlayerInput.X_PRESSED) != 0) minimapView.zoomBy(1f / 1.5f);
                    if ((input & UpstreamSinglePlayerInput.WAVE_PRESSED) != 0) minimapView.zoomBy(1.5f);
                    if ((input & (UpstreamSinglePlayerInput.X_PRESSED
                            | UpstreamSinglePlayerInput.WAVE_PRESSED)) != 0) {
                        System.out.println("UPSTREAM_MINIMAP_VIEW zoom=" + minimapView.zoom());
                    }
                    if (!moveInput.isZero()) {
                        minimapView.move(-moveInput.x * 4f, moveInput.y * 4f);
                    }
                    moveInput.setZero();
                } else {
                    boolean aimHeld = (input & UpstreamSinglePlayerInput.X_HELD) != 0;
                    boolean fireHeld = (input & UpstreamSinglePlayerInput.L_HELD) != 0;
                    if (linkedView == null && weaponInput.releasePauses((input & UpstreamSinglePlayerInput.X_PRESSED) != 0,
                            aimHeld, !moveInput.isZero(), fireHeld, now)
                            && !buildingControls.buildingConfig().editingInstructions()) {
                        openPauseMenu();
                    }
                    if ((input & UpstreamSinglePlayerInput.WAVE_PRESSED) != 0) {
                        int wave = session.triggerWave();
                        int enemies = Groups.unit.count(u -> u.team == Vars.state.rules.waveTeam && !u.dead);
                        System.out.println("UPSTREAM_SP_WAVE wave=" + wave + " enemies=" + enemies);
                    }
                    if (saveFile != null && (input & UpstreamSinglePlayerInput.SAVE_PRESSED) != 0) {
                        session.save(saveFile);
                        if (unit != null) {
                            int shots = UpstreamOfflineWeaponInput.totalShots(unit);
                            if (shots > 0) System.out.println("UPSTREAM_SP_WEAPON_SAVED shots=" + shots);
                        }
                    }

                    unit = session.ensurePlayerSpawn();
                    if (unit != null) {
                        buildingControls.update(unit, input, touch);
                        unit = session.ensurePlayerSpawn();
                    }
                    if (unit != null) {
                        boolean anchored = unit instanceof BlockUnitc;
                        boolean overlay = buildingControls.blocksWeaponInput();
                        if (linkedView != null) {
                            weaponInput.updatePilot(unit, overlay || Vars.state.isPaused() ? PilotCommand.IDLE
                                : linkedView.pilotCommand());
                        } else {
                            weaponInput.update(unit, moveInput, (anchored || weaponInput.aimMode()) && !moveInput.isZero(),
                                fireHeld && !overlay && !Vars.state.isPaused());
                        }
                        if (anchored) moveInput.setZero();
                    }
                    if (weaponInput.aimMode()) moveInput.setZero();
                }
            }
            long elapsed = Math.min(Math.max(0L, now - previousTime), FRAME_NS * 4L);
            previousTime = now;
            accumulator += elapsed;

            if (Vars.state.isPaused()) {
                accumulator = 0L;
            } else {
                int steps = 0;
                while (accumulator >= FRAME_NS && steps < 2) {
                    session.stepSimulation(moveInput.x, moveInput.y);
                    if (acceleratorFlight != null) {
                        if (acceleratorFlight.tick()) return true;
                    } else if (campaignSlot != null && Vars.state.gameOver) return true;
                    accumulator -= FRAME_NS;
                    steps++;
                }
                if (steps == 2 && accumulator >= FRAME_NS * 2L) {
                    accumulator = 0L;
                }
            }

            unit = session.ensurePlayerSpawn();
            if (!editorPlaytesting) sessionHooks.tick();
            updateTelemetry(unit, input);
            render(unit);
            Thread.yield();
        }
    }

    private void updateTelemetry(Unit unit, int input) {
        if (unit != null) {
            if (reportedControl != unit) {
                reportedControl = unit;
                System.out.println("UPSTREAM_CONTROL_FOCUS target=" + UpstreamPlayerControl.name(unit));
            }
            if (!moveInput.isZero() && !moving) {
                moving = true;
                inputDevice = (input & UpstreamSinglePlayerInput.DPAD_ACTIVE) != 0 ? "dpad" : "circle";
                System.out.println("UPSTREAM_SP_MOVING unit=" + unit.id() + " input=" + inputDevice);
            } else if (moving && moveInput.isZero() && unit.vel.len2() < STOP_SPEED * STOP_SPEED) {
                moving = false;
                System.out.println("UPSTREAM_SP_STOPPED unit=" + unit.id() + " input=" + inputDevice
                    + " x=" + unit.x() + " y=" + unit.y());
            }
        }
        var core = session.core();
        int copper = core == null ? 0 : core.items.get(Items.copper);
        if (copper != lastCopper) {
            if (copper > lastCopper) {
                System.out.println("UPSTREAM_SP_MINED item=copper copper=" + copper);
            }
            lastCopper = copper;
        }
    }

    private void uploadMinimap() {
        byte[] pixels = UpstreamMinimap.sample(64);
        if (pixels == null) return;
        target.uploadFullscreenMinimap(pixels, 64);
        if (!reportedMinimap) {
            reportedMinimap = true;
            int marker = UpstreamMinimap.playerIndex(64);
            System.out.println("UPSTREAM_MINIMAP size=64 hash="
                + Long.toUnsignedString(UpstreamMinimap.hash(pixels), 16)
                + (marker < 0 ? "" : " cell=" + (marker % 64) + "," + (marker / 64)));
        }
    }

    private void updateBuildLabels() {
        var primary = buildingControls.shortcut(0);
        if (primary == lastPrimaryShortcut) return;
        var secondary = buildingControls.shortcut(1);
        System.out.println("UPSTREAM_INTERFACE_GRAPHICS labels");
        var labels = String.join("\0", primary.localizedName, secondary.localizedName,
            Core.bundle.get("keybind.rotate.name"), Core.bundle.get("waves.remove"),
            "List", "Config", Core.bundle.get("back"), Core.bundle.get("command.mine"),
            Core.bundle.get("category.items"), "Give", Core.bundle.get("command"), "Type", "Stance",
            "Ctrl", Core.bundle.get("back"), "Schem") + "\0";
        target.buildLabels(labels.getBytes(StandardCharsets.UTF_8));
        lastPrimaryShortcut = primary;
        System.out.println("UPSTREAM_BUILD_SHORTCUTS primary=" + primary.name + " secondary=" + secondary.name);
    }

    private void render(Unit unit) {
        session.advanceRenderFrame();
        updateBuildLabels();
        target.fullscreenMinimap(minimapView.open() && !pauseOpen);
        if (minimapView.open() && !pauseOpen && ++minimapFrame >= 60) {
            minimapFrame = 0;
            uploadMinimap();
        }
        controlled = unit;
        if (buildingControls != null) {
            int zoom = buildingControls.consumeZoom();
            if (zoom != 0) {
                viewport.zoomBy(zoom * UpstreamTerrainDrawProbe.ZOOM_STEP);
                System.out.println("UPSTREAM_CAMERA_ZOOM zoom=" + viewport.zoom()
                    + " span=" + viewport.width() + "x" + viewport.height());
            }
        }
        float x = unit == null ? Vars.player.x() : unit.x();
        float y = unit == null ? Vars.player.y() : unit.y();
        if (linkedView != null && !pauseOpen && !minimapView.open() && !buildingControls.blocksWeaponInput()) {
            var view = linkedView.view(x, y);
            if (acceleratorFlight != null) view = acceleratorFlight.view(view, linkedView.zoom());
            Core.camera.width = view.width();
            Core.camera.height = view.height();
            Core.camera.position.set(view.left() + view.width() / 2f, view.bottom() + view.height() / 2f);
            advanceVisualState();
            draws = 0;
            viewport.drawLinked(view, drawWeatherUnder, drawLinkedWorld, drawLinkedTopOverlay,
                acceleratorFlight == null && linkedView.worldVisibleBelow(), drawLinkedControls);
            linkedView.frameDrawn();
            return;
        }
        viewport.moveTo(World.toTile(x) - viewport.width() / 2,
                        World.toTile(y) - viewport.height() / 2);
        Core.camera.width = viewport.width() * Vars.tilesize;
        Core.camera.height = viewport.height() * Vars.tilesize;
        Core.camera.position.set((viewport.left - 0.5f) * Vars.tilesize + Core.camera.width / 2f,
            (viewport.bottom - 0.5f) * Vars.tilesize + Core.camera.height / 2f);
        advanceVisualState();
        draws = 0;
        viewport.draw(drawWeatherUnder, drawEntities);
        buildingControls.viewport(viewport.left, viewport.bottom, viewport.width(), viewport.height());
        if (unit != null && (lastLeft != viewport.left || lastBottom != viewport.bottom)) {
            lastLeft = viewport.left;
            lastBottom = viewport.bottom;
            System.out.println("UPSTREAM_SP_FRAME unit=" + unit.id() + " left=" + lastLeft
                + " bottom=" + lastBottom + " sprites=" + draws + " wave=" + Vars.state.wave);
        }
    }

    private void advanceVisualState() {
        long now = System.nanoTime();
        frameSeconds = previousVisualFrame == 0 ? 1f / 60f
            : (now - previousVisualFrame) * (1f / 1_000_000_000f);
        previousVisualFrame = now;
        float oldDelta = Time.delta;
        Time.updateGlobal();
        Time.delta = oldDelta;
        float delta = Math.min(frameSeconds * 60f, Vars.maxDeltaClient);
        Time.delta = delta;
        try {
            audio.update(now);
            weatherLayers.advance();
            if (Vars.state.isPaused()) return;
            Time.setInternalTime(Time.getInternalTime() + delta);
            for (var unit : Groups.unit) {
                if (unit instanceof UnitWaterMove boat) boat.advanceWake();
                if (unit instanceof Tankc tank) {
                    tank.updateLastPosition();
                    tank.treadTime(tank.treadTime() + tank.deltaLen());
                }
            }
        } finally {
            Time.delta = oldDelta;
        }
    }

    private void drawLinkedControls() {
        if (acceleratorFlight == null) {
            linkedView.drawControls(target, worldLabel);
        } else {
            String title = acceleratorFlight.request.source().block.localizedName;
            String destination = Strings.stripColors(acceleratorFlight.destination().name());
            target.linkedSession(List.of(destination), title, "", -1, false, false, "", false, 0);
        }
    }

    private void drawLinkedTopOverlay() {
        if (acceleratorFlight == null) {
            linkedView.drawConstructionResources(target);
        } else {
            int alpha = Math.round(acceleratorFlight.fade() * 255f);
            if (alpha != 0) {
                target.hudPanel(0f, 0f, LinkedWorldCamera.TOP_WIDTH, LinkedWorldCamera.TOP_HEIGHT,
                    (alpha << 24) | 0x00ffffff);
            }
        }
    }

    private void drawEntities() {
        drawEntities(true);
    }

    private void drawEntities(boolean showHud) {
        // Close a frame abandoned by a throw so the next frame starts clean.
        port.render.UpstreamBuildingLights.end();
        // Stock light accumulation spans the whole world pass, so unit and
        // bullet lights reach the same low-resolution buffer as buildings.
        port.render.UpstreamBuildingLights.begin(viewport.left, viewport.bottom,
            viewport.width(), viewport.height());
        buildingLayers.render(viewport, Vars.player.team(), UpstreamSinglePlayerApp::supportsBuildingDraw);
        drawConstructBuilds();
        Draw.sort(true);
        try {
            for (var unit : Groups.unit) {
                if (unit instanceof BlockUnitc) continue;
                int x = World.toTile(unit.x()), y = World.toTile(unit.y());
                if (x < viewport.left || x >= viewport.left + viewport.width()
                        || y < viewport.bottom || y >= viewport.bottom + viewport.height()) continue;
                loadUnitGraphics(unit);
                unit.draw();
                if (unit == controlled) draws++;
                if (unit.team == Vars.state.rules.waveTeam && reportedEnemies.add(unit.id)) {
                    System.out.println("UPSTREAM_SP_ENEMY type=" + unit.type.name + " id=" + unit.id
                        + " x=" + unit.x() + " y=" + unit.y());
                }
            }
            for (var bullet : Groups.bullet) {
                int x = World.toTile(bullet.x()), y = World.toTile(bullet.y());
                if (x < viewport.left || x >= viewport.left + viewport.width()
                        || y < viewport.bottom || y >= viewport.bottom + viewport.height()) continue;
                loadBulletGraphics(bullet.type());
                bullet.draw();
            }
            if (acceleratorFlight != null) {
                UpstreamClientEffects.draw(viewport);
                acceleratorFlight.draw();
            }
        } finally {
            Draw.sort(false);
        }
        if (showHud) UpstreamObjectiveMarkers.draw(Vars.state.rules, 240f / (viewport.height() * Vars.tilesize),
            worldLabel);
        if (Core.settings.getBool("showweather", true)) weatherLayers.drawOver();
        if (acceleratorFlight != null) acceleratorFlight.drawClouds();
        if (!showHud) {
            port.render.UpstreamBuildingLights.end();
            linkedView.drawSelectionRange();
            return;
        }
        var orders = buildingControls.orders();
        orders.draw(viewport);
        var schematics = buildingControls.schematics();
        schematics.draw(viewport);
        port.render.UpstreamBuildingLights.end();
        if (!pauseOpen) assemblerInspection.drawSelection(buildingControls, Vars.player.team());
        drawCoreItems();
        drawPositionReadout();
        float hudY = drawStatusHud();
        // Base Block.setBars order: health, power, items, then liquids.
        hudY = buildingBasicBars.drawHealth(target, buildingControls, Vars.player.team(), hudY);
        hudY = buildingPowerHud.draw(target, buildingControls, Vars.player.team(), hudY);
        hudY = buildingBasicBars.drawItems(target, buildingControls, Vars.player.team(), hudY);
        hudY = buildingLiquidHud.draw(target, buildingControls, Vars.player.team(), hudY);
        hudY = buildingSpecificBars.draw(target, buildingControls, Vars.player.team(), hudY, frameSeconds);
        hudY = assemblerInspection.drawOutput(target, buildingControls, Vars.player.team(), hudY);
        drawObjectives(hudY);
        worldMessages.draw(target);
        drawBossBar();
        if (pauseOpen) drawPauseMenu();
        else drawFullscreenMinimap();
        var block = buildingControls.block();
        var catalog = buildingControls.catalog();
        var config = buildingControls.buildingConfig();
        var inventory = buildingControls.inventory();
        var commandMenu = orders.menu();
        int shortcut = block == buildingControls.shortcut(0) ? 0 : block == buildingControls.shortcut(1) ? 1 : -1;
        target.buildOverlay(buildingControls.cursorX() - viewport.left, buildingControls.cursorY() - viewport.bottom,
            shortcut, buildingControls.rotation(), buildingControls.removing(), block.rotate,
            catalog.isOpen() || config.isOpen() || inventory.isOpen() || commandMenu.isOpen() || schematics.isOpen(),
            buildingControls.configuring(), buildingControls.selectingMine(), buildingControls.inventoryAction(),
            orders.mode(), buildingControls.selectingControl(), schematics.active());
        if (schematics.isOpen()) {
            drawMenu(schematics.labels(), schematics.icons(), -1, schematics.previousPage(), schematics.nextPage(),
                UpstreamTerrainRenderProbe.SCHEMATIC_CATALOG);
        } else if (commandMenu.isOpen()) {
            target.buildCatalogRows(commandMenu.labels(), commandMenu.icons(), orders.activeMenuRows(),
                commandMenu.previous(), commandMenu.next(),
                commandMenu.stances() ? UpstreamTerrainRenderProbe.STANCE_CATALOG : UpstreamTerrainRenderProbe.COMMAND_CATALOG);
        } else if (catalog.isOpen()) {
            drawMenu(catalog.labels(), catalog.iconIds(), catalog.selectedRow(block),
                catalog.previousPage(), catalog.nextPage(), UpstreamTerrainRenderProbe.BLOCK_CATALOG);
        } else if (config.isOpen()) {
            drawMenu(config.labels(), config.iconIds(), config.selectedRow(),
                config.previousPage(), config.nextPage(),
                config.reconstructorCommands() ? UpstreamTerrainRenderProbe.COMMAND_CATALOG
                    : config.unitPlans() ? UpstreamTerrainRenderProbe.UNIT_CATALOG
                    : config.blockPlans() ? UpstreamTerrainRenderProbe.BLOCK_CATALOG
                    : UpstreamTerrainRenderProbe.ITEM_CATALOG);
        } else if (inventory.isOpen()) {
            drawMenu(inventory.labels(), inventory.iconIds(), -1, inventory.previousPage(), inventory.nextPage(),
                UpstreamTerrainRenderProbe.ITEM_CATALOG);
        } else {
            lastMenu = null;
        }
    }

    private void drawConstructBuilds() {
        Draw.sort(true);
        try {
            for (var build : Groups.build) {
                if (!(build instanceof ConstructBuild cb) || cb.current == Blocks.air) continue;
                if (!viewport.contains(build)) continue;
                Draw.z(Layer.blockBuilding);
                Draw.color(Pal.accent, Pal.remove, cb.constructColor);
                if (cb.current.fullIcon == null) cb.current.loadIcon();
                if (cb.current.fullIcon != null && cb.current.fullIcon.found()) {
                    Draw.rect(cb.current.fullIcon, cb.x, cb.y, cb.current.rotate ? cb.rotdeg() : 0f);
                }
                Draw.reset();
            }
        } finally {
            Draw.sort(false);
        }
    }

    private void drawWorldLabel(UpstreamLabelText.Label text, float x, float y, int flags, float size, int align, int lineAlign) {
        if (encodedLabel != text) {
            encodedCharacters = UpstreamHudLabels.encodeLabel(text);
            encodedLabel = text;
        }
        target.drawWorldLabel(text.plain(), encodedCharacters, x, y, flags, size, align, lineAlign);
    }

    private float drawStatusHud() {
        var rows = new java.util.ArrayList<>(UpstreamStatusHud.collect());
        if (Core.settings.getBool("showperformance", false)) {
            int fps = frameSeconds > 0f ? Math.round(1f / frameSeconds) : 0;
            rows.add(new UpstreamObjectiveHud.Row("FPS " + fps, "FPS " + fps, "none", null));
        }
        if (!rows.equals(lastStatus)) {
            statusLabels = new byte[rows.size()][];
            statusCharacters = new int[rows.size()][];
            for (int i = 0; i < rows.size(); i++) {
                statusLabels[i] = (rows.get(i).text() + "\0").getBytes(StandardCharsets.UTF_8);
                statusCharacters[i] = UpstreamHudLabels.encodeLabel(UpstreamLabelText.parse(UI.formatIcons(rows.get(i).markup())));
            }
            lastStatus = rows;
        }
        float y = 4f;
        int start = 0;
        if (!rows.isEmpty() && UpstreamNotification.current() != null) {
            y = target.drawObjective(statusLabels[0], statusCharacters[0], rows.get(0).icon(), y);
            start = 1;
        }
        if (rows.size() > start) {
            float panelHeight = (rows.size() - start) * 35f + 4f;
            target.hudPanel(2f, y - 1f, 164f, panelHeight, 0xE0201B18);
        }
        for (int i = start; i < rows.size() && y < 240f; i++) {
            y = target.drawObjectivePlain(statusLabels[i], statusCharacters[i], rows.get(i).icon(), y);
        }
        return y;
    }

    private void drawFullscreenMinimap() {
        if (!minimapView.open()) return;
        target.hudPanel(0f, 0f, UpstreamMinimapView.screenWidth, UpstreamMinimapView.screenHeight, 0xF0080A0C);
        target.drawMinimapAt(minimapView.x(), minimapView.y(), minimapView.width(), minimapView.height());
        drawFullscreenUnits();
        if (minimapViewTitle == null) {
            String title = Core.bundle.get("minimap");
            minimapViewTitle = (title + "\0").getBytes(StandardCharsets.UTF_8);
            minimapViewTitleCharacters = UpstreamHudLabels.encodeLabel(UpstreamLabelText.parse(UI.formatIcons(title)));
            String back = Core.bundle.get("back") + "  R/B";
            minimapViewBack = (back + "\0").getBytes(StandardCharsets.UTF_8);
            minimapViewBackCharacters = UpstreamHudLabels.encodeLabel(UpstreamLabelText.parse(UI.formatIcons(back)));
        }
        target.drawObjectiveAt(minimapViewTitle, minimapViewTitleCharacters, null, 8f, 4f);
        target.drawObjectiveAt(minimapViewBack, minimapViewBackCharacters, null, 8f, 196f);
    }

    private void drawFullscreenUnits() {
        var world = Vars.world;
        if (world == null || Vars.player == null) return;
        float mapWidth = minimapView.width(), mapHeight = minimapView.height();
        float mapX = minimapView.x(), mapY = minimapView.y();
        float worldWidth = world.unitWidth(), worldHeight = world.unitHeight();
        if (worldWidth <= 0f || worldHeight <= 0f) return;
        var team = Vars.player.team();
        int drawn = 0;
        for (Unit unit : Groups.unit) {
            if (drawn >= 200) break;
            if (unit.dead || !unit.isAdded() || !unit.type.drawMinimap) continue;
            if (team != null && unit.inFogTo(team)) continue;
            float sx = UpstreamMinimapView.screenX(unit.x, worldWidth, mapX, mapWidth);
            float sy = UpstreamMinimapView.screenY(unit.y, worldHeight, mapY, mapHeight);
            if (sx < mapX || sx > mapX + mapWidth || sy < mapY || sy > mapY + mapHeight) continue;
            var icon = unit.type.uiIcon;
            if (icon == null || !icon.found()) continue;
            float width = 10f + 2f * minimapView.zoom();
            float height = width * icon.height / Math.max(1, icon.width);
            target.hudSprite(icon, 0, 0, icon.width, icon.height,
                sx - width / 2f, sy - height / 2f, width, height, unit.team.color.abgr());
            drawn++;
        }
    }

    private void drawPositionReadout() {
        if (!Core.settings.getBool("position", false)) return;
        var unit = Vars.player == null ? null : Vars.player.unit();
        if (unit == null) return;
        String text = unit.tileX() + "," + unit.tileY();
        if (!text.equals(lastPositionText)) {
            positionLabel = (text + "\0").getBytes(StandardCharsets.UTF_8);
            positionCharacters = UpstreamHudLabels.encodeLabel(UpstreamLabelText.parse(text));
            lastPositionText = text;
        }
        target.drawObjectiveAt(positionLabel, positionCharacters, null, 336f, 68f);
    }

    private void drawCoreItems() {
        if (!Core.settings.getBool("coreitems", true)) return;
        var items = coreItemTracker.live();
        float x = 168f;
        float y = 4f;
        int drawn = 0;
        for (var entry : items) {
            var item = entry.item();
            if (item.uiIcon == null) item.loadIcon();
            var icon = item.uiIcon != null && item.uiIcon.found() ? item.uiIcon : null;
            String value = entry.formatted();
            byte[] label = (value + "\0").getBytes(StandardCharsets.UTF_8);
            int[] characters = UpstreamHudLabels.encodeLabel(UpstreamLabelText.parse(value));
            float next = target.drawObjectiveAt(label, characters, icon, x, y);
            if (next >= 240f) {
                x += 56f;
                if (x > 280f) break;
                y = 4f;
                next = target.drawObjectiveAt(label, characters, icon, x, y);
            }
            if (next >= 240f) break;
            y = next;
            drawn++;
        }
        int columns = items.isEmpty() ? 0 : (int) ((x - 168f) / 56f) + 1;
        if (items.size() != lastCoreItemCount || drawn != lastCoreItemDrawn) {
            lastCoreItemCount = items.size();
            lastCoreItemDrawn = drawn;
            System.out.println("UPSTREAM_ITEM_ROWS items=" + items.size()
                + " drawn=" + drawn + " columns=" + columns);
        }
    }

    private record PauseLoad(Fi file, boolean picked, int saveCount, boolean exit) {}

    private PauseLoad choosePauseSave(Fi currentSave) {
        if (campaignSlot != null) return new PauseLoad(currentSave, false, 0, false);
        // Stock LoadDialog orders valid regular saves newest first.
        var saves = UpstreamCustomGameSaves.discoverForTitle(Vars.saveDirectory);
        if (saves.isEmpty()) {
            return new PauseLoad(null, false, 0, chooseTitleRow(Core.bundle.get("save.none"), "back") == -2);
        }
        int chosen = chooseTitlePagedRow(Core.bundle.get("loadgame"), saves.size(), 0,
            index -> saves.get(index).title());
        return new PauseLoad(chosen < 0 ? null : saves.get(chosen).file(), chosen >= 0, saves.size(), chosen == -2);
    }

    private void loadPauseSave(PauseLoad choice) throws IOException {
        var loadSector = Vars.state.rules.sector;
        resetWorldInput();
        Vars.player.clearUnit();
        var slotToReload = campaignSlot;
        // A failed decode must not let the exit handler overwrite this save.
        campaignSlot = null;
        session.start(sourceMap, choice.file(), slotToReload == null ? (choice.picked() ? "load" : null) : "campaign",
            loadSector);
        campaignSlot = slotToReload;
        weatherLayers.reset();
        reportWeather();
        uploadMinimap();
        System.out.println("UPSTREAM_PAUSE_MENU load=true picker="
            + (choice.picked() ? "saves" : "current") + " saves=" + choice.saveCount() + " file=" + choice.file().name());
    }

    private void openPauseMenu() {
        var sector = Vars.state.rules.sector;
        boolean research = sector != null && sector.planet != null && sector.planet.techTree != null;
        pauseMenu.openWorld(research);
        openHudSettings(Core.settings);
        settingsOpen = false;
        pauseOpen = true;
        if (!Vars.state.isPaused() && !sessionHooks.hosting()) session.togglePause();
        System.out.println("UPSTREAM_PAUSE_MENU open=true selected=0 options=" + pauseMenu.options());
    }

    private void syncNativePause(boolean open) {
        if (open) {
            nativePauseOwned = !Vars.state.isPaused() && !sessionHooks.hosting() && session.togglePause();
        } else {
            if (nativePauseOwned && Vars.state.isPaused()) Vars.state.set(State.playing);
            nativePauseOwned = false;
        }
        System.out.println("UPSTREAM_NATIVE_SESSION open=" + open + " live=" + sessionHooks.hosting()
            + " paused=" + Vars.state.isPaused());
    }

    private void closePauseMenu() {
        pauseOpen = false;
        if (Vars.state.isPaused()) session.togglePause();
        System.out.println("UPSTREAM_PAUSE_MENU open=false");
    }

    private void drawPauseMenu() {
        drawPauseRow(Core.bundle.get(Vars.state.isPaused() ? "paused" : "menu"), 170f, 24f, false);
        var sector = Vars.state.rules.sector;
        if (sector != null) {
            drawPauseRow(sector.planet.localizedName + " / " + sector.name(), 160f, 48f, false);
        }
        if (sector != null) {
            var objectives = UpstreamObjectiveHud.collect(Vars.state.rules);
            if (!objectives.isEmpty()) {
                drawPauseRow(objectives.get(0).text(), 100f, 72f, false);
            }
        }
        if (settingsOpen) {
            drawPauseRow(Core.bundle.get("settings"), 170f, 100f, false);
            var rows = hudSettingsRows();
            float y = 116f;
            for (int i = 0; i < rows.length; i++) {
                boolean selected = settingsMenu.selected() == i;
                drawPauseRow((selected ? "> " : "  ") + rows[i], 92f, y, selected);
                y += 18f;
            }
            return;
        }
        float y = 80f;
        float rowHeight = pauseMenu.options() > 6 ? 18f : 24f;
        for (int i = 0; i < pauseMenu.options(); i++) {
            boolean selected = i == pauseMenu.selected();
            String label = Core.bundle.get(pauseMenu.actionAt(i).labelKey);
            drawPauseRow((selected ? "> " : "  ") + label, 170f, y, selected);
            y += rowHeight;
        }
        if (pauseMenu.confirmingQuit()) {
            drawPauseRow(Core.bundle.get("quit.confirm"), 40f, 210f, false);
        } else {
            drawPauseRow("Y  " + Core.bundle.get("database"), 44f, 210f, false);
            if (sessionHooks.canHost()) {
                String action = Core.bundle.get(sessionHooks.hosting() ? "close" : "hostserver.mobile");
                drawPauseRow("R  " + Strings.stripColors(action), 214f, 210f, false);
            }
        }
    }

    private void openHudSettings(Settings settings) {
        settingsMenu.open(settings.getBool("coreitems", true), settings.getBool("minimap", true),
            settings.getBool("showweather", true), settings.getBool("showperformance", false), settings.getBool("position", false));
    }

    private void toggleHudSetting(Settings settings) {
        int index = settingsMenu.selected();
        boolean enabled = settingsMenu.toggleSelected();
        switch (index) {
            case 0 -> {
                settings.put("coreitems", enabled);
                lastCoreItemCount = -1;
                lastCoreItemDrawn = -1;
            }
            case 1 -> settings.put("minimap", enabled);
            case 2 -> settings.put("showweather", enabled);
            case 3 -> settings.put("showperformance", enabled);
            case 4 -> settings.put("position", enabled);
        }
        System.out.println("UPSTREAM_SETTINGS index=" + index + " value=" + enabled);
    }

    private String[] hudSettingsRows() {
        return new String[]{
            hudSettingRow("setting.coreitems.name", settingsMenu.coreItems()),
            hudSettingRow("setting.minimap.name", settingsMenu.minimap()),
            hudSettingRow("setting.showweather.name", settingsMenu.weather()),
            hudSettingRow("setting.showperformance.name", settingsMenu.performance()),
            hudSettingRow("setting.position.name", settingsMenu.position()),
            Core.bundle.get("settings.game"),
            Core.bundle.get("settings.graphics"),
            Core.bundle.get("settings.sound"),
            Core.bundle.get("back")
        };
    }

    /**
     * Stock preference list for one category, driven by UpstreamStockSettings.
     * Up/down selects, A toggles a check, left/right steps a slider, B returns.
     */
    private boolean chooseStockSettings(Settings settings, String category) {
        var list = UpstreamStockSettings.entries(category);
        if (list.isEmpty()) return true;
        System.out.println("UPSTREAM_STOCK_SETTINGS_OPEN category=" + category + " rows=" + list.size);
        final int pageSize = 6;
        int selected = 0, lastY = 0, lastDirection = 0;
        long repeatAt = 0;
        boolean changed = false;
        byte[] help = ("Left  -\0Right  +\0A  " + Core.bundle.get("ok") + "\0B  "
            + Core.bundle.get("back") + "\0").getBytes(StandardCharsets.UTF_8);
        MenuRows rows = null;
        UpstreamSinglePlayerInput.poll();
        while (true) {
            long started = System.nanoTime();
            int input = UpstreamSinglePlayerInput.poll();
            if (input < 0 || (input & UpstreamSinglePlayerInput.B_PRESSED) != 0) {
                if (changed) settings.manualSave();
                return input >= 0;
            }
            int y = (byte)(input >> 8);
            if (y > 60 && lastY <= 20) {
                selected = Math.floorMod(selected - 1, list.size);
                rows = null;
            }
            if (y < -60 && lastY >= -20) {
                selected = (selected + 1) % list.size;
                rows = null;
            }
            lastY = y;
            var entry = list.get(selected);
            if ((input & UpstreamSinglePlayerInput.A_PRESSED) != 0
                    && entry.kind() == UpstreamStockSettings.Kind.CHECK) {
                UpstreamStockSettings.toggle(settings, entry);
                changed = true;
                rows = null;
                System.out.println("UPSTREAM_STOCK_SETTINGS_SET category=" + category
                    + " key=" + entry.key() + " kind=check");
            }
            int x = (byte)input;
            int direction = x < -60 ? -1 : x > 60 ? 1 : 0;
            int delta = 0;
            if (direction != lastDirection) {
                repeatAt = started + 350_000_000L;
                delta = direction;
            } else if (direction != 0 && started >= repeatAt) {
                delta = direction;
                repeatAt = started + 65_000_000L;
            }
            lastDirection = direction;
            if (delta != 0 && entry.kind() == UpstreamStockSettings.Kind.SLIDER) {
                UpstreamStockSettings.adjust(settings, entry, delta);
                changed = true;
                rows = null;
                System.out.println("UPSTREAM_STOCK_SETTINGS_SET category=" + category
                    + " key=" + entry.key() + " kind=slider");
            }
            if (rows == null) {
                int page = selected / pageSize;
                int start = page * pageSize, end = Math.min(start + pageSize, list.size);
                var captions = new String[1 + (end - start) + 1];
                captions[0] = UpstreamStockSettings.categoryName(category);
                for (int i = start; i < end; i++) {
                    captions[1 + i - start] = (i == selected ? "> " : "  ")
                        + UpstreamStockSettings.row(settings, list.get(i));
                }
                captions[captions.length - 1] = Core.bundle.get("back");
                rows = encodeMenuRows(captions);
            }
            drawMenuRows(rows, help, 4);
            while (System.nanoTime() < started + FRAME_NS) Thread.yield();
        }
    }

    private static String hudSettingRow(String label, boolean enabled) {
        return Core.bundle.get(label) + ": " + Core.bundle.get(enabled ? "on" : "off");
    }

    private void drawPauseRow(String text, float x, float y, boolean selected) {
        String markup = (selected ? "[accent]" : "[lightgray]") + text;
        byte[] label = (arc.util.Strings.stripColors(text) + "\0").getBytes(StandardCharsets.UTF_8);
        int[] characters = UpstreamHudLabels.encodeLabel(UpstreamLabelText.parse(UI.formatIcons(markup)));
        target.drawObjectiveAt(label, characters, null, x, y);
    }

    private void drawBossBar() {
        var boss = UpstreamBossHud.collect();
        if (boss == null) return;
        if (!boss.markup().equals(lastBossText)) {
            bossLabel = (arc.util.Strings.stripColors(boss.markup()) + "\0").getBytes(StandardCharsets.UTF_8);
            bossCharacters = UpstreamHudLabels.encodeLabel(UpstreamLabelText.parse(UI.formatIcons(boss.markup())));
            lastBossText = boss.markup();
        }
        float next = target.drawObjectiveAt(bossLabel, bossCharacters, null, 40f, 184f);
        target.hudPanel(40f, next - 2f, 320f, 12f, 0xE0201B18);
        float fill = 318f * boss.fraction();
        if (fill > 0f) target.hudPanel(41f, next - 1f, fill, 10f, 0xE0D23C3C);
    }

    private void drawObjectives(float y) {
        var rows = UpstreamObjectiveHud.collect(Vars.state.rules);
        if (!rows.equals(lastObjectives)) {
            objectiveLabels = new byte[rows.size()][];
            objectiveCharacters = new int[rows.size()][];
            for (int i = 0; i < rows.size(); i++) {
                objectiveLabels[i] = (rows.get(i).text() + "\0").getBytes(StandardCharsets.UTF_8);
                objectiveCharacters[i] = UpstreamHudLabels.encodeLabel(UpstreamLabelText.parse(UI.formatIcons(rows.get(i).markup())));
            }
            lastObjectives = rows;
        }
        for (int i = 0; i < rows.size() && y < 240f; i++) {
            var row = rows.get(i);
            y = target.drawObjective(objectiveLabels[i], objectiveCharacters[i], row.icon(), y);
        }
    }

    static boolean supportsBuildingDraw(Building build) {
        var block = build.block;
        return build instanceof CanvasBuild || build instanceof LogicDisplayBuild
            || UpstreamBuildingLayers.supportsPowerDraw(block) || UpstreamBuildingLayers.supportsDistributionDraw(block)
            || block.category == Category.liquid || block instanceof UnitFactory
            || UpstreamBuildingLayers.supportsMaterialDraw(block) || block instanceof Wall
            || UpstreamBuildingLayers.supportsExtractorDraw(block)
            || block instanceof BaseTurret
            || block == Blocks.interplanetaryAccelerator
            || block == Blocks.overdriveProjector
            || block == Blocks.overdriveDome || block == Blocks.shockwaveTower
            || build instanceof PayloadConveyorBuild conveyor && UpstreamBuildingLayers.supportsPayloadConveyorDraw(conveyor);
    }

    private void drawMenu(byte[] labels, int[] icons, int selected,
                            boolean previous, boolean next, int catalog) {
        target.buildCatalog(labels, icons, selected, previous, next, catalog);
        lastMenu = labels;
    }
}
