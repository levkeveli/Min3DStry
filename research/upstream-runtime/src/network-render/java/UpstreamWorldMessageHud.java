import java.nio.charset.StandardCharsets;
import mindustry.gen.Iconc;
import mindustry.logic.MessageType;
import port.logic.UpstreamWorldMessages;
import port.logic.UpstreamWorldMessages.Message;
import port.render.UpstreamLabelText;

/** Presents map announcements, toasts and notifications with the shared stock HUD font. */
final class UpstreamWorldMessageHud {
    private final Banner main = new Banner();
    private final Banner departingNotification = new Banner();
    private final Banner notification = new Banner();

    void draw(UpstreamTerrainRenderProbe target) {
        main.draw(target, UpstreamWorldMessages.announcement(), true);
        departingNotification.draw(target, UpstreamWorldMessages.departingNotification(), false);
        notification.draw(target, UpstreamWorldMessages.notification(), true);
    }

    private static final class Banner {
        private Message message;
        private byte[] text;
        private int[] original, faded;
        private int lastAlpha = -1;
        private boolean reported;

        void draw(UpstreamTerrainRenderProbe target, Message current, boolean report) {
            if (current == null) {
                message = null;
                text = null;
                original = faded = null;
                return;
            }
            if (message != current) {
                message = current;
                String markup = current.type() == MessageType.notify ? Iconc.info + " " + current.text() : current.text();
                var label = UpstreamLabelText.parse(markup);
                text = (label.plain() + "\0").getBytes(StandardCharsets.UTF_8);
                original = UpstreamHudLabels.encodeLabel(label);
                faded = original.clone();
                lastAlpha = -1;
                reported = false;
            }
            float opacity = current.opacity();
            int alpha = current.type() == MessageType.notify ? 255 : Math.round(opacity * 255f);
            if (alpha != lastAlpha) {
                for (int i = 1; i < original.length; i += 7) {
                    int color = original[i];
                    faded[i] = (color & 0x00ffffff) | (alpha * (color >>> 24) / 255 << 24);
                }
                lastAlpha = alpha;
            }
            int kind = switch (current.type()) {
                case announce -> 1;
                case toast -> 2;
                case notify -> 3;
                default -> throw new IllegalStateException("Invalid banner type " + current.type());
            };
            if (target.drawWorldMessage(text, faded, kind, opacity) && report && !reported) {
                reported = true;
                System.out.println("UPSTREAM_WORLD_MESSAGE type=" + current.type()
                    + " text=" + current.text().replace('\n', '|') + " font=v160.8");
            }
        }
    }
}
