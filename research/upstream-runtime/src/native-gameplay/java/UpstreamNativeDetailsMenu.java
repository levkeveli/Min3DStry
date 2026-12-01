import java.util.ArrayList;
import java.util.List;

import arc.math.geom.Rect;
import arc.util.Strings;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.content.StatusEffects;
import mindustry.ctype.UnlockableContent;
import mindustry.gen.Building;
import mindustry.gen.Call;
import mindustry.gen.Groups;
import mindustry.gen.Payloadc;
import mindustry.gen.Unit;
import mindustry.world.Tile;

/** Bottom-screen inspection of a specific visible world object and its stock content. */
final class UpstreamNativeDetailsMenu {
    private static final int terrain = 0, building = 1, unit = 2, targetCount = 3, rowsPerPage = 6;
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private Tile tile;
    private Unit selectedUnit;
    private Building selectedBuilding;
    private UnlockableContent content;
    private List<String> description = List.of();
    private int focus, page;
    private boolean open, showingDetails;

    boolean open() {
        return open;
    }

    void show(Tile tile) {
        this.tile = tile;
        selectedBuilding = UpstreamNativeInspectMenu.visibleBuilding(tile);
        selectedUnit = unitAt(tile);
        focus = selectedUnit != null ? unit : selectedBuilding != null ? building : terrain;
        page = 0;
        showingDetails = false;
        open = true;
    }

    void close() {
        open = showingDetails = false;
        tile = null;
        selectedUnit = null;
        selectedBuilding = null;
        content = null;
        description = List.of();
    }

