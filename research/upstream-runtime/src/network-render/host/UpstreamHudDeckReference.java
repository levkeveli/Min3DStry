import arc.Core;
import arc.files.Fi;
import arc.graphics.g2d.TextureAtlas;
import arc.graphics.g2d.TextureRegion;
import arc.util.I18NBundle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import mindustry.Vars;
import mindustry.content.Items;
import mindustry.core.ContentLoader;

/**
 * Host coverage for the variant-B "signal deck" HUD: color packing, top-screen
 * layout invariants and the draw-call sequence of every deck component against
 * a recording {@link UpstreamHudTarget} mock. Run via {@code runHudDeckJvm}.
 */
public final class UpstreamHudDeckReference implements UpstreamHudTarget {
    record Panel(float x, float y, float w, float h, int color) {}
    record Line(float x1, float y1, float x2, float y2, float thickness, int color) {}
    record Label(float x, float y, float w, float h) {}
    record Sprite(float x, float y, float w, float h) {}
    record Row(float x, float y) {}

    final List<Panel> panels = new ArrayList<>();
    final List<Line> lines = new ArrayList<>();
    final List<Label> labels = new ArrayList<>();
    final List<Sprite> sprites = new ArrayList<>();
    final List<Row> rows = new ArrayList<>();

    @Override
    public int hudPanel(float x, float y, float width, float height, int color) {
        panels.add(new Panel(x, y, width, height, color));
        return 1;
    }

    @Override
    public void hudLine(float x1, float y1, float x2, float y2, float thickness, int color) {
        lines.add(new Line(x1, y1, x2, y2, thickness, color));
    }

    @Override
    public void hudLabel(byte[] label, int[] characters, float x, float y, float width, float height) {
        labels.add(new Label(x, y, width, height));
    }

    @Override
    public int hudSprite(TextureRegion region, int left, int top, int sourceWidth, int sourceHeight,
                         float x, float y, float width, float height, int color) {
        sprites.add(new Sprite(x, y, width, height));
        return 1;
    }

    @Override
    public float drawObjectiveAt(byte[] label, int[] characters, TextureRegion icon, float x, float y) {
        rows.add(new Row(x, y));
        return y + 23f;
    }

