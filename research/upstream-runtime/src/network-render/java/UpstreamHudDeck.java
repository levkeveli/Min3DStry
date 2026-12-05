import arc.Core;
import arc.graphics.g2d.TextureRegion;
import java.nio.charset.StandardCharsets;
import port.render.UpstreamLabelText;
import java.util.List;
import mindustry.Vars;
import mindustry.core.UI;
import mindustry.game.Rules;
import mindustry.gen.Unit;
import mindustry.world.blocks.storage.CoreBlock.CoreBuild;
import mindustry.content.Blocks;

/**
 * Variant B of the New 3DS HUD comparison: the "signal deck" layout.
 *
 * <p>The top screen keeps the stock world view and gains a readable command
 * deck: a full-width status strip, a framed unit card with health/ammo bars,
 * a framed status column and a framed core-item card, all in the stock v160.8
 * font with stock item icons. The bottom screen keeps its proven touch
 * geometry (asserted by pixel probes) and is restyled in the native renderer
 * with the same palette. Selection/active state is always amber, removal and
 * quit confirmation red, so feedback stays consistent across screens.
 *
 * <p>Colors are packed ABGR ints matching Citro2D's {@code C2D_Color32} byte
 * order; {@link #argb} builds them from plain RGBA so the palette is testable
 * on the JVM host. Label encoding is cached per row list, mirroring the stock
 * HUD's own invalidation pattern.
 */
final class UpstreamHudDeck {
    // Palette (RGBA -> ABGR).
    static final int PANEL = argb(24, 27, 32, 232);
    static final int PANEL_SOFT = argb(45, 52, 64, 255);
    static final int EDGE = argb(65, 74, 88, 255);
    static final int ACCENT = argb(250, 213, 107, 255);
    static final int ACCENT_DIM = argb(85, 71, 52, 255);
    static final int HEALTH = argb(102, 255, 126, 255);
    static final int AMMO = argb(111, 224, 206, 255);
    static final int DANGER = argb(241, 117, 97, 255);
    static final int WHITE = argb(255, 255, 255, 255);

    // Top-screen geometry (400x240 logical pixels, y grows downward).
    static final float STRIP_H = 26f;
    static final float COL_X = 8f;
    static final float COL_W = 164f;
    static final float UNIT_X = 4f, UNIT_Y = 30f, UNIT_W = 132f, UNIT_H = 60f;
    static final float COL_TOP = 96f;
    static final float CORE_X = 264f, CORE_Y = 68f, CORE_W = 132f;
    static final float BOSS_X = 60f, BOSS_Y = 212f, BOSS_W = 280f, BOSS_H = 22f;

    private List<UpstreamObjectiveHud.Row> lastRows;
    private byte[][] rowLabels = new byte[0][];
    private int[][] rowCharacters = new int[0][];
    private String lastBossMarkup;
    private byte[] bossLabel;
    private int[] bossCharacters;

    /** Packs RGBA into the ABGR int expected by the native Citro2D helpers. */
    static int argb(int r, int g, int b, int a) {
        return (a << 24) | (b << 16) | (g << 8) | r;
    }

    static byte[] utf8(String text) {
        return (text + "\0").getBytes(StandardCharsets.UTF_8);
    }

    static int[] chars(String markup) {
        return UpstreamHudLabels.encodeLabel(UpstreamLabelText.parse(UI.formatIcons(markup)));
    }

    /** Draws a 1px rectangular frame; the distinctive deck outline. */
    static void frame(UpstreamHudTarget target, float x, float y, float w, float h) {
        target.hudLine(x, y, x + w, y, 1f, EDGE);
        target.hudLine(x, y + h, x + w, y + h, 1f, EDGE);
        target.hudLine(x, y, x, y + h, 1f, EDGE);
        target.hudLine(x + w, y, x + w, y + h, 1f, EDGE);
    }

    /** Amber top edge used on every deck card for consistent feedback. */
    static void accentEdge(UpstreamHudTarget target, float x, float y, float w) {
        target.hudLine(x, y, x + w, y, 2f, ACCENT);
    }

