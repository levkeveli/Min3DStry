import java.lang.reflect.Proxy;
import java.util.Arrays;

import arc.Core;
import arc.struct.IntSeq;
import java.util.ArrayList;
import arc.Settings;
import arc.assets.AssetManager;
import arc.files.Fi;
import arc.math.geom.Point2;
import arc.mock.MockAudio;
import arc.mock.MockFiles;
import mindustry.Vars;
import mindustry.ai.BlockIndexer;
import mindustry.ai.WaveSpawner;
import mindustry.content.Blocks;
import mindustry.content.Items;
import mindustry.content.Liquids;
import mindustry.content.Planets;
import mindustry.content.StatusEffects;
import mindustry.content.UnitTypes;
import mindustry.entities.units.BuildPlan;
import mindustry.game.Saves;
import mindustry.game.SectorInfo;
import mindustry.game.SectorInfo.ExportStat;
import mindustry.game.Team;
import mindustry.game.Teams.BlockPlan;
import mindustry.gen.Player;
import mindustry.gen.Groups;
import mindustry.gen.AdminRequestCallPacket;
import mindustry.gen.PingLocationCallPacket;
import mindustry.gen.PlayerSpawnCallPacket;
import mindustry.gen.Payloadc;
import mindustry.gen.PayloadDroppedCallPacket;
import mindustry.gen.PickedBuildPayloadCallPacket;
import mindustry.gen.PickedUnitPayloadCallPacket;
import mindustry.gen.UnitEnteredPayloadCallPacket;
import mindustry.gen.RotateBlockCallPacket;
import mindustry.gen.Unit;
import mindustry.io.JsonIO;
import mindustry.net.Net;
import mindustry.net.Packets.AdminAction;
import mindustry.logic.LStatements.JumpStatement;
import mindustry.type.Sector;
import mindustry.world.blocks.ControlBlock;
import mindustry.world.blocks.distribution.ItemBridge.ItemBridgeBuild;
import mindustry.world.blocks.distribution.MassDriver.MassDriverBuild;
import mindustry.world.blocks.distribution.Sorter.SorterBuild;
import mindustry.world.blocks.logic.CanvasBlock.CanvasBuild;
import mindustry.world.blocks.logic.LogicBlock.LogicBuild;
import mindustry.world.blocks.payloads.PayloadMassDriver.PayloadDriverBuild;
import mindustry.world.blocks.payloads.UnitPayload;
import port.input.WorldDraftGesture.Endpoints;
import port.input.LinkedWorldCamera.WorldPoint;
import port.input.LinkedWorldCamera;
import port.input.PilotCommand;
import port.input.SelectGesture;

public final class UpstreamNativeDraftReference {
    public static void main(String[] args) throws Exception {
        UpstreamWorldLoadProbe.load(new String[]{args[0]}, () -> Vars.indexer = new BlockIndexer());
        var line = UpstreamNativeDraftPlanner.plans(UpstreamNativeDraftPlanner.Tool.LINE,
            Blocks.conveyor, 1, new Endpoints(84, 25, 87, 25));
        require(line.size == 4, "line count");
        for (int i = 0; i < 4; i++) {
            var plan = line.get(i);
            require(plan.x == 84 + i && plan.y == 25 && plan.rotation == 0, "eastbound conveyor");
        }
        Core.settings.put("conveyorpathfinding", true);
        var diagonal = UpstreamNativeDraftPlanner.plans(UpstreamNativeDraftPlanner.Tool.DIAGONAL,
            Blocks.conveyor, 0, new Endpoints(84, 25, 87, 27));
        require(diagonal.size > 1 && diagonal.first().x == 84 && diagonal.first().y == 25,
            "original diagonal route start");
        require(diagonal.peek().x == 87 && diagonal.peek().y == 27, "original diagonal route end");

        var area = UpstreamNativeDraftPlanner.plans(UpstreamNativeDraftPlanner.Tool.AREA,
            Blocks.copperWall, 0, new Endpoints(85, 23, 87, 24));
        require(area.size == 6, "stock area count");
        for (var plan : area) {
            require(plan.x >= 85 && plan.x <= 87 && plan.y >= 23 && plan.y <= 24, "stock area bounds");
        }
        Vars.world.tile(86, 25).setBlock(Blocks.copperWallLarge, Team.sharded);
        var removal = UpstreamNativeDraftPlanner.plans(UpstreamNativeDraftPlanner.Tool.REMOVE,
            null, 0, new Endpoints(87, 26, 86, 25));
        require(removal.size == 1 && removal.first().breaking && removal.first().x == 86 && removal.first().y == 25,
            "one removal for the four cells of a multiblock");
        System.out.println("UPSTREAM_NATIVE_DRAFT_PLANNER straight=4 diagonal=stock area=6 removal=one-multiblock");
        verifyQueue();
        verifySessionMenu();
        verifyNamedSaveKeyboard();
        verifyLeftHandedStylus();
        verifyNativeDatabase();
        verifyLaunchLayout();
        verifyBuildDetails();
        verifyPilot();
        verifyResourceCounts();
        verifyFrameLog();
        verifyCameraMenu();
        verifyInspect();
        verifyPickRecipe();
        verifyRotateBuilding();
        Core.audio = new MockAudio();
        verifyBuildingConfiguration();
        verifyTargetDummyConfiguration();
        verifyCanvasEditing();
        verifyLaunchPadDestination();
        if (args.length > 1) UpstreamNativeConfigurationManifest.write(java.nio.file.Path.of(args[1]));
        verifyStockAcceleratorResources();
        verifyLinkTarget();
        verifyInventory();
        verifyPayloads();
        verifyPossessionAndRespawn();
        verifyPings();
        verifyInspectDetails();
        verifyNativeLogic();
        verifyWorldProcessorName();
        verifyNativeSchematics();
        verifyCampaignRows();
        verifyWorldToolSelection();
        verifyNativeKeyboard();
        verifyNativeChat();
        verifyCommandSelectionBackend();
        verifyNativePlayerMenu();
        verifyNativeWaves();
        verifyNativeAlerts();
        verifyStatusDashboard();
        verifyNativeTitleMenu();
        verifyNativeSessionSettings();
        verifyNativeSaveSlots();
    }

    private static void verifyNativeSaveSlots() throws java.io.IOException {
        var scratch = java.nio.file.Files.createTempDirectory("min3dstry-session-save-picker-");
        var lastDirectory = Vars.saveDirectory;
        var lastMods = Vars.mods;
        try {
            var base = new Fi(scratch.toFile());
            var saves = base.child("saves");
            saves.mkdirs();
            if (Vars.mods == null) Vars.mods = new mindustry.mod.Mods();
            var quick = base.child("Quick.msav");
            mindustry.io.SaveIO.write(quick);
            for (int i = 0; i < 7; i++) quick.copyTo(saves.child("Slot-" + i + ".msav"));
            saves.child("corrupt.msav").writeString("invalid", false);

            var picker = new UpstreamNativeSaveSlots();
            picker.show(saves, quick, false);
            // Copies preserve the stock metadata timestamp, so paths break the tie.
            require(picker.labels().equals(java.util.List.of("Quick", "Slot-0", "Slot-1", "Slot-2", "Slot-3", "Slot-4")),
                "The first page includes the quick save and excludes the corrupt file");
            require(picker.input(0, touch(280, 225)) == null
                && picker.labels().equals(java.util.List.of("Slot-5", "Slot-6")),
                "Stylus paging keeps the named saves and current quick save in deterministic order");
            picker.input(1, -1);
            require(picker.input(1, -1) == null && picker.open(), "The default confirmation keeps the current world");
            picker.input(1, -1);
            require(picker.input(0, touch(160, 225)) == null && picker.open(),
                "The hidden footer leaves the modal open and does not load a save");
            var slot = picker.input(0, touch(240, 128));
            require(slot != null && slot.picked() && slot.saveCount() == 8 && slot.file().name().equals("Slot-5.msav"),
                "Confirm returns a valid selected stock save and no extra slot");
            picker.show(saves, quick, false);
            picker.input(0, touch(160, 63));
            require(picker.input(2, -1) == null && picker.open(), "Back cancels confirmation without leaving the list");
            picker.input(2, -1);
            require(!picker.open(), "Back closes the list");

            Vars.saveDirectory = saves;
            var session = new UpstreamNativeSessionMenu(new UpstreamNativeTextEntry()::request);
            session.saveContext(quick, false);
            session.show(false, false, false, false);
            session.input(0, touch(160, 112));
            require(session.open() && session.takeAction() == null && session.takeSaveLoad() == null,
                "Session Load opens the native picker without suspending the parent");
            session.input(0, touch(160, 62));
            session.input(1 << 4, -1);
            session.input(1, -1);
            var selected = session.takeSaveLoad();
            require(selected != null && selected.picked() && selected.file().equals(quick) && !session.open(),
                "Button confirmation delivers the current quick save to the runtime");
            session.show(true, false, false, false);
            session.input(0, touch(160, 112));
            require(session.takeSaveLoad() == null && session.open(), "Live Session has no local load route");
        } finally {
            Vars.saveDirectory = lastDirectory;
            Vars.mods = lastMods;
            try (var files = java.nio.file.Files.walk(scratch)) {
                for (var file : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    java.nio.file.Files.deleteIfExists(file);
                }
            }
        }
        System.out.println("UPSTREAM_NATIVE_LOAD_FLOW stock=ok paging=ok cancel=ok confirmation=ok live=protected");
    }

    private static void verifyNamedSaveKeyboard() {
        var keyboard = new UpstreamNativeTextEntry();
        var menu = new UpstreamNativeSessionMenu(keyboard::request);
        menu.show(false, false, false, false);
        menu.input(1 << 6, -1);
        menu.input(1 << 6, -1);
        menu.input(1, -1);
        require(keyboard.open(), "The second-last offline Session entry opens the native save-name keyboard");
        keyboard.input(2, -1);
        require(menu.takeNamedSave() == null && menu.open(), "Cancel leaves the session and save untouched");
        menu.input(1, -1);
        keyboard.input(1, -1);
        require(menu.takeNamedSave() == null, "An empty save name cannot create a slot");
        menu.input(1, -1);
        keyboard.input(0, touch(16, 80));
        keyboard.input(0, touch(260, 224));
        require("1".equals(menu.takeNamedSave()) && menu.takeNamedSave() == null,
            "The keyboard sends one name to the runtime after Done");

        menu.show(true, false, false, false);
        menu.input(1 << 6, -1);
        menu.input(1 << 6, -1);
        menu.input(1, -1);
        require(!keyboard.open() && menu.takeNamedSave() == null, "Joined clients have no named world save route");
        System.out.println("UPSTREAM_NATIVE_NAMED_SAVE_KEYBOARD cancel=ok empty=protected dispatch=once live=protected");
    }

    private static final class FixtureSettings extends arc.Settings implements AutoCloseable {
        @Override
        public void close() throws java.io.IOException {
            // The stock settings writer saves timestamped backups on its executor.
            executor.shutdown();
            try {
                if (!executor.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS)) {
                    throw new java.io.IOException("Timed out while writing fixture settings backups");
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new java.io.IOException("Interrupted while writing fixture settings backups", interrupted);
            }
        }
    }

    private static void verifyNativeSessionSettings() throws java.io.IOException {
        final int a = 1, b = 2, right = 1 << 4, l = 1 << 9;
        var previous = Core.settings;
        var folder = java.nio.file.Files.createTempDirectory("min3dstry-stock-session-settings-");
        try (var settings = new FixtureSettings()) {
            settings.setDataDirectory(new Fi(folder.toFile()));
            settings.load();
            Core.settings = settings;

            var menu = new UpstreamNativeSessionMenu(new UpstreamNativeTextEntry()::request);
            menu.show(false, false, false, false);
            menu.input(0, touch(160, 137));
            require(menu.open() && menu.takeAction() == null, "Offline Settings stays in Session");
            menu.input(a, -1);  // Game
            menu.input(a, -1);  // Save interval
            menu.input(right, -1);
            require(settings.getInt("saveinterval") == 70, "D-pad uses the stock ten-second step");
            menu.input(0, touch(303, 97));
            require(settings.getInt("saveinterval") == 600, "Slider track reaches the stock maximum");
            menu.input(b, -1);
            menu.input(b, -1);
            menu.input(b, -1);
            require(menu.open(), "Back from Settings restores Session");
            menu.input(a, -1);
            menu.input(0, touch(160, 112));  // Sound
            menu.input(0, touch(160, 86));   // Music volume
            menu.input(l, -1);
            menu.input(0, touch(240, 136));
            require(settings.getInt("musicvol") == 91, "Coarse steps and stylus increment use the stock slider");
            menu.input(b, -1);
            menu.input(0, touch(160, 62));   // Always music
            require(settings.getBool("alwaysmusic"), "Touch toggles the stock checkbox");
            menu.input(0, touch(160, 227));

            var fromDisk = new arc.Settings();
            fromDisk.setDataDirectory(new Fi(folder.toFile()));
            fromDisk.load();
            require(fromDisk.getInt("saveinterval") == 600 && fromDisk.getInt("musicvol") == 91
                && fromDisk.getBool("alwaysmusic"), "Original preferences survive reopening Arc settings");

            menu.show(true, false, false, false);
            menu.input(0, touch(160, 190));  // Settings on the first live Session page.
            menu.input(a, -1);
            menu.input(0, touch(160, 86));   // Autotarget
            require(!settings.getBool("autotarget", true) && menu.takeAction() == null && menu.open(),
                "Live Settings changes the local stock preference without leaving the session");
        } finally {
            Core.settings = previous;
            try (var files = java.nio.file.Files.walk(folder)) {
                for (var file : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    java.nio.file.Files.deleteIfExists(file);
                }
            }
        }
        System.out.println("UPSTREAM_NATIVE_SETTINGS_FLOW offline=ok live=ok sliders=stock persist=ok");
    }

    private static void verifyStatusDashboard() {
        var status = new UpstreamNativeStatusTab();
        status.input(1 << 7, -1, false);
        status.input(1, -1, false);
        require(status.submenuOpen(), "Down and A open the focused mission details");
        status.input(2, -1, false);
        status.input(1 << 10, -1, false);
        require(status.submenuOpen() && !status.waves().open(), "X restores details for the same focus after Back");
        status.input(2, -1, false);

        status.input(1 << 11, -1, false);
        status.input(1 << 7, -1, false);
        require(status.input(1, -1, false) == null && status.submenuOpen(), "Offline sandbox has no campaign research");
        status.input(1 << 7, -1, false);
        status.input(1 << 7, -1, false);
        require(status.input(1, -1, false) == UpstreamNativeStatusTab.Link.DATABASE,
            "The controller opens Core Database through Status tools");
        status.showMore();
        require(status.input(0, touch(160, 60), false) == UpstreamNativeStatusTab.Link.MAP,
            "The stylus opens the map from the same Status tools");
        status.showMore();
        require(status.input(0, touch(160, 165), false) == null && status.submenuOpen(),
            "The Players link stays disabled in offline play");
        require(status.input(0, touch(160, 165), true) == UpstreamNativeStatusTab.Link.PLAYERS,
            "The same stylus target opens Players in a live match");

        var session = new UpstreamNativeSessionMenu(new UpstreamNativeTextEntry()::request);
        session.openShortcut(UpstreamNativeSessionMenu.Action.DATABASE, false, false, false, false);
        require(session.open(), "Status opens the stock session database directly");
        session.input(2, -1);
        require(!session.open(), "Database Back closes only the Status shortcut");
        session.openShortcut(UpstreamNativeSessionMenu.Action.PLAYERS, true, false, false, false);
        require(session.open(), "Status opens the live roster");
        session.input(2, -1);
        require(!session.open(), "Roster Back closes only the Status shortcut");
        System.out.println("UPSTREAM_NATIVE_STATUS_DASHBOARD focus=preserved tools=stock offlineRestricted=true");
    }

    private static void verifyNativeAlerts() {
        var status = new UpstreamNativeStatusTab();
        var alerts = status.alerts();
        var state = Vars.state;
        var rules = state.rules;
        var team = Vars.player.team();
        var core = team.core();
        require(core != null, "The stock Glacier fixture has an allied core");
        float health = core.health;
        var originalState = state.getState();
        var spawnGroups = rules.spawns;
        int wave = state.wave, winWave = rules.winWave;
        boolean waves = rules.waves;
        try {
            state.set(mindustry.core.GameState.State.playing);
            rules.waves = true;
            rules.winWave = 20;
            state.wave = 7;
            var guardian = new mindustry.game.SpawnGroup(UnitTypes.dagger);
            guardian.effect = StatusEffects.boss;
            guardian.begin = 11;
            guardian.end = 12;
            guardian.unitAmount = 1;
            rules.spawns = arc.struct.Seq.with(guardian);
            long start = 1_000_000_000L;
            alerts.update(start);
            require(alerts.active(start) == null, "Initial state is the baseline, not an alert");
            core.health = health - 1;
            alerts.update(start + 1);
            var coreWarning = Core.bundle.get("coreattack");
            require(coreWarning.equals(alerts.active(start + 1)) && !alerts.open(),
                "Damage announces an alert without opening a panel");
            core.health = health - 2;
            alerts.update(start + 2);
            require(alerts.rows().equals(java.util.List.of(coreWarning)), "Repeated damage is one alert burst");
            status.input(1 << 6, -1, false);
            status.input(1, -1, false);
            require(alerts.open(), "D-pad and A reach the focused alert history");
            alerts.input(2, -1);
            require(!alerts.open(), "B returns to Status");
            status.input(0, touch(160, 65), false);
            require(alerts.open(), "The focused Alerts row reopens by stylus");
            state.wave = 8;
            alerts.update(start + 3);
            require(alerts.open() && alerts.rows().get(0).equals(
                arc.util.Strings.stripColors(UpstreamGuardianWarning.find(rules, state.wave))),
                "A stock guardian warning is recorded without changing UI ownership");
            require(alerts.active(start + 6_000_000_000L) == null && alerts.rows().size() == 2,
                "Expired alerts remain readable in history");
            core.health = health;
            long now = start + 7_000_000_000L;
            alerts.update(now);
            require(alerts.rows().size() == 2, "Repair does not create a warning");
            for (int i = 1; i <= 25; i++) {
                core.health = health - i;
                alerts.update(now + i * 5_000_000_000L);
            }
            for (int i = 0; i < 8; i++) alerts.input(1 << 4, -1);
            require(alerts.rows().size() == 6, "Four full pages retain the latest 24 alerts");
            alerts.input(0, touch(160, 225));
            require(!alerts.open(), "Touch Back closes the history panel");
        } finally {
            core.health = health;
            rules.spawns = spawnGroups;
            rules.winWave = winWave;
            rules.waves = waves;
            state.wave = wave;
            state.set(originalState);
        }
        System.out.println("UPSTREAM_NATIVE_ALERTS_FLOW guardian=stock core=stock history=24 passive=ok input=ok");
    }

