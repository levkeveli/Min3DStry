package port.input;

import org.teavm.interop.Import;
import org.teavm.interop.c.Include;

/** One libctru HID sample shared by the controls for a single frame. */
@Include(value = "m3ds_hid.h", isSystem = true)
public final class Arm11HidInput {
    private Arm11HidInput() {
    }

    /** Returns held libctru KEY_* bits, or -1 when APT requests exit. */
    @Import(name = "m3ds_hid_poll")
    public static native int poll();

    @Import(name = "m3ds_hid_held")
    public static native int held();

    @Import(name = "m3ds_hid_pressed")
    public static native int pressed();

    @Import(name = "m3ds_hid_released")
    public static native int released();

    /** Changes once when the first HID sample follows an APT suspension or sleep. */
    @Import(name = "m3ds_hid_focus_epoch")
    public static native int focusEpoch();

    /** Four signed bytes from low to high: Circle Pad X/Y, C-stick X/Y. */
    @Import(name = "m3ds_hid_axes")
    public static native int axes();

    /** Pixel coordinates as x | (y << 16), including the last point on release, or -1. */
    @Import(name = "m3ds_hid_touch")
    public static native int touch();
}
