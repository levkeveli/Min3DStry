import port.input.LinkedWorldCamera;
import port.input.PilotContact;

public final class PilotContactReference {
    public static void main(String[] args) {
        var contact = new PilotContact();
        contact.press(false);
        require(!contact.captured(), "A UI press cannot capture flight");
        contact.release();
        contact.press(true);
        require(contact.captured(), "A valid world press captures aim");
        contact.interrupt(true);
        contact.press(true);
        require(!contact.captured(), "Held aim cannot transfer to a new screen");
        contact.release();
        contact.press(true);
        require(contact.captured(), "A new contact can aim after release");
        contact.release();
        require(!contact.captured(), "Lifting stops touch fire");

        var camera = new LinkedWorldCamera(8);
        camera.followPlayer(240f, 320f);
        camera.restoreZoom(0.25f);
        var view = camera.snapshot();
        var point = view.touchWorld(170, 95);
        require(point.x() == 261f && point.y() == 369f && view.touchWorld(170, 220) == null,
            "Aim uses the exact drawn bottom projection");
        System.out.println("UPSTREAM_NATIVE_PILOT_CONTACT ui=blocked world=exact release=stop context=blocked");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
