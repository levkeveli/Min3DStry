import arc.math.Mathf;
import mindustry.Vars;
import port.input.Arm11HidInput;
import port.input.LinkedWorldCamera;
import port.input.SelectGesture;

/** Independent map camera. Selecting View only changes the linked world camera. */
final class UpstreamLinkedMap {
    private final UpstreamMinimapView map = new UpstreamMinimapView();
    private int x, y;
    private int refresh;

    boolean open() {
        return map.open();
    }

    void open(float playerX, float playerY) {
        x = Mathf.clamp(Math.round(playerX / Vars.tilesize), 0, Vars.world.width() - 1);
        y = Mathf.clamp(Math.round(playerY / Vars.tilesize), 0, Vars.world.height() - 1);
        map.openView(Vars.world.width(), Vars.world.height(), x + 0.5f, y + 0.5f);
        refresh = 0;
        System.out.println("UPSTREAM_LINKED_MAP open=true factor=" + map.zoom());
    }

    void close() {
        map.close();
        System.out.println("UPSTREAM_LINKED_MAP open=false factor=" + map.zoom());
    }

    void input(SelectGesture.Sample result, int touch, float seconds, LinkedWorldCamera camera) {
        int pressed = result.pressed();
        if ((pressed & (1 << 1)) != 0) {
            close();
            return;
        }
        int px = touch < 0 ? -1 : touch & 0xffff;
        int py = touch < 0 ? -1 : touch >>> 16;
        if ((pressed & 1) != 0 || (py >= 216 && px >= 0 && px < 80)) {
            camera.viewLocation(x * Vars.tilesize, y * Vars.tilesize);
            close();
            return;
        }
        if (py >= 216 && px >= 240) {
            close();
            return;
        }
        int zoom = result.zoomStep();
        if ((pressed & SelectGesture.L) != 0) zoom--;
        if ((pressed & SelectGesture.R) != 0) zoom++;
        if (zoom != 0) {
            map.zoomBy(zoom > 0 ? 1.5f : 1f / 1.5f);
            System.out.println("UPSTREAM_LINKED_MAP_ZOOM factor=" + map.zoom());
        }
        if (px >= 0 && py >= LinkedWorldCamera.BOTTOM_TOP && py < 216) {
            int tx = (int)Math.floor(((px + 0.5f) / 0.8f - map.x()) / map.width() * Vars.world.width());
            int ty = (int)Math.floor((1f - ((py - 24 + 0.5f) / 0.8f - map.y()) / map.height())
                * Vars.world.height());
            if (tx >= 0 && tx < Vars.world.width() && ty >= 0 && ty < Vars.world.height()) {
                x = tx;
                y = ty;
            }
        }
        x = Mathf.clamp(x + bit(pressed, 4) - bit(pressed, 5), 0, Vars.world.width() - 1);
        y = Mathf.clamp(y + bit(pressed, 6) - bit(pressed, 7), 0, Vars.world.height() - 1);
        int axes = Arm11HidInput.axes();
        float panX = (byte)(axes >> 16) / 127f;
        float panY = (byte)(axes >> 24) / 127f;
        if (panX * panX + panY * panY > 0.04f) map.move(-panX * 180f * seconds, panY * 180f * seconds);
    }

    void draw(UpstreamTerrainRenderProbe target) {
        if (refresh++ % 60 == 0) {
            var pixels = UpstreamMinimap.sample(128);
            if (pixels != null) target.uploadFullscreenMinimap(pixels, 128);
        }
        float markX = map.x() + (x + 0.5f) * map.width() / Vars.world.width();
        float markY = map.y() + (1f - (y + 0.5f) / Vars.world.height()) * map.height();
        target.drawMinimapAt(map.x(), map.y(), map.width(), map.height());
        target.linkedMapControls(markX, markY);
    }

    private static int bit(int mask, int bit) {
        return (mask >>> bit) & 1;
    }
}
