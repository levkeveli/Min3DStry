package port.input;

/** Owns SELECT and the shoulders until the physical gestures end. */
public final class SelectGesture {
    // The libctru HID bit positions returned by Arm11HidInput.
    public static final int SELECT = 1 << 2;
    public static final int R = 1 << 8;
    public static final int L = 1 << 9;
    private static final int shoulders = L | R;

    private boolean mapArmed;
    private int suppressedShoulders;

    public record Sample(int held, int pressed, int zoomStep, boolean toggleMap, boolean dragBlocksZoom) {}

    /**
     * Call once per frame. A context change includes a tab/tool switch, modal entry/exit or
     * focus loss. A map and an editor canvas are eligible views; their child forms are not.
     */
    public Sample update(int held, int pressed, int released, boolean cameraEligible,
                         boolean contextChanged, boolean worldDrag) {
        suppressedShoulders &= held;
        int activeShoulders = held & shoulders;
        boolean selecting = (held & SELECT) != 0;
        int zoomStep = 0;
        boolean dragBlocksZoom = false;
        boolean toggleMap = false;

        if (contextChanged || !cameraEligible) {
            mapArmed = false;
        }
        if (contextChanged) {
            suppressedShoulders |= activeShoulders;
        }
        if (selecting) {
            if ((pressed & SELECT) != 0 && cameraEligible && !contextChanged) mapArmed = true;
            if (activeShoulders != 0) {
                int freshShoulders = activeShoulders & pressed & ~suppressedShoulders;
                suppressedShoulders |= activeShoulders;
                mapArmed = false;
                if (cameraEligible && !contextChanged &&
                    (activeShoulders == L || activeShoulders == R) && freshShoulders != 0) {
                    dragBlocksZoom = worldDrag;
                    if (!worldDrag) zoomStep = activeShoulders == L ? -1 : 1;
                }
            }
        } else if ((released & SELECT) != 0) {
            toggleMap = mapArmed;
            mapArmed = false;
        }

        int routed = ~(SELECT | suppressedShoulders);
        return new Sample(held & routed, pressed & routed, zoomStep, toggleMap, dragBlocksZoom);
    }
}
