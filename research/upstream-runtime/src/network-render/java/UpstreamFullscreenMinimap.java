import arc.Core;
import java.nio.charset.StandardCharsets;
import mindustry.core.UI;
import port.render.UpstreamLabelText;

/** Draws the shared full-world minimap over the top-screen HUD. */
final class UpstreamFullscreenMinimap {
    private static final int TEXTURE_SIZE = 64;
    private final String closeKeys;
    private byte[] title, back;
    private int[] titleCharacters, backCharacters;

    UpstreamFullscreenMinimap(String closeKeys) {
        this.closeKeys = closeKeys;
    }

    static byte[] upload(UpstreamTerrainRenderProbe target) {
        byte[] pixels = UpstreamMinimap.sample(TEXTURE_SIZE);
        if (pixels != null) target.uploadFullscreenMinimap(pixels, TEXTURE_SIZE);
        return pixels;
    }

    void draw(UpstreamTerrainRenderProbe target, UpstreamMinimapView view) {
        if (!view.open()) return;
        target.hudPanel(0f, 0f, UpstreamMinimapView.screenWidth, UpstreamMinimapView.screenHeight, 0xFF000000);
        target.drawMinimapAt(view.x(), view.y(), view.width(), view.height());
        if (title == null) {
            String heading = Core.bundle.get("minimap");
            String exit = Core.bundle.get("back") + "  " + closeKeys;
            title = (heading + "\0").getBytes(StandardCharsets.UTF_8);
            back = (exit + "\0").getBytes(StandardCharsets.UTF_8);
            titleCharacters = UpstreamHudLabels.encodeLabel(UpstreamLabelText.parse(UI.formatIcons(heading)));
            backCharacters = UpstreamHudLabels.encodeLabel(UpstreamLabelText.parse(UI.formatIcons(exit)));
        }
        target.drawObjectiveAt(title, titleCharacters, null, 8f, 4f);
        target.drawObjectiveAt(back, backCharacters, null, 8f, 196f);
    }
}
