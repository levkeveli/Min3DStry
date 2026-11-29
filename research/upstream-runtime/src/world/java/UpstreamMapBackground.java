import arc.Core;
import arc.Events;
import arc.files.Fi;
import arc.graphics.Pixmap;
import arc.graphics.Texture;
import arc.graphics.g2d.TextureRegion;
import arc.math.Mathf;
import arc.util.ArcRuntimeException;
import java.util.Objects;
import mindustry.Vars;
import mindustry.game.EventType.WorldLoadEvent;

/** Resolves stock map background textures and uses Arc's original scroll coordinates. */
final class UpstreamMapBackground {
    private static int worldGeneration;

    static {
        Events.on(WorldLoadEvent.class, event -> worldGeneration++);
    }

    private final TextureRegion region = new TextureRegion();
    private String path;
    private int generation = -1;

    void draw(UpstreamTerrainDrawProbe.TerrainTarget target, int left, int bottom, int width, int height) {
        var rules = Vars.state.rules;
        String selected = rules.planetBackground == null || !rules.planetBackground.drawSkybox
            ? rules.backgroundTexture : null;
        if (generation != worldGeneration || !Objects.equals(path, selected)) {
            path = selected;
            generation = worldGeneration;
            region.texture = null;
            if (selected != null) load(target, selected);
            if (region.texture == null) target.setMapBackground(null);
        }
        if (selected != null && region.texture == null) return;
        if (region.texture != null) drawTexture(target, left, bottom, width, height);
        if (rules.planetBackground != null) target.drawPlanetBackground(rules.planetBackground, worldGeneration);
    }

    private void drawTexture(UpstreamTerrainDrawProbe.TerrainTarget target, int left, int bottom, int width, int height) {
        var rules = Vars.state.rules;
        float viewWidth = width * Vars.tilesize;
        float viewHeight = height * Vars.tilesize;
        float centerX = (left - 0.5f) * Vars.tilesize + viewWidth / 2f;
        float centerY = (bottom - 0.5f) * Vars.tilesize + viewHeight / 2f;
        float scrolledX = 0f, scrolledY = 0f;
        if (!Mathf.zero(rules.backgroundSpeed)) {
            scrolledX = centerX / rules.backgroundSpeed;
            scrolledY = centerY / rules.backgroundSpeed;
        }
        region.u = region.v = 0f;
        region.u2 = rules.backgroundScl;
        region.v2 = rules.backgroundScl / (viewWidth / viewHeight);
        region.scroll(scrolledX + rules.backgroundOffsetX, -scrolledY + rules.backgroundOffsetY);
        target.drawMapBackground(region.u, region.v, region.u2, region.v2);
    }

    private void load(UpstreamTerrainDrawProbe.TerrainTarget target, String name) {
        final var resolver = Core.assets == null ? Vars.tree : Core.assets.getFileHandleResolver();
        Fi file = resolver.resolve(name);
        if (!file.extEquals("png")) return;
        if (!file.exists()) {
            var image = Vars.state.data.getImages().find(asset -> asset.path.equals(name) || asset.getFullPath().equals(name));
            file = image == null ? new Fi("/romfs").child(name) : image.getCacheFile();
            if (file == null || !file.exists()) return;
        }

        Pixmap pixmap;
        try {
            pixmap = new Pixmap(file);
        } catch (ArcRuntimeException invalid) {
            System.out.println("UPSTREAM_MAP_BACKGROUND invalid=" + name);
            return;
        }
        try {
            // The upload copies the original RGBA pixels, so no Java image stays live.
            if (target.setMapBackground(pixmap)) region.texture = new BackgroundTexture(pixmap.width, pixmap.height);
        } finally {
            pixmap.dispose();
        }
    }

    private static final class BackgroundTexture extends Texture {
        BackgroundTexture(int width, int height) {
            this.width = width;
            this.height = height;
        }
    }
}
