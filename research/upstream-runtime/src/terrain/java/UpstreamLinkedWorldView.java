import arc.Core;
import arc.files.Fi;
import arc.math.Mathf;
import mindustry.Vars;
import mindustry.world.Tiles;
import port.input.Arm11HidInput;
import port.input.LinkedWorldCamera;
import port.input.SelectGesture;

/** Linked camera during the staged native UI rollout. */
final class UpstreamLinkedWorldView {
    private static final String zoomSetting = "new3ds-world-magnification";
    private static final int right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private static final int dpad = left | right | up | down;
    private final SelectGesture select = new SelectGesture();
    private final LinkedWorldCamera camera = new LinkedWorldCamera(Vars.tilesize);
    private final UpstreamLinkedMap map = new UpstreamLinkedMap();
    private boolean restored;
    private boolean previousPanel;
    private boolean previousMap;
    private boolean reportedFrame;
    private float presentedZoom;
    private boolean requireNeutralStick;
    private long previousInputTime;
    private long nextCursorRepeat;
    private int heldCursorDirections;
    private int suppressedCursorDirections;
    private LinkedWorldCamera.View drawn;
    private Tiles worldTiles;
    private int cursorX = -1, cursorY = -1;

    static UpstreamLinkedWorldView activate() {
        var flag = new Fi("/3ds/min3dstry/native-view.txt");
        return flag.exists() && !flag.isDirectory() ? new UpstreamLinkedWorldView() : null;
    }

    SelectGesture.Sample input(boolean panel, int touch, long now) {
        boolean mapOpen = map.open();
        boolean changed = previousPanel != panel || previousMap != mapOpen;
        var result = select.update(Arm11HidInput.held(), Arm11HidInput.pressed(), Arm11HidInput.released(),
            !panel, changed, false);
        previousPanel = panel;
        previousMap = mapOpen;
        float seconds = Math.min(0.05f, Math.max(0f, (now - previousInputTime) / 1_000_000_000f));
        previousInputTime = now;
        if (changed || panel || mapOpen) {
            drawn = null;
            requireNeutralStick = true;
            heldCursorDirections = 0;
            suppressedCursorDirections = result.held() & dpad;
        }
        if (panel) return result;
        if (result.toggleMap() && Vars.player != null) {
            if (mapOpen) {
                map.close();
                reportMapReturn();
            } else {
                map.open(Vars.player.x(), Vars.player.y());
            }
            drawn = null;
            return result;
        }
        if (mapOpen) {
            if (!changed) map.input(result, touch, seconds, camera);
            if (!map.open()) reportMapReturn();
            return result;
        }
        if (changed) return result;

        int direction = result.zoomStep();
        if (touch >= 0 && drawn != null) {
            int x = touch & 0xffff;
            int y = touch >>> 16;
            if (y >= 192 && y < 216 && x < 80) {
                camera.follow();
                requireNeutralStick = true;
            } else if (y >= 192 && y < 216 && x >= 232) {
                if (direction == 0 && x < 256) direction = -1;
                if (direction == 0 && x >= 296) direction = 1;
            } else if (direction == 0 && !result.toggleMap()) {
                var picked = drawn.touchTile(x, y, Vars.world.width(), Vars.world.height());
                if (picked != null) setCursor(picked.x(), picked.y());
            }
        }
        if (direction != 0) {
            restore();
            camera.stepZoom(direction);
            if (Core.settings != null && Core.settings.getFloat(zoomSetting, 1f) != camera.zoom()) {
                Core.settings.put(zoomSetting, camera.zoom());
                Core.settings.forceSave();
            }
            var view = camera.snapshot();
            System.out.println("UPSTREAM_LINKED_WORLD_ZOOM factor=" + camera.zoom()
                + " span=" + view.width() / Vars.tilesize + "x" + view.height() / Vars.tilesize);
        }
        if (drawn != null && !result.toggleMap()) {
            panFromStick(seconds);
            moveCursor(result, now);
        }
        return result;
    }

