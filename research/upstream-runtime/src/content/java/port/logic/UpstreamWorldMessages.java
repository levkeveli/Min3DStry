package port.logic;

import arc.Events;
import arc.math.Interp;
import arc.math.Mathf;
import arc.util.Time;
import mindustry.Vars;
import mindustry.game.EventType.ResetEvent;
import mindustry.game.EventType.WorldLoadEvent;
import mindustry.gen.Sounds;
import mindustry.logic.MessageType;

/** Platform presentation for the pinned world-processor message instruction. */
public final class UpstreamWorldMessages {
    private static final float NOTIFICATION_SLOT = 3.5f;
    private static final float NOTIFICATION_DURATION = 4.5f;
    private static boolean installed;
    private static Message announcement, notification, departingNotification;

    public record Message(MessageType type, String text, long started, float duration) {
        public float age() {
            return (Time.millis() - started) / 1000f;
        }

        public float opacity() {
            float elapsed = age();
            if (duration <= 0f) return 0f;
            return switch (type) {
                case announce -> 1f - (float)Math.pow(Mathf.clamp((elapsed + 0.1f) / duration), 4);
                case toast -> 1f - Interp.fade.apply(Mathf.clamp((elapsed - duration * 0.9f) / (duration * 0.1f)));
                case notify -> Interp.fade.apply(Mathf.clamp(Math.min(elapsed, duration - elapsed)));
                default -> 1f;
            };
        }
    }

    private UpstreamWorldMessages() {}

    public static void install() {
        if (!installed) {
            Events.on(ResetEvent.class, event -> clear());
            Events.on(WorldLoadEvent.class, event -> clear());
            installed = true;
        }
        clear();
    }

    public static boolean active() {
        return installed && Vars.ui == null;
    }

    public static boolean busy(MessageType type) {
        // UI.announce and UI.showInfoToast both set UI.lastAnnouncement.
        // HudFragment.hasToast holds a separate notification slot for the first 3.5 seconds.
        return switch (type) {
            case announce, toast -> announcement() != null;
            case notify -> notification != null && notification.age() < NOTIFICATION_SLOT;
            default -> false;
        };
    }

    public static void show(MessageType type, String text, float seconds) {
        if (type == MessageType.notify) {
            if (Vars.state.isMenu()) return;
            departingNotification = notification();
            notification = new Message(type, text, Time.millis(), NOTIFICATION_DURATION);
            // HudFragment.showToast plays this sound when the notification enters.
            Sounds.uiNotify.play();
        } else {
            announcement = new Message(type, text, Time.millis(), seconds);
        }
    }

    public static Message announcement() {
        if (!current(announcement)) announcement = null;
        return announcement;
    }

    public static Message notification() {
        if (!current(notification)) notification = null;
        return notification;
    }

    public static Message departingNotification() {
        if (!current(departingNotification)) departingNotification = null;
        return departingNotification;
    }

    private static boolean current(Message message) {
        // A zero-duration Scene action remains attached until the next HUD update.
        return message != null && message.age() < Math.max(1f / 60f, message.duration);
    }

    private static void clear() {
        announcement = null;
        notification = null;
        departingNotification = null;
    }
}
