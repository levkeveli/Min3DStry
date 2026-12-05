import java.util.ArrayList;
import java.util.List;

import arc.Events;
import arc.struct.Seq;
import arc.util.Strings;
import mindustry.Vars;
import mindustry.entities.Units;
import mindustry.game.EventType.Trigger;
import mindustry.gen.Building;
import mindustry.type.Planet;
import mindustry.type.Sector;
import mindustry.type.SectorPreset;
import mindustry.world.blocks.campaign.Accelerator;
import mindustry.world.blocks.campaign.Accelerator.AcceleratorBuild;

/** Controller and touch navigation for the stock accelerator destination rules. */
final class UpstreamNativeAcceleratorMenu {
    record Request(AcceleratorBuild source, Sector origin, Sector destination) {
        boolean available(Building visible) {
            return visible == source && Vars.state.rules.sector == origin && sourceAvailable(source)
                && eligible(origin, launchCandidates(source, origin), destination);
        }
    }

    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private static final int pageSize = 6, rowTop = 54, rowHeight = 26;
    private AcceleratorBuild source;
    private Sector origin;
    private List<Sector> destinations = List.of();
    private Request request;
    private int focus;
    private boolean confirming, confirmFocused;
    private String notice;

    static boolean sourceAvailable(AcceleratorBuild accelerator) {
        return Vars.player != null && !Vars.player.dead() && Units.canInteract(Vars.player, accelerator)
            && accelerator.canLaunch();
    }

    boolean open() {
        return source != null;
    }

    void close() {
        source = null;
        request = null;
    }

    void show(AcceleratorBuild accelerator) {
        if (!sourceAvailable(accelerator)) return;
        source = accelerator;
        origin = Vars.state.rules.sector;
        if (origin == null) {
            close();
            return;
        }
        var candidates = launchCandidates(accelerator, origin);
        Sector first = null;
        // Pinned PlanetDialog.showPlanetLaunch highlights and unlocks the sole target's starting preset.
        if (candidates.size == 1 && !candidates.first().removed) {
            first = candidates.first().getStartSector();
            if (first != null && first.preset != null) first.preset.unlock();
        }
        var eligible = new ArrayList<Sector>();
        for (var planet : Vars.content.planets()) {
            if (!selectable(origin, candidates, planet)) continue;
            for (var sector : planet.sectors) {
                if (landable(sector)) eligible.add(sector);
            }
        }
        destinations = eligible;
        focus = Math.max(0, destinations.indexOf(first));
        request = null;
        confirming = confirmFocused = false;
        notice = destinations.isEmpty() ? "No eligible destinations" : "";
        Events.fire(Trigger.acceleratorUse);
    }

    Request takeRequest() {
        var selected = request;
        request = null;
        return selected;
    }

    private static Seq<Planet> launchCandidates(AcceleratorBuild source, Sector origin) {
        var configured = ((Accelerator)source.block).launchCandidates;
        return configured == null ? origin.planet.launchCandidates : configured;
    }

    private static boolean selectable(Sector origin, Seq<Planet> candidates, Planet planet) {
        return !planet.removed && (candidates.contains(planet, true)
            || planet == origin.planet && planet.allowSelfSectorLaunch);
    }

    private static boolean eligible(Sector origin, Seq<Planet> candidates, Sector sector) {
        return selectable(origin, candidates, sector.planet) && landable(sector);
    }

    // The planetLaunch branch of pinned v160.8 PlanetDialog.canSelect.
    private static boolean landable(Sector sector) {
        if (sector.hasBase() || sector.preset != null && sector.preset.addStartingItems) return false;
        if (sector.planet.generator == null || sector.isShielded()) return false;
        if (sector.id == sector.planet.startSector) return true;
        if (sector.preset != null && sector.preset.requireUnlock) {
            var node = sector.preset.techNode;
            return sector.preset.unlocked() || node == null || node.parent == null
                || node.parent.content.unlocked()
                && (!(node.parent.content instanceof SectorPreset parent) || parent.sector.hasBase());
        }
        return sector.planet.generator.allowAcceleratorLanding(sector);
    }

    void input(int pressed, int touch, Building visible) {
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        if ((pressed & b) != 0 || footer && x >= 80 && x < 240) {
            if (confirming) confirming = false;
            else close();
            return;
        }
        if (destinations.isEmpty()) return;
        if (confirming) {
            confirm(pressed, touch, visible);
            return;
        }
        int first = focus / pageSize * pageSize;
        int pageStep = ((pressed & right) != 0 || footer && x >= 240 ? 1 : 0)
            - ((pressed & left) != 0 || footer && x < 80 ? 1 : 0);
        if (pageStep != 0) {
            focus = Math.max(0, Math.min((destinations.size() - 1) / pageSize, first / pageSize + pageStep)) * pageSize;
            return;
        }
        int step = ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0);
        focus = Math.floorMod(focus + step, destinations.size());
        int row = (y - rowTop) / rowHeight;
        boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= rowTop && row < pageSize
            && first + row < destinations.size() && y < rowTop + row * rowHeight + 24;
        if (hit) focus = first + row;
        if (hit || (pressed & a) != 0) {
            confirming = true;
            confirmFocused = false;
        }
    }

    private void confirm(int pressed, int touch, Building visible) {
        if ((pressed & left) != 0) confirmFocused = false;
        if ((pressed & right) != 0) confirmFocused = true;
        int x = touch & 0xffff, y = touch >>> 16;
        boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= 110 && y < 150;
        if (hit) confirmFocused = x >= 160;
        if (!hit && (pressed & a) == 0) return;
        confirming = false;
        if (!confirmFocused) return;
        var selected = new Request(source, origin, destinations.get(focus));
        if (!selected.available(visible)) {
            notice = "Launch is no longer available";
            return;
        }
        close();
        request = selected;
    }

    void draw(UpstreamTerrainRenderProbe target) {
        int first = focus / pageSize * pageSize;
        var rows = new ArrayList<String>();
        for (int i = first; i < Math.min(first + pageSize, destinations.size()); i++) {
            rows.add(label(destinations.get(i)));
        }
        target.linkedSession(rows, "Accelerator  /  Destination", notice, focus - first, first != 0,
            first + pageSize < destinations.size(), confirming ? "Launch to " + label(destinations.get(focus)) + "?" : "",
            confirmFocused);
    }

    private static String label(Sector sector) {
        return Strings.stripColors(sector.planet.localizedName + "  /  " + sector.name());
    }
}
