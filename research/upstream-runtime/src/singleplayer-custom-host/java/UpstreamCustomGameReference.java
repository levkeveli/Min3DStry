import arc.Core;
import arc.Settings;
import arc.files.Fi;
import arc.util.I18NBundle;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import mindustry.Vars;
import mindustry.content.Items;
import mindustry.game.Gamemode;
import mindustry.maps.Maps;

/** JVM verification of the pinned map catalog and offline launch using upstream rules. */
public final class UpstreamCustomGameReference {
    public static void main(String[] args) throws Exception {
        Fi bundled = new Fi(args[0]), user = new Fi(args[1]), save = new Fi(args[2]);
        Core.bundle = I18NBundle.createBundle(new Fi(args[3]), Locale.ENGLISH);
        verifyFreshSettings(save.parent().child("new-sd"));
        var settings = UpstreamSinglePlayerSession.loadSettings(save.parent());
        var session = UpstreamSinglePlayerSession.create(save.parent(), "en", null, settings);
        try {
            var maps = UpstreamCustomGameMaps.discover(bundled, user);
            var names = Maps.class.getDeclaredField("defaultMapNames");
            names.setAccessible(true);
            Set<String> expected = Set.of((String[])names.get(null));
            Set<String> actual = maps.stream().filter(map -> !map.custom)
                .map(map -> map.file.nameWithoutExtension()).collect(Collectors.toSet());
            if (!actual.equals(expected) || maps.stream().filter(map -> map.custom).count() != 1) {
                throw new AssertionError("Packaged or user Custom Game map catalog disagrees with stock");
            }
            var quick = new UpstreamCustomGameSaves.Slot(save, "Load Game", 0);
            String[] initial = UpstreamSinglePlayerApp.customGameCaptions(maps, List.of(), 0, Gamemode.sandbox);
            String[] resume = UpstreamSinglePlayerApp.customGameCaptions(maps, List.of(quick), 0, Gamemode.survival);
            String[] last = UpstreamSinglePlayerApp.customGameCaptions(maps, List.of(), maps.size() - 1, Gamemode.attack);
            var stockMaps = maps.stream().filter(map -> !map.custom).toList();
            if (!initial[0].equals("Custom Game / Sandbox") || !initial[1].equals("> Ground Zero")
                    || !resume[1].equals("> Load Game") || !last[1].equals("> Wasteland")
                    || !stockMaps.get(0).file.name().equals("caldera.msav")
                    || !stockMaps.get(1).file.name().equals("archipelago.msav")) {
                throw new AssertionError("Unexpected stock Custom Game selector captions");
            }
            for (var entry : maps) {
                var eligible = UpstreamCustomGameMaps.playableModes(entry);
                var mode = session.startCustomGame(entry, Gamemode.survival);
                if (!mode.valid(entry) || Vars.state.map != entry || session.core() == null
                        || Vars.world.width() != entry.width || Vars.world.height() != entry.height) {
                    throw new AssertionError("Could not launch the original map " + entry.file.name());
                }
                var loadedModes = Arrays.stream(Gamemode.all).filter(candidate -> !candidate.hidden
                    && candidate.valid(entry)).toList();
                if (!eligible.equals(loadedModes)) {
                    throw new AssertionError("Preview mode eligibility differs from the loaded map "
                        + entry.file.name() + " preview=" + eligible + " loaded=" + loadedModes);
                }
            }
            var map = maps.stream().filter(entry -> !entry.custom && entry.file.nameWithoutExtension().equals("glacier"))
                .findFirst().orElseThrow();
            var expectedRules = map.applyRules(Gamemode.sandbox);
            var mode = session.startCustomGame(map, Gamemode.sandbox);
            if (mode != Gamemode.sandbox || Vars.state.map != map || session.core() == null
                    || Vars.state.rules.infiniteResources != expectedRules.infiniteResources
                    || Vars.state.rules.waveTimer != expectedRules.waveTimer
                    || Vars.state.rules.waves != expectedRules.waves
                    || Vars.state.rules.planet != expectedRules.planet || Vars.state.rules.sector != null
                    || Vars.state.rules.editor) {
                throw new AssertionError("Offline Glacier did not apply upstream Sandbox rules");
            }
            session.stepSimulation(0f, 0f);
            session.save(save);
            if (!session.start(null, save, null) || !Vars.state.rules.infiniteResources || Vars.state.rules.waveTimer
                    || Vars.world.width() != map.width || Vars.world.height() != map.height) {
                throw new AssertionError("Custom Game did not survive the original save path");
            }
            System.out.println("UPSTREAM_CUSTOM_GAME_REFERENCE bundled=" + actual.size()
                + " user=1 map=" + map.name() + " mode=" + mode.name() + " save=ok");
            verifyNamedSaves(session, map, stockMaps.get(0), save);
            verifyNamedSlotCreation(session);
            var ally = mindustry.content.UnitTypes.dagger.spawn(Vars.player.team(), session.core().x + 8, session.core().y);
            var groups = new arc.struct.IntSeq[10];
            groups[9] = arc.struct.IntSeq.with(ally.id);
            session.controlGroups(mindustry.io.JsonIO.write(groups));
            var commandSave = save.sibling("command-groups.msav");
            session.save(commandSave);
            var meta = mindustry.io.SaveIO.getMeta(commandSave);
            var decoded = mindustry.io.JsonIO.read(arc.struct.IntSeq[].class, meta.tags.get("controlGroups"));
            if (decoded.length != 10 || !groups[9].equals(decoded[9])) {
                throw new AssertionError("The stock save reader lost Group 10");
            }
            session.start(null, commandSave, null);
            if (!session.controlGroups().equals(meta.tags.get("controlGroups"))
                    || mindustry.gen.Groups.unit.getByID(ally.id) == null) {
                throw new AssertionError("Reload must restore the stock group tag and its unit identity");
            }
            System.out.println("UPSTREAM_STOCK_CONTROL_GROUP_SAVE stock=ok slot=10 unit=restored");
        } finally {
            session.shutdown();
        }
    }

