import arc.Core;
import arc.struct.ObjectFloatMap;
import arc.util.Strings;
import java.util.ArrayList;
import java.util.List;
import mindustry.Vars;
import mindustry.game.Team;
import mindustry.gen.Sounds;
import mindustry.world.Tiles;
import mindustry.world.blocks.storage.CoreBlock.CoreBuild;

/** Session-local alerts derived from stock game state on either side of the connection. */
final class UpstreamNativeAlerts {
    private static final int capacity = 24, rowsPerPage = 6;
    private static final long damageTimeout = 4_000_000_000L, guardianTimeout = 5_000_000_000L;
    private final List<String> history = new ArrayList<>(capacity);
    private ObjectFloatMap<CoreBuild> observed = new ObjectFloatMap<>(), next = new ObjectFloatMap<>();
    private Tiles world;
    private Team team;
    private int wave, page;
    private long lastDamageUntil, messageUntil;
    private String message;
    private boolean open;

    void update(long now) {
        if (!Vars.state.isGame() || Vars.player == null) return;
        var currentTeam = Vars.player.team();
        if (world != Vars.world.tiles || team != currentTeam) {
            world = Vars.world.tiles;
            team = currentTeam;
            observed.clear();
            history.clear();
            message = null;
            messageUntil = lastDamageUntil = 0;
            wave = Vars.state.wave;
            close();
        }
        if (Vars.state.wave > wave && Vars.state.rules.waves) {
            String warning = UpstreamGuardianWarning.find(Vars.state.rules, Vars.state.wave);
            if (warning != null) publish(Strings.stripColors(warning), now + guardianTimeout);
        }
        wave = Vars.state.wave;

        next.clear();
        boolean damage = false;
        for (var core : team.cores()) {
            if (core.health < observed.get(core, core.health)) damage = true;
            next.put(core, core.health);
        }
        if (next.size < observed.size) damage = true;
        var previous = observed;
        observed = next;
        next = previous;
        if (damage) {
            String warning = Core.bundle.get("coreattack");
            if (now >= lastDamageUntil) publish(warning, now + damageTimeout);
            else if (warning.equals(message)) messageUntil = now + damageTimeout;
            lastDamageUntil = now + damageTimeout;
        }
    }

    private void publish(String text, long until) {
        if (history.size() == capacity) history.remove(capacity - 1);
        history.add(0, text);
        message = text;
        messageUntil = until;
        Sounds.uiNotify.play();
        System.out.println("UPSTREAM_NATIVE_ALERT " + text);
    }

    String active(long now) {
        return now < messageUntil ? message : null;
    }

    boolean open() {
        return open;
    }

    void show() {
        page = 0;
        open = true;
    }

    void close() {
        open = false;
    }

    void input(int pressed, int touch) {
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        if ((pressed & (2 | 1 << 3)) != 0 || (footer && x >= 80 && x < 240)) {
            close();
            return;
        }
        int step = ((pressed & ((1 << 4) | (1 << 7))) != 0 || (footer && x >= 240) ? 1 : 0)
            - ((pressed & ((1 << 5) | (1 << 6))) != 0 || (footer && x < 80) ? 1 : 0);
        page = Math.max(0, Math.min(lastPage(), page + step));
    }

    List<String> rows() {
        if (history.isEmpty()) return List.of("No alerts yet");
        int first = page * rowsPerPage;
        return history.subList(first, Math.min(first + rowsPerPage, history.size()));
    }

    private int lastPage() {
        return Math.max(0, (history.size() - 1) / rowsPerPage);
    }

    void draw(UpstreamTerrainRenderProbe target) {
        target.linkedSession(rows(), "Alerts", "", -1, page > 0, page < lastPage(), "", false);
    }
}
