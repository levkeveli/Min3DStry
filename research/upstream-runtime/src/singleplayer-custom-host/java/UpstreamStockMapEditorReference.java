import arc.files.Fi;
import java.nio.file.Files;
import java.util.List;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.editor.Arm11MapEditor;
import mindustry.editor.EditorTool;
import mindustry.game.Team;
import port.input.LinkedWorldCamera;
import port.input.SelectGesture;
import mindustry.io.MapIO;
import mindustry.world.blocks.logic.LogicBlock.LogicLink;

/** Exercise the original editor and the output of its stock map writer. */
public final class UpstreamStockMapEditorReference {
    public static void main(String[] args) throws Exception {
        Fi source = new Fi(args[0]);
        Fi exported = new Fi(args[1]);
        Fi processorExport = args.length > 2 ? new Fi(args[2]) : null;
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

            verifyNativeTools(editor);
            verifyEditorOverview(editor);
            verifyWorldProcessorTiles(editor);
            verifyWorldProcessorPanel(editor, exported.sibling(exported.name() + ".mlog"), processorExport);

            var map = MapIO.createMap(source, true);
            verifyNativePicker(source);
            editor.beginEdit(map);
            if (editor.width() != map.width || editor.height() != map.height) throw new AssertionError("Open map");
            int x = map.width / 2, y = map.height / 2;
            var original = editor.tile(x, y).floor();
            var replacement = original == Blocks.sand ? Blocks.stone : Blocks.sand;
            editor.stroke(x, y, replacement, false);
            if (editor.tile(x, y).floor() != replacement) throw new AssertionError("Edit world");
            verifyNativeSession(editor, exported.sibling("logic-clipboard.mlog"));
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

    private static void verifyWorldProcessorTiles(Arm11MapEditor editor) {
        editor.beginEdit(8, 8);
        editor.tile(0, 0).setBlock(Blocks.conveyor, Team.sharded);
        var processor = editor.addWorldProcessor();
        if (processor == null || processor.tileX() != 1 || processor.tileY() != 0 || processor.team != Team.sharded) {
            throw new AssertionError("Stock World Processors Add chooses the first non-synthetic tile in row order");
        }
        processor.tag = "Launch Gate";
        if (editor.worldProcessors("GATE").size() != 1 || !editor.worldProcessors("missing").isEmpty()) {
            throw new AssertionError("Search uses the stock processor tag even without a building group");
        }
        if (!editor.removeWorldProcessor(processor) || editor.tile(1, 0).block() != Blocks.air
            || editor.removeWorldProcessor(processor)) {
            throw new AssertionError("Open-neighbor deletion clears the tile and rejects a stale processor");
        }

        editor.beginEdit(8, 8);
        var enclosed = editor.addWorldProcessor();
        editor.tile(0, 1).setBlock(Blocks.stoneWall);
        editor.tile(1, 0).setBlock(Blocks.stoneWall);
        if (!editor.removeWorldProcessor(enclosed) || editor.tile(0, 0).block() != Blocks.stoneWall) {
            throw new AssertionError("Stock World Processors Delete restores a wall for an enclosed processor");
        }

        editor.beginEdit(8, 8);
        editor.tiles().eachTile(tile -> tile.setBlock(Blocks.conveyor, Team.sharded));
        if (editor.addWorldProcessor() != null) throw new AssertionError("A full synthetic map cannot add a processor");
        System.out.println("UPSTREAM_EDITOR_WORLD_PROCESSOR_TILES add=stock search=stock delete=stock full=protected");
    }
    private static void verifyWorldProcessorPanel(Arm11MapEditor editor, Fi clipboard, Fi processorExport) throws Exception {
        editor.beginEdit(16, 16);
        var session = new UpstreamNativeEditorSession(editor, clipboard);
        session.show();
        session.input(0, touch(160, 86)); // Map metadata
        session.input(0, touch(160, 138)); // World processors
        session.input(1 << 7, -1);
        session.input(1, -1); // Add by controller
        var processor = editor.worldProcessors("").get(0);
        processor.updateCode("end");

        session.input(0, touch(160, 112));
        session.input(1, -1); // Rename
        session.input(0, touch(75, 80));
        session.input(2, -1);
        if (processor.tag != null) throw new AssertionError("Cancel the processor name");
        session.input(0, touch(160, 60));
        session.input(0, touch(75, 80));
        session.input(0, touch(260, 224));
        if (!"3".equals(processor.tag)) throw new AssertionError("Rename through the shared editor keyboard");

        session.input(0, touch(160, 86)); // Choose icon
        session.input(0, touch(160, 86)); // First stock icon
        char icon = processor.iconTag;
        if (icon == 0) throw new AssertionError("Stock icon selection did not record a code");
        session.input(0, touch(160, 112)); // Delete
        session.input(0, touch(16, 190)); // Outside the prompt
        if (!editor.hasWorldProcessor(processor)) throw new AssertionError("Unrelated touches cannot delete");
        session.input(2, -1);
        if (!editor.hasWorldProcessor(processor)) throw new AssertionError("Cancel the processor deletion");

        String nextProgram = "set value 7\nend";
        processor.links.add(new LogicLink(6, 5, "memory1", true));
        clipboard.writeString(nextProgram, false, "UTF-8");
        session.input(0, touch(160, 138)); // Edit program
        session.input(0, touch(160, 138)); // Import file
        if (!"end".equals(processor.code)) throw new AssertionError("Draft import does not apply automatically");
        session.input(0, touch(160, 60)); // Apply
        if (!nextProgram.equals(processor.code) || processor.links.size != 1
            || processor.links.first().x != 6 || !processor.links.first().name.equals("memory1")) {
            throw new AssertionError("Stock program application must preserve the links");
        }

        var temp = new Fi(Files.createTempDirectory("editor-world-processor-").toFile());
        try {
            var file = temp.child("processors.msav");
            editor.export(file, "Processor Test");
            if (processorExport != null) {
                if (processorExport.exists()) throw new IllegalArgumentException("Fixture output already exists");
                file.copyTo(processorExport);
            }
            editor.beginEdit(MapIO.createMap(file, true));
            var reopened = editor.worldProcessors("3").get(0);
            if (reopened.iconTag != icon || !"3".equals(reopened.tag) || !nextProgram.equals(reopened.code)
                || reopened.links.size != 1 || reopened.links.first().x != 6 || reopened.links.first().y != 5) {
                throw new AssertionError("Stock map readback must retain processor icon, name and program");
            }
            session = new UpstreamNativeEditorSession(editor, clipboard);
            session.show();
            session.input(0, touch(160, 86));
            session.input(0, touch(160, 138));
            session.input(0, touch(160, 112));
            session.input(0, touch(160, 86)); // Choose icon
            session.input(0, touch(160, 60)); // Clear icon
            if (reopened.iconTag != 0) throw new AssertionError("Clear the saved processor icon");
            session.input(0, touch(160, 112));
            session.input(0, touch(240, 126)); // Confirm deletion by touch
            if (editor.hasWorldProcessor(reopened)) throw new AssertionError("Confirm the processor deletion");
        } finally {
            temp.deleteDirectory();
            clipboard.delete();
        }
        System.out.println("UPSTREAM_EDITOR_WORLD_PROCESSOR_PANEL buttons=ok touch=ok name=stock icon=stock program=stock links=preserved delete=confirmed");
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

    private static void verifyNativeTools(Arm11MapEditor editor) {
        editor.beginEdit(32, 32);
        var menu = new UpstreamNativeEditorTools(editor);
        menu.show();
        menu.input(1 << 7, -1);
        menu.input(1, -1);
        menu.input(0, touch(150, 112));
        if (menu.open() || menu.selected() != EditorTool.line || menu.selected().mode != 1) {
            throw new AssertionError("Controller selects Line and touch selects Orthogonal mode");
        }
        editor.beginStroke(menu.selected(), 5, 5, Blocks.sand);
        editor.moveStroke(9, 7);
        int[] previewTiles = {0};
        editor.previewLine((x, y) -> {
            if (y != 5) throw new AssertionError("Orthogonal preview is horizontal");
            previewTiles[0]++;
        });
        if (previewTiles[0] != 5 || editor.tile(9, 5).floor() != Blocks.stone) {
            throw new AssertionError("Line is staged without editing tiles");
        }
        editor.finishStroke(false);
        if (editor.canUndo()) throw new AssertionError("Cancel leaves no edit");
        editor.beginStroke(menu.selected(), 5, 5, Blocks.sand);
        editor.moveStroke(9, 7);
        if (!editor.finishStroke(true) || editor.tile(9, 5).floor() != Blocks.sand
            || editor.tile(9, 7).floor() != Blocks.stone) {
            throw new AssertionError("Stock Orthogonal Line commits the previewed path");
        }
        editor.undo();
        if (editor.tile(5, 5).floor() != Blocks.stone || editor.tile(9, 5).floor() != Blocks.stone) {
            throw new AssertionError("A line is one undo step");
        }
        editor.redo();

        editor.beginStroke(EditorTool.pencil, 4, 10, Blocks.sand);
        editor.moveStroke(12, 10);
        if (!editor.finishStroke(true) || editor.tile(8, 10).floor() != Blocks.sand) {
            throw new AssertionError("Stock pencil interpolates a gap in touch samples");
        }
        editor.undo();
        if (editor.tile(4, 10).floor() != Blocks.stone || editor.tile(12, 10).floor() != Blocks.stone) {
            throw new AssertionError("A pencil drag is one undo step");
        }
        menu.show();
        menu.input(0, touch(150, 184));
        if (menu.selected() != EditorTool.pick) throw new AssertionError("Touch selects Picker");
        editor.beginStroke(menu.selected(), 5, 5, Blocks.stone);
        if (editor.finishStroke(true) || editor.pickedBlock() != Blocks.sand) {
            throw new AssertionError("Stock Picker reads a floor without editing it");
        }

        editor.beginStroke(EditorTool.fill, 5, 5, Blocks.darksand);
        if (!editor.finishStroke(true) || editor.tile(5, 5).floor() != Blocks.darksand
            || editor.tile(9, 5).floor() != Blocks.darksand || editor.tile(5, 6).floor() != Blocks.stone) {
            throw new AssertionError("Stock Fill changes the contiguous matching floor");
        }
        editor.stroke(3, 3, Blocks.oreCopper, false);
        editor.stroke(3, 3, Blocks.stoneWall, false);
        menu.show();
        menu.input(0, touch(150, 106));
        menu.input(0, touch(150, 80));
        editor.beginStroke(menu.selected(), 3, 3, Blocks.stone);
        if (!editor.finishStroke(true) || editor.tile(3, 3).overlay() != Blocks.air
            || editor.tile(3, 3).block() != Blocks.stoneWall) {
            throw new AssertionError("Stock Erase Ores removes the overlay and preserves the wall");
        }
        menu.show();
        menu.input(0, touch(150, 158));
        menu.input(0, touch(150, 80));
        if (menu.selected() != EditorTool.spray || menu.selected().mode != 0) {
            throw new AssertionError("Spray exposes its stock Replace mode");
        }
        menu.show();
        menu.input(SelectGesture.R, -1);
        menu.input(1, -1);
        menu.input(0, touch(150, 54 + Team.crux.id * 26 + 4));
        menu.input(1 << 7, -1);
        menu.input(1, -1);
        menu.input(0, touch(150, 110));
        menu.input(2, -1);
        if (menu.open() || editor.drawTeam != Team.crux || editor.rotation != 2) {
            throw new AssertionError("Controller and touch select a stock team and rotation");
        }
        editor.beginStroke(EditorTool.pencil, 16, 16, Blocks.conveyor);
        if (!editor.finishStroke(true) || editor.tile(16, 16).team() != Team.crux
            || editor.tile(16, 16).build.rotation != 2) {
            throw new AssertionError("Stock Pencil uses the selected team and rotation");
        }
        editor.undo();
        if (editor.tile(16, 16).block() != Blocks.air) {
            throw new AssertionError("Rotated stock building participates in undo");
        }
        editor.redo();
        var restored = editor.tile(16, 16);
        if (restored.block() != Blocks.conveyor) {
            throw new AssertionError("Stock redo restores the placed block: " + restored.block().name);
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_STOCK_REDO team=" + restored.team().name
            + " rotation=" + restored.build.rotation);
        EditorTool.line.mode = EditorTool.eraser.mode = EditorTool.spray.mode = -1;
        System.out.println("UPSTREAM_NATIVE_EDITOR_TOOLS chooser=touch,button line=stock pencil_drag=undo fill=stock picker=stock erase_ores=stock spray_mode=stock team=stock rotation=stock");
    }

    private static void verifyEditorOverview(Arm11MapEditor editor) {
        var camera = new LinkedWorldCamera(Vars.tilesize);
        camera.restoreZoom(0.5f);
        camera.followPlayer(15 * Vars.tilesize, 16 * Vars.tilesize);
        var before = camera.snapshot();
        if (before.touchTile(280, LinkedWorldCamera.BOTTOM_TOP - 1, editor.width(), editor.height()) != null
            || before.touchTile(280, LinkedWorldCamera.BOTTOM_TOP, editor.width(), editor.height()) == null) {
            throw new AssertionError("Only the canvas side of the editor header boundary picks a tile");
        }
        var overview = UpstreamLinkedMap.editorOverview();
        overview.open(15 * Vars.tilesize, 16 * Vars.tilesize);

        var zoom = new SelectGesture.Sample(SelectGesture.R, SelectGesture.R, 0, false, false);
        overview.input(zoom, -1, 0, camera, () -> 0);
        if (overview.zoomFactor() != 1.5f || !before.equals(camera.snapshot())) {
            throw new AssertionError("Editor overview zoom preserves the canvas camera");
        }

        var editTool = EditorTool.line;
        editor.beginStroke(editTool, 3, 3, Blocks.sand);
        editor.moveStroke(5, 5);
        var view = new SelectGesture.Sample(1, 1, 0, false, false);
        overview.input(new SelectGesture.Sample(1 << 4, 1 << 4, 0, false, false), -1, 0, camera, () -> 0);
        var shown = overview.input(view, -1, 0, camera, () -> 0);
        if (overview.open() || shown == null || shown.x() != 16 || shown.y() != 16
            || camera.following() || camera.zoom() != 0.5f || editor.tile(5, 5).floor() != Blocks.darksand) {
            throw new AssertionError("Overview View moves the editor camera without committing the staged line");
        }
        int[] staged = {0};
        editor.previewLine((x, y) -> staged[0]++);
        if (staged[0] != 3) throw new AssertionError("The staged line stays in tile coordinates");
        editor.finishStroke(false);
        overview.open(shown.x() * Vars.tilesize, shown.y() * Vars.tilesize);
        if (overview.zoomFactor() != 1.5f) throw new AssertionError("Editor overview retains its independent zoom");
        final var back = new SelectGesture.Sample(2, 2, 0, false, false);
        final var centered = camera.snapshot();
        overview.input(back, -1, 0, camera, () -> 0);
        if (overview.open() || !centered.equals(camera.snapshot())) {
            throw new AssertionError("Back keeps the editor canvas at its previous center and magnification");
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_OVERVIEW zoom=independent view=free back=preserved line=staged");
    }

    private static void verifyNativeSession(Arm11MapEditor editor, Fi clipboard) {
        editor.tags.put("author", "");
        var controls = new UpstreamNativeEditorSession(editor, clipboard);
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