    /**
     * Full-width top status strip: wave/timer on the left, the urgent
     * notification or first objective in the center, sector/map on the right.
     */
    void topStrip(UpstreamHudTarget target, String left, String center, String right) {
        target.hudPanel(0f, 0f, 400f, STRIP_H, PANEL);
        accentEdge(target, 0f, 0f, 400f);
        if (left != null) target.hudLabel(utf8(left), chars(left), 8f, 4f, 168f, STRIP_H - 8f);
        if (center != null) target.hudLabel(utf8(center), chars(center), 182f, 4f, 122f, STRIP_H - 8f);
        if (right != null) target.hudLabel(utf8(right), chars(right), 310f, 4f, 86f, STRIP_H - 8f);
    }

    /** Left unit card: name, health bar, ammo bar and numeric stats. */
    void unitPanel(UpstreamHudTarget target, Unit unit) {
        target.hudPanel(UNIT_X, UNIT_Y, UNIT_W, UNIT_H, PANEL);
        frame(target, UNIT_X, UNIT_Y, UNIT_W, UNIT_H);
        accentEdge(target, UNIT_X, UNIT_Y + 1f, UNIT_W);
        if (unit == null) {
            String none = Core.bundle.get("none");
            target.hudLabel(utf8(none), chars(none), UNIT_X + 6f, UNIT_Y + 20f, UNIT_W - 12f, 16f);
            return;
        }
        String name = unit.type.localizedName == null ? unit.type.name : unit.type.localizedName;
        target.hudLabel(utf8(name), chars(name), UNIT_X + 6f, UNIT_Y + 4f, UNIT_W - 12f, 12f);
        bar(target, UNIT_X + 6f, UNIT_Y + 20f, UNIT_W - 12f, 8f,
            unit.maxHealth <= 0f ? 0f : Math.max(0f, Math.min(1f, unit.health / unit.maxHealth)), HEALTH);
        float ammo = unit.type.ammoCapacity > 0 ? Math.max(0f, Math.min(1f, unit.ammof())) : 0f;
        bar(target, UNIT_X + 6f, UNIT_Y + 34f, UNIT_W - 12f, 8f, ammo, AMMO);
        String stats = Math.round(unit.health) + "/" + Math.round(unit.maxHealth)
            + (unit.type.ammoCapacity > 0 ? "  " + Math.round(unit.ammof() * 100) + "%" : "");
        target.hudLabel(utf8(stats), chars(stats), UNIT_X + 6f, UNIT_Y + 46f, UNIT_W - 12f, 12f);
    }

    /** Bar: dark track, 1px frame, colored fill. */
    static void bar(UpstreamHudTarget target, float x, float y, float w, float h, float fraction, int color) {
        target.hudPanel(x, y, w, h, PANEL_SOFT);
        float fill = w * Math.max(0f, Math.min(1f, fraction));
        if (fill > 0f) target.hudPanel(x, y, fill, h, color);
        frame(target, x, y, w, h);
    }

    /**
     * Stock status rows inside a framed left column starting at {@code y};
     * returns the y below the column for the building bars to continue.
     */
    float statusColumn(UpstreamHudTarget target, List<UpstreamObjectiveHud.Row> rows, float y) {
        if (!rows.equals(lastRows)) {
            rowLabels = new byte[rows.size()][];
            rowCharacters = new int[rows.size()][];
            for (int i = 0; i < rows.size(); i++) {
                rowLabels[i] = utf8(rows.get(i).text());
                rowCharacters[i] = chars(rows.get(i).markup());
            }
            lastRows = List.copyOf(rows);
        }
        float top = y;
        for (int i = 0; i < rowLabels.length && y < 240f; i++) {
            y = target.drawObjectiveAt(rowLabels[i], rowCharacters[i], rows.get(i).icon(), COL_X, y);
        }
        if (y > top) frame(target, UNIT_X, top - 2f, COL_W + 4f, y - top + 2f);
        return y;
    }

