import arc.Core;
import arc.Settings;
import arc.files.Fi;
import arc.struct.Seq;
import arc.util.I18NBundle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import mindustry.Vars;
import mindustry.content.Items;
import mindustry.content.StatusEffects;
import mindustry.content.UnitTypes;
import mindustry.core.ContentLoader;
import mindustry.core.GameState;
import mindustry.game.Rules;
import mindustry.game.SpawnGroup;
import mindustry.game.Team;
import mindustry.game.Teams;
import mindustry.mod.Mods;
import mindustry.net.Net;

/** Host coverage for every v160.8 HudFragment status-row branch. */
public final class UpstreamStatusRowsProbe {
    public static void main(String[] args) {
        String path = args.length > 0 ? args[0] : "/3ds/min3dstry/bundles/bundle";
        I18NBundle bundle = I18NBundle.createBundle(new Fi(path), Locale.ROOT);
        Core.bundle = bundle;
        Vars.headless = true;
        Core.settings = new Settings();
        Core.settings.setAutosave(false);
        mindustry.core.UI.loadColors();
        Vars.state = new GameState();
        Vars.mods = new Mods();
        Vars.content = new ContentLoader();
        Vars.content.createBaseContent();
        Vars.content.init();
        Vars.net = new Net(null);
        check(bundle, "cap-enemy-timer", true, true, false, true, false, 2, 10, 1, 0, 309,
            "[accent]Wave 2/10", "[lightgray]1 Enemy Remaining", "[lightgray]Wave in 5:09");
        check(bundle, "plural-enemies", true, true, false, true, false, 2, 10, 2, 0, 309,
            "[accent]Wave 2/10", "[lightgray]2 Enemies Remaining", "[lightgray]Wave in 5:09");
        check(bundle, "timer-off-waiting", true, true, false, false, false, 2, 1, 0, 0, 0,
            "[accent]Wave 2", "[lightgray]Waiting...");
        check(bundle, "wave-in-progress", true, true, false, true, true, 1, 1, 1, 0, 0,
            "[accent]Wave 1", "[lightgray]1 Enemy Remaining", "[lightgray]Wave in progress");
        check(bundle, "captured", false, true, false, false, false, 0, 0, 0, 0, 0,
            "Sector Captured");
        check(bundle, "non-campaign", false, false, false, false, false, 0, 0, 0, 0, 0);
        check(bundle, "minute-pad", true, true, false, true, false, 1, 1, 0, 0, 65,
            "[accent]Wave 1", "[lightgray]Wave in 1:05");
        check(bundle, "seconds-only", true, true, false, true, false, 1, 1, 0, 0, 45,
            "[accent]Wave 1", "[lightgray]Wave in 45");
        check(bundle, "enemy-core", false, false, true, false, false, 0, 0, 0, 1, 0,
            "[accent]1[lightgray] Enemy Core");
        check(bundle, "enemy-cores", false, false, true, false, false, 0, 0, 0, 2, 0,
            "[accent]2[lightgray] Enemy Cores");
        checkUnit(bundle, "full-health", 100, 100, 0, 0, "Health 100/100");
        checkUnit(bundle, "health-ammo", 37, 100, 25, 20, "Health 37/100", "Ammo 25%");
        checkUnit(bundle, "no-health", 0, 0, 0, 0);
        UpstreamNotification.show("Sector Captured!", 5f);
        if (!"Sector Captured!".equals(UpstreamNotification.current())) {
            throw new IllegalStateException("notification was not shown");
        }
        UpstreamNotification.update(2f);
        if (UpstreamNotification.current() == null) {
            throw new IllegalStateException("notification expired too early");
        }
        UpstreamNotification.update(4f);
        if (UpstreamNotification.current() != null) {
            throw new IllegalStateException("notification did not expire");
        }
        Rules rules = new Rules();
        rules.winWave = 20;
        SpawnGroup boss = new SpawnGroup(UnitTypes.dagger);
        boss.effect = StatusEffects.boss;
        boss.begin = 8;
        boss.end = 9;
        boss.unitAmount = 1;
        rules.spawns.add(boss);
        if (!"Guardian approaching in [accent]1[] wave.".equals(
                UpstreamGuardianWarning.find(rules, 9))) {
            throw new IllegalStateException("guardian one-wave warning mismatch");
        }
        SpawnGroup later = new SpawnGroup(UnitTypes.dagger);
        later.effect = StatusEffects.boss;
        later.begin = 11;
        later.end = 12;
        later.unitAmount = 1;
        Rules laterRules = new Rules();
        laterRules.winWave = 20;
        laterRules.spawns.add(later);
        if (!"Guardian approaching in [accent]5[] waves.".equals(
                UpstreamGuardianWarning.find(laterRules, 8))) {
            throw new IllegalStateException("guardian five-wave warning mismatch");
        }
        var coreItems = UpstreamCoreItems.collect(
            Seq.with(Items.copper, Items.lead, Items.silicon).list(),
            item -> item == Items.copper ? 16 : item == Items.lead ? 7 : 0);
        if (coreItems.size() != 2
                || coreItems.get(0).item() != Items.copper || coreItems.get(0).amount() != 16
                || coreItems.get(1).item() != Items.lead || coreItems.get(1).amount() != 7) {
            throw new IllegalStateException("Core item row collection mismatch");
        }
        var formatEntry = new UpstreamCoreItems.Entry(Items.copper, 12345);
        String formatted = formatEntry.formatted();
        if (!"12k".equals(formatted)
                || !"1.2k".equals(UpstreamCoreItems.formatAmount(1234))
                || !"999".equals(UpstreamCoreItems.formatAmount(999))
                || !"0".equals(UpstreamCoreItems.formatAmount(0))
                || !"10k".equals(UpstreamCoreItems.formatAmount(10_000))
                || !"1.5mil".equals(UpstreamCoreItems.formatAmount(1_500_000))
                || !"1.0mil".equals(UpstreamCoreItems.formatAmount(1_000_000))
                || !"1.5b".equals(UpstreamCoreItems.formatAmount(1_500_000_000))
                || !"1.0b".equals(UpstreamCoreItems.formatAmount(1_000_000_000))) {
            throw new IllegalStateException("Core item amount formatting mismatch: " + formatted);
        }
        System.out.println("UPSTREAM_CORE_ITEM_FORMAT text=" + formatted + " cases=9 ok");
        System.out.println("UPSTREAM_CORE_ITEMS rows=2 ok");
        var tracker = new UpstreamCoreItems.Tracker();
        var tracked = tracker.collect(Seq.with(Items.copper, Items.lead, Items.silicon).list(),
            item -> item == Items.copper ? 16 : 0);
        if (tracked.size() != 1 || tracked.get(0).item() != Items.copper) {
            throw new IllegalStateException("Used-item initial row mismatch");
        }
        tracked = tracker.collect(Seq.with(Items.copper, Items.lead, Items.silicon).list(),
            item -> item == Items.lead ? 7 : 0);
        if (tracked.size() != 2 || tracked.get(0).item() != Items.copper
                || tracked.get(0).amount() != 0 || tracked.get(1).item() != Items.lead) {
            throw new IllegalStateException("Used-item depletion mismatch");
        }
        tracker.reset();
        if (!tracker.collect(Seq.with(Items.copper).list(), item -> 0).isEmpty()) {
            throw new IllegalStateException("Used-item reset mismatch");
        }
        System.out.println("UPSTREAM_CORE_USED_ITEMS cases=3 ok");

        var pause = new UpstreamPauseMenu();
        pause.open();
        if (pause.selected() != 0 || pause.confirmingQuit()) {
            throw new IllegalStateException("Pause menu initial state mismatch");
        }
        pause.move(-1);
        if (pause.selected() != 2) throw new IllegalStateException("Pause menu wrap mismatch");
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.RESUME) {
            throw new IllegalStateException("Pause menu resume action mismatch");
        }
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.SAVE) {
            throw new IllegalStateException("Pause menu save action mismatch");
        }
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.NONE || !pause.confirmingQuit()) {
            throw new IllegalStateException("Pause menu quit confirmation missing");
        }
        if (pause.cancel() != UpstreamPauseMenu.Action.NONE || pause.confirmingQuit()) {
            throw new IllegalStateException("Pause menu quit cancel mismatch");
        }
        if (pause.activate() != UpstreamPauseMenu.Action.NONE
                || pause.activate() != UpstreamPauseMenu.Action.QUIT) {
            throw new IllegalStateException("Pause menu quit action mismatch");
        }
        pause.open(4);
        if (pause.options() != 4) throw new IllegalStateException("Pause menu research options mismatch");
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.RESEARCH) {
            throw new IllegalStateException("Pause menu research action mismatch");
        }
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.SAVE) {
            throw new IllegalStateException("Pause menu save-with-research action mismatch");
        }
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.NONE
                || pause.activate() != UpstreamPauseMenu.Action.QUIT) {
            throw new IllegalStateException("Pause menu quit-with-research action mismatch");
        }
        pause.open(5);
        if (pause.options() != 5) throw new IllegalStateException("Pause menu load options mismatch");
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.RESEARCH) {
            throw new IllegalStateException("Pause menu five-row research action mismatch");
        }
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.LOAD) {
            throw new IllegalStateException("Pause menu load action mismatch");
        }
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.SAVE) {
            throw new IllegalStateException("Pause menu load-save action mismatch");
        }
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.NONE
                || pause.activate() != UpstreamPauseMenu.Action.QUIT) {
            throw new IllegalStateException("Pause menu load-quit action mismatch");
        }
        pause.open(6);
        if (pause.options() != 6) throw new IllegalStateException("Pause menu settings options mismatch");
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.RESEARCH) {
            throw new IllegalStateException("Pause menu six-row research mismatch");
        }
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.LOAD) {
            throw new IllegalStateException("Pause menu six-row load mismatch");
        }
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.SAVE) {
            throw new IllegalStateException("Pause menu six-row save mismatch");
        }
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.SETTINGS) {
            throw new IllegalStateException("Pause menu settings action mismatch");
        }
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.NONE
                || pause.activate() != UpstreamPauseMenu.Action.QUIT) {
            throw new IllegalStateException("Pause menu six-row quit mismatch");
        }
        // Non-campaign world: stock mobile order is back, settings, save, load, quit.
        pause.openWorld(false);
        if (pause.options() != 5) throw new IllegalStateException("Pause menu world options mismatch");
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.SETTINGS) {
            throw new IllegalStateException("Pause menu world settings mismatch");
        }
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.SAVE) {
            throw new IllegalStateException("Pause menu world save mismatch");
        }
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.LOAD) {
            throw new IllegalStateException("Pause menu world load mismatch");
        }
        pause.move(1);
        if (pause.activate() != UpstreamPauseMenu.Action.NONE
                || pause.activate() != UpstreamPauseMenu.Action.QUIT) {
            throw new IllegalStateException("Pause menu world quit mismatch");
        }
        pause.openWorld(true);
        if (pause.options() != 7) throw new IllegalStateException("Pause menu campaign options mismatch");
        pause.move(-2);
        if (pause.activate() != UpstreamPauseMenu.Action.PLANET_MAP
                || !"planetmap".equals(pause.actionAt(pause.selected()).labelKey)) {
            throw new IllegalStateException("Campaign pause menu lost the stock Planet Map action");
        }
        var settings = new UpstreamSettingsMenu();
        settings.open(true, true, true, false, false);
        if (!settings.coreItems() || !settings.minimap() || !settings.weather()
                || settings.performance() || settings.position() || settings.selected() != 0) {
            throw new IllegalStateException("Settings menu initial state mismatch");
        }
        settings.move(1);
        if (settings.backSelected() || settings.toggleSelected() || settings.minimap()) {
            throw new IllegalStateException("Settings minimap toggle mismatch");
        }
        settings.move(1);
        if (settings.toggleSelected() || settings.weather()) {
            throw new IllegalStateException("Settings weather toggle mismatch");
        }
        settings.move(1);
        if (!settings.toggleSelected() || !settings.performance()) {
            throw new IllegalStateException("Settings performance toggle mismatch");
        }
        settings.move(1);
        if (!settings.toggleSelected() || !settings.position()) {
            throw new IllegalStateException("Settings position toggle mismatch");
        }
        System.out.println("UPSTREAM_SETTINGS_POSITION ok");
        settings.move(1);
        if (!"game".equals(settings.categorySelected()) || settings.backSelected()) {
            throw new IllegalStateException("Settings game category mismatch");
        }
        settings.move(1);
        if (!"graphics".equals(settings.categorySelected())) {
            throw new IllegalStateException("Settings graphics category mismatch");
        }
        settings.move(1);
        if (!"sound".equals(settings.categorySelected())) {
            throw new IllegalStateException("Settings sound category mismatch");
        }
        settings.move(1);
        if (!settings.backSelected()) throw new IllegalStateException("Settings back selection mismatch");
        settings.move(1);
        if (settings.selected() != 0) throw new IllegalStateException("Settings wrap mismatch");
        Vars.state.rules.waves = true;
        Vars.state.teams = new Teams();
        if (UpstreamBossHud.collect() != null) {
            throw new IllegalStateException("Boss bar appeared without bosses");
        }
        for (int i = 0; i < 3; i++) {
            var guardian = UnitTypes.dagger.create(Team.crux);
            guardian.health = i == 0 ? 500f : 1000f;
            guardian.maxHealth = 1000f;
            Vars.state.teams.bosses.add(guardian);
        }
        var bossSummary = UpstreamBossHud.collect();
        if (bossSummary == null || bossSummary.count() != 3
                || Math.abs(bossSummary.fraction() - (2500f / 3000f)) > 1e-5f
                || !bossSummary.markup().endsWith(" " + bundle.get("guardian"))) {
            throw new IllegalStateException("Boss bar summary mismatch: " + bossSummary);
        }
        for (int i = 0; i < 5; i++) {
            var guardian = UnitTypes.dagger.create(Team.crux);
            guardian.health = 1000f;
            guardian.maxHealth = 1000f;
            Vars.state.teams.bosses.add(guardian);
        }
        var capped = UpstreamBossHud.collect();
        if (capped == null || capped.count() != 8 || !capped.markup().contains("[accent]+[]")) {
            throw new IllegalStateException("Boss bar cap mismatch: " + capped);
        }
        Vars.state.rules.waves = false;
        if (UpstreamBossHud.collect() != null) {
            throw new IllegalStateException("Boss bar ignored wave rules");
        }
        System.out.println("UPSTREAM_BOSS_BAR cases=4 ok");
        var minimapView = new UpstreamMinimapView();
        if (minimapView.open() || minimapView.zoom() != 1f) {
            throw new IllegalStateException("Minimap view initial state mismatch");
        }
        minimapView.openView(150, 250, 81, 26);
        if (!minimapView.open() || Math.abs(minimapView.width() - 144f) > 0.001f
                || Math.abs(minimapView.height() - 240f) > 0.001f
                || Math.abs(minimapView.x() + 81f / 150f * minimapView.width() - 200f) > 0.001f
                || Math.abs(minimapView.y() + (1f - 26f / 250f) * minimapView.height() - 120f) > 0.001f) {
            throw new IllegalStateException("Minimap lost its aspect ratio or initial player focus");
        }
        minimapView.zoomBy(1.5f);
        float zoomedX = minimapView.x();
        float zoomedY = minimapView.y();
        if (Math.abs(minimapView.width() - 216f) > 0.001f
                || Math.abs(minimapView.x() + 81f / 150f * minimapView.width() - 200f) > 0.001f
                || Math.abs(minimapView.y() + (1f - 26f / 250f) * minimapView.height() - 120f) > 0.001f) {
            throw new IllegalStateException("Minimap zoom did not preserve the view center");
        }
        minimapView.move(36f, -9f);
        if (Math.abs(minimapView.x() - zoomedX - 36f) > 0.001f
                || Math.abs(minimapView.y() - zoomedY + 9f) > 0.001f) {
            throw new IllegalStateException("Minimap pan did not follow screen-space input");
        }
        minimapView.zoomBy(100f);
        if (minimapView.zoom() != UpstreamMinimapView.maxZoom) {
            throw new IllegalStateException("Minimap view zoom cap mismatch");
        }
        minimapView.zoomBy(0.01f);
        if (minimapView.zoom() != UpstreamMinimapView.minZoom) {
            throw new IllegalStateException("Minimap view zoom floor mismatch");
        }
        minimapView.close();
        if (minimapView.open()) throw new IllegalStateException("Minimap view did not close");
        minimapView.openView(250, 150, 125, 75);
        if (minimapView.zoom() != UpstreamMinimapView.minZoom
                || Math.abs(minimapView.x() - 150f) > 0.001f
                || Math.abs(minimapView.y() - 90f) > 0.001f) {
            throw new IllegalStateException("Minimap reopen did not recenter at the retained zoom");
        }
        minimapView.reset();
        if (minimapView.open() || minimapView.zoom() != 1f) {
            throw new IllegalStateException("Minimap view reset mismatch");
        }
        if (UpstreamMinimapView.screenX(0f, 100f, 10f, 240f) != 10f
                || UpstreamMinimapView.screenX(100f, 100f, 10f, 240f) != 250f
                || UpstreamMinimapView.screenY(0f, 100f, 10f, 240f) != 250f
                || UpstreamMinimapView.screenY(100f, 100f, 10f, 240f) != 10f) {
            throw new IllegalStateException("Minimap entity mapping mismatch");
        }
        System.out.println("UPSTREAM_MINIMAP_VIEW_ENTITIES cases=4 ok");
        System.out.println("UPSTREAM_MINIMAP_VIEW cases=5 ok");
        var shortPage = UpstreamSavePicker.page(3, 0);
        if (shortPage.previous() || shortPage.next() || shortPage.rows() != 3
                || UpstreamSavePicker.highlight(shortPage, 2) != 2
                || UpstreamSavePicker.choose(shortPage, 2) != 2
                || UpstreamSavePicker.next(shortPage, 2) != -1) {
            throw new IllegalStateException("Save picker single-page mismatch");
        }
        if (!Arrays.equals(UpstreamSavePicker.rows(List.of("a", "b", "c"), shortPage),
                new String[]{"a", "b", "c"})) {
            throw new IllegalStateException("Save picker single-page rows mismatch");
        }
        var brandNew = UpstreamSavePicker.page(0, 0);
        if (brandNew.rows() != 0 || brandNew.previous() || brandNew.next()) {
            throw new IllegalStateException("Save picker empty page mismatch");
        }
        var firstPage = UpstreamSavePicker.page(10, 0);
        if (firstPage.previous() || !firstPage.next() || firstPage.rows() != 8
                || UpstreamSavePicker.highlight(firstPage, 0) != 0
                || UpstreamSavePicker.choose(firstPage, 7) != -1
                || UpstreamSavePicker.next(firstPage, 7) != 7
                || UpstreamSavePicker.next(firstPage, 3) != -1) {
            throw new IllegalStateException("Save picker first page mismatch");
        }
        var lastPage = UpstreamSavePicker.page(10, 7);
        if (!lastPage.previous() || lastPage.next() || lastPage.rows() != 4
                || UpstreamSavePicker.highlight(lastPage, 7) != 1
                || UpstreamSavePicker.choose(lastPage, 0) != -1
                || UpstreamSavePicker.choose(lastPage, 1) != 7
                || UpstreamSavePicker.choose(lastPage, 3) != 9
                || UpstreamSavePicker.next(lastPage, 0) != 6) {
            throw new IllegalStateException("Save picker last page mismatch");
        }
        if (!Arrays.equals(UpstreamSavePicker.rows(
                List.of("0", "1", "2", "3", "4", "5", "6", "7", "8", "9"), lastPage),
                new String[]{"<", "7", "8", "9"})) {
            throw new IllegalStateException("Save picker last-page rows mismatch");
        }
        System.out.println("UPSTREAM_SAVE_PICKER pages=2 rows=ok select=ok empty=ok");
        System.out.println("UPSTREAM_PAUSE_MENU cases=24 ok");
        System.out.println("UPSTREAM_STATUS_ROWS cases=10 ok");
        System.out.println("UPSTREAM_GUARDIAN_WARNING cases=2 ok");
        System.out.println("UPSTREAM_UNIT_ROWS cases=3 ok");
        String coreAttack = Core.bundle.get("coreattack");
        if (!"< Core is under attack! >".equals(coreAttack)) {
            throw new IllegalStateException("coreattack bundle text mismatch: " + coreAttack);
        }
        UpstreamNotification.show(coreAttack, 4f);
        if (!coreAttack.equals(UpstreamNotification.current())) {
            throw new IllegalStateException("coreattack notification was not retained");
        }
        System.out.println("UPSTREAM_CORE_ATTACK text=\"" + coreAttack + "\" ok");
        System.out.println("UPSTREAM_NOTIFICATION cases=2 ok");
    }

    private static void checkUnit(I18NBundle bundle, String label, int health, int maxHealth,
            int ammo, int ammoCapacity, String... expected) {
        var actual = new ArrayList<String>(
            UpstreamStatusRows.unitRows(bundle, health, maxHealth, ammo, ammoCapacity));
        List<String> want = Arrays.asList(expected);
        if (!actual.equals(want)) {
            throw new IllegalStateException(label + ": expected " + want + " got " + actual);
        }
    }

    private static void check(I18NBundle bundle, String label, boolean waves, boolean campaign,
            boolean attackMode, boolean waveTimer, boolean waitingWave, int wave, int winWave,
            int enemies, int enemyCores, int seconds, String... expected) {
        var actual = new ArrayList<String>(
            UpstreamStatusRows.texts(bundle, waves, campaign, attackMode, waveTimer,
                waitingWave, wave, winWave, enemies, enemyCores, seconds));
        List<String> want = Arrays.asList(expected);
        if (!actual.equals(want)) {
            throw new IllegalStateException(label + ": expected " + want + " got " + actual);
        }
    }
}
