import java.util.List;
import java.util.function.BiFunction;

import mindustry.Vars;
import mindustry.gen.Building;
import mindustry.gen.Unit;
import mindustry.world.Tile;

/** Native control actions keep possession, payload entry, and respawn separate. */
final class UpstreamNativePossessionMenu {
    private static final int take = 1, leave = 2, payloads = 3, ping = 4, pingText = 5;
    private final UpstreamPlayerControl controller = new UpstreamPlayerControl();
    private boolean open;
    private int focus;

    boolean open() {
        return open;
    }

    void show() {
        open = true;
        focus = take;
    }

    void close() {
        open = false;
    }

    boolean input(int pressed, int touch, Tile tile, Building visible, BiFunction<String, Integer, String> editor) {
        return input(pressed, touch, tile, visible, UpstreamNativeTextEntry.immediate(editor));
    }

    boolean input(int pressed, int touch, Tile tile, Building visible, UpstreamNativeTextEntry.Editor editor) {
        int x = touch & 0xffff, y = touch >>> 16;
        if ((pressed & 2) != 0 || (touch >= 0 && y >= 216 && x >= 80 && x < 240)) {
            close();
            return false;
        }
        int step = ((pressed & (1 << 7)) != 0 ? 1 : 0) - ((pressed & (1 << 6)) != 0 ? 1 : 0);
        focus = take + Math.floorMod(focus + step - take, pingText);
        int row = (y - 54) / 26;
        boolean tapped = touch >= 0 && x >= 8 && x < 312 && row >= take && row <= pingText && y < 54 + row * 26 + 24;
        if (tapped) focus = row;
        if (!tapped && (pressed & 1) == 0) return false;

        if (focus == take) {
            var target = targetAt(tile, visible);
            if (target != null) UpstreamPlayerControl.take(target);
        } else if (focus == leave) {
            UpstreamPlayerControl.leavePossession();
        } else if (focus == ping) {
            UpstreamNativePing.send(tile, null);
        } else if (focus == pingText) {
            UpstreamNativePing.editAndSend(tile, editor);
        } else {
            return true;
        }
        return false;
    }

    private Unit targetAt(Tile tile, Building visible) {
        return UpstreamNativeInspectMenu.discovered(tile) ? controller.targetAt(tile.worldx(), tile.worldy(), visible) : null;
    }

    void draw(UpstreamTerrainRenderProbe renderer, Tile tile, Building visible) {
        var unit = Vars.player == null || Vars.player.dead() ? null : Vars.player.unit();
        var target = targetAt(tile, visible);
        boolean canLeave = UpstreamPlayerControl.canLeavePossession();
        String takeLabel = !Vars.state.rules.possessionAllowed ? "Possession is disabled"
            : target == null ? "No eligible allied unit or turret" : "Possess " + UpstreamPlayerControl.localizedName(target);
        int enabled = 1 | (1 << payloads);
        if (target != null) enabled |= 1 << take;
        if (canLeave) enabled |= 1 << leave;
        if (UpstreamNativePing.available(tile)) enabled |= (1 << ping) | (1 << pingText);
        renderer.linkedSession(List.of(unit == null ? "No controlled unit" : "Controlling " + UpstreamPlayerControl.localizedName(unit),
            takeLabel, canLeave ? "Leave possession" : "No releasable possession", "Payloads", "Ping tile", "Ping with text"),
            "Control", "", focus, false, false, "", false, enabled);
    }
}
