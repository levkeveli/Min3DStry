import arc.Core;
import arc.Events;
import arc.Settings;
import arc.files.Fi;
import arc.util.I18NBundle;
import java.lang.reflect.Proxy;
import java.util.Locale;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.content.Items;
import mindustry.content.Planets;
import mindustry.content.TechTree.TechNode;
import mindustry.content.SectorPresets;
import mindustry.game.EventType.ResearchEvent;
import mindustry.game.Saves;
import mindustry.net.Net;
import mindustry.type.Sector;

/** Exercises stock research requirements against a real loaded campaign world. */
public final class UpstreamCampaignResearchReference {
    public static void main(String[] args) throws Exception {
        Fi fixtures = new Fi(args[0]);
        Fi output = new Fi(args[1]);
        Core.bundle = I18NBundle.createBundle(fixtures.child("bundle"), Locale.ENGLISH);
        verifySerpulo(fixtures, output.child("serpulo"));
        verifyErekir(fixtures, output.child("erekir"));
    }

    private static void verifySerpulo(Fi fixtures, Fi output) throws Exception {
        Fi world = stage(fixtures, output, "serpulo", "sector-serpulo-170.msav");
        var session = create(fixtures, output);
        try {
            var current = SectorPresets.groundZero.sector;
            if (session.sectorSaves().stream().noneMatch(save -> save.sector == current)
                    || !session.start(null, world, "research-fixture", current)) {
                throw new AssertionError("Could not open the stock Ground Zero sector");
            }
            UpstreamSectorCapture.install();
            UpstreamCampaignResearch.installAutoUnlocks();
            var saves = new Saves();

            Sector remote = Planets.serpulo.sectors.get(0);
            giveRemoteBase(saves, remote, 2);
            giveRemoteBase(saves, SectorPresets.onset.sector, 500);
            session.core().items.set(Items.copper, 1);

            var conveyor = Blocks.conveyor.techNode;
            var research = new UpstreamCampaignResearch(Planets.serpulo.techTree);
            var frozenForest = SectorPresets.frozenForest.techNode;
            var erekirResearch = new UpstreamCampaignResearch(Planets.erekir.techTree);
            if (research.selectable(frozenForest) || research.spend(frozenForest)
                    || !research.selectable(conveyor) || research.available(Items.copper) != 3
                    || erekirResearch.available(Items.copper) != 500 || erekirResearch.selectable(conveyor)) {
                throw new AssertionError("Research ignored a stock objective or included another planet's resources");
            }

            int[] unlocks = {0};
            Events.on(ResearchEvent.class, event -> {
                if (event.content == Blocks.conveyor) unlocks[0]++;
            });
            verifyNativeCampaignReload(world);
            verifyNativePartialResearch(conveyor);
            if (conveyor.content.unlockedHost() || unlocks[0] != 0
                    || Core.settings.getInt("req-conveyor-copper") != 3
                    || remote.info.items.get(Items.copper) != 0 || session.core().items.get(Items.copper) != 0) {
                throw new AssertionError("Partial stock research consumed or persisted the wrong resources");
            }

            Fi partial = output.child("serpulo-partial");
            session.save(partial.child(world.name()));
            Core.settings.forceSave();
            output.child("settings.bin").copyTo(partial.child("settings.bin"));

            remote.info.items.set(Items.copper, 1);
            session.core().items.set(Items.copper, 8);
            research = new UpstreamCampaignResearch(Planets.serpulo.techTree);
            int requirement = conveyor.requirements[0].amount;
            int expectedCore = 8 - (requirement - 3 - 1);
            if (!research.spend(conveyor) || !conveyor.content.unlockedHost() || unlocks[0] != 1
                    || research.spend(conveyor) || session.core().items.get(Items.copper) != expectedCore
                    || remote.info.items.get(Items.copper) != 0) {
                throw new AssertionError("Completed research did not use other sectors before the live core");
            }
            Core.settings.forceSave();
            Settings readback = new Settings();
            readback.setDataDirectory(output);
            readback.load();
            if (!readback.getBool("conveyor-unlocked") || readback.getInt("req-conveyor-copper") != requirement) {
                throw new AssertionError("Original Arc settings lost completed research");
            }
            System.out.println("UPSTREAM_CAMPAIGN_RESEARCH_REFERENCE blocked=frozenForest partial=3/"
                + requirement + " liveCopper=" + expectedCore + " unlocks=1");
            verifySurplusResearch(session, remote, research);
            verifyPresetAutoUnlock(session, current, frozenForest, world);
        } finally {
            session.shutdown();
        }
    }