    private static void verifyNamedSlotCreation(UpstreamSinglePlayerSession session) throws Exception {
        session.core().items.set(Items.copper, 43);
        var first = session.createNamedOfflineSave("Before the wave");
        byte[] original = first.readBytes();
        session.core().items.set(Items.copper, 59);
        var second = session.createNamedOfflineSave("After the wave");
        var savedSettings = new arc.Settings();
        savedSettings.loadValues(Core.settings.getSettingsFile());
        if (!first.name().equals("0.msav") || !second.name().equals("1.msav")
                || !savedSettings.getString("save-0-name", "").equals("Before the wave")
                || !savedSettings.getString("save-1-name", "").equals("After the wave")
                || !Arrays.equals(first.readBytes(), original)) {
            throw new AssertionError("New stock slots must be distinct and keep their saved names");
        }
        if (!session.start(null, first, null) || session.core().items.get(Items.copper) != 43
                || !session.start(null, second, null) || session.core().items.get(Items.copper) != 59) {
            throw new AssertionError("The stock save reader must reopen both independent inventories");
        }
        System.out.println("UPSTREAM_STOCK_NAMED_SAVE_CREATION slots=0,1 settings=stock reload=ok source=unchanged");
    }

    private static void verifyFreshSettings(Fi directory) {
        var settings = UpstreamSinglePlayerSession.loadSettings(directory);
        settings.manualSave();
        settings.forceSave();
        if (settings.getSettingsFile().exists()) {
            throw new AssertionError("An untouched settings session wrote an empty stock file");
        }
        settings.put("musicvol", 37);
        settings.manualSave();
        var stock = new Settings();
        stock.setDataDirectory(directory);
        stock.load();
        if (stock.getInt("musicvol") != 37 || !stock.getBackupSettingsFile().exists()) {
            throw new AssertionError("Stock Arc could not reload and back up the saved preference");
        }
        System.out.println("UPSTREAM_FRESH_SETTINGS empty=skipped stock=loaded backup=ok");
    }

    private static void verifyNamedSaves(UpstreamSinglePlayerSession session, mindustry.maps.Map glacier,
                                         mindustry.maps.Map caldera, Fi quickSave) throws Exception {
        Fi directory = quickSave.parent().child("custom-save-slot-fixtures");
        Fi first = directory.child("0.msav"), second = directory.child("Caldera Test.msav");
        session.core().items.set(Items.copper, 17);
        session.save(first);
        Core.settings.put("save-0-name", "Glacier Test");
        session.startCustomGame(caldera, Gamemode.survival);
        session.core().items.set(Items.copper, 41);
        session.save(second);
        byte[] originalSecond = second.readBytes();
        first.copyTo(directory.child("0.msav-backup.msav"));
        caldera.file.copyTo(directory.child("map-export.msav"));
        directory.child("corrupt.msav").writeString("invalid save");

        var slots = UpstreamCustomGameSaves.discover(directory, quickSave);
        var chosen = slots.stream().filter(slot -> slot.file().equals(first)).findFirst().orElseThrow();
        if (slots.size() != 3 || !slots.get(0).file().equals(quickSave) || !chosen.title().equals("Glacier Test")
                || !slots.get(1).file().equals(second) || !slots.get(1).title().equals("Caldera Test")) {
            throw new AssertionError("Named saves, quick save, backups or maps were classified incorrectly");
        }
        session.start(null, chosen.file(), "customgame-save");
        if (Vars.world.width() != glacier.width || Vars.world.height() != glacier.height
                || !Vars.state.rules.infiniteResources || session.core().items.get(Items.copper) != 17) {
            throw new AssertionError("The selected Glacier save lost its rules or inventory");
        }
        session.core().items.set(Items.copper, 18);
        session.save(chosen.file());
        if (!Arrays.equals(second.readBytes(), originalSecond)) {
            throw new AssertionError("Saving Glacier changed the neighbouring Caldera slot");
        }
        session.start(null, second, "customgame-save");
        if (Vars.world.width() != caldera.width || Vars.world.height() != caldera.height
                || Vars.state.rules.infiniteResources || session.core().items.get(Items.copper) != 41) {
            throw new AssertionError("The neighbouring Caldera save was not independently playable");
        }
        System.out.println("UPSTREAM_CUSTOM_SAVES_REFERENCE named=2 quick=1 isolated=ok");
    }
}
