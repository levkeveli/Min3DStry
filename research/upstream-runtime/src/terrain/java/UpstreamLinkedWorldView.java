import arc.Core;
import arc.files.Fi;
import mindustry.Vars;
import port.input.Arm11HidInput;
import port.input.LinkedWorldCamera;
import port.input.SelectGesture;

/** Linked camera during the staged native UI rollout. */
final class UpstreamLinkedWorldView {
    private static final String zoomSetting = "new3ds-world-magnification";
    private final SelectGesture select = new SelectGesture();
    private final LinkedWorldCamera camera = new LinkedWorldCamera(Vars.tilesize);
    private boolean restored;
    private boolean previousPanel;
    private boolean previousMap;
    private boolean reportedFrame;

    static UpstreamLinkedWorldView activate() {
        var flag = new Fi("/3ds/min3dstry/native-view.txt");
        return flag.exists() && !flag.isDirectory() ? new UpstreamLinkedWorldView() : null;
    }

    SelectGesture.Sample input(boolean panel, boolean map, int touch) {
        var result = select.update(Arm11HidInput.held(), Arm11HidInput.pressed(), Arm11HidInput.released(),
            !panel, previousPanel != panel || previousMap != map, false);
        previousPanel = panel;
        previousMap = map;
        int direction = result.zoomStep();
        if (!map && !panel && direction == 0 && touch >= 0) {
            int x = touch & 0xffff;
            int y = touch >>> 16;
            if (y >= 192 && y < 216) {
                if (x >= 232 && x < 256) direction = -1;
                if (x >= 296 && x < 320) direction = 1;
            }
        }
        if (!map && direction != 0) {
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
        return result;
    }

    float zoom() {
        return camera.zoom();
    }

    LinkedWorldCamera.View follow(float x, float y) {
        restore();
        camera.centerOn(x, y);
        return camera.snapshot();
    }

    void frameDrawn() {
        if (reportedFrame) return;
        reportedFrame = true;
        System.out.println("UPSTREAM_LINKED_WORLD_READY top=400x240 bottom=320x192 factor=" + camera.zoom());
    }

    private void restore() {
        if (!restored && Core.settings != null) {
            camera.restoreZoom(Core.settings.getFloat(zoomSetting, 1f));
            restored = true;
        }
    }
}
