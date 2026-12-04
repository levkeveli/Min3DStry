import arc.Core;
import arc.Settings;
import arc.math.Mathf;
import arc.struct.Seq;
import java.util.ArrayList;
import java.util.List;

/** Embedded stock preference editor. Players stay in their current Session. */
final class UpstreamNativeSessionSettings {
    private static final int a = 1, back = 2 | (1 << 3), right = 1 << 4, left = 1 << 5;
    private static final int up = 1 << 6, down = 1 << 7, r = 1 << 8, l = 1 << 9;
    private static final int pageSize = 6, rowTop = 54, rowHeight = 26;
    private static final int trackLeft = 16, trackRight = 303;
    private final String[] categories = UpstreamStockSettings.categories();
    private Settings settings;
    private Seq<UpstreamStockSettings.Entry> entries;
    private UpstreamStockSettings.Entry slider;
    private int category, focus;
    private boolean changed;

    boolean open() {
        return settings != null;
    }

    void show(Settings settings) {
        this.settings = settings;
        category = 0;
        System.out.println("UPSTREAM_NATIVE_SETTINGS open=true");
    }

    void close() {
        if (!open()) return;
        commit();
        entries = null;
        slider = null;
        settings = null;
        System.out.println("UPSTREAM_NATIVE_SETTINGS open=false");
    }

    private void commit() {
        if (changed) settings.manualSave();
        changed = false;
    }

    void input(int pressed, int touch) {
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        if ((pressed & back) != 0 || (footer && x >= 80 && x < 240)) {
            if (slider != null) {
                slider = null;
            } else if (entries != null) {
                commit();
                entries = null;
            } else {
                close();
            }
            return;
        }
        if (slider != null) {
            adjustSlider(pressed, touch, x, y);
            return;
        }

        int row = -1;
        if (touch >= 0 && x >= 8 && x < 312 && y >= rowTop
                && y < rowTop + pageSize * rowHeight && (y - rowTop) % rowHeight < 24) {
            row = (y - rowTop) / rowHeight;
        }
        int step = ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0);
        if (entries == null) {
            category = Math.floorMod(category + step, categories.length);
            if (row >= 0 && row < categories.length) category = row;
            if ((row >= 0 && row < categories.length) || (pressed & a) != 0) {
                entries = UpstreamStockSettings.entries(categories[category]);
                focus = 0;
            }
            return;
        }

        int first = focus / pageSize * pageSize;
        int pageStep = ((pressed & right) != 0 || (footer && x >= 240) ? 1 : 0)
            - ((pressed & left) != 0 || (footer && x < 80) ? 1 : 0);
        if (pageStep != 0) {
            int page = first / pageSize;
            int next = Mathf.clamp(page + pageStep, 0, (entries.size - 1) / pageSize);
            if (page != next) focus = next * pageSize;
            return;
        }
        focus = Mathf.clamp(focus + step, 0, entries.size - 1);
        boolean tapped = row >= 0 && first + row < entries.size;
        if (tapped) focus = first + row;
        if (!tapped && (pressed & a) == 0) return;
        var entry = entries.get(focus);
        if (entry.kind() == UpstreamStockSettings.Kind.SLIDER) {
            slider = entry;
        } else {
            UpstreamStockSettings.toggle(settings, entry);
            changed = true;
        }
    }

    private void adjustSlider(int pressed, int touch, int x, int y) {
        int current = UpstreamStockSettings.number(settings, slider);
        if (touch >= 0 && x >= trackLeft && x <= trackRight && y >= 84 && y < 112) {
            float fraction = (x - trackLeft) / (float)(trackRight - trackLeft);
            int steps = Math.round(fraction * (slider.max() - slider.min()) / slider.step());
            int value = Math.min(slider.max(), slider.min() + steps * slider.step());
            if (value != current) settings.put(slider.key(), value);
        } else {
            boolean buttons = touch >= 0 && x >= 8 && x < 312 && y >= 128 && y < 158;
            int steps = ((pressed & right) != 0 || (buttons && x >= 160) ? 1 : 0)
                - ((pressed & left) != 0 || (buttons && x < 160) ? 1 : 0)
                + ((pressed & r) != 0 ? 10 : 0) - ((pressed & l) != 0 ? 10 : 0);
            UpstreamStockSettings.adjust(settings, slider, steps);
        }
        int amount = UpstreamStockSettings.number(settings, slider);
        if (amount != current) {
            changed = true;
            System.out.println("UPSTREAM_NATIVE_SETTINGS key=" + slider.key() + " value=" + amount);
        }
    }

    void draw(UpstreamTerrainRenderProbe target) {
        if (slider != null) {
            int amount = UpstreamStockSettings.number(settings, slider);
            target.linkedSettingsSlider(UpstreamStockSettings.label(slider), UpstreamStockSettings.display(settings, slider),
                amount - slider.min(), slider.max() - slider.min());
        } else if (entries == null) {
            var labels = new ArrayList<String>(categories.length);
            for (String category : categories) labels.add(UpstreamStockSettings.categoryName(category));
            target.linkedSession(labels, Core.bundle.get("settings"), "", category, false, false, "", false);
        } else {
            int first = focus / pageSize * pageSize;
            int end = Math.min(first + pageSize, entries.size);
            List<String> labels = new ArrayList<>(end - first);
            for (int i = first; i < end; i++) labels.add(UpstreamStockSettings.row(settings, entries.get(i)));
            target.linkedSession(labels, UpstreamStockSettings.categoryName(categories[category]), "", focus - first,
                first > 0, end < entries.size, "", false);
        }
    }
}
