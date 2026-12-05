import java.util.List;
import java.util.function.BiFunction;
import java.util.function.IntSupplier;

import arc.Core;
import arc.math.Mathf;
import arc.struct.FloatSeq;
import mindustry.Vars;
import port.input.Arm11HidInput;
import port.input.LinkedWorldCamera;
import port.input.SelectGesture;

/** Independent map camera with a View action for the linked world camera. */
final class UpstreamLinkedMap {
    private static final int optionCount = 6;
    private final UpstreamMinimapView map = new UpstreamMinimapView();
    private int x, y;
    private final FloatSeq pingMarkers = new FloatSeq();
    private final UpstreamNativeTextEntry.Editor editor;
    private final boolean editorOverview;
    private int refresh, optionFocus;
    private boolean options;

    UpstreamLinkedMap(BiFunction<String, Integer, String> editor) {
        this(UpstreamNativeTextEntry.immediate(editor));
    }

    UpstreamLinkedMap(UpstreamNativeTextEntry.Editor editor) {
        this(editor, false);
    }

    private UpstreamLinkedMap(UpstreamNativeTextEntry.Editor editor, boolean editorOverview) {
        this.editor = editor;
        this.editorOverview = editorOverview;
    }

    static UpstreamLinkedMap editorOverview() {
        return new UpstreamLinkedMap(null, true);
    }

    float zoomFactor() {
        return map.zoom();
    }

    boolean open() {
        return map.open();
    }

    boolean optionsOpen() {
        return options;
    }

    void open(float playerX, float playerY) {
        options = false;
        centre(playerX, playerY);
        // The editor overview uploads once per visit, including after map edits.
        refresh = 0;
        System.out.println("UPSTREAM_LINKED_MAP open=true factor=" + map.zoom());
    }

    private void centre(float playerX, float playerY) {
        x = Mathf.clamp(Math.round(playerX / Vars.tilesize), 0, Vars.world.width() - 1);
        y = Mathf.clamp(Math.round(playerY / Vars.tilesize), 0, Vars.world.height() - 1);
        map.openView(Vars.world.width(), Vars.world.height(), x + 0.5f, y + 0.5f);
    }

    void close() {
        options = false;
        map.close();
        System.out.println("UPSTREAM_LINKED_MAP open=false factor=" + map.zoom());
    }

    void input(SelectGesture.Sample result, int touch, float seconds, LinkedWorldCamera camera) {
        input(result, touch, seconds, camera, Arm11HidInput::axes);
    }

    LinkedWorldCamera.TileTarget input(SelectGesture.Sample result, int touch, float seconds,
                                       LinkedWorldCamera camera, IntSupplier readAxes) {
        int pressed = result.pressed();
        if (options) {
            optionsInput(pressed, touch);
            return null;
        }
        if ((pressed & (1 << 1)) != 0) {
            close();
            return null;
        }
        int px = touch < 0 ? -1 : touch & 0xffff;
        int py = touch < 0 ? -1 : touch >>> 16;
        if ((pressed & 1) != 0 || (py >= 216 && px >= 0 && px < 80)) {
            camera.viewLocation(x * Vars.tilesize, y * Vars.tilesize);
            close();
            return new LinkedWorldCamera.TileTarget(x, y);
        }
        if (py >= 216 && px >= 240) {
            close();
            return null;
        }
        if (!editorOverview && ((pressed & (1 << 10)) != 0 || (py >= 216 && px >= 80 && px < 160))) {
            UpstreamNativePing.send(Vars.world.tile(x, y), null);
            return null;
        }
        if (!editorOverview && ((pressed & (1 << 11)) != 0 || (py >= 216 && px >= 160 && px < 240))) {
            options = true;
            optionFocus = 0;
            System.out.println("UPSTREAM_LINKED_MAP_OPTIONS open=true");
            return null;
        }
        int zoom = result.zoomStep();
        if ((pressed & SelectGesture.L) != 0) zoom--;
        if ((pressed & SelectGesture.R) != 0) zoom++;
        if (zoom != 0) zoom(zoom);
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
        int axes = readAxes.getAsInt();
        float panX = (byte)(axes >> 16) / 127f;
        float panY = (byte)(axes >> 24) / 127f;
        if (panX * panX + panY * panY > 0.04f) map.move(-panX * 180f * seconds, panY * 180f * seconds);
        return null;
    }

