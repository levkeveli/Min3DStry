import java.util.List;

import mindustry.Vars;
import mindustry.gen.Building;
import mindustry.gen.Unit;
import mindustry.world.Tile;

/** Bottom-screen details and stock mining actions for the selected World tile. */
final class UpstreamNativeInspectMenu {
    private static final int mineRow = 5;
    private static final int mineY = 54 + mineRow * 26;
    private boolean open;
    private int tileX, tileY;

    boolean open() {
        return open;
    }

    void show(int x, int y) {
        tileX = x;
        tileY = y;
        open = true;
        System.out.println("UPSTREAM_NATIVE_INSPECT open=" + x + "," + y);
    }

    void input(int pressed, int touch) {
        int x = touch & 0xffff, y = touch >>> 16;
        if ((pressed & 2) != 0 || (touch >= 0 && y >= 216 && x >= 80 && x < 240)) {
            open = false;
            return;
        }
        if ((pressed & 1) == 0 && !(touch >= 0 && x >= 8 && x < 312 && y >= mineY && y < mineY + 24)) return;

        var tile = Vars.world.tile(tileX, tileY);
        var unit = Vars.player == null ? null : Vars.player.unit();
        if (miningUnavailable(tile, unit) == null) UpstreamLiveBuildControls.selectMine(unit, tile);
    }

    static boolean discovered(Tile tile) {
        if (tile == null || Vars.player == null) return false;
        var rules = Vars.state.rules;
        if (rules.limitMapArea && Vars.world.getDarkness(tile.x, tile.y) >= 3) return false;
        return !rules.fog || !rules.staticFog
            || (Vars.fogControl != null && Vars.fogControl.isDiscovered(Vars.player.team(), tile.x, tile.y));
    }

    static Building visibleBuilding(Tile tile) {
        if (!discovered(tile) || tile.build == null) return null;
        var building = tile.build;
        if (Vars.state.rules.fog && (Vars.fogControl == null || building.inFogTo(Vars.player.team()))) return null;
        return building;
    }

    static String miningUnavailable(Tile tile, Unit unit) {
        if (tile != null && unit != null && unit.mineTile == tile) return null;
        if (!discovered(tile)) return "Tile is undiscovered";
        if (!inVision(tile)) return "Ore is outside current vision";
        return UpstreamLiveBuildControls.mineUnavailable(unit, tile);
    }

    private static boolean inVision(Tile tile) {
        return !Vars.state.rules.fog || (Vars.fogControl != null
            && Vars.fogControl.isVisibleTile(Vars.player.team(), tile.x, tile.y));
    }

    void draw(UpstreamTerrainRenderProbe target) {
        var tile = Vars.world.tile(tileX, tileY);
        var unit = Vars.player == null ? null : Vars.player.unit();
        boolean known = discovered(tile);
        var building = visibleBuilding(tile);
        var ore = known && inVision(tile) ? tile.wallDrop() : null;
        if (known && ore == null) ore = tile.drop();
        String unavailable = miningUnavailable(tile, unit);
        boolean mining = tile != null && unit != null && unit.mineTile == tile;
        target.linkedSession(List.of("Tile " + tileX + ", " + tileY,
            known ? "Floor: " + tile.floor().localizedName : "Undiscovered terrain",
            building == null ? "No visible building" : building.block.localizedName + " / " + building.team.localized(),
            building == null ? "" : "Health " + Math.round(building.health) + " / " + Math.round(building.maxHealth),
            ore == null ? "No visible ore" : "Ore: " + ore.localizedName,
            mining ? "Stop mining" : unavailable == null ? "Mine" : unavailable),
            "Inspect", "", unavailable == null ? mineRow : -1, false, false, "", false,
            unavailable == null ? -1 : (1 << mineRow) - 1);
    }
}