    public static void main(String[] args) {
        if (args.length > 1) throw new IllegalArgumentException("Expected an optional stock bundle base");
        Fi bundleBase;
        if (args.length == 1) {
            bundleBase = new Fi(args[0]);
        } else {
            Fi dir = Fi.tempDirectory("huddeck");
            dir.child("bundle.properties").writeString("none=none\n", false);
            bundleBase = dir.child("bundle");
        }
        Core.bundle = I18NBundle.createBundle(bundleBase, Locale.ROOT);
        Core.atlas = new TextureAtlas();
        Vars.content = new ContentLoader();
        Vars.content.createBaseContent();

        // Color packing matches Citro2D's C2D_Color32 byte order (ABGR ints).
        require(UpstreamHudDeck.argb(250, 213, 107, 255) == 0xFF6BD5FA, "accent packing");
        require(UpstreamHudDeck.ACCENT == 0xFF6BD5FA, "ACCENT is stock Pal.accent amber");
        require(UpstreamHudDeck.PANEL == 0xE8201B18, "PANEL keeps the stock panel base color");
        require(UpstreamHudDeck.DANGER == 0xFF6175F1, "DANGER packing");
        require(UpstreamHudDeck.argb(65, 74, 88, 255) == 0xFF584A41, "EDGE is the stock grid color");
        require(UpstreamHudDeck.EDGE == 0xFF584A41, "EDGE constant");

        // Top-screen layout invariants (400x240).
        require(UpstreamHudDeck.STRIP_H == 26f, "strip height");
        require(UpstreamHudDeck.UNIT_Y + UpstreamHudDeck.UNIT_H <= UpstreamHudDeck.COL_TOP, "column below unit card");
        require(UpstreamHudDeck.COL_X + UpstreamHudDeck.COL_W <= UpstreamHudDeck.CORE_X, "columns do not overlap");
        require(UpstreamHudDeck.CORE_X + UpstreamHudDeck.CORE_W <= 400f, "core card inside screen");
        require(UpstreamHudDeck.CORE_Y >= UpstreamHudDeck.STRIP_H, "core card below strip");
        require(UpstreamHudDeck.BOSS_X >= 0f && UpstreamHudDeck.BOSS_X + UpstreamHudDeck.BOSS_W <= 400f, "boss bar width");
        require(UpstreamHudDeck.BOSS_Y + UpstreamHudDeck.BOSS_H <= 240f, "boss bar inside screen");

        var deck = new UpstreamHudDeck();
        var rec = new UpstreamHudDeckReference();

        // Top strip: full-width panel, amber header edge, three text cells.
        deck.topStrip(rec, "Wave 1", "mission", "Ground Zero");
        require(rec.panels.size() == 1 && rec.panels.get(0).w() == 400f && rec.panels.get(0).h() == 26f,
            "strip panel");
        require(rec.lines.stream().anyMatch(l -> l.thickness() == 2f && l.color() == UpstreamHudDeck.ACCENT
            && l.y1() == 0f && l.x2() == 400f), "strip accent edge");
        require(rec.labels.size() == 3, "strip cells");
        require(rec.labels.stream().allMatch(l -> l.y() >= 0f && l.y() + l.h() <= 26f), "strip cells inside strip");

        // Unit card with no unit: panel, frame, accent edge, one label.
        rec.panels.clear(); rec.lines.clear(); rec.labels.clear();
        deck.unitPanel(rec, null);
        require(rec.panels.size() == 1 && rec.panels.get(0).x() == UpstreamHudDeck.UNIT_X
            && rec.panels.get(0).h() == UpstreamHudDeck.UNIT_H, "unit card panel");
        require(rec.lines.stream().filter(l -> l.color() == UpstreamHudDeck.EDGE).count() == 4f, "unit card frame");
        require(rec.lines.stream().anyMatch(l -> l.thickness() == 2f && l.color() == UpstreamHudDeck.ACCENT),
            "unit card accent edge");
        require(rec.labels.size() == 1, "unit card label");

        // Status column: rows at COL_X below the unit card, framed.
        rec.panels.clear(); rec.lines.clear(); rec.rows.clear();
        var statusRows = List.of(
            new UpstreamObjectiveHud.Row("Wave 1", "Wave 1", "none", null),
            new UpstreamObjectiveHud.Row("120/120", "120/120", "none", null),
            new UpstreamObjectiveHud.Row("Copper 40", "Copper 40", "copper", null));
        float end = deck.statusColumn(rec, statusRows, UpstreamHudDeck.COL_TOP);
        require(rec.rows.size() == 3 && rec.rows.stream().allMatch(r -> r.x() == UpstreamHudDeck.COL_X),
            "status rows in column");
        require(rec.rows.get(0).y() == UpstreamHudDeck.COL_TOP, "column starts at COL_TOP");
        require(end == UpstreamHudDeck.COL_TOP + 3 * 23f, "column end y");
        require(rec.lines.stream().filter(l -> l.color() == UpstreamHudDeck.EDGE).count() == 4f, "column frame");

        // Core card: panel plus header label; item counts stay inside the card.
        rec.panels.clear(); rec.lines.clear(); rec.labels.clear(); rec.sprites.clear();
        // Pre-set icons so the empty mock atlas is never queried.
        Items.copper.uiIcon = new TextureRegion();
        Items.lead.uiIcon = new TextureRegion();
        var items = List.of(new UpstreamCoreItems.Entry(Items.copper, 40),
            new UpstreamCoreItems.Entry(Items.lead, 12));
        deck.corePanel(rec, items);
        require(rec.panels.size() == 1 && rec.panels.get(0).x() == UpstreamHudDeck.CORE_X, "core card panel");
        float coreH = rec.panels.get(0).h();
        require(coreH == 24f + 20f + 4f, "core card height for two items in one row");
        require(rec.labels.stream().allMatch(l -> l.x() >= UpstreamHudDeck.CORE_X
            && l.x() + l.w() <= UpstreamHudDeck.CORE_X + UpstreamHudDeck.CORE_W
            && l.y() + l.h() <= UpstreamHudDeck.CORE_Y + coreH), "core labels inside card");

        // Boss bar: framed bottom card with a danger fill bar.
        rec.panels.clear(); rec.lines.clear(); rec.labels.clear();
        deck.bossBar(rec, new UpstreamBossHud.Summary(1, 50f, 100f, "Guardian"));
        require(rec.panels.size() == 3, "boss card plus track plus fill");
        require(rec.panels.get(2).w() == (UpstreamHudDeck.BOSS_W - 8f) * 0.5f, "boss fill at 50%");
        require(rec.panels.get(2).color() == UpstreamHudDeck.DANGER, "boss fill color");

        // Menu card: framed panel, accent marker on the selected row only.
        rec.panels.clear(); rec.lines.clear(); rec.rows.clear();
        byte[][] menuLabels = {UpstreamHudDeck.utf8("Title"), UpstreamHudDeck.utf8("> Play"), UpstreamHudDeck.utf8("  Quit")};
        int[][] menuChars = {UpstreamHudDeck.chars("Title"), UpstreamHudDeck.chars("> Play"), UpstreamHudDeck.chars("  Quit")};
        float cardBottom = UpstreamHudDeck.menuCard(rec, menuLabels, menuChars, 1, 84f, 12f, 232f);
        require(rec.panels.size() == 1 && rec.panels.get(0).x() == 84f && rec.panels.get(0).w() == 232f, "menu card panel");
        require(rec.rows.size() == 3 && rec.rows.get(0).x() == 94f, "menu rows inside card");
        require(cardBottom == 12f + 30f + 3 * 24f + 6f, "menu card height");
        long markers = rec.lines.stream().filter(l -> l.thickness() == 3f && l.color() == UpstreamHudDeck.ACCENT).count();
        require(markers == 1, "one accent marker on the selected row");

        // Every recorded element stays on the 400x240 top screen.
        for (var p : rec.panels) {
            require(p.x() >= 0f && p.y() >= 0f && p.x() + p.w() <= 400f && p.y() + p.h() <= 240f, "panel in bounds");
        }

        System.out.println("UPSTREAM_HUD_DECK_VARIANT_B ok strip=" + (int) UpstreamHudDeck.STRIP_H
            + " colTop=" + (int) UpstreamHudDeck.COL_TOP + " coreX=" + (int) UpstreamHudDeck.CORE_X
            + " accent=0x" + Integer.toHexString(UpstreamHudDeck.ACCENT));
    }

    private static void require(boolean condition, String what) {
        if (!condition) throw new AssertionError("variant B deck check failed: " + what);
    }
}
