import arc.Core;
import arc.util.Strings;
import java.util.List;
import mindustry.Vars;
import mindustry.gen.Call;
import mindustry.net.Packets.AdminAction;

/** Bottom-screen details and the pinned HudFragment wave action. */
final class UpstreamNativeWaveMenu {
    private static final int a = 1, backButtons = 2 | (1 << 3);
    private boolean open;

    void show() {
        open = true;
        System.out.println("UPSTREAM_NATIVE_WAVES open=true");
    }

    boolean open() {
        return open;
    }

    void close() {
        if (open) System.out.println("UPSTREAM_NATIVE_WAVES open=false");
        open = false;
    }

    void input(int pressed, int touch) {
        int x = touch & 0xffff, y = touch >>> 16;
        if ((pressed & backButtons) != 0 || (touch >= 0 && y >= 216 && x >= 80 && x < 240)) {
            close();
            return;
        }
        if (!canSend()) return;
        int rowTop = touch >= 0 ? 54 + waveRows().size() * 26 : 0;
        boolean send = (pressed & a) != 0
            || (touch >= 0 && x >= 8 && x < 312 && y >= rowTop && y < rowTop + 24);
        if (!send) return;
        if (Vars.net.client()) Call.adminRequest(Vars.player, AdminAction.wave, null);
        else Vars.logic.skipWave();
        System.out.println("UPSTREAM_NATIVE_WAVES sent=true live=" + Vars.net.client());
    }

    static boolean canSend() {
        var state = Vars.state;
        return state.isGame() && state.rules.waves && state.rules.waveSending
            && (Vars.net.server() || (Vars.player != null && Vars.player.admin) || !Vars.net.active())
            && state.enemies == 0
            // Stock WaveSpawner.isSpawning() always returns false on multiplayer clients.
            && (Vars.net.client() || (Vars.spawner != null && !Vars.spawner.isSpawning()));
    }

    private static List<String> waveRows() {
        var state = Vars.state;
        var rules = state.rules;
        if (!rules.waves) return List.of("Waves disabled");
        var rows = UpstreamStatusRows.texts(Core.bundle, true, state.isCampaign(), false,
            rules.waveTimer, rules.waveTimer && Vars.logic.isWaitingWave(), state.wave, rules.winWave,
            state.enemies, 0, Math.max(0, (int)(state.wavetime / 60f)));
        rows.replaceAll(Strings::stripColors);
        return rows;
    }

    void draw(UpstreamTerrainRenderProbe target) {
        var rows = waveRows();
        int action = -1, enabled = 0;
        if (canSend()) {
            action = rows.size();
            enabled = 1 << action;
            rows.add("Send next wave");
        }
        target.linkedSession(rows, "Waves", "", action, false, false, "", false, enabled);
    }
}