    private static void verifyNativeWaves() {
        var status = new UpstreamNativeStatusTab();
        var waves = status.waves();
        status.input(1 << 10, -1, false);
        require(waves.open(), "X reaches waves from Status");
        waves.input(2, -1);
        status.input(0, touch(160, 39), false);
        require(waves.open(), "The Details header opens the focused Waves row");

        var state = Vars.state;
        var rules = state.rules;
        var oldSpawner = Vars.spawner;
        var offline = Vars.net;
        boolean admin = Vars.player.admin;
        boolean originalWaves = rules.waves, originalWaveSending = rules.waveSending;
        int wave = state.wave, enemies = state.enemies;
        float time = state.wavetime;
        var originalGameState = state.getState();
        var spawns = new int[1];
        try {
            state.set(mindustry.core.GameState.State.playing);
            Vars.spawner = new WaveSpawner() {
                @Override
                public void spawnEnemies() {
                    spawns[0]++;
                }

                @Override
                public boolean isSpawning() {
                    return spawns[0] != 0 && !Vars.net.client();
                }
            };
            rules.waves = rules.waveSending = true;
            state.enemies = 1;
            waves.input(1, -1);
            require(!UpstreamNativeWaveMenu.canSend() && state.wave == wave, "Active enemies block early waves");
            state.enemies = 0;
            rules.waveSending = false;
            waves.input(0, touch(120, 114));
            require(state.wave == wave, "Rules can disable early waves");
            rules.waveSending = true;
            rules.waves = false;
            require(!UpstreamNativeWaveMenu.canSend(), "No wave action in a wave-free match");
            rules.waves = true;
            waves.input(1, -1);
            require(state.wave == wave + 1 && spawns[0] == 1 && !UpstreamNativeWaveMenu.canSend(),
                "Offline A calls stock skipWave and prevents another wave while spawning");
            waves.input(1, -1);
            require(state.wave == wave + 1, "A cannot bypass the stock spawn check");

            var sent = new AdminRequestCallPacket[1];
            var provider = (Net.NetProvider)Proxy.newProxyInstance(Net.NetProvider.class.getClassLoader(),
                new Class<?>[]{Net.NetProvider.class}, (proxy, method, args) -> {
                    if (method.getName().equals("sendClient")) sent[0] = (AdminRequestCallPacket)args[0];
                    return null;
                });
            Vars.net = new Net(provider);
            Vars.net.setClientConnected();
            Vars.player.admin = false;
            waves.input(0, touch(120, 114));
            require(sent[0] == null && !UpstreamNativeWaveMenu.canSend(), "Ordinary clients cannot send waves");
            Vars.player.admin = true;
            waves.input(0, touch(120, 114));
            require(sent[0] != null && sent[0].action == AdminAction.wave && sent[0].other == Vars.player
                && state.wave == wave + 1, "The admin stylus action sends the stock request without a local wave");
            waves.input(0, touch(160, 227));
            require(!waves.open(), "Back returns to the Status overview");
        } finally {
            Vars.spawner = oldSpawner;
            Vars.net = offline;
            Vars.player.admin = admin;
            rules.waves = originalWaves;
            rules.waveSending = originalWaveSending;
            state.wave = wave;
            state.wavetime = time;
            state.enemies = enemies;
            state.set(originalGameState);
        }
        System.out.println("UPSTREAM_NATIVE_WAVES_FLOW offline=stock client=authoritative rules=ok touch=ok buttons=ok");
    }

    private static void verifyNativePlayerMenu() throws Exception {
        var viewer = Player.create();
        var peer = Player.create();
        var third = Player.create();
        var sent = new java.util.ArrayList<mindustry.net.Packet>();
        var edits = new java.util.ArrayList<java.util.function.Consumer<String>>();
        var provider = (Net.NetProvider)Proxy.newProxyInstance(Net.NetProvider.class.getClassLoader(),
            new Class<?>[]{Net.NetProvider.class}, (proxy, method, args) -> {
                if (method.getName().equals("sendClient")) sent.add((mindustry.net.Packet)args[0]);
                return null;
            });
        var originalPlayer = Vars.player;
        var originalNet = Vars.net;
        var originalServer = Vars.netServer;
        var rules = Vars.state.rules;
        boolean pvp = rules.pvp;
        boolean fog = rules.fog;
        boolean infinite = rules.infiniteResources;
        var originalRoster = new arc.struct.Seq<Player>();
        Groups.player.copy(originalRoster);
        for (var player : originalRoster) player.remove();
        try {
            for (var player : new Player[]{viewer, peer, third}) {
                player.team(Team.sharded);
                player.name("Test player " + player.id);
                player.add();
            }
            Vars.player = viewer;
            Vars.net = new Net(provider);
            Vars.net.setClientConnected();
            rules.pvp = true;
            rules.fog = true;
            var menu = new UpstreamNativePlayerMenu((title, value, limit, multiline, callback) -> edits.add(callback),
                player -> {});
            menu.show();
            menu.input(0, touch(160, 91));
            menu.input(0, touch(160, 91));
            require(edits.size() == 1 && sent.isEmpty(), "A team peer offers the stock vote reason field");
            edits.get(0).accept("idle");
            require(sent.size() == 1 && sent.get(0) instanceof mindustry.gen.SendChatMessageCallPacket vote
                && vote.message.equals("/votekick #" + peer.id + " idle"), "Vote uses the original stock command");
            peer.team(Team.crux);
            edits.get(0).accept("stale");
            require(sent.size() == 1, "A former teammate cannot be targeted by a pending vote");
            var remoteUnit = UnitTypes.dagger.create(Team.crux);
            peer.unit(remoteUnit);
            require(!UpstreamNativePlayerMenu.available(UpstreamNativePlayerMenu.Action.VIEW, peer),
                "Fogged PvP does not give enemy player coordinates");
            peer.unit(null);
            peer.team(Team.sharded);
            viewer.admin(true);
            peer.admin(true);
            require(!UpstreamNativePlayerMenu.available(UpstreamNativePlayerMenu.Action.KICK, peer),
                "A client admin cannot target another admin");
            peer.admin(false);
            menu.input(0, touch(160, 91));
            menu.input(2, -1);
            require(sent.size() == 1, "Cancel keeps the other player connected");
            menu.input(0, touch(160, 91));
            menu.input(1 << 4, -1);
            menu.input(1, -1);
            require(sent.size() == 2 && sent.get(1) instanceof mindustry.gen.AdminRequestCallPacket kick
                && kick.other == peer && kick.action == mindustry.net.Packets.AdminAction.kick,
                "Confirmed kick delegates to the stock admin packet");
            require(UpstreamNativePlayerMenu.available(UpstreamNativePlayerMenu.Action.TEAM, peer),
                "PvP permits an admin team selection");
            rules.pvp = rules.infiniteResources = false;
            require(!UpstreamNativePlayerMenu.available(UpstreamNativePlayerMenu.Action.TEAM, peer),
                "Survival blocks team switching");
            menu.input(0, touch(160, 91));
            var client = Vars.net;
            Vars.net = originalNet;
            peer.remove();
            Vars.net = client;
            menu.input(0, touch(240, 125));
            require(sent.size() == 2, "A disconnected player cannot receive a pending action");

            peer.add();
            peer.con = new mindustry.net.NetConnection("127.0.0.2") {
                @Override public void send(Object data, boolean reliable) {}
                @Override public void close() {}
            };
            peer.con.uuid = "native-player-host-fixture";
            peer.con.usid = "native-player-usid";
            Vars.net = new Net(provider);
            Vars.netServer = new mindustry.core.NetServer();
            Vars.net.host(0);
            require(UpstreamNativePlayerMenu.available(UpstreamNativePlayerMenu.Action.GRANT, peer)
                && !UpstreamNativePlayerMenu.available(UpstreamNativePlayerMenu.Action.VOTE, peer),
                "The host can administer connected peers without a vote");
            require(!UpstreamNativePlayerMenu.available(UpstreamNativePlayerMenu.Action.BAN, viewer),
                "The host cannot ban itself");
            menu.show();
            menu.input(0, touch(160, 91));
            menu.input(0, touch(160, 167));
            menu.input(1, -1);
            require(!peer.admin(), "The default Back focus cancels a privilege change");
            menu.input(0, touch(160, 167));
            menu.input(0, touch(240, 125));
            require(peer.admin() && Vars.netServer.admins.isAdmin(peer.uuid(), peer.usid()),
                "Confirmed grant uses the stock hosted admin store");
            menu.input(0, touch(160, 167));
            menu.input(0, touch(240, 125));
            require(!peer.admin() && !Vars.netServer.admins.isAdmin(peer.uuid(), peer.usid()),
                "Confirmed revoke clears the stock hosted admin record");
        } finally {
            Vars.net = originalNet;
            for (var player : new Player[]{viewer, peer, third}) player.remove();
            for (var player : originalRoster) player.add();
            Vars.player = originalPlayer;
            Vars.netServer = originalServer;
            rules.pvp = pvp;
            rules.fog = fog;
            rules.infiniteResources = infinite;
        }
        System.out.println("UPSTREAM_NATIVE_PLAYERS vote=stock kick=stock fog=guarded stale=blocked admin=stock");
    }

    private static void verifyNativeTitleMenu() {
        var labels = new String[]{"Play", "Database", "Editor", "Settings", "Mods", "Quit", "Server 1", "Server 2"};
        var menu = new UpstreamNativeTitleMenu(new String[0], labels, 6);
        require(menu.previousPage() && !menu.nextPage() && menu.focusOnPage() == 0 && menu.action() == 6,
            "Restoring the highlighted title option opens its page");
        require(menu.touch(touch(160, 90)) == 7, "A title tap chooses the touched row, regardless of D-pad focus");
        require(menu.touch(touch(48, 224)) == UpstreamNativeTitleMenu.noAction && menu.action() == 0,
            "The paging footer cannot activate an option");
        menu.move(-1);
        require(menu.action() == 7 && menu.previousPage(), "D-pad wraps through all actions and pages");
        require(menu.touch(touch(160, 223)) == UpstreamNativeTitleMenu.back,
            "The bottom Back footer returns to the caller");
        require(menu.touch(touch(160, 78)) == UpstreamNativeTitleMenu.noAction,
            "A gap between title rows cannot activate either row");
        var warning = new UpstreamNativeTitleMenu(new String[]{"Read this line\n".repeat(7)},
            new String[]{"Delete", "Back"}, 1);
        require(warning.focusOnPage() == -1 && warning.enabledRows() == 0
                && warning.touch(touch(160, 66)) == UpstreamNativeTitleMenu.noAction
                && warning.action() == UpstreamNativeTitleMenu.noAction,
            "Read-only warnings cannot activate an off-page action");
        warning.turnPage(1);
        require(warning.action() == 1 && warning.enabledRows() == 12,
            "Paging past the warning preserves the original Back focus");
        var address = "1234567890".repeat(7);
        var wrapped = new UpstreamNativeTitleMenu(new String[0], new String[]{address, "Back"}, 0);
        require(String.join("", wrapped.labels().subList(0, 3)).equals(address)
                && wrapped.touch(touch(160, 111)) == 0,
            "Long addresses retain their labels and every wrapped fragment selects the same action");
        wrapped.move(1);
        require(wrapped.action() == 1, "Button navigation skips the wrapped fragments of the same action");
        System.out.println("UPSTREAM_NATIVE_TITLE_REFERENCE touch=direct focus=wrapped pages=ok context=read-only");
    }

    private static void verifyWorldToolSelection() {
        var button = UpstreamLinkedWorldView.worldToolSelection(false, 5, 1, -1);
        var stylus = UpstreamLinkedWorldView.worldToolSelection(false, 0, 0, touch(240, 151));
        require(button == UpstreamLinkedWorldView.WorldAction.PILOT && stylus == button,
            "A and a primary-page tap select the same Pilot tool");
        require(UpstreamLinkedWorldView.worldToolSelection(false, 7, 0, touch(240, 111))
                == UpstreamLinkedWorldView.WorldAction.COPY,
            "A tap selects Copy area even when Plan queue has focus");
        require(UpstreamLinkedWorldView.worldToolSelection(true, 0, 0, touch(80, 151))
                == UpstreamLinkedWorldView.WorldAction.REBUILD,
            "The extra page exposes the stock rebuild action");
        require(UpstreamLinkedWorldView.worldToolSelection(true, 0, 1, touch(240, 191)) == null
                && UpstreamLinkedWorldView.worldToolSelection(false, 0, 1, touch(160, 216)) == null,
            "Empty palette space and the footer cannot select a tool through a simultaneous A");
        require(UpstreamLinkedWorldView.worldToolSelection(true, 7, 1, -1) == null,
            "A cannot activate a stale primary-page focus on the shorter More tools page");
    }

    private static void verifyCampaignRows() {
        require(UpstreamSinglePlayerApp.campaignRowAt(8 | 54 << 16, 6) == 0, "First campaign row is selectable");
        require(UpstreamSinglePlayerApp.campaignRowAt(311 | 207 << 16, 6) == 5, "Last campaign row is selectable");
        for (int touch : new int[]{-1, 7 | 54 << 16, 312 | 54 << 16, 160 | 53 << 16,
                160 | 78 << 16, 160 | 210 << 16, 160 | 216 << 16}) {
            require(UpstreamSinglePlayerApp.campaignRowAt(touch, 6) == -1,
                "Only drawn campaign row interiors receive a touch");
        }
        require(UpstreamSinglePlayerApp.campaignRowAt(160 | 80 << 16, 1) == -1,
            "A shorter campaign page cannot select a hidden second row");
        require(UpstreamSinglePlayerApp.campaignDefeatAccepted(UpstreamSinglePlayerInput.A_PRESSED, -1)
                && UpstreamSinglePlayerApp.campaignDefeatAccepted(0, touch(160, 228)),
            "A and the visible Continue footer acknowledge campaign defeat");
        require(!UpstreamSinglePlayerApp.campaignDefeatAccepted(0, touch(160, 64))
                && !UpstreamSinglePlayerApp.campaignDefeatAccepted(0, touch(160, 215)),
            "The loss message and unused panel space cannot acknowledge campaign defeat");
    }