    private void reportMapReturn() {
        System.out.println("UPSTREAM_LINKED_MAP_RETURN worldFactor=" + camera.zoom());
    }

    private void panFromStick(float seconds) {
        int axes = Arm11HidInput.axes();
        float x = (byte)(axes >> 16) / 127f;
        float y = (byte)(axes >> 24) / 127f;
        float length = (float)Math.sqrt(x * x + y * y);
        if (length <= 0.2f) {
            requireNeutralStick = false;
            return;
        }
        if (requireNeutralStick) return;
        float speed = 160f * seconds * (Math.min(1f, length) - 0.2f) / (0.8f * length);
        camera.pan(x * speed, y * speed, Vars.world.width(), Vars.world.height());
    }

    private void moveCursor(SelectGesture.Sample input, long now) {
        suppressedCursorDirections &= input.held();
        int held = input.held() & dpad & ~suppressedCursorDirections;
        int pressed = input.pressed() & dpad & ~suppressedCursorDirections;
        int move = 0;
        if (held != heldCursorDirections) {
            heldCursorDirections = held;
            nextCursorRepeat = now + 330_000_000L;
            move = pressed;
        } else if (held != 0 && now >= nextCursorRepeat) {
            nextCursorRepeat = now + 105_000_000L;
            move = held;
        }
        int dx = ((move & right) != 0 ? 1 : 0) - ((move & left) != 0 ? 1 : 0);
        int dy = ((move & up) != 0 ? 1 : 0) - ((move & down) != 0 ? 1 : 0);
        if (dx != 0 || dy != 0) {
            setCursor(Mathf.clamp(cursorX + dx, 0, Vars.world.width() - 1),
                Mathf.clamp(cursorY + dy, 0, Vars.world.height() - 1));
        }
    }

    private void setCursor(int x, int y) {
        if (cursorX == x && cursorY == y) return;
        cursorX = x;
        cursorY = y;
        System.out.println("UPSTREAM_LINKED_WORLD_CURSOR x=" + x + " y=" + y + " factor=" + camera.zoom());
    }

    LinkedWorldCamera.View view(float x, float y) {
        restore();
        if (worldTiles != Vars.world.tiles) {
            worldTiles = Vars.world.tiles;
            if (map.open()) map.close();
            camera.follow();
            cursorX = cursorY = -1;
        }
        camera.followPlayer(x, y);
        if (cursorX < 0 || cursorX >= Vars.world.width() || cursorY >= Vars.world.height()) {
            cursorX = Mathf.clamp(Math.round(x / Vars.tilesize), 0, Vars.world.width() - 1);
            cursorY = Mathf.clamp(Math.round(y / Vars.tilesize), 0, Vars.world.height() - 1);
        }
        drawn = camera.snapshot();
        return drawn;
    }

    float zoom() {
        return camera.zoom();
    }

    boolean following() {
        return camera.following();
    }

    boolean mapOpen() {
        return map.open();
    }

    void drawControls(UpstreamTerrainRenderProbe target) {
        if (map.open()) map.draw(target);
        else target.linkedWorldControls(this);
    }

    int cursorX() {
        return cursorX;
    }

    int cursorY() {
        return cursorY;
    }

    void frameDrawn() {
        if (!reportedFrame) {
            reportedFrame = true;
            System.out.println("UPSTREAM_LINKED_WORLD_READY top=400x240 bottom=320x192 factor=" + camera.zoom());
        }
        if (presentedZoom != camera.zoom()) {
            presentedZoom = camera.zoom();
            System.out.println("UPSTREAM_LINKED_WORLD_PRESENT factor=" + presentedZoom);
        }
    }

    private void restore() {
        if (!restored && Core.settings != null) {
            camera.restoreZoom(Core.settings.getFloat(zoomSetting, 1f));
            restored = true;
        }
    }
}
