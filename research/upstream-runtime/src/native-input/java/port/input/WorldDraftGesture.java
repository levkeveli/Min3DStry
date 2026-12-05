package port.input;

/** Tile-space endpoints and ownership for an uncommitted world stroke. */
public final class WorldDraftGesture {
    private int startX = -1, startY, endX, endY;
    private boolean captured, blockedUntilRelease;

    public record Endpoints(int startX, int startY, int endX, int endY) {}

    public void anchor(int x, int y) {
        startX = endX = x;
        startY = endY = y;
    }

    public void extend(int x, int y) {
        if (startX < 0) return;
        endX = x;
        endY = y;
    }

    public void beginTouch(int x, int y) {
        if (blockedUntilRelease) return;
        anchor(x, y);
        captured = true;
    }

    public void interrupt(boolean touching) {
        captured = false;
        blockedUntilRelease |= touching;
    }

    public void release() {
        captured = false;
        blockedUntilRelease = false;
    }

    public void cancel() {
        startX = -1;
        captured = false;
    }

    public boolean captured() {
        return captured;
    }

    public boolean blocked() {
        return blockedUntilRelease;
    }

    public Endpoints endpoints() {
        return startX < 0 ? null : new Endpoints(startX, startY, endX, endY);
    }
}
