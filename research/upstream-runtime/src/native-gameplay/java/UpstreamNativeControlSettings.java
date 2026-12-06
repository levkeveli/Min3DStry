import java.util.List;

import arc.Core;
import arc.Settings;

/** Settings shared by live controls and the native Session controls page. */
final class UpstreamNativeControlSettings {
    private static final String handednessKey = "native-left-handed-stylus";
    private static final String deadZoneKey = "native-camera-deadzone";
    private static final String repeatKey = "native-cursor-repeat";
    private static final int[] zones = {20, 12, 28, 36};
    private static final int[] delays = {330, 260, 450};
    private static final int[] intervals = {105, 80, 150};
    private static final String[] repeatLabels = {"Normal", "Fast", "Slow"};
    private final UpstreamNativeBindings bindings = new UpstreamNativeBindings();
    private Settings loaded;
    private boolean leftHanded;
    private int deadZone, repeat;

    boolean leftHanded() { restore(); return leftHanded; }
    float stickDeadZone() { restore(); return zones[deadZone] / 100f; }
    long repeatDelay() { restore(); return delays[repeat] * 1_000_000L; }
    long repeatInterval() { restore(); return intervals[repeat] * 1_000_000L; }
    UpstreamNativeBindings bindings() { return bindings; }

    private void restore() {
        if (loaded == Core.settings) return;
        loaded = Core.settings;
        leftHanded = loaded != null && loaded.getBool(handednessKey, false);
        deadZone = loaded == null ? 0 : index(loaded.getInt(deadZoneKey, 0), zones.length);
        repeat = loaded == null ? 0 : index(loaded.getInt(repeatKey, 0), intervals.length);
    }

    private static int index(int value, int count) {
        return value >= 0 && value < count ? value : 0;
    }

    List<String> rows() {
        restore();
        return List.of(leftHanded ? "Preset  /  Left-handed stylus" : "Preset  /  Standard",
            "Camera pan dead zone  /  " + zones[deadZone] + "%", "D-pad repeat  /  " + repeatLabels[repeat],
            "Restore defaults", "Button bindings",
            leftHanded ? "World  /  X up, B down, Y left, A right" : "World movement  /  Circle Pad");
    }

    void activate(int row) {
        restore();
        switch (row) {
            case 0 -> leftHanded = !leftHanded;
            case 1 -> deadZone = (deadZone + 1) % zones.length;
            case 2 -> repeat = (repeat + 1) % intervals.length;
            case 3 -> {
                leftHanded = false;
                deadZone = repeat = 0;
                bindings.restoreDefaults();
            }
            default -> { return; }
        }
        if (loaded != null) {
            loaded.put(handednessKey, leftHanded);
            loaded.put(deadZoneKey, deadZone);
            loaded.put(repeatKey, repeat);
            loaded.forceSave();
        }
        if (row == 0 || row == 3) {
            System.out.println("UPSTREAM_NATIVE_CONTROLS left_handed=" + leftHanded);
        }
    }
}
