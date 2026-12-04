import port.render.UpstreamCrackAtlas;
import port.render.UpstreamFluidAtlas;
import port.render.UpstreamWorldLabel;
import port.audio.Arm11Audio;
import port.input.Arm11HidInput;
import port.render.UpstreamLabelText;
import port.logic.UpstreamClientLogic;
import arc.Core;
import arc.Events;
import arc.Settings;
import arc.files.Fi;
import arc.graphics.Camera;
import arc.graphics.g2d.Draw;
import arc.mock.MockGraphics;
import arc.math.Mathf;
import arc.struct.IntSet;
import arc.struct.ObjectSet;
import arc.struct.Seq;
import arc.util.I18NBundle;
import arc.util.Time;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.content.UnitTypes;
import mindustry.core.World;
import mindustry.core.UI;
import mindustry.game.EventType.ResetEvent;
import mindustry.game.EventType.WorldLoadEvent;
import mindustry.gen.Building;
import mindustry.game.Team;
import mindustry.gen.Groups;
import mindustry.gen.Payloadc;
import mindustry.gen.Sounds;
import mindustry.gen.Tankc;
import mindustry.gen.Unit;
import mindustry.gen.UnitWaterMove;
import mindustry.graphics.CacheLayer;
import mindustry.type.UnitType;
import mindustry.world.blocks.units.UnitFactory;
import mindustry.world.blocks.units.UnitFactory.UnitFactoryBuild;
import mindustry.world.Block;
import mindustry.type.Category;
import mindustry.world.blocks.defense.turrets.BaseTurret;
import mindustry.world.blocks.liquid.Conduit.ConduitBuild;
import mindustry.world.blocks.payloads.PayloadConveyor.PayloadConveyorBuild;
import mindustry.world.blocks.payloads.UnitPayload;
import mindustry.world.blocks.distribution.Conveyor.ConveyorBuild;
import mindustry.world.blocks.logic.CanvasBlock.CanvasBuild;
import mindustry.world.blocks.logic.LogicDisplay.LogicDisplayBuild;
import mindustry.world.blocks.logic.TileableLogicDisplay.TileableLogicDisplayBuild;

/** Presents the received multiplayer world through the ARM11 terrain renderer. */
public final class UpstreamRenderedNetworkProbe {
    private static final int VISIBLE_CHAT_MESSAGES = 10;
    private static final ObjectSet<UnitType> drawableUnits = new ObjectSet<>();
    private final Fi atlas;
    private final UpstreamTerrainRenderProbe target = new UpstreamTerrainRenderProbe(false, true);
    private final UpstreamWorldMessageHud worldMessages = new UpstreamWorldMessageHud();
    private final UpstreamBuildingLayers buildingLayers = new UpstreamBuildingLayers();
    private final UpstreamBuildingPowerHud buildingPowerHud = new UpstreamBuildingPowerHud();
    private final UpstreamBuildingLiquidHud buildingLiquidHud = new UpstreamBuildingLiquidHud();
    private final UpstreamBuildingBasicBars buildingBasicBars = new UpstreamBuildingBasicBars();
    private final UpstreamBuildingSpecificBars buildingSpecificBars = new UpstreamBuildingSpecificBars();
    private final UpstreamAssemblerInspection assemblerInspection = new UpstreamAssemblerInspection();
    private final UpstreamWeatherLayers weatherLayers = new UpstreamWeatherLayers();
    private final UpstreamWorldPings worldPings = new UpstreamWorldPings();
    private final Runnable drawWeatherUnder = weatherLayers::drawUnder;
    private UpstreamLiveBuildControls buildingControls;
    private final UpstreamChatInput chatInput = new UpstreamChatInput();
    private final Runnable drawEntities = this::drawEntities;
    private final IntSet reportedConveyors = new IntSet();
    private final IntSet reportedEnemies = new IntSet();
    private final IntSet goneEnemies = new IntSet();
    private UpstreamTerrainDrawProbe.Viewport viewport;
    private Unit controlled;
    private int draws;
    private boolean projectilesVisible, projectilesActive;
    private boolean effectsVisible, effectsActive;
    private long previousVisualFrame;
    private long frameId;
    private float frameSeconds;
    private int lastLeft = -1, lastBottom = -1;
    private final UpstreamWorldLabel.Target worldLabel = this::drawWorldLabel;
    private final ObjectSet<String> reportedWorldLabels = new ObjectSet<>();
    private final ObjectSet<String> reportedStockWorldLabels = new ObjectSet<>();
    private final Seq<ChatLine> chatLines = new Seq<>();
    private float chatFade;
    private Team winner;
    private UpstreamLabelText.Label encodedLabel;
    private int[] encodedCharacters;
    private byte[] lastMenu;
    private Block lastPrimaryShortcut;
    private List<UpstreamObjectiveHud.Row> lastStatus;
    private byte[][] statusLabels = new byte[0][];
    private int[][] statusCharacters = new int[0][];
    private List<UpstreamObjectiveHud.Row> lastObjectives;
    private byte[][] objectiveLabels = new byte[0][];
    private int[][] objectiveCharacters = new int[0][];
    private boolean[] reportedStockObjectives = new boolean[0];
    private final VariantCHud variantCHud = new VariantCHud();
    private final VariantCDeck variantCDeck = new VariantCDeck();
    private UpstreamCoreItems.Tracker coreItemTracker = new UpstreamCoreItems.Tracker();
    private final UpstreamMinimapView minimapView = new UpstreamMinimapView();
    private boolean liveMenuOpen;
    private int liveMenuSelected;
    private boolean liveExitRequested;
    private int liveMenuAxis;
    private boolean liveToggleMapRequested;
    private boolean liveXPressed;
    private boolean liveXUsed;
    private int minimapFrame;
    private boolean reportedMinimap;
    private byte[] minimapViewTitle, minimapViewBack;
    private int[] minimapViewTitleCharacters, minimapViewBackCharacters;

