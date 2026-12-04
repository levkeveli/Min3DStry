import mindustry.Vars;
import port.input.LinkedWorldCamera;

import java.util.List;

/** Focus and commands for the bottom-screen Camera panel. */
final class UpstreamNativeCameraMenu {
    enum Action { FACTOR, ZOOM_OUT, ZOOM_IN, RESET, FOLLOW, CORE }
    private static final Action[] rows = Action.values();
    private int focused;
    private boolean open;

    boolean open() {
        return open;
    }

    void show() {
        open = true;
        focused = 0;
    }

    Action input(int pressed, int touch) {
        int x = touch & 0xffff, y = touch >>> 16;
        if ((pressed & 2) != 0 || (touch >= 0 && y >= 216 && x >= 80 && x < 240)) {
            open = false;
            return null;
        }
        int step = ((pressed & (1 << 7)) != 0 ? 1 : 0) - ((pressed & (1 << 6)) != 0 ? 1 : 0);
        focused = Math.floorMod(focused + step, rows.length);
        int offset = y - 54;
        if (touch >= 0 && x >= 8 && x < 312 && offset >= 0 && offset < rows.length * 26 && offset % 26 < 24) {
            focused = offset / 26;
            return rows[focused];
        }
        return (pressed & 1) != 0 ? rows[focused] : null;
    }

    static boolean centreOnCore(LinkedWorldCamera camera) {
        var core = Vars.player == null ? null : Vars.player.team().core();
        if (core == null) return false;
        camera.viewLocation(core.x, core.y);
        return true;
    }

    void draw(UpstreamTerrainRenderProbe target, LinkedWorldCamera camera) {
        boolean hasCore = Vars.player != null && Vars.player.team().core() != null;
        target.linkedSession(List.of(camera.zoom() + "x  /  " + (camera.following() ? "Follow" : "Free"),
            "Zoom out", "Zoom in", "Reset 1x", "Follow player", hasCore ? "Centre on core" : "No allied core"),
            "Camera", "", focused, false, false, "", false);
    }
}
