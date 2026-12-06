package port.input;

/** Gives ABXY to either World movement or the current UI, with release between roles. */
public final class LeftHandedStylus {
    private static final int a = 1, b = 2, x = 1 << 10, y = 1 << 11;
    private static final int faceButtons = a | b | x | y;
    private boolean movingRole;
    private int waitForRelease;

    public record Sample(int held, int pressed, int motionKeys, int digitalAxes) {
        public int movementAxes(int analogAxes) {
            return motionKeys == 0 ? analogAxes : digitalAxes;
        }
    }

    public Sample route(int held, int pressed, boolean worldMovement) {
        waitForRelease &= held;
        if (worldMovement != movingRole) {
            waitForRelease |= held & faceButtons;
            movingRole = worldMovement;
        }
        int motionKeys = movingRole ? held & faceButtons & ~waitForRelease : 0;
        int mask = ~(waitForRelease | (movingRole ? faceButtons : 0));
        int dx = ((motionKeys & a) != 0 ? 1 : 0) - ((motionKeys & y) != 0 ? 1 : 0);
        // Match the Circle Pad ABI and Mindustry world coordinates: north is positive Y.
        int dy = ((motionKeys & x) != 0 ? 1 : 0) - ((motionKeys & b) != 0 ? 1 : 0);
        int scale = dx != 0 && dy != 0 ? 90 : 127;
        int axes = (dx * scale & 255) | (dy * scale & 255) << 8;
        return new Sample(held & mask, pressed & mask, motionKeys, axes);
    }
}