    private void zoom(int direction) {
        map.zoomBy(direction > 0 ? 1.5f : 1f / 1.5f);
        System.out.println("UPSTREAM_LINKED_MAP_ZOOM factor=" + map.zoom());
    }

    private void optionsInput(int pressed, int touch) {
        int px = touch & 0xffff, py = touch >>> 16;
        if ((pressed & (2 | 1 << 11)) != 0 || (touch >= 0 && py >= 216 && px >= 80 && px < 240)) {
            options = false;
            return;
        }
        int step = bit(pressed, 7) - bit(pressed, 6);
        optionFocus = Math.floorMod(optionFocus + step, optionCount);
        int row = (py - 54) / 26;
        boolean tapped = touch >= 0 && px >= 8 && px < 312 && py >= 54 && row < optionCount && py < 54 + row * 26 + 24;
        if (tapped) optionFocus = row;
        if (!tapped && (pressed & 1) == 0) return;
        switch (optionFocus) {
            case 0 -> zoom(-1);
            case 1 -> zoom(1);
            case 2 -> {
                if (Vars.player != null) centre(Vars.player.x(), Vars.player.y());
            }
            case 3 -> {
                if (Core.settings != null) {
                    Core.settings.put("showpings", !Core.settings.getBool("showpings", true));
                    Core.settings.forceSave();
                }
            }
            case 4 -> UpstreamNativePing.editAndSend(Vars.world.tile(x, y), editor);
            case 5 -> UpstreamNativeRangeOverlay.toggle();
        }
    }

    void draw(UpstreamTerrainRenderProbe target) {
        if (options) {
            target.linkedSession(List.of("Zoom out", "Zoom in", "Centre map on player",
                UpstreamWorldPings.enabled() ? "Team pings shown" : "Team pings hidden", "Ping with text",
                UpstreamNativeRangeOverlay.enabled() ? "Turret ranges shown" : "Turret ranges hidden"),
                "Map options", "", optionFocus, false, false, "", false);
            target.linkedTabs(-1);
            return;
        }
        int frame = refresh++;
        if (frame == 0 || !editorOverview && frame % 60 == 0) {
            var pixels = editorOverview ? UpstreamMinimap.sampleTerrain(128) : UpstreamMinimap.sample(128);
            if (pixels != null) target.uploadFullscreenMinimap(pixels, 128);
        }
        float markX = map.x() + (x + 0.5f) * map.width() / Vars.world.width();
        float markY = map.y() + (1f - (y + 0.5f) / Vars.world.height()) * map.height();
        target.drawMinimapAt(map.x(), map.y(), map.width(), map.height());
        pingMarkers.clear();
        if (editorOverview) {
            target.linkedMapControls(markX, markY, pingMarkers.items, 0, false, true);
            return;
        }
        UpstreamWorldPings.forEachVisible(player -> {
            pingMarkers.add(UpstreamMinimapView.screenX(player.pingX / Vars.tilesize + 0.5f,
                Vars.world.width(), map.x(), map.width()));
            pingMarkers.add(UpstreamMinimapView.screenY(player.pingY / Vars.tilesize + 0.5f,
                Vars.world.height(), map.y(), map.height()));
        });
        target.linkedMapControls(markX, markY, pingMarkers.items, pingMarkers.size / 2,
            UpstreamNativePing.available(Vars.world.tile(x, y)), false);
    }

    private static int bit(int mask, int bit) {
        return (mask >>> bit) & 1;
    }
}
