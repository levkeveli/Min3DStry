import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import arc.files.Fi;
import mindustry.editor.Arm11MapEditor;
import mindustry.game.Gamemode;
import mindustry.io.MapIO;
import mindustry.maps.Map;

/** Round-trips the current editor draft through the stock map writer without publishing it. */
final class UpstreamEditorPlaytest implements AutoCloseable {
    @FunctionalInterface
    interface Runner {
        boolean play(Map map, Gamemode mode) throws IOException;
    }

    private final Map map;

    private UpstreamEditorPlaytest(Map map) {
        this.map = map;
    }

    static UpstreamEditorPlaytest snapshot(Arm11MapEditor editor, Fi directory) throws IOException {
        directory.mkdirs();
        Fi scratch = new Fi(File.createTempFile("editor-playtest-", ".msav", directory.file()));
        try {
            MapIO.writeMap(scratch, editor.createMap(scratch));
            return new UpstreamEditorPlaytest(MapIO.createMap(scratch, true));
        } catch (IOException | RuntimeException failure) {
            scratch.delete();
            throw failure;
        }
    }

    List<Gamemode> modes() {
        var result = new ArrayList<Gamemode>();
        for (var mode : Gamemode.all) if (!mode.hidden && mode.valid(map)) result.add(mode);
        return result;
    }

    boolean play(Runner runner, Gamemode mode) throws IOException {
        return runner.play(map, mode);
    }

    void restore(Arm11MapEditor editor) throws IOException {
        editor.beginEdit(MapIO.createMap(map.file, true));
    }

    @Override
    public void close() {
        map.file.delete();
    }
}