    private static void verifyNativeCampaignReload(Fi world) {
        if (!mindustry.io.SaveIO.isSaveValid(world)) {
            throw new AssertionError("The campaign fixture must be a valid stock sector save");
        }
        var panel = new UpstreamNativeSaveSlots();
        panel.show(Vars.saveDirectory, world, true);
        if (!panel.labels().equals(java.util.List.of("Reload current sector"))) {
            throw new AssertionError("Campaign Load must offer the active stock sector only");
        }
        panel.input(1, -1);
        var load = panel.input(0, 240 | (128 << 16));
        if (load == null || load.picked() || !load.file().equals(world)) {
            throw new AssertionError("Confirmed campaign reload did not select its original slot");
        }
        System.out.println("UPSTREAM_NATIVE_LOAD_CAMPAIGN slots=1 confirmed=campaign");
    }

    private static void verifyNativePartialResearch(TechNode conveyor) throws Exception {
        var sessionMenu = new UpstreamNativeSessionMenu(new UpstreamNativeTextEntry()::request);
        sessionMenu.show(false, true, false, false);
        sessionMenu.input(0, 160 | (191 << 16));
        if (!sessionMenu.open() || sessionMenu.takeAction() != null) {
            throw new AssertionError("Campaign research must stay in native Session");
        }
        sessionMenu.input(2, -1);
        if (!sessionMenu.open()) throw new AssertionError("Back must restore Session");
        sessionMenu.input(1 << 4, -1);
        sessionMenu.input(0, 160 | (112 << 16));
        var controls = sessionMenu.controls();
        boolean oldLeftHanded = controls.leftHanded();
        try {
            sessionMenu.input(1, -1);
            if (controls.leftHanded() == oldLeftHanded || sessionMenu.takeAction() != null) {
                throw new AssertionError("Controls must remain reachable after closing Research");
            }
        } finally {
            if (controls.leftHanded() != oldLeftHanded) controls.activate(0);
        }

        var panel = new UpstreamNativeResearch();
        panel.show(Planets.serpulo.techTree);
        String expected = conveyor.content.localizedName;
        for (int count = 0; count < 30; count++) {
            var page = panel.page();
            if (expected.equals(page.rows().get(page.focus()))) break;
            panel.input(1 << 7, -1);
        }
        var catalog = panel.page();
        if (!expected.equals(catalog.rows().get(catalog.focus()))) {
            throw new AssertionError("Could not find the stock Conveyor through the native tree");
        }
        int row = catalog.focus();
        panel.input(0, 160 | ((62 + row * 26) << 16));
        var detail = panel.page();
        if (!expected.equals(detail.title()) || !detail.research()
                || detail.rows().stream().noneMatch(line -> line.contains("(+3)"))) {
            throw new AssertionError("Native research omitted the actual three available copper");
        }
        var offline = Vars.net;
        var provider = (Net.NetProvider)Proxy.newProxyInstance(Net.NetProvider.class.getClassLoader(),
            new Class<?>[]{Net.NetProvider.class}, (proxy, method, args) -> null);
        try {
            Vars.net = new Net(provider);
            Vars.net.setClientConnected();
            panel.input(1, -1);
            if (panel.page().research() || panel.takeChange() || Core.settings.getInt("req-conveyor-copper") != 0) {
                throw new AssertionError("A joined client cannot spend the host's campaign inventory");
            }
            Vars.net = new Net(provider);
            Vars.net.host(6567);
            if (!Vars.net.server() || Vars.net.client() || !panel.page().research()) {
                throw new AssertionError("A campaign host must retain its stock research authority");
            }
            panel.input(1, -1);
        } finally {
            Vars.net = offline;
        }
        if (!panel.takeChange()) throw new AssertionError("Native research did not request a campaign save");
        panel.input(0, 200 | (226 << 16));
        if (panel.takeChange()) throw new AssertionError("Empty material stocks should not report another contribution");
        panel.input(2, -1);
        var restored = panel.page();
        if (!catalog.equals(restored)) throw new AssertionError("Back did not restore the selected tech node");
        panel.input(0, 200 | (226 << 16));
        if (!panel.takeDatabaseRequest() || !panel.open() || !restored.equals(panel.page())) {
            throw new AssertionError("Database must open without losing the research selection");
        }
        System.out.println("UPSTREAM_NATIVE_RESEARCH_FLOW touch=detail buttons=spend partial=stock save=requested back=retained");
    }

    private static void verifySurplusResearch(UpstreamSinglePlayerSession session, Sector remote,
                                              UpstreamCampaignResearch previous) {
        if (previous.available(Items.copper) != session.core().items.get(Items.copper)) {
            throw new AssertionError("The same research menu retained pre-contribution totals");
        }

        var junction = Blocks.junction.techNode;
        int cost = junction.requirements[0].amount;
        int before = cost * 3;
        remote.info.items.set(Items.copper, before);
        int liveCopper = session.core().items.get(Items.copper);
        var research = new UpstreamCampaignResearch(Planets.serpulo.techTree);
        if (!research.spend(junction) || !junction.content.unlockedHost()
                || remote.info.items.get(Items.copper) != before - cost
                || session.core().items.get(Items.copper) != liveCopper
                || research.available(Items.copper) != before - cost + liveCopper) {
            throw new AssertionError("Stock research did not debit a surplus remote base exactly once");
        }
        System.out.println("UPSTREAM_RESEARCH_SURPLUS remoteBefore=" + before + " spent=" + cost
            + " remoteAfter=" + (before - cost) + " liveUnchanged=" + liveCopper);
    }

