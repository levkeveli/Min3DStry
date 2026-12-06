import port.input.WorldDraftGesture;

public final class WorldDraftGestureReference {
    public static void main(String[] args) {
        var draft = new WorldDraftGesture();
        draft.beginTouch(10, 12);
        draft.extend(14, 17);
        require(draft.captured(), "World owns the pointer while dragging");
        draft.interrupt(true);
        require(!draft.captured() && draft.blocked(), "A changed context consumes the same contact");
        draft.beginTouch(1, 2);
        require(draft.endpoints().equals(new WorldDraftGesture.Endpoints(10, 12, 14, 17)), "Draft stays in tile space");
        draft.release();
        require(!draft.blocked() && draft.endpoints().endX() == 14, "Release only unlocks future contacts");
        draft.beginTouch(20, 15);
        draft.extend(20, 18);
        draft.release();
        require(draft.endpoints().equals(new WorldDraftGesture.Endpoints(20, 15, 20, 18)), "Normal release stages a line");
        draft.beginTouch(6, 8);
        draft.extend(10, 8);
        draft.interrupt(false); // HID masks the held touch on the focus-reset frame.
        require(!draft.captured(), "Focus interrupts capture immediately");
        draft.release(); // The next neutral frame does not submit or discard the draft.
        require(!draft.blocked() && draft.endpoints().equals(new WorldDraftGesture.Endpoints(6, 8, 10, 8)),
            "Focus reset and the following neutral frame preserve uncommitted endpoints");
        draft.cancel();
        require(draft.endpoints() == null, "Explicit cancel clears the preview");
        System.out.println("UPSTREAM_WORLD_DRAFT capture=ok context=ok release=uncommitted cancel=ok focus=preserved");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
