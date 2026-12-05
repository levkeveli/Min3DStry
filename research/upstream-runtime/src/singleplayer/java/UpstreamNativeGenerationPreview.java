import arc.func.Prov;
import arc.math.Mathf;
import arc.struct.Seq;
import mindustry.Vars;
import mindustry.editor.Arm11MapEditor;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.PackTile;
import mindustry.io.MapIO;
import mindustry.maps.filters.GenerateFilter;
import mindustry.world.Tile;

/** The stock generator's sampled, double-buffered preview rendered in the lower pane. */
final class UpstreamNativeGenerationPreview {
    private static final int maxSamples = 40;
    private final int width, height;
    private final int[] colors;

    private static final class SampleTile extends Tile {
        SampleTile(long cell) {
            super(0, 0, PackTile.floor(cell), PackTile.overlay(cell), PackTile.block(cell));
        }

        @Override protected void changeBuild(Team team, Prov<Building> create, int rotation) {}
        @Override protected void changed() {}
    }

    UpstreamNativeGenerationPreview(Arm11MapEditor editor, Seq<GenerateFilter> filters) {
        int step = Math.max(1, Mathf.ceil(Math.max(editor.width(), editor.height()) / (float)maxSamples));
        width = (editor.width() + step - 1) / step;
        height = (editor.height() + step - 1) / step;
        long[] terrain = new long[width * height];
        long[] next = new long[terrain.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                var tile = editor.tile(x * step, y * step);
                terrain[x + y * width] = PackTile.get(tile.blockID(), tile.floorID(), tile.overlayID());
            }
        }

        var input = new GenerateFilter.GenerateInput();
        var samples = new SampleTile[terrain.length];
        for (var filter : filters) {
            long[] source = terrain;
            java.util.Arrays.fill(samples, null);
            input.begin(editor.width(), editor.height(), (x, y) -> {
                int index = Mathf.clamp(x / step, 0, width - 1) + width * Mathf.clamp(y / step, 0, height - 1);
                if (samples[index] == null) samples[index] = new SampleTile(source[index]);
                return samples[index];
            });
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int index = x + y * width;
                    long cell = source[index];
                    input.set(x * step, y * step, Vars.content.block(PackTile.block(cell)),
                        Vars.content.block(PackTile.floor(cell)), Vars.content.block(PackTile.overlay(cell)), 0);
                    filter.apply(input);
                    next[index] = PackTile.get(input.block.id, input.floor.id, input.overlay.id);
                }
            }
            terrain = next;
            next = source;
        }
        colors = new int[terrain.length];
        for (int i = 0; i < terrain.length; i++) {
            long cell = terrain[i];
            colors[i] = MapIO.colorFor(Vars.content.block(PackTile.block(cell)),
                Vars.content.block(PackTile.floor(cell)), Vars.content.block(PackTile.overlay(cell)), Team.derelict);
        }
    }

    int colorAt(int column, int row) {
        return colors[column + row * width];
    }

    void draw(UpstreamTerrainRenderProbe target) {
        float size = Math.min(300f / width, 150f / height);
        float left = (320 - width * size) / 2f, top = 54 + (154 - height * size) / 2f;
        for (int row = 0; row < height; row++) {
            int y = height - 1 - row;
            for (int start = 0; start < width;) {
                int color = colorAt(start, y);
                int end = start + 1;
                while (end < width && colorAt(end, y) == color) end++;
                target.hudPanel(left + start * size, top + row * size, (end - start) * size, size,
                    Integer.reverseBytes(color));
                start = end;
            }
        }
    }
}
