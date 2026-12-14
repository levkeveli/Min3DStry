import java.util.List;

import arc.graphics.Color;
import arc.math.Mathf;
import arc.struct.Seq;
import mindustry.Vars;
import mindustry.game.SpawnGroup;
import mindustry.type.UnitType;

/** Bottom-screen view of the stock WaveGraph counts, totals and base health. */
final class UpstreamNativeWaveGraph {
    private static final int left = 1 << 5, right = 1 << 4, xButton = 1 << 10, yButton = 1 << 11;
    private static final int lButton = 1 << 9, rButton = 1 << 8;
    private static final int wavesPerPage = 16, plotLeft = 12, plotRight = 308, plotTop = 57, plotBottom = 151;
    private static final int graphLine = 0xff6bd5fa, gridLine = 0xff4b4340;
    private enum Metric { COUNTS, TOTAL, HEALTH }

    private final Seq<UnitType> types = new Seq<>();
    private final double[] plotted = new double[wavesPerPage];
    private final Color lineColor = new Color();
    private Seq<SpawnGroup> groups;
    private Metric metric;
    private int selected, first, unitIndex;
    private double ceiling;

    void close() {
        types.clear();
        groups = null;
    }

    void show(Seq<SpawnGroup> groups) {
        this.groups = groups;
        types.clear();
        for (var group : groups) types.addUnique(group.type);
        types.sort();
        selected = first = unitIndex = 0;
        metric = Metric.TOTAL;
        calculate();
    }

    private void calculate() {
        double peak = 1;
        for (int i = 0; i < wavesPerPage; i++) {
            double value = 0;
            for (var group : groups) {
                if (metric == Metric.COUNTS && (!types.any() || group.type != types.get(unitIndex))) continue;
                int count = group.getSpawned(first + i);
                float health = group.type.health;
                value += metric == Metric.HEALTH && Float.isFinite(health) ? health * (double)count : count;
            }
            plotted[i] = value;
            peak = Math.max(peak, value);
        }
        // Same 1 / 2 / 5 axis steps as the upstream WaveGraph.
        ceiling = 1;
        while (ceiling < peak) {
            if (2 * ceiling > peak) { ceiling *= 2; break; }
            if (5 * ceiling > peak) { ceiling *= 5; break; }
            ceiling *= 10;
        }
    }

    void input(int pressed, int touch) {
        int x = touch & 0xffff, y = touch >>> 16;
        boolean tapped = touch >= 0;
        int step = ((pressed & right) != 0 ? 1 : 0) - ((pressed & left) != 0 ? 1 : 0);
        if ((pressed & lButton) != 0 || tapped && y >= 216 && x < 80) step -= wavesPerPage;
        if ((pressed & rButton) != 0 || tapped && y >= 216 && x >= 240) step += wavesPerPage;
        if (step != 0) {
            int next = (int)Math.min(Integer.MAX_VALUE - wavesPerPage, Math.max(0L, (long)first + selected + step));
            int page = next / wavesPerPage * wavesPerPage;
            selected = next - page;
            if (first != page) {
                first = page;
                calculate();
            }
        }
        if (tapped && y >= plotTop && y <= plotBottom) {
            selected = Mathf.clamp(Math.round((x - plotLeft) * (wavesPerPage - 1f) / (plotRight - plotLeft)),
                0, wavesPerPage - 1);
        }
        if ((pressed & xButton) != 0 || tapped && y >= 158 && y < 182) {
            metric = switch (metric) {
                case TOTAL -> Metric.HEALTH;
                case HEALTH -> Metric.COUNTS;
                case COUNTS -> Metric.TOTAL;
            };
            calculate();
        } else if (metric == Metric.COUNTS && types.any() && ((pressed & yButton) != 0
            || tapped && y >= 184 && y < 208)) {
            unitIndex = (unitIndex + 1) % types.size;
            calculate();
        }
    }

    private float xAt(int column) {
        return plotLeft + column * ((plotRight - plotLeft) / (wavesPerPage - 1f));
    }

    private float yAt(int column) {
        return plotBottom - (plotBottom - plotTop) * (float)(plotted[column] / ceiling);
    }

    void draw(UpstreamTerrainRenderProbe target) {
        String mode = switch (metric) {
            case TOTAL -> "Total units";
            case HEALTH -> "Total base health";
            case COUNTS -> "Count by unit type";
        };
        UnitType unit = metric == Metric.COUNTS && types.any() ? types.get(unitIndex) : null;
        String title = "Wave " + (first + selected + 1) + "  /  " + (long)plotted[selected]
            + "   (scale 0-" + (long)ceiling + ")";
        target.linkedSession(List.of("", "", "", "", "X / " + mode,
            unit == null ? "" : "Y / " + unit.localizedName), title, "", -1, first > 0,
            first < Integer.MAX_VALUE - 2 * wavesPerPage, "", false, unit == null ? 0x10 : 0x30);
        target.hudPanel(8, 54, 304, 102, 0xff292521);
        for (int line = 0; line < 5; line++) {
            float y = plotTop + (plotBottom - plotTop) * line / 4f;
            target.hudLine(plotLeft, y, plotRight, y, 1, gridLine);
        }
        target.hudLine(xAt(selected), plotTop, xAt(selected), plotBottom, 1, 0xffaaa095);
        int color = unit == null ? graphLine : lineColor.fromHsv(
            unit.id / (float)Vars.content.units().size * 360f, 0.7f, 1f).abgr();
        for (int i = 1; i < wavesPerPage; i++) {
            target.hudLine(xAt(i - 1), yAt(i - 1), xAt(i), yAt(i), 2, color);
        }
    }
}
