import org.teavm.interop.Import;
import org.teavm.interop.c.Include;

/** Native 3DS HID and touch bindings for offline single-player mode. */
@Include(value = "m3ds_input.h", isSystem = true)
final class UpstreamSinglePlayerInput {
    static final int DPAD_ACTIVE = 1 << 16;
    static final int A_PRESSED = 1 << 17;
    static final int R_PRESSED = 1 << 18;
    static final int B_PRESSED = 1 << 19;
    static final int X_PRESSED = 1 << 20;
    static final int WAVE_PRESSED = 1 << 21;
    static final int SAVE_PRESSED = 1 << 22;
    static final int L_HELD = 1 << 23;
    static final int CAMPAIGN_HELD = 1 << 24;
    static final int X_HELD = 1 << 25;
    static final int Y_HELD = 1 << 28;

    private UpstreamSinglePlayerInput() {
    }

    static int linkedWorldInput(int input, int axes, boolean leftHanded) {
        int linkedControls = 0xffff | DPAD_ACTIVE | A_PRESSED | R_PRESSED | B_PRESSED | WAVE_PRESSED;
        if (leftHanded) linkedControls |= X_PRESSED | X_HELD | Y_HELD;
        return (input & ~linkedControls) | axes;
    }

    @Import(name = "m3ds_input_poll")
    static native int poll();

    @Import(name = "m3ds_input_session_poll")
    static native int pollSession();

    @Import(name = "m3ds_input_touch")
    static native int touch();
}
