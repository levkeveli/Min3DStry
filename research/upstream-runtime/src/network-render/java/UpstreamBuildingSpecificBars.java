import arc.Core;
import arc.graphics.Color;
import arc.struct.Seq;
import java.nio.charset.StandardCharsets;
import mindustry.Vars;
import mindustry.core.UI;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.ui.Bar;
import port.render.UpstreamLabelText;

/** Displays the stock building-specific Bar providers in the handheld HUD. */
final class UpstreamBuildingSpecificBars {
    private static final float inset = 4f, width = 148f, height = 19f;
    private final Seq<Row> rows = new Seq<>();
    private final Seq<Row> lastRows = new Seq<>();
    private final Color tint = new Color();
    private Building current;
    private Building lastBuilding;

    void clear() {
        current = null;
        rows.clear();
        lastBuilding = null;
        lastRows.clear();
    }

    private void select(Building building) {
        if (building == lastBuilding) {
            rows.clear();
            rows.addAll(lastRows);
            current = building;
            return;
        }
        lastBuilding = current;
        lastRows.clear();
        lastRows.addAll(rows);
        current = building;
        rows.clear();
        for (String key : building.block.barNames()) {
            if (commonBar(key)) continue;
            Bar bar = building.block.buildBar(key, building);
            if (bar != null && bar.hasValue()) rows.add(new Row(key, bar));
        }
    }

    private static boolean commonBar(String key) {
        return key.equals("health") || key.equals("power") || key.equals("items")
            || key.equals("liquid") || key.startsWith("liquid-");
    }

    float draw(UpstreamTerrainRenderProbe target, UpstreamLiveBuildControls controls, Team viewer, float y,
               float delta) {
        var building = Vars.world.build(controls.cursorX(), controls.cursorY());
        if (building == null || building.team != viewer) {
            clear();
            return y;
        }
        boolean changed = building != current;
        if (changed) select(building);
        for (var row : rows) {
            if (y + height > 236f) break;
            row.bar.act(delta);
            row.bar.advanceValue();
            row.updateLabel();
            UpstreamBuildingPowerHud.drawPatch(target, Core.atlas.find("bar"), y, width, 0xff191919);
            float fraction = row.bar.displayValue();
            float fill = width * fraction;
            var color = row.bar.displayColor(tint);
            if (fill > 0f) {
                UpstreamBuildingPowerHud.drawPatch(target, Core.atlas.find("bar-top"), y, fill, color.abgr());
            }
            target.hudLabel(row.encodedLabel, row.encodedGlyphs, inset, y, width, height);
            if (changed) {
                System.out.println("UPSTREAM_BUILDING_BAR block=" + building.block.name + " key=" + row.key
                    + " y=" + Math.round(y) + " fill=" + Math.round(1000f * fraction)
                    + " tint=" + color.rgba() + " label=" + row.label);
            }
            y += height + 3f;
        }
        return y;
    }

    private static final class Row {
        private final String key;
        private final Bar bar;
        private String label;
        private byte[] encodedLabel;
        private int[] encodedGlyphs;

        private Row(String key, Bar bar) {
            this.key = key;
            this.bar = bar;
        }

        private void updateLabel() {
            String name = bar.displayName().toString();
            if (name.equals(label)) return;
            label = name;
            var formatted = UpstreamLabelText.parse(UI.formatIcons(name));
            encodedLabel = (formatted.plain() + "\0").getBytes(StandardCharsets.UTF_8);
            encodedGlyphs = UpstreamHudLabels.encodeLabel(formatted);
        }
    }
}
