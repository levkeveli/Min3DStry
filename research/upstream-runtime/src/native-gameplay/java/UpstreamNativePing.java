import mindustry.Vars;
import mindustry.core.UI;
import mindustry.gen.Call;
import mindustry.world.Tile;

/** Sends the pinned ping call for the selected World or map tile. */
final class UpstreamNativePing {
    static boolean available(Tile tile) {
        return tile != null && Vars.player != null && Vars.state.isGame();
    }

    static boolean send(Tile tile, String text) {
        if (!available(tile)) return false;
        Call.pingLocation(Vars.player, tile.worldx(), tile.worldy(), text == null ? null : UI.formatIcons(text));
        System.out.println("UPSTREAM_NATIVE_PING x=" + tile.x + " y=" + tile.y);
        return true;
    }

    static void editAndSend(Tile tile) {
        if (!available(tile)) return;
        String text = Vars.net.client()
            ? UpstreamLiveNetworkProbe.whileKeepingAlive(() -> UpstreamTerrainRenderProbe.editProcessorText("", Vars.maxPingTextLength))
            : UpstreamTerrainRenderProbe.editProcessorText("", Vars.maxPingTextLength);
        if (text != null) send(tile, text);
    }

    private UpstreamNativePing() {}
}
