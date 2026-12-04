import arc.Core;
import arc.files.Fi;
import arc.graphics.g2d.TextureAtlas.TextureAtlasData;
import arc.util.Strings;
import java.nio.charset.StandardCharsets;
import mindustry.core.UI;
import mindustry.gen.Sounds;
import port.render.UpstreamLabelText;

/** Shared visual palette, cached stock typography, and stock sprite lookup for Variant C. */
public final class VariantCTheme {
    static final int TOP_SCREEN = 0;
    static final int BOTTOM_SCREEN = 1;
    static final int ALIGN_LEFT = -1;
    static final int ALIGN_CENTER = 0;
    static final int ALIGN_RIGHT = 1;

    // Tactical Slate & Amber palette (ABGR8888 for Citro2D).
    static final int BG_DEEP = abgr(18, 22, 28, 255);
    static final int BG_PANEL = abgr(27, 33, 42, 255);
    static final int BG_HUD = abgr(20, 25, 32, 224);
    static final int BG_SCRIM = abgr(10, 13, 17, 184);
    static final int BG_CARD = abgr(39, 47, 59, 255);
    static final int BG_CARD_ALT = abgr(32, 39, 49, 255);
    static final int BG_ACTIVE_AMBER = abgr(78, 61, 32, 255);
    static final int BG_ACTIVE_CYAN = abgr(31, 61, 77, 255);
    static final int BG_ACTIVE_GREEN = abgr(32, 66, 48, 255);
    static final int BG_ACTIVE_RED = abgr(82, 34, 34, 255);

    static final int BORDER_SUBTLE = abgr(68, 80, 96, 255);
    static final int BORDER_BRIGHT = abgr(94, 109, 128, 255);
    static final int BORDER_AMBER = abgr(255, 211, 127, 255);
    static final int BORDER_CYAN = abgr(105, 200, 232, 255);
    static final int BORDER_GREEN = abgr(132, 217, 162, 255);
    static final int BORDER_RED = abgr(240, 110, 91, 255);

    static final int TEXT_PRIMARY = abgr(240, 243, 246, 255);
    static final int TEXT_MUTED = abgr(156, 169, 182, 255);
    static final int TEXT_AMBER = abgr(255, 211, 127, 255);
    static final int TEXT_CYAN = abgr(120, 212, 242, 255);
    static final int TEXT_GREEN = abgr(132, 217, 162, 255);
    static final int TEXT_RED = abgr(245, 130, 112, 255);
    static final int TEXT_DARK = abgr(20, 24, 29, 255);

    static final int BAR_TRACK = abgr(16, 20, 26, 255);

    static final int CATALOG_ITEM = 0;
    static final int CATALOG_BLOCK = 1;
    static final int CATALOG_UNIT = 2;

    record AtlasRect(int page, int left, int top, int width, int height) {}

    private static final class TextCacheEntry {
        String key;
        byte[] utf8;
        int[] glyphs;
        long used;
    }

    private static final int CACHE_SIZE = 96;
    private static final TextCacheEntry[] cache = new TextCacheEntry[CACHE_SIZE];
    private static long cacheClock;
    private static AtlasRect cachedLogo;
    private static boolean logoChecked;

    static {
        for (int i = 0; i < CACHE_SIZE; i++) cache[i] = new TextCacheEntry();
    }

    private VariantCTheme() {}

    static int abgr(int r, int g, int b, int a) {
        return ((a & 0xff) << 24) | ((b & 0xff) << 16) | ((g & 0xff) << 8) | (r & 0xff);
    }

    static void playClick() {
        try {
            if (Core.audio != null && Sounds.uiButton != null) Sounds.uiButton.play();
        } catch (Throwable ignored) {
            // Audio may be closed or uninitialized in host probes.
        }
    }

    static void drawText(UpstreamTerrainRenderProbe target, String markup,
                         float x, float y, float maxW, float scale, int align, int color) {
        if (markup == null || markup.isEmpty()) return;
        TextCacheEntry entry = lookup(markup);
        target.uiText(entry.utf8, entry.glyphs, x, y, maxW, scale, align, color);
    }

    private static TextCacheEntry lookup(String markup) {
        TextCacheEntry victim = cache[0];
        for (int i = 0; i < CACHE_SIZE; i++) {
            TextCacheEntry entry = cache[i];
            if (markup.equals(entry.key)) {
                entry.used = ++cacheClock;
                return entry;
            }
            if (entry.key == null) {
                victim = entry;
                break;
            }
            if (entry.used < victim.used) victim = entry;
        }
        String formatted = UI.formatIcons(markup);
        var parsed = UpstreamLabelText.parse(formatted);
        String plain = parsed.plain().isEmpty() ? Strings.stripColors(markup) : parsed.plain();
        victim.key = markup;
        victim.utf8 = (plain + "\0").getBytes(StandardCharsets.UTF_8);
        victim.glyphs = UpstreamHudLabels.encodeLabel(parsed);
        victim.used = ++cacheClock;
        return victim;
    }

    static void drawProgressBar(UpstreamTerrainRenderProbe target, float x, float y, float w, float h,
                                float fraction, int fillColor, int borderColor) {
        float clamped = Math.max(0f, Math.min(1f, Float.isNaN(fraction) ? 0f : fraction));
        target.uiBox(x, y, w, h, BAR_TRACK, borderColor, 0);
        if (w > 2f && h > 2f && clamped > 0f) {
            float fillW = Math.max(1f, (w - 2f) * clamped);
            target.uiRect(x + 1f, y + 1f, fillW, h - 2f, fillColor);
        }
    }

    static AtlasRect logoRegion(Fi atlasFile) {
        if (logoChecked) return cachedLogo;
        logoChecked = true;
        if (Core.atlas != null) {
            var region = Core.atlas.find("logo");
            if (region != null && region.found()) {
                cachedLogo = new AtlasRect(
                    UpstreamTerrainDrawProbe.pageIndex(region),
                    region.getX(), region.getY(), region.width, region.height);
                return cachedLogo;
            }
        }
        if (atlasFile == null || !atlasFile.exists()) return null;
        try (var read = atlasFile.reads()) {
            for (byte magic : TextureAtlasData.formatHeader) {
                if (read.b() != magic) return null;
            }
            if (read.b() != TextureAtlasData.formatVersion) return null;
            for (int page = 0; read.checkEOF() != -1; page++) {
                read.str();
                read.s();
                read.s();
                read.i();
                int count = read.i();
                if (count < 0) return null;
                for (int i = 0; i < count; i++) {
                    String name = read.str();
                    int x = read.s(), y = read.s(), w = read.s(), h = read.s();
                    if (read.bool()) { read.s(); read.s(); read.s(); read.s(); }
                    if (read.bool()) { read.s(); read.s(); read.s(); read.s(); }
                    if (read.bool()) { read.s(); read.s(); read.s(); read.s(); }
                    if ("logo".equals(name)) {
                        cachedLogo = new AtlasRect(page, x, y, w, h);
                        return cachedLogo;
                    }
                }
            }
        } catch (Throwable ignored) {
            // Fall back to crisp stock font header if atlas cannot be scanned.
        }
        return null;
    }
}
