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
    private static boolean installed;
    private static Message announcement, notification;

    public record Message(MessageType type, String text, long started, float duration) {
        public float age() {
            return (Time.millis() - started) / 1000f;
        }

        public float opacity() {
            float elapsed = age();
            return switch (type) {
                case announce -> 1f - (float)Math.pow(Math.min(1f, elapsed / duration), 4);
                case toast -> Math.min(1f, Math.max(0f, (duration - elapsed) / (duration * 0.1f)));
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
        return switch (type) {
            case announce, toast -> announcement() != null;
            case notify -> current(notification) && notification.age() < 3.5f;
            default -> false;
        };
    }

    public static void show(MessageType type, String text, float seconds) {
        if (type == MessageType.notify) {
            if (Vars.state.isMenu()) return;
            notification = new Message(type, text, Time.millis(), 4.5f);
            Sounds.uiNotify.play();
        } else if (seconds > 0f) {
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

    private static boolean current(Message message) {
        return message != null && message.age() < message.duration;
    }

    private static void clear() {
        announcement = null;
        notification = null;
    }
}

