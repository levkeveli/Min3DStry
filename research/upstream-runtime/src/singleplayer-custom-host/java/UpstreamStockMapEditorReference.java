import arc.files.Fi;
import java.nio.file.Files;
import java.util.List;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.editor.Arm11MapEditor;
import mindustry.io.MapIO;

/** Exercise the original editor and the output of its stock map writer. */
public final class UpstreamStockMapEditorReference {
    public static void main(String[] args) throws Exception {
        Fi source = new Fi(args[0]);
        Fi exported = new Fi(args[1]);
        var session = UpstreamSinglePlayerSession.create(exported.parent(), "en");
        try {
            var editor = new Arm11MapEditor();
            editor.beginEdit(32, 32);
            if (editor.tile(10, 10).floor() != Blocks.stone) throw new AssertionError("New map floor");
            editor.stroke(10, 10, Blocks.sand, false);
            if (editor.tile(10, 10).floor() != Blocks.sand || !editor.canUndo()) throw new AssertionError("Stock brush");
            editor.undo();
            if (editor.tile(10, 10).floor() != Blocks.stone || !editor.canRedo()) throw new AssertionError("Undo");
            editor.redo();
            if (editor.tile(10, 10).floor() != Blocks.sand) throw new AssertionError("Redo");
            editor.stroke(10, 10, Blocks.stoneWall, false);
            if (editor.tile(10, 10).block() != Blocks.stoneWall) throw new AssertionError("Place wall");
            editor.stroke(10, 10, Blocks.air, true);
            if (editor.tile(10, 10).block() != Blocks.air) throw new AssertionError("Erase wall");

            var map = MapIO.createMap(source, true);
            verifyNativePicker(source);
            editor.beginEdit(map);
            if (editor.width() != map.width || editor.height() != map.height) throw new AssertionError("Open map");
            int x = map.width / 2, y = map.height / 2;
            var original = editor.tile(x, y).floor();
            var replacement = original == Blocks.sand ? Blocks.stone : Blocks.sand;
            editor.stroke(x, y, replacement, false);
            if (editor.tile(x, y).floor() != replacement) throw new AssertionError("Edit world");
            verifyNativeSession(editor);
            editor.export(exported, "3DS edited " + map.name());
            var readback = MapIO.createMap(exported, true);
            if (!readback.name().equals("3DS edited " + map.name()) || !readback.tags.get("author", "").equals("3")) {
                throw new AssertionError("Save metadata");
            }
            editor.beginEdit(readback);
            if (Vars.world.tile(x, y).floor() != replacement) throw new AssertionError("Save tiles");
            System.out.println("UPSTREAM_STOCK_MAP_EDITOR_REFERENCE width=" + map.width + " height=" + map.height
                + " x=" + x + " y=" + y + " floor=" + replacement.name + " export=ok");
        } finally {
            session.shutdown();
        }
    }

    private static void verifyNativePicker(Fi source) throws Exception {
        var root = new Fi(Files.createTempDirectory("editor-sd-").toFile());
        try {
            var maps = root.child("maps");
            var nested = maps.child("imports");
            nested.mkdirs();
            var imported = nested.child("Glacier.msav");
            source.copyTo(imported);
            nested.child("broken.msav").writeString("invalid map");
            var defaults = List.of(MapIO.createMap(source, false));

            var blank = new UpstreamNativeEditorPicker(root, maps, defaults);
            blank.input(1, -1);
            if (blank.open() || blank.choice() == null || blank.choice().source() != null) {
                throw new AssertionError("New map choice");
            }

            var stock = new UpstreamNativeEditorPicker(root, maps, defaults);
            stock.input(0, touch(160, 112));
            if (stock.open() || !stock.choice().source().equals(source)) throw new AssertionError("Bundled map choice");

            var external = new UpstreamNativeEditorPicker(root, maps, defaults);
            external.input(0, touch(160, 86));
            external.input(0, touch(160, 86)); // imports/
            external.input(0, touch(160, 86)); // broken.msav
            if (!external.open() || external.choice() != null) throw new AssertionError("Reject corrupt map");
            external.input(0, touch(160, 112)); // Glacier.msav
            if (external.open() || !external.choice().source().equals(imported)) {
                throw new AssertionError("Nested SD map choice");
            }

            var canceled = new UpstreamNativeEditorPicker(root, maps, defaults);
            canceled.input(0, touch(160, 86));
            canceled.input(2, -1);
            if (!canceled.open() || canceled.choice() != null) throw new AssertionError("Back to editor chooser");
            canceled.input(2, -1);
            if (canceled.open() || canceled.choice() != null) throw new AssertionError("Back to title");
            System.out.println("UPSTREAM_NATIVE_EDITOR_PICKER new=ok bundled=ok sd=ok invalid=rejected back=ok");
        } finally {
            root.deleteDirectory();
        }
    }

    private static void verifyNativeSession(Arm11MapEditor editor) {
        editor.tags.put("author", "");
        var controls = new UpstreamNativeEditorSession(editor);
        controls.show();
        controls.input(0, touch(160, 86));
        controls.input(0, touch(160, 112));
        controls.input(0, touch(75, 80));
        controls.input(2, -1);
        if (!editor.tags.get("author", "").isEmpty()) throw new AssertionError("Cancel authored metadata");
        controls.input(1, -1);
        controls.input(0, touch(75, 80));
        controls.input(0, touch(260, 224));
        if (!editor.tags.get("author", "").equals("3")) throw new AssertionError("Accept authored metadata");
        controls.input(2, -1);
        if (controls.input(0, touch(160, 190)) != UpstreamNativeEditorSession.Action.NONE
            || controls.input(1, -1) != UpstreamNativeEditorSession.Action.NONE) {
            throw new AssertionError("Unsaved exit defaults to Back");
        }
        controls.input(0, touch(160, 190));
        controls.exportFailed();
        if (controls.input(0, touch(240, 126)) != UpstreamNativeEditorSession.Action.EXIT) {
            throw new AssertionError("Explicit confirm allows discarding unsaved edits");
        }
        controls.exported();
        if (controls.input(0, touch(160, 190)) != UpstreamNativeEditorSession.Action.EXIT) {
            throw new AssertionError("A saved map exits directly");
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_SESSION metadata=stock cancel=ok dirty_exit=confirmed saved_exit=ok");
    }

    private static int touch(int x, int y) {
        return x | (y << 16);
    }

}
