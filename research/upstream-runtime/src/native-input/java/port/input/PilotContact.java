package port.input;

/** A pointer that started on gameplay can aim until the pointer lifts or its context changes. */
public final class PilotContact {
    private boolean captured, blockedUntilRelease;

    public void press(boolean worldHit) {
        if (!blockedUntilRelease) captured = worldHit;
    }

    public void interrupt(boolean touching) {
        captured = false;
        blockedUntilRelease |= touching;
    }

    public void release() {
        blockedUntilRelease = captured = false;
    }

    public boolean captured() {
        return captured;
    }
}