    private static void verifyQueue() {
        var unit = UnitTypes.gamma.create(Team.sharded);
        Vars.player = Player.create();
        Vars.player.team(Team.sharded);
        Vars.player.unit(unit);
        var queue = new UpstreamNativePlanQueue();
        var plans = new arc.struct.Seq<BuildPlan>();
        var earlier = new BuildPlan(79, 31, 2, Blocks.conveyor);
        var completed = new BuildPlan(80, 31, 2, Blocks.conveyor);
        var pending = new BuildPlan(81, 31, 2, Blocks.conveyor);

        require(UpstreamNativePlanQueue.toggleBuilder(unit) && !unit.updateBuilding(), "Pause the builder");
        unit.addBuild(earlier);
        unit.addBuild(completed);
        unit.addBuild(pending);
        plans.add(completed, pending);
        queue.remember(unit, plans);
        require(unit.plans().size == 3 && !unit.updateBuilding()
            && !UpstreamLiveNetworkProbe.builderActive(unit), "Pending plans do not resume a paused builder");
        var pausedSnapshot = UpstreamLiveNetworkProbe.playerSnapshot(unit, 6,
            UpstreamLiveNetworkProbe.builderActive(unit));
        require(!pausedSnapshot.building && pausedSnapshot.plans == unit.plans() && pausedSnapshot.plans.size == 3,
            "Paused stock snapshot transmits pending plans without activating the server builder");
        var payload = new java.io.ByteArrayOutputStream();
        pausedSnapshot.write(new arc.util.io.Writes(new java.io.DataOutputStream(payload)));
        byte[] bytes = payload.toByteArray();
        var received = new mindustry.gen.ClientSnapshotCallPacket();
        received.read(new arc.util.io.Reads(new java.io.DataInputStream(new java.io.ByteArrayInputStream(bytes))),
            bytes.length);
        received.handled();
        require(!received.building && received.plans != null && received.plans.size == 3
                && received.plans.first().x == earlier.x && received.plans.first().y == earlier.y,
            "The stock wire serializer retains the paused queue and false building flag");
        unit.plans().remove(completed, true);
        Vars.world.tile(completed.x, completed.y).setBlock(Blocks.conveyor, Team.sharded);
        require(queue.cancelLast(unit) == 1 && unit.plans().first() == earlier && unit.plans().size == 1
                && Vars.world.tile(completed.x, completed.y).block() == Blocks.conveyor,
            "Cancel only pending identities in the last stroke and preserve completed work");
        require(UpstreamNativePlanQueue.toggleBuilder(unit) && UpstreamLiveNetworkProbe.builderActive(unit),
            "Resuming a builder sends the remaining plans");
        var snapshot = UpstreamLiveNetworkProbe.playerSnapshot(unit, 7, UpstreamLiveNetworkProbe.builderActive(unit));
        require(snapshot.building && snapshot.plans == unit.plans(), "Resume uses the stock snapshot queue");
        queue.show();
        queue.input(1, -1);
        queue.input(1 << 20, touch(100, 222));
        require(unit.plans().isEmpty(), "Cancel the selected pending plan by identity");
        unit.addBuild(earlier);
        unit.addBuild(pending);
        queue.input(1 << 20, touch(31, 222));
        queue.input(0, touch(31, 222));
        queue.input(0, touch(31, 222));
        require(!unit.updateBuilding(), "Holding Pause does not toggle the builder again");
        queue.input(1 << 20, touch(31, 222));
        require(unit.updateBuilding(), "A new stylus press can resume the builder");
        queue.input(1 << 20, touch(221, 222));
        queue.input(1, -1);
        require(unit.plans().size == 2, "Default confirmation keeps pending plans");
        queue.input(1 << 20, touch(221, 222));
        queue.input(1 << 20, touch(220, 121));
        require(unit.plans().isEmpty() && Vars.world.tile(completed.x, completed.y).block() == Blocks.conveyor,
            "Cancel all only clears pending builder work");

        unit.set(84 * Vars.tilesize, 30 * Vars.tilesize);
        unit.add();
        var sorter = Vars.world.tile(84, 32);
        sorter.setFloor(Blocks.stone.asFloor());
        sorter.setBlock(Blocks.sorter, Team.sharded, 2);
        sorter.build.configureAny(Items.lead);
        sorter.build.killed();
        var ghosts = Team.sharded.data().plans;
        require(sorter.block() == Blocks.air && !ghosts.isEmpty() && ghosts.first().block == Blocks.sorter && !ghosts.first().removed,
            "The stock building-destruction event creates an active ghost");
        var deleted = new BlockPlan(84, 33, (short)2, Blocks.conveyor, null);
        deleted.removed = true;
        ghosts.add(deleted);

        var derelict = Vars.world.tile(86, 33);
        derelict.setFloor(Blocks.stone.asFloor());
        derelict.setBlock(Blocks.conveyor, Team.derelict, 2);
        var rebuild = UpstreamNativeDraftPlanner.plans(UpstreamNativeDraftPlanner.Tool.REBUILD,
            null, 3, new Endpoints(83, 30, 86, 33));
        require(rebuild.size == 2 && rebuild.first().block == Blocks.sorter
            && rebuild.first().rotation == Blocks.sorter.planRotation(2) && rebuild.first().config == Items.lead
            && rebuild.peek().x == derelict.x && rebuild.peek().y == derelict.y
            && rebuild.peek().block == Blocks.conveyor && rebuild.peek().rotation == 2,
            "Axis-aligned rebuild includes actual ghosts and stock derelict repair, excluding deleted ghosts: " + rebuild);

        Vars.state.rules.derelictRepair = false;
        require(UpstreamNativeDraftPlanner.plans(UpstreamNativeDraftPlanner.Tool.REBUILD,
            null, 1, new Endpoints(86, 33, 83, 30)).size == 1, "The stock rules can disable derelict repairs");
        System.out.println("UPSTREAM_NATIVE_PLAN_QUEUE pause=ok identities=ok completed=preserved "
            + "snapshot=ok rebuild=stock-destruction,derelict removed-ghost=excluded");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static int touch(int x, int y) {
        return x | (y << 16);
    }

    private static void verifyLaunchLayout() throws java.io.IOException {
        var path = java.nio.file.Files.createTempDirectory("min3dstry-layout");
        var directory = new arc.files.Fi(path.toFile());
        var legacy = path.resolve("legacy-view.txt");
        var nativeView = path.resolve("native-view.txt");
        try {
            require(UpstreamLinkedWorldView.useLinkedLayout(directory, true), "Fresh unified SD selects the native layout");
            require(!UpstreamLinkedWorldView.useLinkedLayout(directory, false), "Standalone harness retains its default");
            java.nio.file.Files.createFile(nativeView);
            require(UpstreamLinkedWorldView.useLinkedLayout(directory, false), "Standalone native marker remains supported");
            java.nio.file.Files.createFile(legacy);
            require(!UpstreamLinkedWorldView.useLinkedLayout(directory, true)
                && !UpstreamLinkedWorldView.useLinkedLayout(directory, false), "Explicit legacy override wins");
            java.nio.file.Files.delete(legacy);
            java.nio.file.Files.createDirectory(legacy);
            require(UpstreamLinkedWorldView.useLinkedLayout(directory, true), "A directory must not select legacy controls");
        } finally {
            java.nio.file.Files.deleteIfExists(legacy);
            java.nio.file.Files.deleteIfExists(nativeView);
            java.nio.file.Files.delete(path);
        }
        System.out.println("UPSTREAM_NATIVE_LAYOUT unified=default legacy=explicit standalone=preserved");
    }

    private static void verifySessionMenu() {
        var menu = new UpstreamNativeSessionMenu(new UpstreamNativeTextEntry()::request);
        menu.show(false, false, false, false);
        menu.input(0, touch(120, 90));
        require(menu.open() && menu.takeAction() == UpstreamNativeSessionMenu.Action.SAVE, "Save stays in the session");
        menu.input(2, -1);
        require(!menu.open() && menu.takeAction() == UpstreamNativeSessionMenu.Action.RESUME, "Back resumes");
        menu.show(true, false, false, false);
        menu.input(1 << 6, -1);
        menu.input(1, -1);
        menu.input(1, -1);
        require(menu.open() && menu.takeAction() == null, "Default confirmation keeps the connection");
        menu.input(1, -1);
        menu.input(1 << 4, -1);
        menu.input(1, -1);
        require(!menu.open() && menu.takeAction() == UpstreamNativeSessionMenu.Action.DISCONNECT, "Confirm disconnect");
        menu.show(true, false, false, false);
        menu.input(0, touch(120, 90));
        require(menu.takeAction() == UpstreamNativeSessionMenu.Action.CHAT, "Live Chat opens the stock composer");
        System.out.println("UPSTREAM_NATIVE_SESSION_MENU save=ok resume=ok disconnect=confirmed chat=ok");
    }

    private static void verifyLeftHandedStylus() throws java.io.IOException {
        var stylus = new port.input.LeftHandedStylus();
        int right = 1, down = 2, up = 1 << 10, left = 1 << 11;
        stylus.route(0, 0, true);
        var diagonal = stylus.route(right | up, right | up, true);
        require(diagonal.pressed() == 0 && diagonal.digitalAxes() == (90 | 90 << 8), "World ABXY produces digital axes only");
        var opposing = stylus.route(left | right, left, true);
        require(opposing.movementAxes(53) == 0, "Opposing face keys stop movement");
        var entering = stylus.route(right, 0, false);
        require(entering.held() == 0 && entering.movementAxes(53) == 53, "A carried into a dialog cannot act");
        stylus.route(0, 0, false);
        require(stylus.route(right, right, false).pressed() == right, "Fresh A is a normal dialog action");
        var leaving = stylus.route(right, 0, true);
        require(leaving.motionKeys() == 0, "A held while exiting a dialog cannot start movement");
        stylus.route(0, 0, true);
        int south = stylus.route(down, down, true).movementAxes(53);
        stylus.route(0, 0, true);
        int north = stylus.route(up, up, true).movementAxes(53);
        require((byte)(south >>> 8) == -127 && (byte)(north >>> 8) == 127,
            "Face buttons match the packed Circle Pad direction for south and north");
        // The native layouts in m3ds_input.c and m3ds_net_bridge.c differ.
        int legacyOffline = 53 | (1 << 17) | (1 << 19) | (1 << 20) | (1 << 21) | (1 << 23) | (1 << 25) | (1 << 28);
        int legacyLive = 53 | (1 << 17) | (1 << 19) | (1 << 20) | (1 << 21) | (1 << 22);
        require(UpstreamSinglePlayerInput.linkedWorldInput(legacyOffline, north, true) == (north | (1 << 23))
            && UpstreamLiveNetworkProbe.linkedWorldInput(legacyLive, south, true) == (south | (1 << 21)),
            "Neither packed input can forward ABXY as stock actions during left-handed World movement");
        require(UpstreamSinglePlayerInput.linkedWorldInput(legacyOffline, 53, false)
                == (53 | (1 << 20) | (1 << 23) | (1 << 25) | (1 << 28))
            && UpstreamLiveNetworkProbe.linkedWorldInput(legacyLive, 53, false) == (53 | (1 << 20) | (1 << 21)),
            "Standard preserves the previous linked World stock input");

        var previous = arc.Core.settings;
        var temp = java.nio.file.Files.createTempDirectory("min3dstry-native-controls-");
        try (var settings = new FixtureSettings()) {
            arc.Core.settings = settings;
            arc.Core.settings.setDataDirectory(new Fi(temp.toFile()));
            arc.Core.settings.load();
            var menu = new UpstreamNativeSessionMenu(new UpstreamNativeTextEntry()::request);
            menu.frameLog(new UpstreamLinkedFrameLog(new Fi(temp.toFile())));
            menu.show(true, false, false, false);
            menu.input(0, touch(280, 225));
            menu.input(0, touch(160, 60));
            require(menu.open() && menu.takeAction() == null, "Controls stay in the Session menu");
            menu.input(1, -1);
            require(menu.controls().leftHanded(), "A selects the left-handed preset");
            for (int i = 0; i < 3; i++) menu.input(1 << 7, -1);
            menu.input(1, -1);
            require(!menu.controls().leftHanded(), "Restore defaults is reachable with the D-pad");
            for (int i = 0; i < 2; i++) menu.input(1 << 7, -1);
            menu.input(1, -1);
            require(menu.controls().leftHanded(), "Down wraps through Button bindings to the preset");
            menu.input(0, touch(160, 86));
            menu.input(0, touch(160, 112));
            require(menu.controls().stickDeadZone() == 0.12f && menu.controls().repeatInterval() == 80_000_000L,
                "Touch changes camera dead zone and cursor repeat");
            var bindingContext = UpstreamNativeBindings.Context.BUILD;
            menu.input(0, touch(160, 163));
            menu.input(1 << 7, -1);
            menu.input(1, -1);
            menu.input(0, touch(160, 111));
            var bindings = menu.controls().bindings();
            require(bindings.rows(bindingContext).get(2).equals("Details  /  Y")
                && bindings.rows(bindingContext).get(3).equals("Schematics  /  X"),
                "Reassigning Build Details swaps the other action and cannot duplicate a button");
            var route = new UpstreamNativeBindings.Router();
            route.route(bindings, bindingContext, buildButtons(0), true);
            var reassigned = route.route(bindings, bindingContext, buildButtons(1 << 11), false);
            var build = new UpstreamNativeBuildTab();
            require(build.input(reassigned, -1, 0) == null && build.detailsOpen(),
                "Physical Y opens the stock details through the normal logical X route");
            require(route.route(bindings, null, buildButtons(1 << 11), true).pressed() == 0,
                "Held Y cannot activate a new modal action");
            route.route(bindings, null, buildButtons(0), false);
            require(route.route(bindings, null, buildButtons(1 << 11), false).pressed() == (1 << 11),
                "A fresh Y retains its ordinary modal role");
            route.route(bindings, UpstreamNativeBindings.Context.MAP, buildButtons(0), true);
            require(route.route(bindings, UpstreamNativeBindings.Context.MAP, buildButtons(1 << 11), false).pressed()
                == (1 << 11), "Build remapping must not change the Map options button");
            var statusContext = UpstreamNativeBindings.Context.STATUS;
            bindings.activate(statusContext, 2);
            require(bindings.buttonLabel(statusContext, 2, "Details").equals("Y Details")
                && bindings.buttonLabel(statusContext, 3, "More").equals("X More"),
                "Status shows the physical buttons for its two dashboard actions");
            var dashboard = new UpstreamNativeStatusTab();
            route.route(bindings, statusContext, buildButtons(0), true);
            dashboard.input(route.route(bindings, statusContext, buildButtons(1 << 10), false).pressed(), -1, false);
            require(dashboard.submenuOpen() && !dashboard.waves().open(),
                "The physical X button opens Status More after swapping X and Y");
            dashboard.input(2, -1, false);
            route.route(bindings, statusContext, buildButtons(0), false);
            dashboard.input(route.route(bindings, statusContext, buildButtons(1 << 11), false).pressed(), -1, false);
            require(dashboard.waves().open(), "The physical Y button opens the focused stock Waves panel");
            menu.input(2, -1);
            menu.input(2, -1);
            var saved = arc.Core.settings;
            byte[] bytes = java.nio.file.Files.readAllBytes(saved.getSettingsFile().file().toPath());
            var reloaded = new arc.Settings();
            reloaded.loadValues(new Fi(saved.getSettingsFile().file()) {
                @Override public java.io.InputStream read() {
                    return new java.io.ByteArrayInputStream(bytes);
                }
            });
            arc.Core.settings = reloaded;
            var restored = new UpstreamNativeControlSettings();
            require(restored.leftHanded() && restored.stickDeadZone() == 0.12f
                && restored.repeatInterval() == 80_000_000L, "All three options survive loading settings from disk");
            require(restored.bindings().rows(bindingContext).get(2).equals("Details  /  Y")
                && restored.bindings().hint(bindingContext, false, false, false).contains("Y Details"),
                "Build bindings and displayed hints survive loading settings from disk");
            arc.Core.settings = saved;
            menu.input(0, touch(160, 138));
            require(!menu.controls().leftHanded() && menu.controls().repeatInterval() == 105_000_000L,
                "Restore defaults clears the preset and repeat tuning");
            require(menu.controls().bindings().rows(bindingContext).get(2).equals("Details  /  X")
                && menu.controls().bindings().hint(bindingContext, false, false, false).isEmpty(),
                "Restore defaults also clears all custom button roles");
            menu.input(2, -1);
            require(menu.open(), "Backing out of Controls retains the Session menu");
        } finally {
            arc.Core.settings = previous;
            try (var files = java.nio.file.Files.walk(temp)) {
                for (var file : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    java.nio.file.Files.deleteIfExists(file);
                }
            }
        }
        System.out.println("UPSTREAM_NATIVE_CONTROL_SETTINGS handedness=world modal=neutral persistence=ok defaults=ok bindings=context");
    }

    private static void verifyNativeDatabase() {
        final int a = 1, b = 2, r = 1 << 8, right = 1 << 4, x = 1 << 10;
        var search = new String[]{"copper"};
        var database = new UpstreamNativeDatabase(UpstreamNativeTextEntry.immediate((value, limit) -> search[0]));
        database.show();
        var catalogue = new UpstreamCoreDatabase();
        var planet = catalogue.initialTab(catalogue.tabs());
        String all = Core.bundle.get("all");
        String initialTab = planet == mindustry.content.Planets.sun ? all : planet.localizedName;
        require(database.page().heading().equals(initialTab) && database.page().next(), "Stock planet and catalog pages");
        database.input(right, -1);
        require(database.page().previous(), "D-pad pages the catalog");
        database.input(0, touch(15, 225));
        require(!database.page().previous(), "Stylus returns to the first catalog page");
        database.input(r, -1);
        require(!database.page().heading().equals(initialTab), "Shoulder changes the stock planet tab");
        for (int i = 0; i < catalogue.tabs().size() && !database.page().heading().equals(all); i++) {
            database.input(0, touch(220, 37));
        }
        require(database.page().heading().equals(all), "Stylus reaches All planets");
        database.input(x, -1);
        require(database.page().heading().endsWith("copper")
            && database.page().labels().contains(Items.copper.localizedName), "Keyboard search finds the stock item");
        int row = database.page().labels().indexOf(Items.copper.localizedName);
        database.input(0, touch(100, 61 + row * 26));
        require(database.page().heading().equals(Items.copper.localizedName)
            && database.page().labels().equals(UpstreamCoreDatabaseStats.describe(Items.copper).stream().limit(6).toList()),
            "Touch opens the original content details");
        database.input(b, -1);
        require(database.open() && database.page().focus() == row, "Back restores the catalog selection");
        database.input(a, -1);
        require(database.page().heading().equals(Items.copper.localizedName), "A opens the selected content details");
        database.input(0, touch(120, 225));
        search[0] = "xxyyzz-no-entry";
        database.input(0, touch(272, 38));
        require(database.page().labels().equals(java.util.List.of(Core.bundle.get("none.found"))), "Stylus search empty state");
        database.input(b, -1);
        require(!database.open(), "Back closes the catalog");

        var keyboard = new UpstreamNativeTextEntry();
        var session = new UpstreamNativeSessionMenu(keyboard::request);
        for (boolean live : new boolean[]{false, true}) {
            session.show(live, false, false, false);
            session.input(0, touch(120, 165));
            require(session.open() && session.takeAction() == null, "Database stays inside the Session view");
            session.input(x, -1);
            require(keyboard.open(), "Session database uses the shared bottom keyboard");
            keyboard.input(b, -1);
            session.input(b, -1);
            require(session.open() && session.takeAction() == null, "Closing the database returns to Session");
            session.input(a, -1);
            session.input(x, -1);
            require(keyboard.open(), "Session restores the Core database selection");
            keyboard.dismiss();
        }
        System.out.println("UPSTREAM_NATIVE_DATABASE_FLOW stock=ok search=ok detail=ok offline=ok live=ok");
    }

    private static void verifyBuildDetails() throws java.io.IOException {
        int stylus = 1 << 20;
        var heldStylus = new SelectGesture.Sample(stylus, 0, 0, false, false);
        var priorSettings = Core.settings;
        var temp = java.nio.file.Files.createTempDirectory("min3dstry-build-favourites-");
        var unit = Vars.player.unit();
        int plans = unit.plans().size;
        try (var settings = new FixtureSettings()) {
            settings.setDataDirectory(new Fi(temp.toFile()));
            settings.load();
            Core.settings = settings;
            var build = new UpstreamNativeBuildTab();
            require(build.input(buildButtons(1 << 10), -1, 0) == null && build.detailsOpen(),
                "X opens the focused stock recipe details");
            build.input(buildButtons(stylus), touch(160, 60), 0);
            build.input(heldStylus, touch(160, 60), 0);
            build.input(heldStylus, touch(160, 86), 0);
            require(build.detailsOpen(), "Dragging a held contact onto Place keeps Details open");
            require(unit.plans().size == plans, "Adding a favourite cannot submit a plan");
            build.input(buildButtons(2), -1, 0);
            require(!build.detailsOpen(), "B returns from details to Build");
            var reload = new UpstreamNativeBuildTab();
            reload.input(buildButtons(stylus), touch(195, 227), 0);
            reload.input(buildButtons(1 << 6), -1, 0);
            require(reload.input(buildButtons(1), -1, 0) == Blocks.conveyor,
                "Favourites resolves the saved stock block by name");
            require(unit.plans().size == plans, "Choosing a saved recipe only returns the preview selection");
            reload.input(buildButtons(stylus), touch(250, 226), 0);
            require(reload.detailsOpen(), "Touch Details opens the same editor");
            reload.input(buildButtons(stylus), touch(160, 60), 0);
            reload.input(heldStylus, touch(160, 60), 0);
            reload.input(buildButtons(2), -1, 0);
            reload.input(buildButtons(1 << 6), -1, 0);
            require(reload.input(buildButtons(1), -1, 0) == null, "A held tap removes a favourite only once");
            reload.input(buildButtons(stylus), touch(124, 228), 0);
            require(reload.takeSchematicRequest() && !reload.takeSchematicRequest(),
                "Schematics selector routes once to the shared library");
        } finally {
            Core.settings = priorSettings;
            try (var files = java.nio.file.Files.walk(temp)) {
                for (var path : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    java.nio.file.Files.deleteIfExists(path);
                }
            }
        }
        System.out.println("UPSTREAM_NATIVE_BUILD_DETAILS recipe=stock favourites=saved touch=ok schematics=shared staged=explicit");
    }

    private static SelectGesture.Sample buildButtons(int pressed) {
        return new SelectGesture.Sample(pressed, pressed, 0, false, false);
    }

    private static void verifyPilot() {
        var unit = UnitTypes.nova.create(Team.sharded);
        unit.set(648f, 208f);
        Vars.player.unit(unit);
        var weapons = new UpstreamWeaponControl();
        weapons.updatePilot(unit, new PilotCommand(0, 0, new WorldPoint(768f, 276f), true, true));
        require(Vars.player.shooting && Vars.player.boosting && unit.aimX() == 768f && unit.aimY() == 276f,
            "Stock weapons aim at the drawn world point and publish boost");
        var snapshot = UpstreamLiveNetworkProbe.playerSnapshot(unit, 8, false);
        require(snapshot.boosting && snapshot.shooting && snapshot.pointerX == unit.aimX(),
            "The stock multiplayer snapshot sends fire, aim and boost");
        weapons.updatePilot(unit, PilotCommand.IDLE);
        require(!Vars.player.shooting && !Vars.player.boosting, "Releasing stops fire and boost");
        weapons.updatePilot(unit, new PilotCommand(0, 1, null, false, false));
        require(unit.aimX() == unit.x() && unit.aimY() > unit.y(), "C-stick direction sets an independent aim");
        weapons.updatePilot(unit, new PilotCommand(0, 1, null, false, true));
        require(Vars.player.boosting, "Directional aim preserves stock Pilot boost");
        weapons.update(unit, new arc.math.geom.Vec2(), false, false);
        require(!Vars.player.boosting, "Returning to the legacy weapon route releases Pilot boost");
        var dagger = UnitTypes.dagger.create(Team.sharded);
        weapons.updatePilot(dagger, new PilotCommand(0, 0, null, false, true));
        require(!Vars.player.boosting, "A unit without stock boost cannot boost");
        System.out.println("UPSTREAM_NATIVE_PILOT aim=stock stick=independent release=ok boost=stock snapshot=ok");
    }

    private static void verifyInspect() {
        var rules = Vars.state.rules;
        rules.fog = rules.staticFog = false;
        var unit = UnitTypes.gamma.create(Team.sharded);
        Vars.player.unit(unit);
        var tile = Vars.world.tile(84, 25);
        tile.setBlock(Blocks.air);
        tile.setOverlay(Blocks.oreCopper);
        unit.set(tile.worldx(), tile.worldy());
        unit.add();
        var inspect = new UpstreamNativeInspectMenu((text, limit) -> null);
        inspect.show(tile.x, tile.y);
        require(UpstreamNativeInspectMenu.discovered(tile) && tile.drop() == Items.copper, "Read stock tile ore");
        inspect.input(0, touch(160, 165), false, 0L);
        require(unit.mineTile == tile && UpstreamLiveNetworkProbe.playerSnapshot(unit, 9, false).mining == tile,
            "Touch starts mining through the stock player snapshot");

        inspect.input(1, -1, false, 0L);
        require(unit.mineTile == null, "A stops mining the selected ore");
        unit.set(tile.worldx() - unit.type.mineRange - 16f, tile.worldy());
        require("Ore is out of mining range".equals(UpstreamNativeInspectMenu.miningUnavailable(tile, unit)),
            "Mine shows the stock range restriction");
        inspect.input(1, -1, false, 0L);
        require(unit.mineTile == null, "A cannot start mining outside range");
        unit.set(tile.worldx(), tile.worldy());
        unit.stack().set(Items.lead, 1);
        require("Unit cannot carry this ore".equals(UpstreamNativeInspectMenu.miningUnavailable(tile, unit)),
            "Mine rejects an incompatible carried stack");

        var wall = Vars.world.tile(86, 25);
        require(UpstreamNativeInspectMenu.visibleBuilding(wall) == wall.build && wall.build != null,
            "Inspect resolves the stock building on its tile");
        var fogControl = Vars.fogControl;
        Vars.fogControl = null;
        rules.fog = rules.staticFog = true;
        require(!UpstreamNativeInspectMenu.discovered(tile) && UpstreamNativeInspectMenu.visibleBuilding(wall) == null,
            "Terrain and building info fail closed before discovery is available");
        require("Tile is undiscovered".equals(UpstreamNativeInspectMenu.miningUnavailable(tile, unit)),
            "Undiscovered tiles do not disclose ore eligibility");
        Vars.fogControl = fogControl;
        rules.fog = rules.staticFog = false;
        inspect.input(0, touch(150, 220), false, 0L);
        require(!inspect.open(), "Touch Back closes Inspect");
        inspect.show(tile.x, tile.y);
        inspect.input(2, -1, false, 0L);
        require(!inspect.open(), "B closes Inspect");
        System.out.println("UPSTREAM_NATIVE_INSPECT ore=stock building=stock mine=ok stop=ok snapshot=ok range=ok carry=ok fog=ok back=ok");
    }

    private static void verifyPickRecipe() {
        var unit = Vars.player.unit();
        var tile = Vars.world.tile(85, 25);
        tile.setBlock(Blocks.sorter, Team.sharded);
        ((SorterBuild)tile.build).sortItem = Items.lead;
        var inspect = new UpstreamNativeInspectMenu((text, limit) -> null);
        inspect.show(tile.x, tile.y);
        require(inspect.input((1 << 7) | 1, -1, true, 0L) == null && inspect.open() && unit.plans().isEmpty(),
            "Pick recipe cannot replace a staged draft");
        var recipe = inspect.input(1, -1, false, 0L);
        require(recipe != null && recipe.block() == Blocks.sorter && recipe.config() == Items.lead && !inspect.open(),
            "D-pad and A pick the visible sorter's stock filter");

        Object lastConfig = Blocks.sorter.lastConfig;
        recipe.select();
        var preview = UpstreamNativeDraftPlanner.plans(UpstreamNativeDraftPlanner.Tool.SINGLE,
            recipe.block(), 0, new Endpoints(85, 23, 85, 23));
        require(preview.size == 1 && preview.first().config == Items.lead && unit.plans().isEmpty(),
            "The draft reads the picked configuration without queuing or changing the source building");
        require(tile.build.config() == Items.lead, "Picking preserves the source configuration");
        Blocks.sorter.lastConfig = lastConfig;

        var queued = new BuildPlan(tile.x, tile.y, 0, Blocks.invertedSorter, Items.copper);
        unit.addBuild(queued);
        inspect.show(tile.x, tile.y);
        recipe = inspect.input(0, touch(160, 192), false, 0L);
        require(recipe != null && recipe.block() == Blocks.invertedSorter && recipe.config() == Items.copper
            && unit.plans().contains(queued, true), "Touch Pick prioritises the queued stock plan");
        unit.plans().clear();

        var fogControl = Vars.fogControl;
        Vars.fogControl = null;
        Vars.state.rules.staticFog = Vars.state.rules.fog = true;
        require(UpstreamNativeInspectMenu.recipeAt(tile) == null, "The picker cannot expose a hidden configuration");
        Vars.fogControl = fogControl;
        Vars.state.rules.staticFog = Vars.state.rules.fog = false;
        System.out.println("UPSTREAM_NATIVE_PICK_RECIPE config=stock pending=stock draft=preserved fog=ok queued=false");
    }

    private static void verifyRotateBuilding() {
        var tile = Vars.world.tile(84, 24);
        tile.setBlock(Blocks.conveyor, Team.sharded, 0);
        var building = tile.build;
        var inspect = new UpstreamNativeInspectMenu((text, limit) -> null);
        inspect.show(tile.x, tile.y);
        inspect.input(1 << 4, -1, true, 0L);
        require(building.rotation == 0, "Opening Actions leaves the placed building unchanged");
        inspect.input(1 << 8, -1, true, 0L);
        inspect.input(1 << 9, -1, true, 0L);
        require(building.rotation == 0, "Shoulder buttons never rotate an existing building");
        inspect.input(1, -1, true, 0L);
        require(building.rotation == 3, "A rotates the placed conveyor left via the stock call");
        inspect.input(0, touch(160, 114), true, 0L);
        require(building.rotation == 0, "Tap rotates right even with an independent staged draft");
        inspect.input(2, -1, true, 0L);
        require(inspect.open(), "Back returns to Inspect details before closing the drawer");
        inspect.input(2, -1, true, 0L);
        require(!inspect.open(), "Back closes the details drawer");

        tile.setBlock(Blocks.conveyor, Team.crux, 1);
        inspect.show(tile.x, tile.y);
        inspect.input(0, touch(280, 227), false, 0L);
        inspect.input(0, touch(160, 114), false, 0L);
        require(tile.build.rotation == 1, "Cannot rotate an enemy conveyor");

        tile.setBlock(Blocks.conveyor, Team.sharded, 0);
        building = tile.build;
        var sent = new RotateBlockCallPacket[1];
        var provider = (Net.NetProvider)Proxy.newProxyInstance(Net.NetProvider.class.getClassLoader(),
            new Class<?>[]{Net.NetProvider.class}, (proxy, method, args) -> {
                if (method.getName().equals("sendClient")) sent[0] = (RotateBlockCallPacket)args[0];
                return null;
            });
        var offline = Vars.net;
        try {
            Vars.net = new Net(provider);
            Vars.net.setClientConnected();
            inspect.input(0, touch(160, 114), false, 0L);
            require(building.rotation == 0 && sent[0] != null && sent[0].build == building && sent[0].direction,
                "Live rotation sends the stock packet and waits for server authority");
            var reply = (RotateBlockCallPacket)UpstreamLiveNetworkProbe.tileMutationPacket(Net.getPacketId(sent[0]) & 0xff);
            require(reply != null, "The ARM11 live client dispatches the stock rotation reply");
            reply.player = Vars.player;
            reply.build = building;
            reply.direction = true;
            reply.handleClient();
            require(building.rotation == 1, "The server reply applies the stock rotation");
        } finally {
            Vars.net = offline;
        }
        System.out.println("UPSTREAM_NATIVE_ROTATE stock=ok touch=ok buttons=ok enemy=blocked authoritative=ok");
    }

    private static void verifyBuildingConfiguration() {
        var tile = Vars.world.tile(86, 23);
        tile.setBlock(Blocks.switchBlock, Team.sharded);
        var toggle = tile.build;
        toggle.configure(false);
        var inspect = new UpstreamNativeInspectMenu((text, limit) -> null);
        inspect.show(tile.x, tile.y);
        inspect.input(1 << 4, -1, true, 0L);
        inspect.input(0, touch(160, 140), true, 0L);
        inspect.input(1, -1, true, 0L);
        require(Boolean.FALSE.equals(toggle.config()), "Opening Configure and selecting On does not toggle the switch");
        inspect.input(2, -1, true, 0L);
        inspect.input(1, -1, true, 0L);
        require(Boolean.FALSE.equals(toggle.config()), "Back from discard confirmation preserves the draft");
        inspect.input(0, touch(160, 136), true, 0L);
        require(Boolean.TRUE.equals(toggle.config()), "Inspect Apply invokes the stock switch callback");
        require(inspect.open(), "Apply returns to Inspect Actions");

        var config = new UpstreamNativeBuildingConfig();
        var sorterTile = Vars.world.tile(85, 23);
        sorterTile.setBlock(Blocks.sorter, Team.sharded);
        var sorter = (SorterBuild)sorterTile.build;
        require(UpstreamNativeBuildingConfig.unavailable(sorter) == null, "Stock item filter has a native form");
        sorter.configure(Items.copper);
        config.show(sorter);
        config.input(0, touch(160, 85), sorter, null);
        require(sorter.sortItem == Items.copper, "Selecting Clear stages it without clearing the filter");
        config.input(2, -1, sorter, null);
        config.input(0, touch(245, 123), sorter, null);
        require(!config.open() && sorter.sortItem == Items.copper, "Confirmed Cancel leaves the item filter unchanged");
        config.show(sorter);
        config.input(0, touch(160, 85), sorter, null);
        config.input(0, touch(160, 164), sorter, null);
        require(sorter.sortItem == null && !config.open(), "Apply calls stock configClear for the sorter");

        tile.setBlock(Blocks.message, Team.sharded);
        var message = tile.build;
        message.configure("Before");
        config.show(message);
        config.input(1, -1, message, (title, original, limit, multiline, accepted) -> {
            require(original.equals("Before") && limit == 400, "Message editor opens with the stock value and limit");
            accepted.accept("New text");
        });
        require("Before".equals(message.config()), "The message editor stages without applying");
        config.input(0, touch(160, 110), null, null);
        require(config.open() && "Before".equals(message.config()), "Apply refuses a building that is no longer visible");
        config.input(0, touch(160, 110), message, null);
        require(!config.open() && "New text".equals(message.config()), "Apply uses the stock message callback");

        tile.setBlock(Blocks.illuminator, Team.sharded);
        var light = tile.build;
        int previousColor = (Integer)light.config();
        config.show(light);
        config.input(1, -1, light, (title, original, limit, multiline, accepted) -> accepted.accept("nothex"));
        config.input(0, touch(160, 110), light, null);
        require(previousColor == (Integer)light.config() && config.open(), "Invalid hex preserves the stock light color");
        config.input(0, touch(160, 85), light, (title, original, limit, multiline, accepted) -> accepted.accept("123456aa"));
        require(previousColor == (Integer)light.config(), "Editing the color does not apply it");
        config.input(0, touch(160, 110), light, null);
        require(Integer.valueOf(0x123456aa).equals(light.config()) && !config.open(),
            "Apply invokes the stock LightBuild RGBA callback");
        System.out.println("UPSTREAM_NATIVE_LIGHT_CONFIG format=rgba stages=ok invalid=blocked");

        tile.setBlock(Blocks.additiveReconstructor, Team.sharded);
        var reconstructor = tile.build;
        var originalCommand = mindustry.ai.UnitCommand.moveCommand;
        reconstructor.configure(originalCommand);
        require(UpstreamNativeBuildingConfig.unavailable(reconstructor) == null,
            "The stock reconstructor exposes its output command");
        config.show(reconstructor);
        int resetIndex = Vars.content.unitCommands().size;
        for (int i = 0; i < resetIndex / 3; i++) config.input(1 << 4, -1, reconstructor, null);
        int resetRow = resetIndex % 3 + 1;
        config.input(0, touch(160, 60 + 26 * resetRow), reconstructor, null);
        require(reconstructor.config() == originalCommand, "Selecting reset leaves the stock command staged");
        config.input(0, touch(160, 60 + 26 * (resetRow + 1)), reconstructor, null);
        require(reconstructor.config() == null, "Apply invokes the stock command clear callback");
        System.out.println("UPSTREAM_NATIVE_OUTPUT_COMMAND_RESET config=stock");

        tile.setBlock(Blocks.airFactory, Team.sharded);
        verifyFactoryCommandReset((mindustry.world.blocks.units.UnitFactory.UnitFactoryBuild)tile.build, config);

        tile.setBlock(Blocks.liquidSource, Team.sharded);
        var liquidSource = tile.build;
        liquidSource.configure(Liquids.water);
        config.show(liquidSource);
        config.input(0, touch(160, 85), liquidSource, null);
        config.input(0, touch(160, 164), liquidSource, null);
        require(liquidSource.config() == null && !config.open(), "A liquid filter clears through the stock callback");

        var factoryTile = Vars.world.tile(90, 23);
        factoryTile.setBlock(Blocks.groundFactory, Team.sharded);
        var factory = factoryTile.build;
        factory.configure(0);
        config.show(factory);
        config.input(0, touch(160, 85), factory, null);
        require(Integer.valueOf(0).equals(factory.config()), "Staging No production keeps the current factory plan");
        config.input(0, touch(160, 164), factory, null);
        require(Integer.valueOf(-1).equals(factory.config()) && !config.open(),
            "The factory applies the stock stop-production plan index");

        tile.setBlock(Blocks.sorter, Team.crux);
        config.show(tile.build);
        require(!config.open(), "Configuration rejects an enemy sorter");
        System.out.println("UPSTREAM_NATIVE_CONFIG switch=stock item=stock liquid=stock factory=stock text=stock cancel=ok stale=blocked");
    }

    private static void verifyTargetDummyConfiguration() {
        var tile = Vars.world.tile(86, 23);
        tile.setBlock(Blocks.targetDummy, Team.sharded);
        var dummy = tile.build;
        var initial = (int[])dummy.config();
        var form = new UpstreamNativeBuildingConfig();
        form.show(dummy);
        require(form.open(), "The original target dummy exposes Configure");
        form.input(1, -1, dummy, null);
        form.input(0, touch(160, 112), dummy, null);
        form.input(0, touch(160, 138), dummy, (title, value, limit, multiline, done) -> done.accept("100000"));
        form.input(0, touch(160, 138), dummy, (title, value, limit, multiline, done) -> done.accept("75"));
        form.input(1 << 4, -1, dummy, null);
        form.input(1, -1, dummy, (title, value, limit, multiline, done) -> done.accept("1.5"));
        form.input(0, touch(160, 112), dummy, (title, value, limit, multiline, done) -> done.accept("31"));
        form.input(0, touch(160, 112), dummy, (title, value, limit, multiline, done) -> done.accept("2.25"));
        require(Arrays.equals(initial, (int[])dummy.config()), "All five dummy fields remain staged");
        form.input(0, touch(160, 138), dummy, null);
        int[] expected = {1, 1, 75, 90, Float.floatToIntBits(2.25f * Vars.tilesize)};
        require(Arrays.equals(expected, (int[])dummy.config()) && !form.open(),
            "Stock configure applies both toggles and original numeric units");

        form.show(dummy);
        form.input(0, touch(160, 138), dummy, (title, value, limit, multiline, done) -> done.accept("-1"));
        form.input(0, touch(160, 164), dummy, null);
        require(form.open() && Arrays.equals(expected, (int[])dummy.config()), "Invalid armor never becomes a draft");
        form.input(1, -1, dummy, null);
        form.input(2, -1, dummy, null);
        form.input(0, touch(240, 124), dummy, null);
        require(!form.open() && Arrays.equals(expected, (int[])dummy.config()), "Cancel leaves the target dummy intact");

        form.show(dummy);
        form.input(1, -1, dummy, null);
        int[] external = expected.clone();
        external[2] = 42;
        dummy.configure(external);
        form.input(0, touch(160, 164), dummy, null);
        require(form.open() && Arrays.equals(external, (int[])dummy.config()), "Apply refuses newer stock settings");
        tile.setBlock(Blocks.air);
        System.out.println("UPSTREAM_NATIVE_DUMMY_CONFIG fields=5 touch=ok controller=ok cancel=ok stale=blocked");
    }

    private static void verifyCanvasEditing() throws Exception {
        var tile = Vars.world.tile(86, 23);
        tile.setBlock(Blocks.canvas, Team.sharded);
        var normal = (CanvasBuild)tile.build;
        var directory = java.nio.file.Files.createTempDirectory("min3dstry-canvas-");
        var root = new Fi(directory.toFile());
        var canvas = new UpstreamNativeCanvasEditor(root,
            UpstreamNativeTextEntry.immediate((text, limit) -> "exported.png"));
        canvas.show(normal);
        require(canvas.open(), "Canvas opens through the original configuration eligibility");
        canvas.input(1 << 8, -1, -1, normal);
        canvas.input(0, touch(9, 55), touch(9, 55), normal);
        canvas.input(0, -1, touch(33, 55), normal);
        canvas.input(0, -1, touch(280, 176), normal);
        canvas.input(0, -1, -1, normal);
        canvas.input(0, touch(250, 60), -1, normal);
        canvas.input(0, touch(240, 174), -1, normal);
        canvas.input(0, touch(9, 68), -1, normal);
        canvas.input(0, touch(285, 174), -1, normal);
        canvas.input(0, touch(9, 55), -1, normal);
        canvas.input(0, touch(188, 174), -1, normal);
        canvas.input((1 << 4) | (1 << 7) | 1, -1, -1, normal);
        require(normal.getPixel(0) == 0 && normal.getPixel(13) == 0, "Draft pixels do not alter live stock Canvas");
        canvas.input(8, -1, -1, normal);
        require(!canvas.open() && normal.getPixel(0) == 1 && normal.getPixel(1) == 1
            && normal.getPixel(2) == 1 && normal.getPixel(3) == 2
            && normal.getPixel(12) == 2 && normal.getPixel(13) == 1 && normal.getPixel(143) == 2,
            "Stock decoding reads the drag, connected fill, palette pickup and button paint");

        tile.setBlock(Blocks.largeCanvas, Team.sharded);
        var large = (CanvasBuild)tile.build;
        canvas.show(large);
        canvas.input(1 << 9, -1, -1, large);
        canvas.input(0, touch(151, 197), -1, large);
        canvas.input(2, -1, -1, large);
        canvas.input(1, -1, -1, large);
        require(canvas.open() && large.getPixel(575) == 0, "Default confirmation keeps the Canvas draft");
        canvas.input(0, touch(280, 225), -1, large);
        require(!canvas.open() && large.getPixel(575) == 15 && large.getPixel(574) == 0,
            "Stock 24-by-24 Canvas retains its sixteenth palette entry");

        canvas.show(large);
        canvas.input((1 << 8) | 1, -1, -1, large);
        large.setPixel(1, 2);
        canvas.input(8, -1, -1, large);
        require(canvas.open() && large.getPixel(0) == 0 && large.getPixel(1) == 2,
            "Apply refuses a Canvas changed by a different actor");
        canvas.input(2, -1, -1, large);
        canvas.input(0, touch(240, 125), -1, large);
        require(!canvas.open() && large.getPixel(1) == 2, "Confirmed discard preserves live pixels");

        var image = new arc.graphics.Pixmap(2, 2);
        int swatch = ((mindustry.world.blocks.logic.CanvasBlock)large.block).palette[15];
        var imported = root.child("incoming.png");
        var exported = root.child("exported.png");
        var jpeg = root.child("opaque.jpeg");
        var invalidJpeg = root.child("broken.jpg");
        try {
            image.fill(swatch);
            imported.writePng(image);
            canvas.show(large);
            canvas.input(1 << 14, -1, -1, large);
            canvas.input(1, -1, -1, large);
            require(large.getPixel(575) == 15 && large.getPixel(275) == 0,
                "Import uses an isolated draft");
            canvas.input(0, touch(120, 225), -1, large);
            canvas.input(1, -1, -1, large);
            var readback = new arc.graphics.Pixmap(exported);
            try {
                require(readback.width == 24 && readback.height == 24 && readback.getRaw(11, 11) == swatch,
                    "Stock PNG decoder reopens the centered draft export");
            } finally {
                readback.dispose();
            }
            canvas.input(8, -1, -1, large);
            require(large.getPixel(275) == 15 && large.getPixel(575) == 0,
                "The original packed Canvas configuration retains the imported palette entries");

            int jpegColor = ((mindustry.world.blocks.logic.CanvasBlock)large.block).palette[5];
            var photo = new java.awt.image.BufferedImage(3, 3, java.awt.image.BufferedImage.TYPE_INT_RGB);
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 3; col++) photo.setRGB(col, row, jpegColor >>> 8);
            }
            require(javax.imageio.ImageIO.write(photo, "JPEG", jpeg.file()), "Write host JPEG fixture");
            invalidJpeg.writeString("invalid jpeg");
            canvas.show(large);
            canvas.input(1 << 14, -1, -1, large);
            canvas.input(1, -1, -1, large);
            require(canvas.open() && large.getPixel(275) == 15, "Invalid JPG leaves the import picker and source intact");
            canvas.input(0, touch(160, 138), -1, large);
            canvas.input(8, -1, -1, large);
            require(!canvas.open() && large.getPixel(275) == 5, "JPEG import maps decoded pixels to the stock palette");
        } finally {
            image.dispose();
            canvas.close();
            imported.delete();
            exported.delete();
            jpeg.delete();
            invalidJpeg.delete();
            java.nio.file.Files.deleteIfExists(directory);
        }
        tile.setBlock(Blocks.air);
        System.out.println("UPSTREAM_NATIVE_CANVAS sizes=12,24 stock_encoding=ok drag=ok fill=ok pick=ok cancel=ok stale=blocked png=stock jpeg=host");
    }

    private static void verifyFactoryCommandReset(mindustry.world.blocks.units.UnitFactory.UnitFactoryBuild factory,
                                                   UpstreamNativeBuildingConfig config) {
        var block = (mindustry.world.blocks.units.UnitFactory)factory.block;
        int plan = block.plans.indexOf(entry -> entry.unit.allowChangeCommands && entry.unit.commands.size > 1);
        require(plan >= 0, "The stock fixture has a configurable factory output");
        factory.configure(plan);
        var commands = factory.unit().commands;
        factory.configure(commands.first());
        stageFactoryReset(factory, config);
        factory.configure(commands.get(1));
        config.input(1, -1, factory, null);
        require(config.open() && factory.command == commands.get(1), "Apply refuses a changed factory command");
        config.close();

        stageFactoryReset(factory, config);
        config.input(1, -1, factory, null);
        require(!config.open() && factory.command == null && factory.currentPlan == plan,
            "Stock command reset preserves the factory production plan");

        stageFactoryReset(factory, config);
        config.input(1, -1, factory, null);
        require(config.open() && factory.command == null, "Reset with no command does not dirty the form");
        config.close();
        System.out.println("UPSTREAM_NATIVE_FACTORY_COMMAND_RESET plan=preserved stale=blocked empty=unchanged");
    }

    private static void stageFactoryReset(mindustry.world.blocks.units.UnitFactory.UnitFactoryBuild factory,
                                          UpstreamNativeBuildingConfig config) {
        config.show(factory);
        int choices = ((mindustry.world.blocks.units.UnitFactory)factory.block).plans.size
            + factory.unit().commands.size + 2;
        for (int page = 0; page < choices / 3; page++) config.input(1 << 4, -1, factory, null);
        for (int action = 0; action < 3; action++) config.input(1 << 6, -1, factory, null);
        config.input(1, -1, factory, null);
        config.input(1 << 7, -1, factory, null);
    }



    private static void verifyStockAcceleratorResources() {
        var tile = Vars.world.tile(111, 111);
        var originalSector = Vars.state.rules.sector;
        tile.setBlock(Blocks.interplanetaryAccelerator, Team.sharded);
        try {
            var block = (mindustry.world.blocks.campaign.Accelerator)Blocks.interplanetaryAccelerator;
            var accelerator = (mindustry.world.blocks.campaign.Accelerator.AcceleratorBuild)tile.build;
            Vars.state.rules.sector = mindustry.content.Planets.serpulo.getStartSector();
            accelerator.efficiency = 1f;
            accelerator.progress = 1f;
            for (var stack : block.launchBlock.requirements) accelerator.items.add(stack.item, stack.amount);
            accelerator.items.add(Items.coal, 7);
            require(accelerator.consumeLaunchResources() == null && accelerator.items.get(Items.coal) == 7
                && accelerator.progress == 1f, "An uncharged stock accelerator does not consume cargo");
            for (int i = 0; i < 20; i++) {
                var battery = Blocks.batteryLarge.newBuilding().create(Blocks.batteryLarge, Team.sharded);
                battery.power.status = 1f;
                accelerator.power.graph.add(battery);
            }
            require(accelerator.power.graph.getBatteryStored() == block.powerBufferRequirement,
                "The fixture uses the full stock battery requirement");
            verifyAcceleratorSelection(block, accelerator);
            var cargo = accelerator.consumeLaunchResources();
            require(cargo != null && cargo.get(Items.coal) == 7 && cargo.total == 7
                && accelerator.items.total() == 0 && accelerator.progress == 0f
                && accelerator.power.graph.getBatteryStored() == 0f,
                "Stock launch transfers the surplus cargo, consumes the whole buffer and resets progress");
            require(accelerator.consumeLaunchResources() == null, "The same accelerator cannot launch again");
            System.out.println("UPSTREAM_ACCELERATOR_RESOURCES stock=true gate=charged cargo=7 buffer=1000000");
        } finally {
            Vars.state.rules.sector = originalSector;
            tile.setBlock(Blocks.air);
        }
    }
    private static void verifyAcceleratorSelection(mindustry.world.blocks.campaign.Accelerator block,
                                                   mindustry.world.blocks.campaign.Accelerator.AcceleratorBuild accelerator) {
        var originalCandidates = block.launchCandidates;
        var origin = Vars.state.rules.sector;
        var destination = Planets.erekir.getStartSector();
        var oldNetwork = Vars.net;
        try {
            block.launchCandidates = arc.struct.Seq.with(Planets.erekir);
            var menu = new UpstreamNativeAcceleratorMenu();
            menu.show(accelerator);
            require(menu.open(), "The stock charged accelerator opens the destination picker");
            menu.input(1, -1, accelerator);
            menu.input(2, -1, accelerator);
            require(menu.open() && menu.takeRequest() == null && accelerator.items.get(Items.coal) == 7,
                "B dismisses launch confirmation without consuming cargo");

            menu.input(1, -1, accelerator);
            Vars.state.rules.sector = destination;
            menu.input(0, touch(240, 125), accelerator);
            require(menu.open() && menu.takeRequest() == null, "A campaign transition invalidates the staged launch");
            Vars.state.rules.sector = origin;
            menu.input(1, -1, accelerator);
            menu.input(0, touch(240, 125), accelerator);
            var request = menu.takeRequest();
            require(!menu.open() && request != null && request.destination() == destination
                && request.available(accelerator) && menu.takeRequest() == null,
                "Touch confirms the sole stock launch candidate's start sector once");

            var provider = (Net.NetProvider)Proxy.newProxyInstance(Net.NetProvider.class.getClassLoader(),
                new Class<?>[]{Net.NetProvider.class}, (proxy, method, args) -> null);
            Vars.net = new Net(provider);
            Vars.net.setClientConnected();
            require(!request.available(accelerator), "Joined clients cannot confirm a saved accelerator request");
            menu.show(accelerator);
            require(!menu.open(), "Joined clients cannot open the accelerator picker");
        } finally {
            Vars.net = oldNetwork;
            Vars.state.rules.sector = origin;
            block.launchCandidates = originalCandidates;
        }
        System.out.println("UPSTREAM_ACCELERATOR_DESTINATION stock=true cancel=ok stale=blocked client=blocked");
    }
    private static void verifyLaunchPadDestination() {
        var tile = Vars.world.tile(100, 30);
        tile.setBlock(Blocks.launchPad, Team.sharded);
        var pad = tile.build;
        var campaign = Vars.state.rules.sector;
        var planet = Planets.serpulo;
        var source = planet.sectors.get(0);
        var previous = planet.sectors.get(1);
        var destination = planet.sectors.get(2);
        var otherPlanet = Planets.erekir.sectors.first();
        var files = Core.files;
        var assets = Core.assets;
        var settings = Core.settings;
        Core.files = new MockFiles();
        Core.assets = new AssetManager();
        Core.settings = new Settings();
        Core.settings.setJson(JsonIO.json);
        var saves = new Saves();
        var eligible = new Sector[]{source, previous, destination, otherPlanet};
        var oldSaves = new Saves.SaveSlot[eligible.length];
        var oldInfo = new SectorInfo[eligible.length];
        String settingsKey = planet.name + "-s-" + source.id + "-info";
        for (int i = 0; i < eligible.length; i++) {
            var sector = eligible[i];
            oldSaves[i] = sector.save;
            oldInfo[i] = sector.info;
            sector.save = saves.new SaveSlot(new Fi("sector-" + sector.planet.name + "-" + sector.id + ".msav"));
            sector.info = new SectorInfo();
            sector.info.hasCore = true;
        }
        try {
            Vars.state.rules.sector = null;
            require(UpstreamNativeBuildingConfig.unavailable(pad) != null, "Launch destination needs a campaign");
            Vars.state.rules.sector = source;
            var offline = Vars.net;
            var provider = (Net.NetProvider)Proxy.newProxyInstance(Net.NetProvider.class.getClassLoader(),
                new Class<?>[]{Net.NetProvider.class}, (proxy, method, args) -> null);
            try {
                Vars.net = new Net(provider);
                Vars.net.setClientConnected();
                require(UpstreamNativeBuildingConfig.unavailable(pad) != null, "Joined clients cannot change campaign exports");
            } finally {
                Vars.net = offline;
            }
            source.info.destination = previous;
            source.info.export.get(Items.copper, ExportStat::new).mean = 4f;
            require(previous.info.getImportRate(planet, Items.copper) == 4f, "Stock destination receives the old export rate");

            var inspect = new UpstreamNativeInspectMenu((text, limit) -> null);
            inspect.show(tile.x, tile.y);
            inspect.input(1 << 4, -1, true, 0L);
            inspect.input(0, touch(160, 140), true, 0L);
            inspect.input(1 << 4, -1, true, 0L); // Cross-planet bases cannot add a second page.
            inspect.input(0, touch(160, 138), true, 0L); // Stage the third same-planet base.
            require(source.info.destination == previous, "Selecting an export destination does not apply it");
            inspect.input(2, -1, true, 0L);
            inspect.input(0, touch(245, 123), true, 0L);
            require(source.info.destination == previous, "Discard preserves the campaign destination");

            inspect.input(0, touch(160, 140), true, 0L);
            inspect.input(0, touch(160, 138), true, 0L);
            destination.info.hasCore = false;
            inspect.input(0, touch(160, 164), true, 0L);
            require(source.info.destination == previous, "Apply rejects a destination that lost its base");
            destination.info.hasCore = true;
            inspect.input(0, touch(160, 164), true, 0L);
            require(Vars.state.rules.sector == source && source.info.destination == destination
                && previous.info.getImportRate(planet, Items.copper) == 0f,
                "Apply changes the stock destination and refreshes the previous base's import rate");
            require(Core.settings.getJson(settingsKey, SectorInfo.class, SectorInfo::new).destination == destination,
                "The destination round-trips through stock sector settings");
            tile.setBlock(Blocks.advancedLaunchPad, Team.sharded);
            require(UpstreamNativeBuildingConfig.unavailable(tile.build) == null,
                "The advanced Launch Pad exposes the same campaign action");
        } finally {
            Vars.state.rules.sector = campaign;
            Core.files = files;
            Core.assets = assets;
            Core.settings = settings;
            for (int i = 0; i < eligible.length; i++) {
                eligible[i].save = oldSaves[i];
                eligible[i].info = oldInfo[i];
            }
            tile.setBlock(Blocks.air);
        }
        System.out.println("UPSTREAM_NATIVE_LAUNCH_DESTINATION_REFERENCE stock=ok stale=blocked cancel=ok persisted=ok");
    }

    private static void verifyLinkTarget() {
        var a = Vars.world.tile(30, 30);
        var b = Vars.world.tile(33, 30);
        var c = Vars.world.tile(33, 31);
        a.setBlock(Blocks.itemBridge, Team.sharded);
        b.setBlock(Blocks.itemBridge, Team.sharded);
        c.setBlock(Blocks.itemBridge, Team.sharded);
        var bridge = (ItemBridgeBuild)a.build;
        var other = (ItemBridgeBuild)b.build;
        var inspect = new UpstreamNativeInspectMenu((text, limit) -> null);
        inspect.show(a.x, a.y);
        inspect.input(1 << 4, -1, false, 0L);
        inspect.input(0, touch(160, 164), false, 0L);
        require(inspect.takeLinkSource() == bridge, "Touch Link takes the inspected building as source");

        var link = new UpstreamNativeLinkTarget();
        link.begin(bridge);
        require(link.unavailable(other) == null && bridge.link == -1, "Selecting a target does not link it");
        require(!link.confirm(c.build) && bridge.link == -1 && link.active(), "Off-axis bridges are rejected");
        link.close();
        require(!link.active() && bridge.link == -1, "Cancel leaves the bridge unchanged");
        link.begin(bridge);
        require(link.confirm(other) && bridge.link == other.pos(), "Confirm uses the stock bridge callback");
        link.begin(other);
        require("Reverse link".equals(link.action(bridge)) && link.confirm(bridge)
            && other.link == bridge.pos() && bridge.link == -1, "Reverse a confirmed stock bridge link");
        link.begin(other);
        require("Unlink".equals(link.action(bridge)) && link.confirm(bridge) && other.link == -1, "Unlink explicitly");

        a.setBlock(Blocks.powerNode, Team.sharded);
        b.setBlock(Blocks.powerNode, Team.sharded);
        a.build.configure(new Point2[0]);
        b.build.configure(new Point2[0]);
        link.begin(a.build);
        require(link.confirm(b.build) && a.build.power.links.contains(b.pos()) && b.build.power.links.contains(a.pos()),
            "The stock power callback updates both ends");
        link.begin(a.build);
        require(link.confirm(b.build) && !a.build.power.links.contains(b.pos()), "Confirm unlinks stock power");

        a.setBlock(Blocks.microProcessor, Team.sharded);
        b.setBlock(Blocks.switchBlock, Team.sharded);
        var processor = (LogicBuild)a.build;
        link.begin(processor);
        require(link.confirm(b.build) && processor.links.size == 1, "Confirm adds the stock processor link");
        link.begin(processor);
        require(link.confirm(b.build) && processor.links.isEmpty(), "Confirm removes the stock processor link");
        b.setBlock(Blocks.switchBlock, Team.crux);
        link.begin(processor);
        require(!link.confirm(b.build), "Enemy target fails the processor's stock validation");
        a.setBlock(Blocks.air);
        require(!link.confirm(b.build), "A removed source cannot submit a link");

        a.setBlock(Blocks.massDriver, Team.sharded);
        var distant = Vars.world.tile(35, 30);
        distant.setBlock(Blocks.massDriver, Team.sharded);
        link.begin(a.build);
        require(link.confirm(distant.build) && ((MassDriverBuild)a.build).link == distant.pos(),
            "Confirm points a stock mass driver at its target");
        a.setBlock(Blocks.payloadMassDriver, Team.sharded);
        distant.setBlock(Blocks.payloadMassDriver, Team.sharded);
        link.begin(a.build);
        require(link.confirm(distant.build) && ((PayloadDriverBuild)a.build).link == distant.pos(),
            "Confirm points a stock payload driver at its target");
        System.out.println("UPSTREAM_NATIVE_LINK bridge=stock power=stock logic=stock drivers=stock cancel=ok invalid=blocked");
    }

    private static void verifyInventory() {
        var unit = Vars.player.unit();
        var tile = Vars.world.tile(95, 30);
        tile.setBlock(Blocks.container, Team.sharded);
        var container = tile.build;
        unit.set(container);
        Vars.player.set(container);
        unit.clearItem();
        container.items.set(Items.copper, 6);
        Vars.state.rules.onlyDepositCore = false;

        var inventory = new UpstreamNativeInventory();
        inventory.show(container);
        inventory.input(0, touch(160, 85), container, 1L);
        require(unit.stack().amount == 0 && container.items.get(Items.copper) == 6,
            "Choosing an inventory item only opens the quantity picker");
        inventory.input(0, touch(160, 85), container, 1L);
        inventory.input(0, touch(160, 85), container, 1L);
        inventory.input(0, touch(160, 164), container, 1L);
        require(unit.item() == Items.copper && unit.stack().amount == 4 && container.items.get(Items.copper) == 2,
            "Confirm takes the requested four items through the stock call");
        inventory.input((1 << 7) | 1, -1, container, 2L);
        require(unit.stack().amount == 0 && container.items.get(Items.copper) == 6,
            "D-pad and A deposit the carried stack with stock acceptance");
        unit.addItem(Items.copper, 3);
        inventory.input(0, touch(160, 115), container, 3L);
        require(unit.stack().amount == 3, "Deposit observes the stock cooldown");

        inventory.input(0, touch(160, 140), container, 4L);
        inventory.input(1, -1, container, 4L);
        require(unit.stack().amount == 3, "Default discard confirmation keeps the stack");
        inventory.input(0, touch(160, 140), container, 4L);
        unit.addItem(Items.copper, 1);
        inventory.input(0, touch(235, 126), container, 4L);
        require(unit.stack().amount == 4, "Discard confirmation cannot consume a changed stack");
        inventory.input(0, touch(160, 140), container, 4L);
        inventory.input(0, touch(235, 126), container, 4L);
        require(unit.stack().amount == 0 && container.items.get(Items.copper) == 6,
            "Confirm uses stock discard and leaves the container unchanged");

        inventory.close();
        inventory.show(container);
        inventory.input(0, touch(160, 85), container, 5L);
        inventory.input(1, -1, null, 5L);
        require(unit.stack().amount == 0 && container.items.get(Items.copper) == 6,
            "A vanished target cannot send a withdrawal");
        System.out.println("UPSTREAM_NATIVE_INVENTORY amount=stock deposit=stock cooldown=ok discard=confirmed stale=blocked");
    }

    private static void verifyPayloads() {
        var tile = Vars.world.tile(100, 40);
        tile.setBlock(Blocks.copperWall, Team.sharded);
        var carrier = UnitTypes.mega.create(Team.sharded);
        carrier.set(tile.worldx(), tile.worldy());
        carrier.add();
        Vars.player.unit(carrier);
        var payloads = (Payloadc)carrier;
        var menu = new UpstreamNativePayloadMenu();
        menu.show();
        menu.input(0, touch(160, 85), tile, tile.build);
        require(payloads.hasPayload() && payloads.payloads().peek().content() == Blocks.copperWall
            && tile.block() == Blocks.air, "Pickup uses the stock building as the carried payload");

        menu.input(0, touch(160, 164), tile, null);
        var pick = menu.takeDropTarget();
        require(pick != null && payloads.hasPayload(), "Choose drop location leaves cargo loaded until confirmation");
        require(!pick.confirm(Vars.world.tile(100, 48)) && payloads.hasPayload(), "Blocked drop does not move the carrier or cargo");
        require(carrier.x == tile.worldx() && carrier.y == tile.worldy(), "Drop validation restores the carrier position");
        require(pick.confirm(tile) && !payloads.hasPayload() && tile.block() == Blocks.copperWall,
            "Confirm lets stock drop place the exact carried building");
        require(!pick.confirm(tile), "The completed target cannot drop changed or missing cargo");

        var unitTile = Vars.world.tile(103, 40);
        var target = UnitTypes.dagger.create(Team.sharded);
        target.set(unitTile.worldx(), unitTile.worldy());
        target.add();
        Vars.state.teams.updateTeamStats();
        require(UpstreamNativePayloadMenu.targetUnit(carrier, unitTile) == target,
            "The shared tile cursor resolves a stock grounded unit");
        menu.input(0, touch(160, 110), unitTile, null);
        require(payloads.hasPayload() && payloads.payloads().peek() instanceof UnitPayload p && p.unit == target
            && !target.isAdded(), "Unit pickup uses the original unit entity");

        var entryTile = Vars.world.tile(106, 40);
        entryTile.setBlock(Blocks.payloadConveyor, Team.sharded);
        var rider = UnitTypes.dagger.create(Team.sharded);
        rider.set(entryTile.build);
        rider.add();
        Vars.player.unit(rider);
        Vars.state.rules.possessionAllowed = true;
        require(UpstreamNativePayloadMenu.entryUnavailable(rider, entryTile.build) == null,
            "Stock payload conveyor accepts the unit standing on it");
        menu.input(0, touch(160, 192), entryTile, entryTile.build);
        require(entryTile.build.getPayload() instanceof UnitPayload p && p.unit == rider && !rider.isAdded(),
            "Enter uses the stock building-control path");

        for (var packet : new mindustry.net.Packet[]{new PickedBuildPayloadCallPacket(), new PickedUnitPayloadCallPacket(),
            new PayloadDroppedCallPacket(), new UnitEnteredPayloadCallPacket()}) {
            require(UpstreamLiveNetworkProbe.entityLifecyclePacket(Net.getPacketId(packet) & 0xff).getClass() == packet.getClass(),
                "Live dispatch handles stock " + packet.getClass().getSimpleName());
        }
        System.out.println("UPSTREAM_NATIVE_PAYLOAD building=stock unit=stock drop=stock entry=stock dispatch=ok");
    }

    private static void verifyPossessionAndRespawn() {
        var player = Vars.player;
        var firstTile = Vars.world.tile(95, 58);
        var driver = UnitTypes.gamma.create(Team.sharded);
        driver.spawnedByCore(true);
        driver.set(firstTile.worldx(), firstTile.worldy());
        driver.add();
        player.unit(driver);

        var enemyTile = Vars.world.tile(99, 63);
        var enemy = UnitTypes.dagger.create(Team.crux);
        enemy.set(enemyTile.worldx(), enemyTile.worldy());
        enemy.add();
        var menu = new UpstreamNativePossessionMenu();
        menu.show();
        menu.input(1, -1, enemyTile, null, (text, limit) -> null);
        require(player.unit() == driver, "Possession cannot target an enemy");

        var targetTile = Vars.world.tile(103, 62);
        var target = UnitTypes.dagger.create(Team.sharded);
        target.set(targetTile.worldx(), targetTile.worldy());
        target.add();
        Vars.state.rules.possessionAllowed = false;
        menu.input(1, -1, targetTile, null, (text, limit) -> null);
        require(player.unit() == driver, "Disabled possession keeps the current unit");
        Vars.state.rules.possessionAllowed = true;

        menu.input(0, touch(160, 86), targetTile, null, (text, limit) -> null);
        require(player.unit() == target && target.isPlayer(), "Touch controls the selected allied unit through the stock call");
        menu.input((1 << 7) | 1, -1, targetTile, null, (text, limit) -> null);
        require(player.unit() == null && target.isAdded() && target.isAI(),
            "Leave releases the controlled unit without requesting an immediate respawn");

        var core = player.bestCore();
        var session = new UpstreamNativeSessionMenu(new UpstreamNativeTextEntry()::request);
        session.show(true, false, false, false);
        session.input(0, touch(140, 140));
        session.input(1, -1);
        require(session.open() && session.takeAction() == null && player.unit() == null,
            "Default respawn verification keeps the current state");
        session.input(0, touch(140, 140));
        session.input(0, touch(240, 121));
        require(session.takeAction() == UpstreamNativeSessionMenu.Action.RESPAWN,
            "Only confirmation requests the stock respawn");
        UpstreamPlayerControl.respawn();
        require(!player.dead() && player.unit().spawnedByCore && player.unit().within(core, 1f),
            "Stock respawn creates the player unit at the allied core");
        var packet = new PlayerSpawnCallPacket();
        require(UpstreamLiveNetworkProbe.entityLifecyclePacket(Net.getPacketId(packet) & 0xff) instanceof PlayerSpawnCallPacket,
            "The live runtime processes the stock spawn packet");

        var turretTile = Vars.world.tile(108, 62);
        turretTile.setBlock(Blocks.duo, Team.sharded);
        var turret = (ControlBlock)turretTile.build;
        menu.show();
        menu.input(1, -1, turretTile, turretTile.build, (text, limit) -> null);
        require(player.unit() == turret.unit(), "A controls the selected stock turret");
        menu.input(0, touch(160, 113), turretTile, turretTile.build, (text, limit) -> null);
        require(player.unit() == null && turret.canControl(), "Touch leaves the turret through the stock control call");
        System.out.println("UPSTREAM_NATIVE_POSSESSION unit=stock turret=stock leave=separate respawn=confirmed");
    }

    private static void verifyPings() {
        Vars.state.set(mindustry.core.GameState.State.playing);
        var player = Vars.player;
        player.name = "New 3DS";
        var tile = Vars.world.tile(86, 25);
        var map = new UpstreamLinkedMap((text, limit) -> null);
        var camera = new LinkedWorldCamera(Vars.tilesize);
        camera.restoreZoom(0.5f);
        map.open(tile.worldx(), tile.worldy());
        map.input(new SelectGesture.Sample(0, 1 << 10, 0, false, false), -1, 0f, camera);
        require(map.open() && player.pingX == tile.worldx() && player.pingY == tile.worldy() && player.pingText == null,
            "Map X sends the stock tile coordinates and keeps the map open");
        map.input(new SelectGesture.Sample(0, 0, 0, false, false), touch(195, 224), 0f, camera);
        require(map.optionsOpen(), "Touch opens map options");
        map.input(new SelectGesture.Sample(0, 1 << 7 | 1, 0, false, false), -1, 0f, camera);
        require(map.open() && camera.zoom() == 0.5f, "Map options zoom independently of World");
        map.input(new SelectGesture.Sample(0, 2, 0, false, false), -1, 0f, camera);
        require(!map.optionsOpen() && map.open(), "Back closes the options first");
        require(UpstreamNativePing.send(tile, "Move here") && "Move here".equals(player.pingText),
            "Text pings use the pinned formatting and action");
        UpstreamWorldPings.advance(60f);
        require(player.pingTime > 0f && player.pingTime < 1f, "Bottom-only overlay advances the stock lifetime");
        var menu = new UpstreamNativePossessionMenu();
        menu.show();
        menu.input(0, touch(160, 163), tile, tile.build, (text, limit) -> null);
        require(player.pingX == tile.worldx() && player.pingText == null, "Inspect touch pings the selected World tile");

        var sent = new PingLocationCallPacket[1];
        var provider = (Net.NetProvider)Proxy.newProxyInstance(Net.NetProvider.class.getClassLoader(),
            new Class<?>[]{Net.NetProvider.class}, (proxy, method, args) -> {
                if (method.getName().equals("sendClient")) sent[0] = (PingLocationCallPacket)args[0];
                return null;
            });
        var offline = Vars.net;
        try {
            Vars.net = new Net(provider);
            Vars.net.setClientConnected();
            map.input(new SelectGesture.Sample(0, 0, 0, false, false), touch(120, 224), 0f, camera);
            require(sent[0] != null && sent[0].x == tile.worldx() && sent[0].y == tile.worldy(),
                "Map Ping sends the actual stock packet while connected");
        } finally {
            Vars.net = offline;
        }
        System.out.println("UPSTREAM_NATIVE_PING map=stock inspect=stock text=stock lifetime=stock packet=stock");
    }

    private static void verifyInspectDetails() {
        var tile = Vars.world.tile(111, 61);
        var unit = UnitTypes.dagger.create(Team.sharded);
        unit.set(tile.worldx(), tile.worldy());
        unit.add();
        unit.health = 60f;
        unit.shield = 12f;
        unit.addItem(Items.copper, 3);
        unit.apply(StatusEffects.burning, 120f);
        var menu = new UpstreamNativeDetailsMenu();
        menu.show(tile);
        require(UpstreamNativeDetailsMenu.unitAt(tile) == unit, "Inspect selects the visible unit under the tile cursor");
        menu.input(1, -1);
        var rows = menu.detailRows();
        require(rows.stream().anyMatch(row -> row.contains("Health  60 /"))
            && rows.stream().anyMatch(row -> row.contains("Shield  12"))
            && rows.stream().anyMatch(row -> row.contains(StatusEffects.burning.localizedName))
            && rows.contains(Items.copper.localizedName + "  3 carried"),
            "Unit details include the stock health, shield, status and carried stack");
        require(rows.containsAll(UpstreamCoreDatabaseStats.describe(UnitTypes.dagger)),
            "Unit details reuse the core database descriptions and stock stats");
        unit.remove();
        require(menu.detailRows().equals(java.util.List.of("Selected object is no longer visible")), "A removed unit's details are cleared");

        var allied = Vars.world.tile(112, 64);
        allied.setBlock(Blocks.container, Team.sharded);
        allied.build.items.set(Items.lead, 19);
        menu.show(allied);
        menu.input(0, touch(140, 86));
        rows = menu.detailRows();
        require(rows.contains(Items.lead.localizedName + "  19")
            && rows.containsAll(UpstreamCoreDatabaseStats.describe(Blocks.container)),
            "Allied building details read actual inventory and the stock content stats");

        var enemy = Vars.world.tile(115, 64);
        enemy.setBlock(Blocks.container, Team.crux);
        enemy.build.items.set(Items.lead, 29);
        menu.show(enemy);
        menu.input(0, touch(140, 86));
        require(!menu.detailRows().contains(Items.lead.localizedName + "  29"), "Enemy building inventory stays private");
        var fogControl = Vars.fogControl;
        Vars.fogControl = null;
        Vars.state.rules.fog = Vars.state.rules.staticFog = true;
        require(menu.detailRows().equals(java.util.List.of("Selected object is no longer visible")),
            "A building in fog cannot retain live details");
        Vars.fogControl = fogControl;
        Vars.state.rules.fog = Vars.state.rules.staticFog = false;

        menu.show(tile);
        menu.input(0, touch(140, 60));
        require(menu.detailRows().containsAll(UpstreamCoreDatabaseStats.describe(tile.floor())),
            "Terrain details use the stock floor content");
        menu.input(2, -1);
        require(menu.open(), "Back returns to the object selector before leaving Details");
        menu.input(2, -1);
        require(!menu.open(), "Back closes the object selector");
        System.out.println("UPSTREAM_NATIVE_DETAILS unit=stock effects=stock building=stock inventory=private terrain=stock fog=ok");
    }

    private static void verifyWorldProcessorName() throws Exception {
        var rules = Vars.state.rules;
        boolean originallyAllowed = rules.allowEditWorldProcessors;
        var tile = Vars.world.tile(122, 66);
        tile.setBlock(Blocks.worldProcessor, Team.sharded);
        var processor = (LogicBuild)tile.build;
        var keyboard = new UpstreamNativeTextEntry();
        var file = java.nio.file.Files.createTempFile("min3dstry-world-processor-", ".mlog");
        var clipboard = new Fi(file.toFile());
        var editor = new UpstreamNativeLogicEditor(clipboard, keyboard::request);
        try {
            rules.allowEditWorldProcessors = false;
            editor.show(processor);
            require(!editor.open(), "Stock rules block a privileged editor by default");
            rules.allowEditWorldProcessors = true;
            processor.configure("Gate");
            String originalCode = processor.code;
            clipboard.writeString("set tested 1", false, "UTF-8");
            editor.show(processor);
            editor.input(0, touch(160, 138), processor);
            editor.input(1 << 4, -1, processor);
            editor.input(0, touch(160, 86), processor);
            require(keyboard.open() && keyboard.labels().get(1).equals("Gate|"),
                "Touch opens the shared keyboard with the current stock name");
            keyboard.input(2, -1);
            require("Gate".equals(processor.tag), "Cancel preserves the processor name");

            editor.input(1, -1, processor);
            keyboard.input(0, touch(10, 108));
            keyboard.input(0, touch(260, 222));
            require(editor.open() && "Gateq".equals(processor.tag) && originalCode.equals(processor.code),
                "Button-only entry and stock Configure rename the processor without applying logic edits");

            var bytes = new java.io.ByteArrayOutputStream();
            processor.write(arc.util.io.Writes.get(new java.io.DataOutputStream(bytes)));
            processor.tag = null;
            processor.read(arc.util.io.Reads.get(new java.io.DataInputStream(
                new java.io.ByteArrayInputStream(bytes.toByteArray()))), processor.version());
            require("Gateq".equals(processor.tag), "Stock LogicBuild save serialization preserves the name");

            editor.input(1, -1, processor);
            rules.allowEditWorldProcessors = false;
            keyboard.input(0, touch(10, 108));
            keyboard.input(0, touch(260, 222));
            require("Gateq".equals(processor.tag), "Revoking stock privileges while typing blocks the rename");

            rules.allowEditWorldProcessors = true;
            editor.input(1, -1, processor);
            tile.setBlock(Blocks.air);
            keyboard.input(0, touch(10, 108));
            keyboard.input(0, touch(260, 222));
            require("Gateq".equals(processor.tag), "Replacing the target while typing blocks the rename");
            System.out.println("UPSTREAM_NATIVE_WORLD_PROCESSOR_NAME touch=ok buttons=ok cancel=ok stale=blocked permissions=stock save=stock");
        } finally {
            keyboard.dismiss();
            editor.close();
            rules.allowEditWorldProcessors = originallyAllowed;
            tile.setBlock(Blocks.air);
            java.nio.file.Files.deleteIfExists(file);
        }
    }

    private static void verifyNativeLogic() throws Exception {
        Core.files = new arc.mock.MockFiles();
        Vars.logicVars = new mindustry.logic.GlobalVars();
        Vars.logicVars.init();
        var tile = Vars.world.tile(119, 66);
        tile.setBlock(Blocks.microProcessor, Team.sharded);
        var processor = (LogicBuild)tile.build;
        var builder = UnitTypes.gamma.create(Team.sharded);
        builder.set(tile.worldx(), tile.worldy());
        builder.add();
        Vars.player.unit(builder);
        var switchTile = Vars.world.tile(120, 66);
        switchTile.setBlock(Blocks.switchBlock, Team.sharded);
        require(UpstreamProcessorConfiguration.toggleLink(processor, switchTile.build), "Fixture has a real linked switch");
        String original = "set x 0\njump 0 always 0 0\nprint \"Hello there\"";
        processor.configure(UpstreamProcessorConfiguration.encode(processor, original));
        require(processor.code.equals(original), "Fixture loaded its stock source");
        var temp = java.nio.file.Files.createTempDirectory("min3dstry-logic-");
        var clip = new Fi(temp.resolve("logic-clipboard.mlog").toFile());
        var editor = new UpstreamNativeLogicEditor(clip, (text, limit) -> "0".equals(text) ? "7" : null);
        try {
            editor.show(processor);
            require(editor.open() && Vars.state.isPaused(), "Offline editing owns the stock pause");
            editor.input(0, touch(160, 86), processor);
            editor.input(0, touch(160, 86), processor);
            editor.input(1, -1, processor);
            editor.input(0, touch(160, 86), processor);
            editor.input(1, -1, processor);
            require(processor.code.equals(original), "Operand edits stay in the draft");

            editor.input(2, -1, processor);
            editor.input(2, -1, processor);
            editor.input(2, -1, processor);
            editor.input(0, touch(160, 112), processor);
            editor.input(0, touch(160, 86), processor);
            editor.input(0, touch(160, 138), processor);
            editor.input(0, touch(160, 112), processor);
            editor.input(0, touch(160, 138), processor);
            editor.input(0, touch(160, 138), processor);
            editor.input(0, touch(160, 138), processor);
            editor.input(0, touch(160, 190), processor);
            editor.input(2, -1, processor);

            clip.writeString("unknown-op", false, "UTF-8");
            editor.input(0, touch(160, 138), processor);
            editor.input(0, touch(160, 164), processor);
            editor.input(1, -1, processor);
            require("unknown-op".equals(clip.readString("UTF-8")), "Default export confirmation keeps the prior file");
            editor.input(0, touch(160, 164), processor);
            editor.input(0, touch(240, 126), processor);
            var draft = UpstreamLogicStatements.checked(clip.readString("UTF-8"), false, true);
            require(draft.size() == 3 && draft.tokens(0).get(2).equals("7")
                && draft.get(1) instanceof JumpStatement jump && jump.destIndex == 2
                && draft.tokens(2).get(1).equals("\"Hello there\""),
                "Malformed import preserves operand edits, reordered jump destination and quoted text");
            require(processor.code.equals(original), "Export never applies the pending source");

            editor.input(0, touch(160, 60), processor);
            require(!editor.open() && !Vars.state.isPaused() && processor.code.equals(clip.readString("UTF-8"))
                && processor.links.size == 1, "Apply commits the stock config while preserving links");

            editor.show(processor);
            clip.writeString("noop\nprint \"a b\"", false, "UTF-8");
            editor.input(0, touch(160, 138), processor);
            editor.input(2, -1, processor);
            editor.input(1, -1, processor);
            require(editor.open(), "Default discard confirmation keeps the imported draft");
            editor.input(2, -1, processor);
            editor.input(0, touch(235, 126), processor);
            require(!editor.open() && !processor.code.equals(clip.readString("UTF-8")),
                "Cancel leaves the committed processor source intact");

            editor.show(processor);
            editor.input(0, touch(160, 138), processor);
            editor.input(0, touch(160, 60), processor);
            require(processor.code.equals(clip.readString("UTF-8")), "A valid stock noop and quoted literal import successfully");
            editor.show(processor);
            editor.input(0, touch(160, 86), processor);
            editor.input(1, -1, processor);
            editor.input(1, -1, processor);
            editor.input(2, -1, processor);
            editor.input(0, touch(160, 60), processor);
            require(UpstreamLogicStatements.checked(processor.code, false, true).size() == 3,
                "Native Add takes a real instruction from the stock palette");

            String longSource = "print " + (char)34 + "a".repeat(1050) + (char)34;
            processor.configure(UpstreamProcessorConfiguration.encode(processor, longSource));
            editor = new UpstreamNativeLogicEditor(clip, (text, limit) -> {
                require(text.length() == 30 && text.charAt(0) == 34, "The long operand is available in an editable chunk");
                return text.substring(0, 1) + "b" + text.substring(2);
            });
            editor.show(processor);
            editor.input(0, touch(160, 86), processor);
            editor.input(0, touch(160, 86), processor);
            editor.input(1, -1, processor);
            editor.input(1, -1, processor);
            editor.input(1, -1, processor);
            require(processor.code.equals(longSource), "Long operand edits remain staged");
            for (int i = 0; i < 4; i++) editor.input(2, -1, processor);
            editor.input(0, touch(160, 60), processor);
            require(UpstreamLogicStatements.checked(processor.code, false, true).tokens(0).get(1)
                .equals((char)34 + "b" + "a".repeat(1049) + (char)34), "Only the edited part of the long operand changed");
            verifyNativeMlogPicker(processor, clip, editor);
            System.out.println("UPSTREAM_NATIVE_LOGIC operands=stock long=ok palette=stock jump=stock files=stock cancel=ok apply=stock links=preserved");
        } finally {
            editor.close();
            try (var paths = java.nio.file.Files.walk(temp)) {
                for (var path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    java.nio.file.Files.deleteIfExists(path);
                }
            }
        }
    }

    private static void verifyNativeMlogPicker(LogicBuild processor, Fi clipboard,
                                              UpstreamNativeLogicEditor previousEditor) {
        previousEditor.close();
        var folder = clipboard.parent().child("Programs");
        folder.mkdirs();
        var file = folder.child("valid.mlog");
        String source = "set x 42";
        file.writeString(source, false, "UTF-8");
        folder.child("oversized.mlog").writeString(" ".repeat(UpstreamProcessorConfiguration.MAX_SOURCE_BYTES + 1),
            false, "UTF-8");
        var editor = new UpstreamNativeLogicEditor(clipboard, (text, limit) -> "saved-src");
        try {
            String before = processor.code;
            editor.show(processor);
            editor.input(1 << 4, -1, processor);
            editor.input(0, touch(160, 85), processor);  // Import from SD
            editor.input(1, -1, processor);              // Programs folder
            editor.input(0, touch(160, 86), processor);  // Reject oversized source
            require(processor.code.equals(before), "Oversized import cannot change the processor");
            editor.input(0, touch(160, 112), processor);
            require(processor.code.equals(before), "Valid SD source remains staged until Apply");

            editor.input(0, touch(160, 112), processor); // Export to SD
            editor.input(0, touch(160, 86), processor);  // Programs folder
            editor.input(0, touch(160, 86), processor);  // Save as
            require(folder.child("saved-src.mlog").readString("UTF-8").equals(source), "Named SD export writes the draft");
            file.writeString("noop", false, "UTF-8");
            editor.input(0, touch(160, 112), processor);
            editor.input(0, touch(160, 86), processor);
            editor.input(0, touch(160, 166), processor);  // valid.mlog
            editor.input(1, -1, processor);
            require(file.readString("UTF-8").equals("noop"), "Default confirmation leaves the existing file intact");
            editor.input(0, touch(160, 166), processor);
            editor.input(0, touch(243, 130), processor);
            require(file.readString("UTF-8").equals(source), "Confirmed overwrite publishes the exact staged source");
            editor.input(1 << 5, -1, processor);
            editor.input(1, -1, processor);
            require(processor.code.equals(source), "Apply invokes stock processor configuration after SD import");
            System.out.println("UPSTREAM_NATIVE_MLOG_PICKER paths=ok invalid=kept staged=ok replacement=confirmed");
        } finally {
            editor.close();
        }
    }

    private static void verifyFrameLog() throws java.io.IOException {
        var path = java.nio.file.Files.createTempDirectory("linked-frame-log");
        var directory = new arc.files.Fi(path.toFile());
        var file = directory.child(UpstreamLinkedFrameLog.fileName);
        var flag = directory.child("linked-frame-perf.txt");
        try {
            var log = new UpstreamLinkedFrameLog(directory);
            var menu = new UpstreamNativeSessionMenu(new UpstreamNativeTextEntry()::request);
            log.append("hidden");
            if (file.exists()) throw new AssertionError("Disabled cadence created a log");
            menu.frameLog(log);
            menu.show(false, false, false, false);
            menu.input(1 << 6, -1);
            menu.input(1 << 6, -1);
            menu.input(1, -1);
            menu.input(0, (65 << 16) | 4);
            if (log.enabled()) throw new AssertionError("Touch outside cadence row changed its setting");
            menu.input(0, (65 << 16) | 160);
            if (!log.enabled() || !new UpstreamLinkedFrameLog(directory).enabled()) {
                throw new AssertionError("Cadence enable did not persist");
            }
            log.append("sample 1");
            log.append("sample 2");
            menu.input(1, -1);
            log.append("hidden");
            if (log.enabled() || flag.exists() || !file.readString().equals("sample 1\nsample 2\n")) {
                throw new AssertionError("Cadence did not append records or stop after disable");
            }
            menu.input(2, -1);
            if (!menu.open()) throw new AssertionError("Back from Advanced must return to Session");
        } finally {
            java.nio.file.Files.deleteIfExists(file.file().toPath());
            java.nio.file.Files.deleteIfExists(flag.file().toPath());
            java.nio.file.Files.delete(path);
        }
    }

    private static void verifyResourceCounts() {
        var items = new mindustry.world.modules.ItemModule();
        items.set(Items.copper, 1207);
        items.set(Items.lead, 802);
        items.set(Items.graphite, 95);
        var counts = new arc.struct.IntSeq();
        UpstreamNativeResourceCounts.stocked(items, counts);
        require(counts.size == 6 && resourceCount(counts, Items.copper.id) == 1207
            && resourceCount(counts, Items.lead.id) == 802 && resourceCount(counts, Items.graphite.id) == 95,
            "Status shows only stocked items with exact counts");
        items.set(Items.graphite, 0);
        UpstreamNativeResourceCounts.stocked(items, counts);
        require(counts.size == 4 && resourceCount(counts, Items.graphite.id) == Integer.MIN_VALUE,
            "A depleted item disappears without leaving an empty slot");
        UpstreamNativeResourceCounts.stocked(null, counts);
        require(counts.isEmpty(), "A missing core yields no item entries");
        UpstreamNativeResourceCounts.stocked(new mindustry.world.modules.ItemModule(), counts);
        require(counts.isEmpty(), "An empty core yields no item entries");
        items.set(Items.graphite, 95);

        var unit = UnitTypes.gamma.create(Team.sharded);
        var tile = Vars.world.tile(90, 29);
        var oldBlock = tile.block();
        unit.set(tile.worldx(), tile.worldy());
        var block = Vars.content.blocks().find(candidate -> candidate.requirements.length == 3
            && java.util.Arrays.stream(candidate.requirements).allMatch(req ->
                req.item == Items.copper || req.item == Items.lead || req.item == Items.graphite));
        require(block != null, "The stock catalogue has a copper, lead and graphite recipe");
        var plan = new BuildPlan(tile.x, tile.y, 0, block);
        unit.updateBuilding(true);
        UpstreamNativeResourceCounts.construction(unit, items, counts);
        require(counts.isEmpty(), "A preview off the queue never shows the top HUD");
        unit.plans().add(plan);
        UpstreamNativeResourceCounts.construction(unit, items, counts);
        require(counts.size == 6 && resourceCount(counts, Items.graphite.id) == 95
            && resourceCount(counts, Items.lead.id) == 802 && resourceCount(counts, Items.copper.id) == 1207,
            "Only the three required materials and live totals appear during construction");
        items.remove(Items.copper, 11);
        UpstreamNativeResourceCounts.construction(unit, items, counts);
        require(resourceCount(counts, Items.copper.id) == 1196, "Changing stock inventory updates the amount");
        items.set(Items.graphite, 0);
        UpstreamNativeResourceCounts.construction(unit, items, counts);
        require(counts.size == 4 && resourceCount(counts, Items.graphite.id) == Integer.MIN_VALUE,
            "A depleted construction material disappears without leaving an empty slot");
        UpstreamNativeResourceCounts.construction(unit, new mindustry.world.modules.ItemModule(), counts);
        require(counts.isEmpty(), "With no stocked recipe materials the active HUD is hidden");
        UpstreamNativeResourceCounts.construction(unit, null, counts);
        require(counts.isEmpty(), "With no allied core the active HUD is hidden");
        unit.updateBuilding(false);
        UpstreamNativeResourceCounts.construction(unit, items, counts);
        require(counts.isEmpty(), "Paused builder hides the active HUD");
        unit.updateBuilding(true);
        tile.setBlock(block, Team.sharded);
        try {
            UpstreamNativeResourceCounts.construction(unit, items, counts);
            require(counts.isEmpty(), "Completing a tile hides the HUD before the stock queue is cleaned up");
        } finally {
            tile.setBlock(oldBlock);
        }
        unit.plans().clear();
        UpstreamNativeResourceCounts.construction(unit, items, counts);
        require(counts.isEmpty(), "Cancellation also clears the HUD");
        System.out.println("UPSTREAM_NATIVE_RESOURCE_COUNTS items=" + Vars.content.items().size
            + " grid=positive-only construction=positive-only required=3 finished=hidden canceled=hidden");
    }

    private static int resourceCount(arc.struct.IntSeq data, int item) {
        for (int i = 0; i < data.size; i += 2) {
            if (data.get(i) == item) return data.get(i + 1);
        }
        return Integer.MIN_VALUE;
    }

    private static void verifyNativeSchematics() throws Exception {
        var originalDirectory = Vars.schematicDirectory;
        boolean allowed = Vars.state.rules.schematicsAllowed;
        var temp = java.nio.file.Files.createTempDirectory("min3dstry-schematic-");
        Vars.schematicDirectory = new Fi(temp.toFile());
        Vars.state.rules.schematicsAllowed = true;
        try {
            var source = Vars.world.tile(119, 52);
            var receiver = Vars.world.tile(122, 52);
            source.setBlock(Blocks.itemBridge, Team.sharded);
            receiver.setBlock(Blocks.itemBridge, Team.sharded);
            source.build.wasVisible = receiver.build.wasVisible = true;
            source.build.configure(receiver.pos());
            var unit = Vars.player.unit();
            unit.plans().clear();
            var schematics = new UpstreamNativeSchematics((text, limit) -> "Glacier bridges");
            schematics.beginCopy();
            schematics.worldAction(unit, source.x, source.y);
            schematics.extend(receiver.x, receiver.y);
            require(unit.plans().isEmpty() && !schematics.panelOpen(), "First corner and cursor movement stage the copy");
            schematics.worldAction(unit, receiver.x, receiver.y);
            require(schematics.panelOpen() && unit.plans().isEmpty(), "Review opens a stock copy without planning construction");
            schematics.input(0, touch(160, 86));
            require(schematics.panelOpen(), "Requirements can be read before saving the copy");
            schematics.input(2, -1);
            schematics.input(0, touch(160, 112));
            var files = new UpstreamSchematicPlacement(Vars.schematicDirectory).libraryFiles();
            require(files.length == 1, "The copy is saved as one stock schematic file");
            var stored = UpstreamSchematicPlacement.readSchematic(files[0]);
            require(stored.name().equals("Glacier bridges") && stored.tiles.size == 2 && stored.width == 4
                && stored.tiles.first().config instanceof Point2 link && link.x == 3 && link.y == 0,
                "Stock schematics read the name, geometry and relative bridge configuration");

            schematics.input(0, touch(160, 112));
            require(Vars.schematicDirectory.child("clipboard.txt").exists(), "Export writes stock schematic text");
            schematics.showLibrary();
            schematics.input(0, touch(160, 86));
            require(new UpstreamSchematicPlacement(Vars.schematicDirectory).libraryFiles().length == 2,
                "The original Base64 reader imports the exported stock format");
            schematics.input(0, touch(160, 112));
            schematics.input(1, -1);
            require(schematics.takePlacementEntry() && unit.plans().isEmpty(), "Selecting Place opens an uncommitted preview");
            schematics.rotate(1);
            schematics.transformMenu();
            schematics.input(0, touch(160, 138));
            schematics.input(2, -1);
            for (int y = 69; y <= 72; y++) {
                var tile = Vars.world.tile(100, y);
                tile.setBlock(Blocks.air);
                tile.setFloor((mindustry.world.blocks.environment.Floor)Blocks.stone);
                tile.setOverlay(Blocks.air);
            }
            Vars.state.rules.schematicsAllowed = false;
            require(schematics.worldAction(unit, 100, 70).isEmpty() && unit.plans().isEmpty(),
                "Disabled schematics cannot queue the preview");
            Vars.state.rules.schematicsAllowed = true;
            var queued = schematics.worldAction(unit, 100, 70);
            var sender = queued.find(plan -> plan.config instanceof Point2 link && link.y == -3);
            require(queued.size == 2 && sender != null && sender.x == 100 && sender.y == 72
                && unit.plans().contains(sender, true), "Rotate and mirror preserve stock linked placement in the real queue");
            unit.plans().clear();
            verifySchematicLibraryEdits(files[0], new Fi(temp.toFile()));
            System.out.println("UPSTREAM_NATIVE_SCHEMATICS copy=stock format=stock clipboard=stock mirror=stock queue=explicit"
                + " metadata=stock sd=stock overwrite=confirmed delete=confirmed");
        } finally {
            Vars.state.rules.schematicsAllowed = allowed;
            Vars.schematicDirectory = originalDirectory;
            try (var files = java.nio.file.Files.walk(temp)) {
                for (var file : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    java.nio.file.Files.deleteIfExists(file);
                }
            }
        }
    }

    private static void verifySchematicLibraryEdits(Fi original, Fi root) throws Exception {
        var storage = new UpstreamSchematicPlacement(Vars.schematicDirectory);
        var replies = new java.util.ArrayDeque<>(java.util.List.of("Discard me", "Glacier links",
            "Pinned map transfer", "glacier, transport, glacier", "Transfer"));
        var library = new UpstreamNativeSchematics((text, limit) -> replies.removeFirst(), root);
        library.showLibrary();
        library.input(0, touch(160, 112));
        library.input(0, touch(160, 138));
        library.input(0, touch(160, 60));
        library.input(2, -1);
        library.input(1, -1);
        require(UpstreamSchematicPlacement.readSchematic(original).name().equals("Glacier bridges"),
            "Cancel-focused confirmation leaves dirty metadata staged");
        library.input(2, -1);
        library.input(0, touch(240, 126));
        library.input(0, touch(160, 138));
        library.input(0, touch(160, 60));
        library.input(0, touch(160, 86));
        library.input(0, touch(160, 112));
        require(UpstreamSchematicPlacement.readSchematic(original).labels.isEmpty(),
            "Metadata fields do not write before Apply");
        library.input(0, touch(160, 138));
        var edited = UpstreamSchematicPlacement.readSchematic(original);
        require(edited.name().equals("Glacier links") && edited.description().equals("Pinned map transfer")
            && edited.labels.size == 2 && edited.labels.contains("transport")
            && edited.tiles.first().config instanceof Point2 link && link.x == 3,
            "The stock reader preserves updated metadata and original block configuration");

        var folder = root.child("shared");
        folder.mkdirs();
        var stockFile = folder.child("Transfer.msch");
        folder.child("Mixed.txt").writeString("ignore");
        stockFile.writeString("existing file");
        library.input(0, touch(160, 164));
        library.input(0, touch(160, 86));
        library.input(0, touch(160, 86));
        library.input(1, -1);
        require(stockFile.readString().equals("existing file"), "Default overwrite choice preserves the existing file");
        library.input(0, touch(160, 112));
        library.input(1 << 4, -1);
        library.input(1, -1);
        require(UpstreamSchematicPlacement.readSchematic(stockFile).labels.contains("glacier"),
            "Confirmed SD export is readable by the stock schematic parser");

        var newLibrary = root.child("empty-library");
        require(!newLibrary.exists(), "The first-import fixture starts without a schematic directory");
        var firstImport = new UpstreamSchematicPlacement(newLibrary).importFile(stockFile);
        require(firstImport.exists() && firstImport.parent().equals(newLibrary)
            && UpstreamSchematicPlacement.readSchematic(firstImport).labels.contains("glacier"),
            "The first stock file import creates its library and preserves the schematic");

        library.input(2, -1);
        library.input(1 << 11, -1);
        library.input(1, -1);
        library.input(0, touch(160, 60));
        library.input(1, -1);
        library.input(0, touch(160, 112));
        require(storage.libraryFiles().length == 2, "Other file extensions cannot be selected");
        library.input(0, touch(160, 86));
        require(storage.libraryFiles().length == 3, "The file picker imports the selected original .msch");
        library.input(0, touch(160, 112));
        library.input(0, touch(160, 190));
        library.input(1, -1);
        require(original.exists(), "Default confirmation choice keeps the selected schematic");
        library.input(0, touch(160, 190));
        library.input(0, touch(240, 126));
        require(!original.exists() && stockFile.exists() && storage.libraryFiles().length == 2,
            "Confirmed deletion affects only the selected library entry");
        library.input(1 << 10, -1);
        require(library.panelOpen() && !library.worldActive(), "X opens focused schematic details without entering World");
        library.input(2, -1);
        library.input(1, -1);
        require(library.takePlacementEntry() && Vars.player.unit().plans().isEmpty(),
            "A opens World with the focused schematic preview and does not submit it");
    }

    private static void verifyNativeKeyboard() {
        var keyboard = new UpstreamNativeTextEntry();
        var accepted = new java.util.ArrayList<String>();
        keyboard.show("Name", "ab", 12, false, false, accepted::add);
        keyboard.input(1 << 9, -1);
        keyboard.input(1 << 10, -1);
        keyboard.input(0, touch(10, 108));
        require(accepted.isEmpty() && keyboard.labels().get(1).equals("aQ|b"), "Stylus and caret stage an uppercase insertion");
        keyboard.input(0, touch(260, 222));
        require(accepted.equals(java.util.List.of("aQb")) && !keyboard.open(), "Done delivers the staged text once");

        keyboard.show("Server password", "Secret7", 16, false, true, accepted::add);
        require(keyboard.labels().get(1).equals("*******|"), "Password previews stay masked");
        keyboard.input(0, touch(140, 220));
        keyboard.input(2, -1);
        require(accepted.size() == 1 && !keyboard.open(), "Cancel leaves the form value alone");

        var original = "set result 0\n".repeat(200);
        keyboard.show("Logic source", original, UpstreamProcessorConfiguration.MAX_SOURCE_BYTES, true, false, accepted::add);
        keyboard.input(1 << 6, -1);
        keyboard.input(1 << 4, -1);
        keyboard.input(1 << 4, -1);
        keyboard.input(1, -1);
        keyboard.input(0, touch(260, 222));
        require(accepted.get(1).equals(original + "\n"), "D-pad can add a line to a long program without truncating it");
        System.out.println("UPSTREAM_NATIVE_KEYBOARD touch=ok focus=ok cancel=ok masked=ok long=ok");
    }

    private static void verifyNativeChat() {
        require(UpstreamNativeChat.wrap("first\r\nsecond\u2028third\n").equals(
            java.util.List.of("first", "second", "third", "")), "History preserves mixed line breaks");
        String symbol = "\uD83D\uDCAC";
        require(UpstreamNativeChat.wrap("a".repeat(39) + symbol + "b").equals(
            java.util.List.of("a".repeat(39) + symbol, "b")), "History wraps without splitting a supplementary character");
        var keyboard = new UpstreamNativeTextEntry();
        var nativeChat = new UpstreamNativeChat(keyboard::request);
        var messages = new java.util.ArrayList<String>();
        nativeChat.receive("[accent]Objective updated");
        nativeChat.show(messages::add);
        nativeChat.input(0, touch(160, 60), false);
        nativeChat.input(0, touch(160, 86), false);
        keyboard.input(0, touch(75, 80));
        keyboard.input(0, touch(260, 224));
        require(messages.equals(java.util.List.of("/t 3")), "Team chat uses the stock message prefix");
        nativeChat.input(0, touch(160, 60), true);
        nativeChat.input(0, touch(160, 86), true);
        keyboard.input(0, touch(10, 80));
        keyboard.input(1 << 1, -1);
        require(messages.size() == 1, "Cancel never sends a draft");
        nativeChat.input(0, touch(160, 86), true);
        keyboard.input(0, touch(10, 80));
        keyboard.input(0, touch(260, 224));
        require(messages.equals(java.util.List.of("/t 3", "/a 1")), "Admin chat uses the stock prefix");
        nativeChat.input(0, touch(160, 86), false);
        keyboard.input(0, touch(10, 80));
        keyboard.input(0, touch(260, 224));
        require(messages.get(2).equals("1"), "A lost admin permission restores All");
        nativeChat.input(0, touch(160, 112), false);
        nativeChat.input(2, -1, false);
        require(nativeChat.open(), "Closing a history entry returns to the chat panel");
        nativeChat.input(2, -1, false);
        require(!nativeChat.open(), "Back closes the chat panel");
        System.out.println("UPSTREAM_NATIVE_CHAT channels=stock cancel=ok history=reachable");
    }

    private static void verifyNativeControlGroups(Unit unit) {
        var command = new UpstreamNativeCommand();
        var saves = new ArrayList<String>();
        command.groupChanges(saves::add);
        var view = new LinkedWorldCamera(Vars.tilesize).snapshot();
        command.enter();
        command.primary(unit.tileX(), unit.tileY());
        command.showMenu();
        command.input(0, touch(160, 112), view); // Groups.
        command.input(0, touch(160, 60), view); // Save mode.
        command.input(0, touch(160, 86), view); // Group 1.
        command.input(1 << 4, -1, view);        // Group page 2.
        command.input(0, touch(160, 164), view); // Group 10.
        var contents = JsonIO.read(IntSeq[].class, saves.get(1));
        require(contents.length == 10 && contents[0] == null && contents[9].equals(IntSeq.with(unit.id)),
            "Saving Group 10 uses the stock unit array and moves membership with distinct groups enabled");

        command.reset();
        command.restoreGroups(saves.get(1));
        command.enter();
        command.showMenu();
        command.input(0, touch(160, 112), view);
        command.input(1 << 4, -1, view);
        command.input(0, touch(160, 164), view); // Recall the restored Group 10.
        command.input(1 << 5, -1, view);
        command.input(0, touch(160, 60), view);
        command.input(0, touch(160, 86), view); // Persist the recalled selection into Group 1.
        contents = JsonIO.read(IntSeq[].class, saves.get(2));
        require(contents[0].equals(IntSeq.with(unit.id)) && contents[9] == null,
            "Recalling the restored group selects the original live unit");

        var preferences = new UpstreamNativeSessionSettings();
        preferences.show(Core.settings);
        preferences.input(1, -1);
        preferences.input(1 << 4, -1);
        preferences.input(0, touch(160, 138));
        require(!Core.settings.getBool("distinctcontrolgroups", true), "Native Settings can allow membership in multiple groups");
        command.input(1 << 4, -1, view);
        command.input(0, touch(160, 164), view);
        contents = JsonIO.read(IntSeq[].class, saves.get(3));
        require(contents[0].equals(IntSeq.with(unit.id)) && contents[9].equals(contents[0]),
            "With the stock distinct groups option off, both groups retain the selected unit");
        preferences.input(0, touch(160, 138));
        preferences.close();

        command.reset();
        command.restoreGroups("null");
        command.enter();
        command.showMenu();
        command.input(0, touch(160, 112), view);
        command.input(0, touch(160, 60), view);
        command.input(0, touch(160, 86), view);
        require(saves.size() == 4, "A new world without saved groups cannot reuse a previous selection");
        System.out.println("UPSTREAM_NATIVE_COMMAND_GROUPS slots=10 stock=ok distinct=ok recall=ok new-world=empty");
    }

    private static void verifyCommandSelectionBackend() {
        var team = Vars.player.team();
        var first = mindustry.content.UnitTypes.dagger.create(team);
        var second = mindustry.content.UnitTypes.dagger.create(team);
        var enemy = mindustry.content.UnitTypes.dagger.create(Vars.state.rules.waveTeam);
        first.set(600f, 216f);
        second.set(616f, 216f);
        enemy.set(608f, 216f);
        first.add();
        second.add();
        enemy.add();
        try {
            verifyNativeControlGroups(first);
            var command = new UpstreamCommandOrders();
            require(command.selectEntity(75, 27, UpstreamCommandOrders.Selection.REPLACE)
                && command.unitCount() == 1, "Select an individual real commandable unit");
            command.selectArea(76, 26, 77, 28, UpstreamCommandOrders.Selection.ADD);
            require(command.unitCount() == 2, "Add units in the original rectangle excluding opponents");
            var group = command.saveGroup();
            command.selectEntity(75, 27, UpstreamCommandOrders.Selection.REMOVE);
            require(command.unitCount() == 1, "Remove an entity from the real selection");
            command.recallGroup(group);
            require(command.unitCount() == 2, "Recall the saved unit identities");
            require(command.issueAt(86, 24, null, false) && first.command().targetPos != null && second.command().targetPos != null,
                "Only confirming a location issues the stock move call");
            command.toggleQueue();
            require(command.issueAt(85, 25, null, false) && first.command().commandQueue.size == 1,
                "Queued stock move retains the first destination");
            require(command.cancelOrders() && first.command().targetPos == null && first.command().commandQueue.isEmpty(),
                "Stock stop clears the current order and queue");
            var tool = new UpstreamNativeCommand();
            tool.enter();
            tool.showMenu();
            tool.input(0, touch(160, 164), null);
            tool.primary(75, 27);
            tool.extend(77, 27);
            require(tool.staged() && first.command().targetPos == null, "First command rectangle corner is uncommitted");
            tool.primary(77, 27);
            require(!tool.staged() && first.command().targetPos == null, "Selecting allies never sends an order");
            tool.showMenu();
            tool.input(0, touch(160, 60), null);
            tool.input(1, -1, null);
            require(tool.staged() && first.command().targetPos == null, "Confirm destination is an explicit World step");
            tool.back();
            require(!tool.staged() && first.command().targetPos == null, "Back discards the staged destination");
            tool.showMenu();
            tool.input(1, -1, null);
            tool.input(1, -1, null);
            tool.primary(86, 24);
            require(!tool.staged() && first.command().targetPos != null && second.command().targetPos != null,
                "Confirming from World dispatches to both real selected units");
            second.remove();
            command.recallGroup(group);
            require(command.unitCount() == 1, "Ignore removed units when recalling a saved control group");
            var factory = Vars.world.tile(78, 22);
            factory.setBlock(Blocks.groundFactory, team);
            try {
                require(command.selectEntity(78, 22, UpstreamCommandOrders.Selection.ADD)
                    && command.buildingCount() == 1, "The same native selection can include a stock factory");
                var factoryGroup = command.saveGroup();
                command.clearSelection();
                command.recallGroup(factoryGroup);
                require(command.buildingCount() == 1 && command.unitCount() == 1,
                    "Group recall resolves a factory identity within the current map");
                var previous = first.command().targetPos.cpy();
                require(command.issueAt(84, 25, null, true), "Confirm the rally location");
                var rally = ((mindustry.world.blocks.units.UnitFactory.UnitFactoryBuild)factory.build).commandPos;
                require(rally != null && rally.x == 672f && rally.y == 200f && previous.equals(first.command().targetPos),
                    "Factory rally leaves the unit order alone");
            } finally {
                factory.setBlock(Blocks.air);
            }
            System.out.println("UPSTREAM_NATIVE_COMMAND_BACKEND selection=stock group=live queue=stock stop=stock rally=stock");
        } finally {
            first.remove();
            second.remove();
            enemy.remove();
        }
    }

    private static void verifyCameraMenu() {
        var menu = new UpstreamNativeCameraMenu();
        menu.show();
        require(menu.input(1, -1) == UpstreamNativeCameraMenu.Action.FACTOR, "Zoom readout has button focus");
        require(menu.input((1 << 7) | 1, -1) == UpstreamNativeCameraMenu.Action.ZOOM_OUT,
            "D-pad and A select zoom out");
        require(menu.input(0, touch(1, 143)) == null && menu.input(0, touch(150, 156)) == null,
            "Touch outside the camera buttons does not activate a control");
        require(menu.input(0, touch(150, 143)) == UpstreamNativeCameraMenu.Action.RESET,
            "Touch selects Reset 1x");
        var camera = new LinkedWorldCamera(Vars.tilesize);
        camera.restoreZoom(0.25f);
        require(UpstreamNativeCameraMenu.centreOnCore(camera), "Centre on the stock allied core");
        var core = Vars.player.team().core();
        var view = camera.snapshot();
        require(!camera.following() && camera.zoom() == 0.25f && view.bottomX(core.x) == 160f
            && view.bottomY(core.y) == 120f, "Recentring preserves magnification and enters Free");
        menu.input(2, -1);
        require(!menu.open(), "Back closes Camera");
        System.out.println("UPSTREAM_NATIVE_CAMERA_MENU focus=ok reset=ok core=stock zoom=preserved back=ok");
    }
}
