import arc.Core;
import arc.graphics.g2d.Draw;
import mindustry.Vars;
import mindustry.world.Tile;
import mindustry.world.blocks.defense.turrets.BaseTurret;

/** Routes the native Inspect cursor to the stock selected-turret range draw. */
final class UpstreamNativeRangeOverlay {
    private static final String setting = "new3ds-show-turret-ranges";

    private UpstreamNativeRangeOverlay() {}

    static boolean enabled() {
        return Core.settings == null || Core.settings.getBool(setting, true);
    }

    static void toggle() {
        if (Core.settings == null) return;
        Core.settings.put(setting, !enabled());
        Core.settings.forceSave();
        System.out.println("UPSTREAM_NATIVE_TURRET_RANGES enabled=" + enabled());
    }

    static void draw(Tile tile) {
        if (!enabled()) return;
        var building = UpstreamNativeInspectMenu.visibleBuilding(tile);
        if (!(building instanceof BaseTurret.BaseTurretBuild) || building.team != Vars.player.team()) return;
        try {
            building.drawSelect();
        } finally {
            Draw.reset();
        }
    }
}