    private final VariantCDeck.Actions deckActions = new VariantCDeck.Actions() {
        @Override public void onPause() {
            liveMenuOpen = !liveMenuOpen;
            liveMenuSelected = 0;
        }
        @Override public void onChat() { chatInput.openFromDeck(); }
        @Override public void onToggleMap() { liveToggleMapRequested = true; }
        @Override public boolean isMapOpen() { return minimapView.open(); }
        @Override public boolean isOffline() { return false; }
    };

    private final UpstreamLiveNetworkProbe.FrameControlsHook controlsHook = new UpstreamLiveNetworkProbe.FrameControlsHook() {
        private static final int KEY_A = 1 << 0;
        private static final int KEY_B = 1 << 1;
        private static final int KEY_DUP = 1 << 6;
        private static final int KEY_DDOWN = 1 << 7;
        private static final int KEY_R = 1 << 8;
        private static final int KEY_L = 1 << 9;
        private static final int KEY_X = 1 << 10;
        private static final int KEY_Y = 1 << 11;
        private static final int KEY_SELECT = 1 << 2;
        private static final int KEY_TOUCH = 1 << 20;

        @Override public boolean blocksWeaponInput() {
            return chatInput.open() || liveMenuOpen || minimapView.open()
                || (buildingControls != null && variantCDeck.usesDpad(buildingControls));
        }

        @Override public boolean exitRequested() {
            return liveExitRequested;
        }

        @Override public void update(Unit unit, int input, int touch, long now) {
            if (buildingControls == null || chatInput.open()) {
                liveMenuOpen = false;
                return;
            }
            int held = Arm11HidInput.held();
            int pressed = Arm11HidInput.pressed();
            int released = Arm11HidInput.released();
            int rawTouch = (pressed & KEY_TOUCH) != 0 ? Arm11HidInput.touch() : -1;

            if (liveMenuOpen) {
                int axis = (byte)((Arm11HidInput.axes() >> 8) & 0xff);
                int dir = axis > 60 && liveMenuAxis <= 20 ? -1 : axis < -60 && liveMenuAxis >= -20 ? 1 : 0;
                liveMenuAxis = axis;
                if ((pressed & KEY_DUP) != 0) dir = -1;
                if ((pressed & KEY_DDOWN) != 0) dir = 1;
                if (dir != 0) {
                    liveMenuSelected = Math.floorMod(liveMenuSelected + dir, 4);
                    VariantCTheme.playClick();
                }
                int tapped = VariantCMenu.hitOption(rawTouch, 4);
                int footerTap = VariantCMenu.hitFooter(rawTouch, 2);
                boolean activate = (pressed & KEY_A) != 0 || footerTap == 0 || tapped >= 0;
                if (tapped >= 0) liveMenuSelected = tapped;
                if (activate) {
                    VariantCTheme.playClick();
                    switch (liveMenuSelected) {
                        case 0 -> liveMenuOpen = false;
                        case 1 -> { liveMenuOpen = false; chatInput.openFromDeck(); }
                        case 2 -> { liveMenuOpen = false; liveToggleMapRequested = true; }
                        case 3 -> { liveMenuOpen = false; liveExitRequested = true; }
                    }
                } else if ((pressed & (KEY_B | KEY_X)) != 0 || footerTap == 1) {
                    liveMenuOpen = false;
                    VariantCTheme.playClick();
                }
                return;
            }

            liveToggleMapRequested = false;
            variantCDeck.processInput(buildingControls, viewport, unit, minimapView.open(), deckActions);

            if (liveToggleMapRequested && (minimapView.open() || !buildingControls.blocksWeaponInput())) {
                if (minimapView.open()) {
                    minimapView.close();
                } else if (Vars.world != null) {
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
                if ((pressed & (KEY_B | KEY_R)) != 0) {
                    minimapView.close();
                    VariantCTheme.playClick();
                    System.out.println("UPSTREAM_MINIMAP_VIEW open=false");
                }
                if ((pressed & KEY_X) != 0) minimapView.zoomBy(1f / 1.5f);
                if ((pressed & KEY_Y) != 0) minimapView.zoomBy(1.5f);
                int axes = Arm11HidInput.axes();
                float mx = ((byte)axes) / 127f;
                float my = ((byte)(axes >> 8)) / 127f;
                if (Math.abs(mx) > 0.2f || Math.abs(my) > 0.2f) {
                    minimapView.move(-mx * 4f, my * 4f);
                }
                liveXPressed = false;
                return;
            }

            if ((pressed & KEY_Y) != 0 && (held & KEY_SELECT) == 0 && !buildingControls.buildingConfig().isOpen()
                    && !buildingControls.inventory().isOpen() && !buildingControls.orders().menu().isOpen()
                    && !buildingControls.schematics().isOpen()) {
                if (buildingControls.catalog().isOpen()) buildingControls.catalog().close();
                else buildingControls.openCatalogTool(VariantCDeck.BUILD_PAGE_SIZE);
                VariantCTheme.playClick();
            }

            if ((pressed & KEY_X) != 0 && !buildingControls.blocksWeaponInput()) {
                liveXPressed = true;
                liveXUsed = false;
            }
            if (liveXPressed && (held & KEY_X) != 0) {
                int axes = Arm11HidInput.axes();
                int mx = (byte)axes, my = (byte)(axes >> 8);
                if ((held & KEY_L) != 0 || Math.abs(mx) > 35 || Math.abs(my) > 35) {
                    liveXUsed = true;
                }
            }
            if ((released & KEY_X) != 0) {
                if (liveXPressed && !liveXUsed && !buildingControls.blocksWeaponInput()) {
                    liveMenuOpen = true;
                    liveMenuSelected = 0;
                    VariantCTheme.playClick();
                }
                liveXPressed = false;
                liveXUsed = false;
            }
        }
    };

    private UpstreamRenderedNetworkProbe(Fi atlas) {
        this.atlas = atlas;
    }

    private void configureSchematicPrompts() {
        buildingControls.schematics().nameCapturesWith(
            () -> UpstreamLiveNetworkProbe.whileKeepingAlive(UpstreamTerrainRenderProbe::readSchematicName),
            name -> UpstreamLiveNetworkProbe.whileKeepingAlive(() -> UpstreamTerrainRenderProbe.confirmSchematicReplacement(name)));
        buildingControls.schematics().editWith(
            name -> UpstreamLiveNetworkProbe.whileKeepingAlive(() -> UpstreamTerrainRenderProbe.editSchematicName(name)),
            description -> UpstreamLiveNetworkProbe.whileKeepingAlive(() -> UpstreamTerrainRenderProbe.editSchematicDescription(description)));
        buildingControls.buildingConfig().editProcessorsWith(
            code -> UpstreamLiveNetworkProbe.whileKeepingAlive(() ->
                UpstreamTerrainRenderProbe.editProcessorText(code, UpstreamProcessorConfiguration.APPLET_CHARACTERS)),
            new Fi("/3ds/min3dstry/logic-clipboard.mlog"));
    }

    public static void main(String[] args) throws IOException, InterruptedException {
        var endpoint = UpstreamLiveNetworkProbe.endpointFile(args);
        run(endpoint, endpoint.sibling("sprites.aatls"));
    }

    static void run(Fi endpoint, Fi atlas) throws IOException, InterruptedException {
        run(endpoint.parent(), endpoint.readString(), atlas);
    }

    static void run(Fi directory, String address, Fi atlas) throws IOException, InterruptedException {
        run(directory, address, atlas, null, false, null, null);
    }

    static void run(Fi directory, String address, Fi atlas, UpstreamWorldLoadProbe.ProbeApplication preparedApp,
                    boolean atlasReady, I18NBundle titleBundle, Settings settings) throws IOException, InterruptedException {
        var view = new UpstreamRenderedNetworkProbe(atlas);
        int language = view.target.mountAssets();
        if (preparedApp == null) {
            if (titleBundle == null) {
                var preference = directory.child("locale.txt");
                String requested = preference.exists() && preference.length() <= 16
                    ? preference.readString("UTF-8").trim() : "";
                Core.bundle = UpstreamInterfaceLocale.loadForStockClient(new Fi("/romfs/bundles/bundle"), language, requested);
            } else {
                Core.bundle = titleBundle;
            }
            CacheLayer.init();
        }
        var locale = Core.bundle.getLocale();
        System.out.println("UPSTREAM_INTERFACE_LOCALE system=" + language + " bundle="
            + (locale.getLanguage().isEmpty() ? "en" : locale) + " router=" + Core.bundle.get("block.router.name")
            + " copper=" + Core.bundle.get("item.copper.name"));
        try {
            if (preparedApp == null) Arm11Audio.open();
            var kick = UpstreamLiveNetworkProbe.run(directory, address, view::prepareClient, () -> view.loadGraphics(atlasReady),
                view::render, view::newSessionControls, view.controlsHook, view::receiveChat, view.chatInput,
                winner -> view.winner = winner,
                () -> view.drawConnectionNotice(Core.bundle.get("reconnecting"), Core.bundle.get("cancel")),
                preparedApp, settings);
            if (kick != null) view.showServerKick(kick);
        } finally {
            if (preparedApp == null) Arm11Audio.close();
        }
    }

    private void showServerKick(UpstreamLiveNetworkProbe.ServerKick kick) throws InterruptedException {
        var reason = kick.stockReason;
        if (reason != null && reason.quiet) return;
        String extra = reason == null ? null : reason.extraText();
        String title = extra == null ? Core.bundle.get("disconnect") : reason.toString();
        String detail = reason == null ? kick.getMessage() : extra == null ? reason.toString() : extra;

        drawConnectionNotice(title, detail);
        System.out.println("UPSTREAM_LIVE_KICK_NOTICE title=" + title
            + " detail=" + (detail == null ? "" : detail.replace('\n', ' ').replace('\r', ' ')));
        while (!UpstreamLiveNetworkProbe.kickNoticeDismissed()) Thread.sleep(16);
    }

    private void drawConnectionNotice(String title, String detail) {
        target.begin(0, 0, UpstreamTerrainDrawProbe.VIEW_WIDTH, UpstreamTerrainDrawProbe.VIEW_HEIGHT);
        try {
            float y = drawKickLabel(title, 6f);
            if (detail != null) drawKickLabel(detail, y);
        } finally {
            target.end();
        }
    }

    private UpstreamLiveBuildControls newSessionControls() {
        buildingControls = new UpstreamLiveBuildControls();
        configureSchematicPrompts();
        controlled = null;
        previousVisualFrame = 0;
        lastLeft = lastBottom = -1;
        lastPrimaryShortcut = null;
        lastMenu = null;
        lastStatus = null;
        lastObjectives = null;
        coreItemTracker.reset();
        variantCHud.reset();
        variantCDeck.reset();
        minimapView.close();
        liveMenuOpen = false;
        liveExitRequested = false;
        liveXPressed = false;
        liveXUsed = false;
        reportedMinimap = false;
        chatLines.clear();
        chatFade = 0;
        return buildingControls;
    }

    private float drawKickLabel(String label, float y) {
        var parsed = UpstreamLabelText.parse(UI.formatIcons(label));
        return target.drawObjective((label + "\0").getBytes(StandardCharsets.UTF_8), UpstreamHudLabels.encodeLabel(parsed), null, y);
    }

    private void prepareClient() {
        if (Core.camera == null) Core.camera = new Camera();
        Arm11Audio.prepareMusicControl();
        port.logic.UpstreamWorldMessages.install();
        Events.on(ResetEvent.class, event -> buildingSpecificBars.clear());
        Events.on(WorldLoadEvent.class, event -> {
            Arm11Audio.reset();
            weatherLayers.reset();
            winner = null;
            previousVisualFrame = 0;
            lastLeft = lastBottom = Integer.MIN_VALUE;
            coreItemTracker.reset();
            variantCHud.reset();
            variantCDeck.reset();
            minimapView.close();
            liveMenuOpen = false;
            reportedMinimap = false;
            reportedConveyors.clear();
            reportedEnemies.clear();
            goneEnemies.clear();
            reportedWorldLabels.clear();
            reportedStockWorldLabels.clear();
        });
        UpstreamClientLogic.initialize(new Fi("/romfs/logicids.dat"));
        Core.graphics = new MockGraphics() {
            @Override public int getWidth() { return 400; }
            @Override public int getHeight() { return 240; }
            @Override public float getDensity() { return 1f; }
            @Override public float getDeltaTime() { return frameSeconds; }
            @Override public long getFrameId() { return frameId; }
        };
        var locale = Core.bundle.getLocale();
        Core.settings.put("locale", locale.getLanguage().isEmpty() ? "en" : locale.toString());
    }

    private void loadGraphics(boolean atlasReady) {
        var locale = Core.bundle.getLocale();
        System.out.println("UPSTREAM_INTERFACE_GRAPHICS atlas");
        if (!atlasReady) UpstreamTerrainDrawProbe.loadAtlas(atlas, UpstreamFluidAtlas::load);
        weatherLayers.load();
        UpstreamLogicGraphics.load(new Fi("/romfs"));
        Vars.content.loadColors(new Fi("/romfs/block_colors.png"));
        UpstreamCrackAtlas.load();
        drawableUnits.clear();
        UpstreamClientProjectiles.load();
        UpstreamClientEffects.load();
        viewport = UpstreamTerrainDrawProbe.liveViewport(target);
        target.initialize();
        boolean stock = target.loadStockFont(locale.getLanguage().equals("ja"));
        System.out.println("UPSTREAM_INTERFACE_FONT source=" + (stock ? "v160.8" : "system"));
        System.out.println("UPSTREAM_INTERFACE_GRAPHICS ready");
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

    static boolean loadUnitGraphics(UnitType type) {
        if (type == null) return false;
        if (!drawableUnits.contains(type)) {
            type.loadIcon();
            type.load();
            drawableUnits.add(type);
            System.out.println("UPSTREAM_NETWORK_UNIT_ART type=" + type.name);
        }
        return true;
    }

    static boolean loadUnitGraphics(Unit unit) {
        if (!loadUnitGraphics(unit.type())) return false;
        if (unit instanceof Payloadc carrier && carrier.hasPayload()
                && carrier.payloads().first() instanceof UnitPayload payload) {
            loadUnitGraphics(payload.unit);
        }
        return true;
    }

    private void render(Unit unit) {
        frameId++;
        updateBuildLabels();
        target.fullscreenMinimap(minimapView.open() && !liveMenuOpen && !chatInput.open());
        if (minimapView.open() && !liveMenuOpen && !chatInput.open() && ++minimapFrame >= 60) {
            minimapFrame = 0;
            uploadMinimap();
        }
        controlled = unit;
        if (buildingControls != null) {
            int zoom = buildingControls.consumeZoom();
            if (zoom != 0) {
                viewport.stepZoom(zoom);
                System.out.println("UPSTREAM_CAMERA_ZOOM zoom=" + viewport.zoom()
                    + " span=" + viewport.width() + "x" + viewport.height());
            }
        }
        variantCDeck.updateCamera(viewport, unit, chatInput.open() || liveMenuOpen || minimapView.open());
        Core.camera.width = viewport.width() * Vars.tilesize;
        Core.camera.height = viewport.height() * Vars.tilesize;
        Core.camera.position.set((viewport.left - 0.5f) * Vars.tilesize + Core.camera.width / 2f,
            (viewport.bottom - 0.5f) * Vars.tilesize + Core.camera.height / 2f);
        float width = viewport.width() * Vars.tilesize;
        float height = viewport.height() * Vars.tilesize;
        Arm11Audio.updateCamera((viewport.left - 0.5f) * Vars.tilesize + width / 2f,
            (viewport.bottom - 0.5f) * Vars.tilesize + height / 2f, width, height);
        advanceVisualState();
        draws = 0;
        viewport.draw(drawWeatherUnder, drawEntities);
        buildingControls.viewport(viewport.left, viewport.bottom, viewport.width(), viewport.height());
        if (unit != null && (lastLeft != viewport.left || lastBottom != viewport.bottom)) {
            lastLeft = viewport.left;
            lastBottom = viewport.bottom;
            System.out.println("UPSTREAM_NETWORK_FRAME unit=" + unit.id() + " left=" + lastLeft
                + " bottom=" + lastBottom + " sprites=" + draws);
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
        // Advance the original animation clock and conduit smoothing without replaying liquid transfers.
        float delta = Math.min(frameSeconds * 60f, Vars.maxDeltaClient);
        Time.delta = delta;
        try {
            Time.update();
            if (!Vars.state.isPaused()) Groups.weather.update();
            weatherLayers.advance();
            Arm11Audio.updateClientAudio(now);
            UpstreamClientLogic.update(delta);
            for (var build : Groups.build) {
                if (build instanceof TileableLogicDisplayBuild display) display.updateTile();
                if (build instanceof ConduitBuild conduit) conduit.advanceLiquidDraw();
                if (build instanceof UnitFactoryBuild factory) advanceFactoryDraw(factory);
                UpstreamAssemblerInspection.refreshLinkedModule(build);
            }
            for (var unit : Groups.unit) {
                if (unit instanceof UnitWaterMove boat) boat.advanceWake();
                if (unit instanceof Tankc tank) advanceTankTreads(tank);
            }
            UpstreamClientEffects.follow(viewport);
            UpstreamClientProjectiles.update();
            UpstreamClientEffects.update();
        } finally {
            Time.delta = oldDelta;
        }
    }

    static void advanceFactoryDraw(UnitFactoryBuild factory) {
        // UnitFactoryBuild.updateTile also advances production and emits units.
        // Reproduce its draw-only state from the stock plan and received efficiency.
        boolean active = factory.efficiency > 0f && factory.currentPlan != -1;
        if (active) {
            factory.time += factory.edelta() * factory.speedScl * Vars.state.rules.unitBuildSpeed(factory.team);
        }
        factory.speedScl = Mathf.lerpDelta(factory.speedScl, active ? 1f : 0f, 0.05f);
    }

    static void advanceTankTreads(Tankc tank) {
        // TankComp advances the tread strip by distance on clients. Reuse HitboxComp's position history.
        tank.updateLastPosition();
        tank.treadTime(tank.treadTime() + tank.deltaLen());
    }

    private void drawEntities() {
        port.render.UpstreamBuildingLights.end();
        port.render.UpstreamBuildingLights.begin(viewport.left, viewport.bottom,
            viewport.width(), viewport.height());
        buildingLayers.render(viewport, Vars.player.team(), UpstreamRenderedNetworkProbe::supportsBuildingDraw);
        for (var building : Groups.build) {
            if (building.block == Blocks.conveyor && viewport.contains(building)
                    && reportedConveyors.add(building.pos())) {
                System.out.println("UPSTREAM_NETWORK_CONVEYOR x=" + building.tileX()
                    + " y=" + building.tileY() + " rotation=" + building.rotation);
            }
        }
        Draw.sort(true);
        try {
            for (var unit : Groups.unit) {
                int x = World.toTile(unit.x()), y = World.toTile(unit.y());
                if (x < viewport.left || x >= viewport.left + viewport.width()
                        || y < viewport.bottom || y >= viewport.bottom + viewport.height()) continue;
                if (!loadUnitGraphics(unit)) continue;
                unit.draw();
                if (unit == controlled) draws++;
                if (unit.type() == UnitTypes.dagger && unit.team == Vars.state.rules.waveTeam
                        && reportedEnemies.add(unit.id)) {
                    System.out.println("UPSTREAM_LIVE_ENEMY type=dagger id=" + unit.id
                        + " x=" + unit.x() + " y=" + unit.y());
                }
            }
            int bullets = UpstreamClientProjectiles.draw(viewport);
            boolean active = !Groups.bullet.isEmpty();
            if (projectilesActive != active || projectilesVisible != (bullets > 0)) {
                boolean trail = Groups.bullet.find(bullet -> bullet.trail != null) != null;
                System.out.println("UPSTREAM_NETWORK_PROJECTILES visible=" + bullets
                    + " active=" + Groups.bullet.size() + " trail=" + trail);
            }
            projectilesVisible = bullets > 0;
            projectilesActive = active;
            int effects = UpstreamClientEffects.draw(viewport);
            boolean effectsActiveNow = !Groups.effect.isEmpty();
            if (effectsVisible != (effects > 0) || effectsActive != effectsActiveNow) {
                System.out.println("UPSTREAM_NETWORK_EFFECTS visible=" + effects
                    + " active=" + Groups.effect.size());
            }
            effectsVisible = effects > 0;
            effectsActive = effectsActiveNow;
        } finally {
            Draw.sort(false);
        }
        var enemies = reportedEnemies.iterator();
        while (enemies.hasNext) {
            int id = enemies.next();
            if (Groups.unit.getByID(id) == null && goneEnemies.add(id)) {
                System.out.println("UPSTREAM_LIVE_ENEMY_GONE id=" + id);
            }
        }
        float displayScale = 240f / (viewport.height() * Vars.tilesize);
        UpstreamObjectiveMarkers.draw(Vars.state.rules, displayScale, worldLabel);
        worldPings.draw(Math.min(frameSeconds * 60f, Vars.maxDeltaClient), displayScale, worldLabel);
        var orders = buildingControls.orders();
        orders.draw(viewport);
        var schematics = buildingControls.schematics();
        schematics.draw(viewport);
        weatherLayers.drawOver();
        port.render.UpstreamBuildingLights.end();
        if (!chatInput.open() && !liveMenuOpen) assemblerInspection.drawSelection(buildingControls, Vars.player.team());
        target.uiBeginScreen(VariantCTheme.TOP_SCREEN, 0);
        if (!chatInput.open() && !liveMenuOpen && !minimapView.open()) {
            variantCDeck.drawTopWorldCursor(target, buildingControls, viewport, controlled);
        }
        float hudY = variantCHud.drawTopStatus(target, winner, frameSeconds, true);
        // Base Block.setBars order: health, power, items, then liquids.
        hudY = buildingBasicBars.drawHealth(target, buildingControls, Vars.player.team(), hudY);
        hudY = buildingPowerHud.draw(target, buildingControls, Vars.player.team(), hudY);
        hudY = buildingBasicBars.drawItems(target, buildingControls, Vars.player.team(), hudY);
        hudY = buildingLiquidHud.draw(target, buildingControls, Vars.player.team(), hudY);
        hudY = buildingSpecificBars.draw(target, buildingControls, Vars.player.team(), hudY, frameSeconds);
        hudY = assemblerInspection.drawOutput(target, buildingControls, Vars.player.team(), hudY);
        variantCHud.drawObjectives(target, hudY, true);
        variantCHud.drawCoreItems(target, coreItemTracker);
        variantCHud.drawPositionBadge(target);
        worldMessages.draw(target);
        variantCHud.drawBossBar(target);
        drawChat();

        if (liveMenuOpen) {
            String[] opts = liveMenuOptions();
            String mapTitle = Vars.state.map != null ? Vars.state.map.name() : "Multiplayer";
            variantCHud.drawListTopOverlay(target, Core.bundle.get("menu"), mapTitle,
                opts, liveMenuSelected, "A: Select  ·  B / X: Resume");
            String[] footer = new String[]{"A  " + Core.bundle.get("ok"), "B  " + Core.bundle.get("back")};
            VariantCMenu.drawListBottomContents(target, Core.bundle.get("menu"), opts, liveMenuSelected, footer);
            return;
        }
        drawFullscreenMinimap();

        if (chatInput.open()) {
            target.drawChatKeyboard(chatInput.labels());
            return;
        }
        variantCDeck.drawBottom(target, buildingControls, viewport, controlled, deckActions);
        var catalog = buildingControls.catalog();
        var config = buildingControls.buildingConfig();
        var inventory = buildingControls.inventory();
        if (config.isOpen()) {
            reportLegacyMenu(config.reconstructorCommands() ? UpstreamTerrainRenderProbe.COMMAND_CATALOG
                : config.unitPlans() ? UpstreamTerrainRenderProbe.UNIT_CATALOG
                : config.blockPlans() ? UpstreamTerrainRenderProbe.BLOCK_CATALOG
                : UpstreamTerrainRenderProbe.ITEM_CATALOG, config.labels(), 6);
        } else if (inventory.isOpen()) {
            reportLegacyMenu(UpstreamTerrainRenderProbe.ITEM_CATALOG, inventory.labels(), 6);
        } else if (catalog.isOpen()) {
            reportLegacyMenu(UpstreamTerrainRenderProbe.BLOCK_CATALOG, catalog.labels(), 8);
        } else {
            lastMenu = null;
        }
    }

    private String[] liveMenuOptions() {
        return new String[]{
            Core.bundle.get("back"),
            Core.bundle.get("chat", "Chat"),
            Core.bundle.get("minimap"),
            Core.bundle.get("disconnect", "Disconnect")
        };
    }

    private void reportLegacyMenu(int catalog, byte[] labels, int drawn) {
        if (lastMenu != labels) {
            String type = switch (catalog) {
                case UpstreamTerrainRenderProbe.BLOCK_CATALOG -> "block";
                case UpstreamTerrainRenderProbe.UNIT_CATALOG -> "unit";
                case UpstreamTerrainRenderProbe.COMMAND_CATALOG -> "command";
                default -> "item";
            };
            System.out.println("UPSTREAM_MENU_ICONS type=" + type + " drawn=" + drawn);
            lastMenu = labels;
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

    private record ChatLine(int sequence, byte[] text, int[] characters) {}

    private int chatSequence;
    private int latestDrawnChat;

    private void receiveChat(String message) {
        byte[] text = (message + "\0").getBytes(StandardCharsets.UTF_8);
        int[] characters = UpstreamHudLabels.encodeLabel(UpstreamLabelText.parse(UI.formatIcons(message)));
        chatLines.insert(0, new ChatLine(++chatSequence, text, characters));
        chatLines.truncate(VISIBLE_CHAT_MESSAGES);
        chatFade = Math.min(chatFade + 1f, VISIBLE_CHAT_MESSAGES) + 1f;
        Sounds.uiChat.play();
    }

    private void drawChat() {
        // ChatFragment displays the newest lines first and expires one line per 180 game frames.
        int rows = chatInput.open() ? chatLines.size : Math.min(chatLines.size, Mathf.ceil(chatFade));
        float bottom = 234f;
        for (int i = 0; i < rows; i++) {
            var line = chatLines.get(i);
            bottom = target.drawChatLine(line.text(), line.characters(), bottom);
            if (bottom < 0f) break;
            if (line.sequence() > latestDrawnChat) {
                latestDrawnChat = line.sequence();
                System.out.println("UPSTREAM_LIVE_CHAT_DRAW line=" + latestDrawnChat);
            }
        }
        chatFade = Math.max(0f, chatFade - Math.min(frameSeconds * 60f, Vars.maxDeltaClient) / 180f);
    }

    private void drawWorldLabel(UpstreamLabelText.Label text, float x, float y, int flags, float size, int align, int lineAlign) {
        if (encodedLabel != text) {
            encodedCharacters = UpstreamHudLabels.encodeLabel(text);
            encodedLabel = text;
        }
        int font = target.drawWorldLabel(text.plain(), encodedCharacters, x, y, flags, size, align, lineAlign);
        if (font != 0 && reportedWorldLabels.add(text.plain())) {
            System.out.println("UPSTREAM_WORLD_LABEL x=" + x + " y=" + y + " text=" + text.plain().replace('\n', '|'));
        }
        if (font == 2 && reportedStockWorldLabels.add(text.plain())) {
            System.out.println("UPSTREAM_WORLD_LABEL_FONT x=" + x + " y=" + y + " source=v160.8");
        }
    }

    private float drawStatusHud() {
        var rows = UpstreamStatusHud.collect(winner);
        boolean changed = !rows.equals(lastStatus);
        if (changed) {
            statusLabels = new byte[rows.size()][];
            statusCharacters = new int[rows.size()][];
            for (int i = 0; i < rows.size(); i++) {
                statusLabels[i] = (rows.get(i).text() + "\0").getBytes(StandardCharsets.UTF_8);
                statusCharacters[i] = UpstreamHudLabels.encodeLabel(UpstreamLabelText.parse(UI.formatIcons(rows.get(i).markup())));
            }
            lastStatus = rows;
            System.out.println("UPSTREAM_STATUS_HUD wave=" + Vars.state.wave
                + " enemies=" + Math.max(0, Vars.state.enemies)
                + " copper=" + UpstreamStatusHud.copper()
                + " rows=" + rows.size());
        }
        float y = 4f;
        for (int i = 0; i < rows.size() && y < 240f; i++) {
            y = target.drawObjective(statusLabels[i], statusCharacters[i], rows.get(i).icon(), y);
        }
        return y;
    }

    private void drawObjectives(float y) {
        var rows = UpstreamObjectiveHud.collect(Vars.state.rules);
        boolean changed = !rows.equals(lastObjectives);
        if (changed) {
            objectiveLabels = new byte[rows.size()][];
            objectiveCharacters = new int[rows.size()][];
            reportedStockObjectives = new boolean[rows.size()];
            for (int i = 0; i < rows.size(); i++) {
                objectiveLabels[i] = (rows.get(i).text() + "\0").getBytes(StandardCharsets.UTF_8);
                objectiveCharacters[i] = UpstreamHudLabels.encodeLabel(UpstreamLabelText.parse(UI.formatIcons(rows.get(i).markup())));
            }
            lastObjectives = rows;
        }
        for (int i = 0; i < rows.size() && y < 240f; i++) {
            var row = rows.get(i);
            y = target.drawObjective(objectiveLabels[i], objectiveCharacters[i], row.icon(), y);
            if (changed && y < 240f) {
                System.out.println("UPSTREAM_OBJECTIVE_HUD icon=" + row.contentName()
                    + " text=" + row.text().replace('\n', '|'));
            }
            if (target.drewStockObjectiveFont() && !reportedStockObjectives[i]) {
                System.out.println("UPSTREAM_OBJECTIVE_FONT source=v160.8 icon=" + row.contentName()
                    + " text=" + row.text().replace('\n', '|'));
                reportedStockObjectives[i] = true;
            }
        }
    }

    static boolean supportsBuildingDraw(Building build) {
        var block = build.block;
        // These blocks use the sprite operations available in the live backend.
        return build instanceof CanvasBuild || build instanceof LogicDisplayBuild
            || UpstreamBuildingLayers.supportsPowerDraw(block) || UpstreamBuildingLayers.supportsDistributionDraw(block)
            || block.category == Category.liquid || block instanceof UnitFactory || block instanceof BaseTurret
            || UpstreamBuildingLayers.supportsMaterialDraw(block) || block == Blocks.copperWall
            || block == Blocks.berylliumWall || block == Blocks.copperWallLarge
            || UpstreamBuildingLayers.supportsExtractorDraw(block)
            || block == Blocks.overdriveProjector
            || block == Blocks.overdriveDome || block == Blocks.shockwaveTower
            || build instanceof PayloadConveyorBuild conveyor && UpstreamBuildingLayers.supportsPayloadConveyorDraw(conveyor);
    }

    private void drawMenu(byte[] labels, int[] icons, int selected,
                            boolean previous, boolean next, int catalog) {
        int drawn = target.buildCatalog(labels, icons, selected, previous, next, catalog);
        if (lastMenu != labels) {
            String type = switch (catalog) {
                case UpstreamTerrainRenderProbe.BLOCK_CATALOG -> "block";
                case UpstreamTerrainRenderProbe.UNIT_CATALOG -> "unit";
                case UpstreamTerrainRenderProbe.COMMAND_CATALOG -> "command";
                default -> "item";
            };
            System.out.println("UPSTREAM_MENU_ICONS type=" + type + " drawn=" + drawn);
            lastMenu = labels;
        }
    }
}
