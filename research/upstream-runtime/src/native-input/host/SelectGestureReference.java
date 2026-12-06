import port.input.SelectGesture;

import static port.input.SelectGesture.L;
import static port.input.SelectGesture.R;
import static port.input.SelectGesture.SELECT;

public final class SelectGestureReference {
    public static void main(String[] args) {
        var state = new SelectGesture();
        expect(state.update(SELECT, SELECT, 0, true, false, false), 0, 0, 0, false, false);
        expect(state.update(0, 0, SELECT, true, false, false), 0, 0, 0, true, false);

        expect(state.update(SELECT | L, SELECT | L, 0, true, false, false), 0, 0, -1, false, false);
        expect(state.update(SELECT | L, 0, 0, true, false, false), 0, 0, 0, false, false);
        expect(state.update(SELECT, 0, L, true, false, false), 0, 0, 0, false, false);
        expect(state.update(SELECT | L, L, 0, true, false, false), 0, 0, -1, false, false);
        expect(state.update(SELECT, 0, L, true, false, false), 0, 0, 0, false, false);
        expect(state.update(SELECT | R, R, 0, true, false, false), 0, 0, 1, false, false);
        expect(state.update(R, 0, SELECT, true, false, false), 0, 0, 0, false, false);
        expect(state.update(0, 0, R, true, false, false), 0, 0, 0, false, false);
        expect(state.update(R, R, 0, true, false, false), R, R, 0, false, false);
        expect(state.update(SELECT | R, SELECT, 0, true, false, false), 0, 0, 0, false, false);
        expect(state.update(R, 0, SELECT, true, false, false), 0, 0, 0, false, false);
        expect(state.update(0, 0, R, true, false, false), 0, 0, 0, false, false);

        expect(state.update(SELECT | L | R, SELECT | L | R, 0, true, false, false), 0, 0, 0, false, false);
        expect(state.update(SELECT | R, 0, L, true, false, false), 0, 0, 0, false, false);
        expect(state.update(R, 0, SELECT, true, false, false), 0, 0, 0, false, false);
        expect(state.update(0, 0, R, true, false, false), 0, 0, 0, false, false);

        expect(state.update(SELECT | L, SELECT | L, 0, true, false, true), 0, 0, 0, false, true);
        expect(state.update(SELECT | L, 0, 0, true, false, false), 0, 0, 0, false, false);
        expect(state.update(0, 0, SELECT | L, true, false, false), 0, 0, 0, false, false);

        expect(state.update(SELECT, SELECT, 0, true, false, false), 0, 0, 0, false, false);
        expect(state.update(SELECT | R, R, 0, false, true, false), 0, 0, 0, false, false);
        expect(state.update(R, 0, SELECT, true, true, false), 0, 0, 0, false, false);
        expect(state.update(0, 0, R, true, false, false), 0, 0, 0, false, false);
        expect(state.update(SELECT, SELECT, 0, true, false, false), 0, 0, 0, false, false);
        expect(state.update(0, 0, SELECT, true, true, false), 0, 0, 0, false, false);

        int other = 1 << 4;
        expect(state.update(SELECT | R | other, SELECT | R | other, 0, true, false, false),
            other, other, 1, false, false);
        expect(state.update(0, 0, SELECT | R | other, true, false, false), 0, 0, 0, false, false);
        expect(state.update(SELECT, SELECT, 0, false, false, false), 0, 0, 0, false, false);
        expect(state.update(0, 0, SELECT, true, false, false), 0, 0, 0, false, false);

        // The shared HID sampler reports an empty frame after HOME or sleep.
        expect(state.update(SELECT, SELECT, 0, true, false, false), 0, 0, 0, false, false);
        expect(state.update(0, 0, 0, true, true, false), 0, 0, 0, false, false);
        expect(state.update(0, 0, SELECT, true, false, false), 0, 0, 0, false, false);
        expect(state.update(SELECT, SELECT, 0, true, false, false), 0, 0, 0, false, false);
        expect(state.update(0, 0, SELECT, true, false, false), 0, 0, 0, true, false);
        System.out.println("UPSTREAM_SELECT_GESTURE release=ok zoom=ok suppression=ok drag=ok modal=ok context=ok focus=ok");
    }

    private static void expect(SelectGesture.Sample actual, int held, int pressed, int direction,
                               boolean map, boolean blocked) {
        var expected = new SelectGesture.Sample(held, pressed, direction, map, blocked);
        if (!actual.equals(expected)) {
            throw new AssertionError("Expected " + expected + " but got " + actual);
        }
    }
}