    void input(int pressed, int touch) {
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        if ((pressed & b) != 0 || (footer && x >= 80 && x < 240)) {
            if (showingDetails) showingDetails = false;
            else close();
            return;
        }
        if (showingDetails) {
            int step = ((pressed & (right | down)) != 0 || (footer && x >= 240) ? 1 : 0)
                - ((pressed & (left | up)) != 0 || (footer && x < 80) ? 1 : 0);
            if (step != 0) page = Math.max(0, Math.min(lastPage(detailRows().size()), page + step));
            return;
        }

        int step = ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0);
        focus = Math.floorMod(focus + step, targetCount);
        int row = (y - 54) / 26;
        boolean touched = touch >= 0 && x >= 8 && x < 312 && y >= 54 && row < targetCount && y < 54 + row * 26 + 24;
        if (touched) focus = row;
        if (!touched && (pressed & a) == 0) return;
        var chosen = availableContent();
        if (chosen != null) {
            content = chosen;
            description = UpstreamCoreDatabaseStats.describe(content);
            if (focus == building && Vars.net.client() && selectedBuilding.team == Vars.player.team()) {
                Call.requestBlockSnapshot(selectedBuilding.pos());
            }
            showingDetails = true;
            page = 0;
            System.out.println("UPSTREAM_NATIVE_INSPECT_DETAIL content=" + content.name);
        }
    }

    private UnlockableContent availableContent() {
        return switch (focus) {
            case terrain -> UpstreamNativeInspectMenu.discovered(tile) ? tile.floor() : null;
            case building -> buildingVisible() ? selectedBuilding.block : null;
            case unit -> unitVisible(selectedUnit) ? selectedUnit.type() : null;
            default -> null;
        };
    }

    private boolean buildingVisible() {
        return selectedBuilding != null && selectedBuilding.isValid()
            && UpstreamNativeInspectMenu.visibleBuilding(tile) == selectedBuilding;
    }

    private static boolean unitVisible(Unit candidate) {
        if (candidate == null || !candidate.isValid() || Vars.player == null) return false;
        return !Vars.state.rules.fog || (Vars.fogControl != null && !candidate.inFogTo(Vars.player.team()));
    }

    static Unit unitAt(Tile tile) {
        if (!UpstreamNativeInspectMenu.discovered(tile)) return null;
        var hitbox = new Rect();
        float x = tile.worldx(), y = tile.worldy(), nearest = Float.POSITIVE_INFINITY;
        Unit found = null;
        for (var candidate : Groups.unit) {
            float distance = candidate.dst2(x, y);
            if (distance >= nearest || !unitVisible(candidate)) continue;
            candidate.hitbox(hitbox);
            if (hitbox.contains(x, y)) {
                found = candidate;
                nearest = distance;
            }
        }
        return found;
    }

    List<String> detailRows() {
        if (content == null || availableContent() != content) return List.of("Selected object is no longer visible");
        List<String> rows = new ArrayList<>();
        if (focus == unit) {
            addUnitRows(rows, selectedUnit);
        } else if (focus == building) {
            addBuildingRows(rows, selectedBuilding);
        } else {
            if (tile.overlay() != Blocks.air) rows.add("Overlay  " + tile.overlay().localizedName);
            var ore = tile.drop();
            if (ore != null) rows.add("Ore  " + ore.localizedName);
        }
        rows.addAll(description);
        return rows;
    }

    private static void addUnitRows(List<String> rows, Unit unit) {
        rows.add(unit.team().localized());
        rows.add(health(unit.health, unit.maxHealth));
        if (unit.shield > 0f) rows.add("Shield  " + amount(unit.shield));
        for (var effect : Vars.content.statusEffects()) {
            if (effect == StatusEffects.none) continue;
            float duration = unit.getDuration(effect);
            if (duration > 0f) {
                rows.add(effect.localizedName + "  " + (effect.permanent || effect.dynamic ? "Active" : amount(duration / 60f) + " s"));
            }
        }
        if (unit.team() != Vars.player.team()) return;
        if (unit.stack().amount > 0) rows.add(unit.item().localizedName + "  " + unit.stack().amount + " carried");
        if (unit instanceof Payloadc carrier) {
            for (var payload : carrier.payloads()) rows.add("Payload  " + payload.content().localizedName);
        }
    }

    private static void addBuildingRows(List<String> rows, Building building) {
        rows.add(building.team.localized());
        rows.add(health(building.health, building.maxHealth));
        if (building.team != Vars.player.team()) return;
        rows.add(building.enabled ? "Enabled" : "Disabled");
        rows.add("Efficiency  " + amount(building.efficiency * 100f) + "%");
        if (building.power != null) rows.add("Power status  " + amount(building.power.status * 100f) + "%");
        if (building.items != null && building.block.isAccessible()) {
            for (var item : Vars.content.items()) {
                int count = building.items.get(item);
                if (count > 0) rows.add(item.localizedName + "  " + count);
            }
        }
        if (building.liquids != null) {
            for (var liquid : Vars.content.liquids()) {
                float stored = building.liquids.get(liquid);
                if (stored > 0f) rows.add(liquid.localizedName + "  " + amount(stored));
            }
        }
        var payload = building.getPayload();
        if (payload != null) rows.add("Payload  " + payload.content().localizedName);
    }

    private static String health(float health, float maxHealth) {
        return "Health  " + Math.round(health) + " / " + Math.round(maxHealth);
    }

    private static String amount(float value) {
        return Strings.autoFixed(value, 1);
    }

    private static int lastPage(int count) {
        return Math.max(0, count - 1) / rowsPerPage;
    }

    void draw(UpstreamTerrainRenderProbe target) {
        if (!showingDetails) {
            boolean hasTerrain = UpstreamNativeInspectMenu.discovered(tile), hasBuilding = buildingVisible(),
                hasUnit = unitVisible(selectedUnit);
            int enabled = (hasTerrain ? 1 << terrain : 0) | (hasBuilding ? 1 << building : 0) | (hasUnit ? 1 << unit : 0);
            target.linkedSession(List.of(hasTerrain ? "Terrain  /  " + tile.floor().localizedName : "Undiscovered terrain",
                hasBuilding ? "Building  /  " + selectedBuilding.block.localizedName : "No visible building",
                hasUnit ? "Unit  /  " + selectedUnit.type().localizedName : "No visible unit"),
                "Inspect details", "", focus, false, false, "", false, enabled);
            return;
        }
        List<String> rows = detailRows();
        if (rows.isEmpty()) rows = List.of("No details available");
        int last = lastPage(rows.size());
        page = Math.min(page, last);
        int start = page * rowsPerPage;
        String title = content.localizedName + "  " + (page + 1) + "/" + (last + 1);
        target.linkedSession(rows.subList(start, Math.min(start + rowsPerPage, rows.size())),
            title, "", -1, page > 0, page < last, "", false);
    }
}