    private static void verifyPresetAutoUnlock(UpstreamSinglePlayerSession session, Sector current,
                                               TechNode frozenForest, Fi world) throws Exception {
        var router = Blocks.router.techNode;
        for (var required : router.requirements) {
            session.core().items.set(required.item, required.amount);
        }
        if (!new UpstreamCampaignResearch(Planets.serpulo.techTree).spend(router) || !router.content.unlockedHost()) {
            throw new AssertionError("Could not research " + router.content.name);
        }
        if (frozenForest.content.unlockedHost() || current.info.wasCaptured || Vars.state.rules.winWave <= 0) {
            throw new AssertionError("Frozen Forest unlocked before the stock sector-complete objective");
        }
        Vars.state.wave = Vars.state.rules.winWave;
        session.stepSimulation(0f, 0f);
        if (!current.info.wasCaptured || !frozenForest.content.unlockedHost()
                || !Core.settings.getBool(frozenForest.content.name + "-unlocked")) {
            throw new AssertionError("Frozen Forest did not automatically unlock after capture and research");
        }
        session.save(world);
        Sector forest = SectorPresets.frozenForest.sector;
        var slot = session.campaignSlots(session.sectorSaves(), current).stream()
            .filter(candidate -> candidate.sector == forest && candidate.origin == current)
            .findFirst().orElseThrow();
        var cost = UpstreamCampaignLoadout.prepare(current, forest).cost();
        cost.each(session.core().items::add);
        session.save(world);
        session.launchNewSector(current, forest, slot.file, UpstreamCampaignLoadout.prepare(current, forest));
        if (Vars.state.rules.sector != forest || forest.info.origin != current || session.core() == null
                || !forest.hasBase() || Vars.world.width() != forest.preset.generator.map.width) {
            throw new AssertionError("The newly unlocked original Frozen Forest did not launch");
        }
        System.out.println("UPSTREAM_CAMPAIGN_RESEARCH_PROGRESSION captured=groundZero autoUnlocked=frozenForest launched=64");
    }

    private static void verifyErekir(Fi fixtures, Fi output) throws Exception {
        Fi slot = stage(fixtures, output, "erekir", "sector-erekir-10.msav");
        var session = create(fixtures, output);
        try {
            var sector = SectorPresets.onset.sector;
            var duct = Blocks.duct.techNode;
            if (new UpstreamCampaignResearch(Planets.erekir.techTree).selectable(duct)) {
                throw new AssertionError("Duct research is available without the upstream On Planet objective");
            }
            if (session.sectorSaves().stream().noneMatch(save -> save.sector == sector)
                    || !session.start(null, slot, "research-fixture", sector)) {
                throw new AssertionError("Could not open the stock Onset sector");
            }

            var research = new UpstreamCampaignResearch(Planets.erekir.techTree);
            int initial = research.available(Items.beryllium);
            if (!research.selectable(duct) || initial != 8 || !research.spend(duct)
                    || !duct.content.unlockedHost() || session.core().items.get(Items.beryllium) != 4) {
                throw new AssertionError("Duct selectable=" + research.selectable(duct) + " initial=" + initial
                    + " remaining=" + session.core().items.get(Items.beryllium) + " cost=" + duct.requirements[0].amount
                    + " unlocked=" + duct.content.unlockedHost());
            }
            session.save(slot);
            Core.settings.forceSave();
            System.out.println("UPSTREAM_CAMPAIGN_RESEARCH_REFERENCE tree=erekir unlocked=duct beryllium=4");
        } finally {
            session.shutdown();
        }
    }

    private static Fi stage(Fi fixtures, Fi output, String planet, String name) {
        output.mkdirs();
        fixtures.child(planet + "-settings.bin").copyTo(output.child("settings.bin"));
        Fi slot = output.child("saves").child(name);
        fixtures.child(name).copyTo(slot);
        return slot;
    }

    private static UpstreamSinglePlayerSession create(Fi fixtures, Fi output) {
        Core.assets = null;
        return UpstreamSinglePlayerSession.create(output, "en", fixtures.child("planets"),
            UpstreamSinglePlayerSession.loadSettings(output), fixtures.child("maps"));
    }

    private static void giveRemoteBase(Saves saves, Sector sector, int copper) {
        sector.save = saves.new SaveSlot(saves.getSectorFile(sector));
        sector.info.hasCore = true;
        sector.info.waves = false;
        sector.info.attack = false;
        sector.info.storageCapacity = 1000;
        sector.info.items.set(Items.copper, copper);
    }
}
