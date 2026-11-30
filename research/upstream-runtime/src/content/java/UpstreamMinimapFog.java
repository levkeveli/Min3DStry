import arc.graphics.Color;
import arc.math.Mathf;
import mindustry.Vars;
import mindustry.world.meta.BlockFlag;

/** Composites the stock nearest-sampled minimap fog over the terrain and markers. */
final class UpstreamMinimapFog {
    private static final int SIDES = 20;
    private static final float ANGLE = 360f / SIDES;
    private static final float APOTHEM = Mathf.cosDeg(ANGLE / 2f);
    private static final float[] NORMAL_X = new float[SIDES], NORMAL_Y = new float[SIDES];

    static {
        for (int i = 0; i < SIDES; i++) {
            float angle = (i + 0.5f) * ANGLE;
            NORMAL_X[i] = Mathf.cosDeg(angle);
            NORMAL_Y[i] = Mathf.sinDeg(angle);
        }
    }

    private final int size;
    private final float firstX, firstY, stepX, stepY;
    private final boolean[] visible;

    private UpstreamMinimapFog(int size, float firstX, float firstY, float stepX, float stepY) {
        this.size = size;
        this.firstX = firstX;
        this.firstY = firstY;
        this.stepX = stepX;
        this.stepY = stepY;
        visible = new boolean[size * size];
    }

    static void apply(byte[] rgba, int size, float firstX, float firstY, float stepX, float stepY) {
        var rules = Vars.state.rules;
        if (!rules.fog || Vars.player == null || Vars.fogControl == null) return;
        var team = Vars.player.team();
        var discovered = Vars.fogControl.getDiscovered(team);
        // FogRenderer initializes the textures only after the viewed team has fog data.
        if (discovered == null) return;

        var mask = new UpstreamMinimapFog(size, firstX, firstY, stepX, stepY);
        for (var build : Vars.indexer.getFlagged(team, BlockFlag.hasFogRadius)) {
            mask.reveal(build.x / Vars.tilesize, build.y / Vars.tilesize, build.fogRadius());
        }
        for (var unit : team.data().units) {
            mask.reveal(unit.x / Vars.tilesize, unit.y / Vars.tilesize, unit.type.fogRadius);
        }

        int width = Vars.world.width(), height = Vars.world.height();
        float opacity = Float.isNaN(rules.dynamicColor.a) ? 0.5f : Math.max(0.5f, rules.dynamicColor.a);
        for (int y = 0; y < size; y++) {
            int tileY = mask.tileY(y);
            for (int x = 0; x < size; x++) {
                int tileX = mask.tileX(x);
                int sample = y * size + x;
                boolean interior = tileX > 0 && tileX < width - 1 && tileY > 0 && tileY < height - 1;
                if (rules.staticFog && (!interior || !discovered.get(tileX + tileY * width))) {
                    int index = sample * 4;
                    rgba[index] = rgba[index + 1] = rgba[index + 2] = 0;
                    rgba[index + 3] = (byte) 255;
                } else if (!interior || !mask.visible[sample]) {
                    blendDynamic(rgba, sample * 4, rules.dynamicColor, opacity);
                }
            }
        }
    }

    private int tileX(int x) {
        return Mathf.floor(firstX + x * stepX);
    }

    private int tileY(int y) {
        return Mathf.floor(firstY + y * stepY);
    }

    private void reveal(float centerX, float centerY, float radius) {
        if (radius <= 0f) return;
        // Nearest texture sampling can move the evaluated position by half a tile.
        int minX = Math.max(0, Mathf.ceil((centerX - radius - 0.5f - firstX) / stepX));
        int maxX = Math.min(size - 1, Mathf.floor((centerX + radius + 0.5f - firstX) / stepX));
        int minY = Math.max(0, Mathf.ceil((centerY - radius - 0.5f - firstY) / stepY));
        int maxY = Math.min(size - 1, Mathf.floor((centerY + radius + 0.5f - firstY) / stepY));
        for (int y = minY; y <= maxY; y++) {
            float dy = tileY(y) + 0.5f - centerY;
            for (int x = minX; x <= maxX; x++) {
                int sample = y * size + x;
                if (!visible[sample]) {
                    visible[sample] = insidePolygon(tileX(x) + 0.5f - centerX, dy, radius);
                }
            }
        }
    }

    private static boolean insidePolygon(float x, float y, float radius) {
        float distance = x * x + y * y;
        if (distance > radius * radius) return false;
        float inner = radius * APOTHEM;
        if (distance <= inner * inner) return true;
        for (int i = 0; i < SIDES; i++) {
            if (x * NORMAL_X[i] + y * NORMAL_Y[i] > inner) return false;
        }
        return true;
    }

    private static void blendDynamic(byte[] rgba, int index, Color color, float opacity) {
        float baseAlpha = (rgba[index + 3] & 255) / 255f;
        float base = baseAlpha * (1f - opacity);
        float alpha = base + opacity;
        rgba[index] = blend(rgba[index], color.r, base, opacity, alpha);
        rgba[index + 1] = blend(rgba[index + 1], color.g, base, opacity, alpha);
        rgba[index + 2] = blend(rgba[index + 2], color.b, base, opacity, alpha);
        rgba[index + 3] = (byte) Math.round(255f * alpha);
    }

    private static byte blend(byte component, float fog, float base, float opacity, float alpha) {
        return (byte) Math.round(((component & 255) * base + 255f * fog * opacity) / alpha);
    }
}
