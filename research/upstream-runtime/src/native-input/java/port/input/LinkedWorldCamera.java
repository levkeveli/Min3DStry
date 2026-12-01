package port.input;

/** Continuous world-space camera shared by the two native world viewports. */
public final class LinkedWorldCamera {
    public static final int TOP_WIDTH = 400;
    public static final int TOP_HEIGHT = 240;
    public static final int BOTTOM_WIDTH = 320;
    public static final int BOTTOM_TOP = 24;
    public static final int BOTTOM_HEIGHT = 192;
    private static final float[] stops = {0.25f, 0.5f, 1f, 2f};
    private static final int normalStop = 2;

    private final int tileSize;
    private int stop = normalStop;
    private float centerX;
    private float centerY;
    private boolean following = true;

    public LinkedWorldCamera(int tileSize) {
        if (tileSize <= 0) throw new IllegalArgumentException("Tile size must be positive");
        this.tileSize = tileSize;
    }

    public float zoom() {
        return stops[stop];
    }

    public void stepZoom(int direction) {
        stop = Math.max(0, Math.min(stops.length - 1, stop + Integer.signum(direction)));
    }

    /** Decode the saved factor, including settings created before world zoom was added. */
    public void restoreZoom(float saved) {
        stop = normalStop;
        for (int i = 0; i < stops.length; i++) {
            if (saved == stops[i]) {
                stop = i;
                return;
            }
        }
    }

    public boolean following() {
        return following;
    }

    public void follow() {
        following = true;
    }

    public void followPlayer(float x, float y) {
        if (!following) return;
        centerX = x;
        centerY = y;
    }

    public void viewLocation(float x, float y) {
        centerX = x;
        centerY = y;
        following = false;
    }

    /** Pan by logical bottom-screen pixels, keeping the centre within the map. */
    public void pan(float pixelsX, float pixelsY, int mapWidth, int mapHeight) {
        if (pixelsX == 0f && pixelsY == 0f) return;
        float worldPerPixel = 20f * tileSize / (BOTTOM_WIDTH * zoom());
        centerX = Math.max(0f, Math.min(centerX + pixelsX * worldPerPixel, (mapWidth - 1f) * tileSize));
        centerY = Math.max(0f, Math.min(centerY + pixelsY * worldPerPixel, (mapHeight - 1f) * tileSize));
        following = false;
    }

    /** Take one snapshot for both drawing and touch hit testing. */
    public View snapshot() {
        // The legacy viewport fits 12 tiles in 240 pixels. At 5:3 that same scale spans 20 tiles.
        float height = 12f * tileSize / zoom();
        float width = 20f * tileSize / zoom();
        return new View(centerX - width / 2f, centerY - height / 2f, width, height, tileSize);
    }

    public record TileTarget(int x, int y) {}
    public record WorldPoint(float x, float y) {}

    public record View(float left, float bottom, float width, float height, int tileSize) {
        public float topX(float worldX) {
            return (worldX - left) * TOP_WIDTH / width;
        }

        public float topY(float worldY) {
            return (bottom + height - worldY) * TOP_HEIGHT / height;
        }

        public float bottomX(float worldX) {
            return (worldX - left) * BOTTOM_WIDTH / width;
        }

        public float bottomY(float worldY) {
            return BOTTOM_TOP + (bottom + height - worldY) * BOTTOM_HEIGHT / height;
        }

        public TileTarget touchTile(int x, int y, int mapWidth, int mapHeight) {
            var point = touchWorld(x, y);
            if (point == null) return null;
            int tileX = (int)Math.floor(point.x() / tileSize + 0.5f);
            int tileY = (int)Math.floor(point.y() / tileSize + 0.5f);
            if (tileX < 0 || tileY < 0 || tileX >= mapWidth || tileY >= mapHeight) return null;
            return new TileTarget(tileX, tileY);
        }

        public WorldPoint touchWorld(int x, int y) {
            if (x < 0 || x >= BOTTOM_WIDTH || y < BOTTOM_TOP || y >= BOTTOM_TOP + BOTTOM_HEIGHT) return null;
            // Screen sample coordinates identify pixel centres. Stock tiles are centred on integer indices.
            float worldX = left + (x + 0.5f) * width / BOTTOM_WIDTH;
            float worldY = bottom + height - (y - BOTTOM_TOP + 0.5f) * height / BOTTOM_HEIGHT;
            return new WorldPoint(worldX, worldY);
        }
    }
}