    /** Right core card: stock item icons with counts in two columns. */
    void corePanel(UpstreamHudTarget target, List<UpstreamCoreItems.Entry> items) {
        int rows = Math.max(1, (items.size() + 1) / 2);
        float h = 24f + rows * 20f + 4f;
        target.hudPanel(CORE_X, CORE_Y, CORE_W, h, PANEL);
        frame(target, CORE_X, CORE_Y, CORE_W, h);
        accentEdge(target, CORE_X, CORE_Y + 1f, CORE_W);
        String header = Blocks.coreShard.localizedName;
        target.hudLabel(utf8(header), chars(header), CORE_X + 6f, CORE_Y + 3f, CORE_W - 12f, 14f);
        for (int i = 0; i < items.size(); i++) {
            var entry = items.get(i);
            int col = i % 2, row = i / 2;
            float x = CORE_X + 6f + col * 64f, y = CORE_Y + 22f + row * 20f;
            var item = entry.item();
            if (item.uiIcon == null) item.loadIcon();
            if (item.uiIcon != null && item.uiIcon.found()) {
                TextureRegion icon = item.uiIcon;
                target.hudSprite(icon, 0, 0, icon.width, icon.height, x, y, 16f, 16f, WHITE);
            }
            target.hudLabel(utf8(entry.formatted()), chars(entry.formatted()), x + 20f, y - 2f, 40f, 16f);
        }
    }

    /** Bottom-center guardian bar in the deck frame. */
    void bossBar(UpstreamHudTarget target, UpstreamBossHud.Summary boss) {
        if (boss == null) return;
        if (!boss.markup().equals(lastBossMarkup)) {
            bossLabel = utf8(arc.util.Strings.stripColors(boss.markup()));
            bossCharacters = chars(boss.markup());
            lastBossMarkup = boss.markup();
        }
        target.hudPanel(BOSS_X, BOSS_Y, BOSS_W, BOSS_H, PANEL);
        frame(target, BOSS_X, BOSS_Y, BOSS_W, BOSS_H);
        accentEdge(target, BOSS_X, BOSS_Y + 1f, BOSS_W);
        target.hudLabel(bossLabel, bossCharacters, BOSS_X + 6f, BOSS_Y + 1f, BOSS_W - 12f, 12f);
        bar(target, BOSS_X + 4f, BOSS_Y + 15f, BOSS_W - 8f, 5f, boss.fraction(), DANGER);
    }

    /**
     * Centered menu card for the title and pause flows: framed panel, amber
     * header edge, rows at a fixed pitch, amber marker on the selected row.
     */
    static float menuCard(UpstreamHudTarget target, byte[][] labels, int[][] characters,
                          int selected, float cardX, float cardY, float cardW) {
        float rowPitch = 24f;
        float cardH = 30f + labels.length * rowPitch + 6f;
        target.hudPanel(cardX, cardY, cardW, cardH, PANEL);
        frame(target, cardX, cardY, cardW, cardH);
        accentEdge(target, cardX, cardY + 1f, cardW);
        float y = cardY + 8f;
        for (int i = 0; i < labels.length; i++) {
            if (i == selected) target.hudLine(cardX + 3f, y + 2f, cardX + 3f, y + 20f, 3f, ACCENT);
            target.drawObjectiveAt(labels[i], characters[i], null, cardX + 10f, y);
            y += rowPitch;
        }
        return cardY + cardH;
    }

    /** First wave/timer status text for the strip's left cell. */
    static String stripWaveText(Rules rules) {
        var texts = waveTexts(rules);
        return texts.isEmpty() ? "" : texts.get(0);
    }

    /** Wave-related status texts, from the shared pure v160.8 row logic. */
    static List<String> waveTexts(Rules rules) {
        var state = Vars.state;
        int enemyCores = 0;
        if (rules.attackMode && Vars.player != null && state.teams != null) {
            var playerTeam = Vars.player.team();
            for (var data : state.teams.present) {
                if (data.team != playerTeam) enemyCores += data.cores.size;
            }
        }
        return UpstreamStatusRows.texts(Core.bundle, rules.waves, state.isCampaign(), rules.attackMode,
            rules.waveTimer, rules.waveTimer && Vars.logic.isWaitingWave(), state.wave, rules.winWave,
            Math.max(0, state.enemies), enemyCores, (int) (state.wavetime / 60f));
    }

    /** Right cell of the top strip: sector and planet for campaign, else map name. */
    static String stripRightText() {
        var state = Vars.state;
        var sector = state.rules.sector;
        if (sector != null && state.isCampaign()) {
            return sector.planet.localizedName + " / " + sector.name();
        }
        return state.map == null ? "" : state.map.name();
    }

    static int coreCopper() {
        var player = Vars.player;
        CoreBuild core = player == null || player.team() == null ? null : player.team().core();
        return core == null ? 0 : core.items.get(mindustry.content.Items.copper);
    }
}
