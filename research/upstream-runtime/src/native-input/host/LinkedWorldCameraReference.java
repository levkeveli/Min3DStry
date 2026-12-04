import port.input.LinkedWorldCamera;
import port.input.LinkedWorldCamera.TileTarget;

public final class LinkedWorldCameraReference {
    public static void main(String[] args) {
        var camera = new LinkedWorldCamera(8);
        camera.followPlayer(24f, 32f);
        verifyView(camera, 1f, 160f, 96f);
        camera.stepZoom(-1);
        verifyView(camera, 0.5f, 320f, 192f);
        camera.stepZoom(-1);
        verifyView(camera, 0.25f, 640f, 384f);
        camera.stepZoom(-1);
        verifyView(camera, 0.25f, 640f, 384f);
        camera.stepZoom(1);
        camera.stepZoom(1);
        verifyView(camera, 1f, 160f, 96f);
        camera.stepZoom(1);
        camera.stepZoom(1);
        verifyView(camera, 2f, 80f, 48f);

        var independent = new LinkedWorldCamera(8);
        independent.restoreZoom(camera.zoom());
        require(independent.zoom() == 2f, "saved zoom restored");
        independent.stepZoom(-1);
        require(camera.zoom() == 2f, "independent zoom does not affect world");
        camera.restoreZoom(Float.NaN);
        verifyView(camera, 1f, 160f, 96f);
        camera.restoreZoom(0.25f);
        var view = camera.snapshot();
        require(view.touchTile(160, 23, 8, 8) == null, "tab touches do not hit the world");
        require(view.touchTile(160, 216, 8, 8) == null, "footer touches do not hit the world");
        require(view.touchTile(0, 120, 8, 8) == null, "outside left map edge rejected");
        require(view.touchTile(319, 120, 8, 8) == null, "outside right map edge rejected");
        require(view.touchTile(160, 24, 8, 8) == null, "outside upper map edge rejected");
        require(view.touchTile(160, 215, 8, 8) == null, "outside lower map edge rejected");
        for (int y : new int[]{0, 1, 6, 7}) {
            for (int x : new int[]{0, 1, 6, 7}) {
                var target = view.touchTile((int)view.bottomX(x * 8), (int)view.bottomY(y * 8), 8, 8);
                require(new TileTarget(x, y).equals(target), "project and pick exactly one tile at 0.25x");
            }
        }
        camera.pan(4f, -4f, 8, 8);
        require(!camera.following(), "manual pan enters free mode");
        var free = camera.snapshot();
        require(free.bottomX(32f) == 160f && free.bottomY(24f) == 120f, "pan uses actual zoom scale");
        camera.followPlayer(0f, 0f);
        require(camera.snapshot().equals(free), "player motion preserves free camera");
        camera.pan(-500f, 500f, 8, 8);
        require(camera.snapshot().bottomX(0f) == 160f && camera.snapshot().bottomY(56f) == 120f,
            "pan reaches map edges without increasing zoom");
        camera.follow();
        camera.followPlayer(24f, 32f);
        verifyView(camera, 0.25f, 640f, 384f);
        camera.viewLocation(56f, 0f);
        camera.followPlayer(24f, 32f);
        require(!camera.following() && camera.zoom() == 0.25f, "map View enters Free at the current zoom");
        require(camera.snapshot().bottomX(56f) == 160f && camera.snapshot().bottomY(0f) == 120f,
            "map View centres both projections on the selected location");
        System.out.println("UPSTREAM_LINKED_CAMERA extents=ok centres=ok zoom=ok projection=ok map-edges=ok");
    }

    private static void verifyView(LinkedWorldCamera camera, float zoom, float width, float height) {
        var view = camera.snapshot();
        require(camera.zoom() == zoom && view.width() == width && view.height() == height, "zoom extents");
        require(view.topX(24f) == 200f && view.topY(32f) == 120f, "top centre");
        require(view.bottomX(24f) == 160f && view.bottomY(32f) == 120f, "bottom centre");
        require(view.topX(view.left()) == 0f && view.topY(view.bottom()) == 240f, "top extents in pixels");
        require(view.bottomX(view.left()) == 0f && view.bottomY(view.bottom()) == 216f, "bottom extents in pixels");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
