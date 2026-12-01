/** Pinned MinimapFragment geometry, with a base scale fitted to the handheld screen. */
public final class UpstreamMinimapView {
    public static final float screenWidth = 400f;
    public static final float screenHeight = 240f;
    public static final float minZoom = 0.25f;
    public static final float maxZoom = 10f;
    private static final float stockBaseScale = 5f;

    private boolean opened;
    private float baseWidth, baseHeight, panX, panY;
    private float zoom = 1f;

    public boolean open() {
        return opened;
    }

    public void openView(int mapWidth, int mapHeight, float focusX, float focusY) {
        float scale = Math.min(stockBaseScale, Math.min(screenWidth / mapWidth, screenHeight / mapHeight));
        baseWidth = mapWidth * scale;
        baseHeight = mapHeight * scale;
        panX = baseWidth / 2f - focusX * scale;
        // The handheld target uses top-down screen coordinates.
        panY = focusY * scale - baseHeight / 2f;
        opened = true;
    }

    public void close() {
        opened = false;
    }

    public void reset() {
        opened = false;
        zoom = 1f;
        panX = panY = 0f;
    }

    public float zoom() {
        return zoom;
    }

    public float width() {
        return baseWidth * zoom;
    }

    public float height() {
        return baseHeight * zoom;
    }

    public float x() {
        return (screenWidth - width()) / 2f + panX * zoom;
    }

    public float y() {
        return (screenHeight - height()) / 2f + panY * zoom;
    }

    public void zoomBy(float factor) {
        zoom = Math.max(minZoom, Math.min(maxZoom, zoom * factor));
    }

    /** Maps a world X coordinate into the drawn map rectangle. */
    public static float screenX(float worldX, float worldWidth, float mapX, float mapSize) {
        return mapX + (worldX / worldWidth) * mapSize;
    }

    /** Maps a world Y coordinate into the drawn map rectangle (world Y is up). */
    public static float screenY(float worldY, float worldHeight, float mapY, float mapSize) {
        return mapY + (1f - worldY / worldHeight) * mapSize;
    }

    /** Convert screen-space input to the unzoomed pan coordinates used by MinimapFragment. */
    public void move(float dx, float dy) {
        panX += dx / zoom;
        panY += dy / zoom;
    }
}
