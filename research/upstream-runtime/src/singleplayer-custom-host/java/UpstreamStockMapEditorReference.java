import java.nio.file.Files;
import java.util.List;

import arc.files.Fi;
import arc.struct.StringMap;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.editor.Arm11MapEditor;
import mindustry.editor.EditorTool;
import mindustry.game.Team;
import port.input.LinkedWorldCamera;
import port.input.SelectGesture;
import mindustry.io.MapIO;
import mindustry.io.JsonIO;
import mindustry.type.MapLocales;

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

            verifyNativeTools(editor);
            verifyEditorOverview(editor);
            verifyResize(editor);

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
            verifyLocaleTransfer(editor, exported.parent().child("locale-transfer"));
            verifyLocales(editor);
            verifyPlaytest(session, editor, exported.parent(), x, y, replacement);
            editor.export(exported, "3DS edited " + map.name());
            var readback = MapIO.createMap(exported, true);
            if (!readback.name().equals("3DS edited " + map.name()) || !readback.tags.get("author", "").equals("3")) {
                throw new AssertionError("Save metadata");
            }
            var locales = JsonIO.read(MapLocales.class, readback.tags.get("locales", "{}"));
            if (!"Ready3".equals(locales.get("en").get("welcome"))
                || !"Bereit".equals(locales.get("de").get("welcome"))
                || !"Ready3".equals(locales.get("fr").get("welcome"))) {
                throw new AssertionError("Stock map readback must retain the authored translations");
            }
            editor.beginEdit(readback);
            if (Vars.world.tile(x, y).floor() != replacement) throw new AssertionError("Save tiles");
            System.out.println("UPSTREAM_STOCK_MAP_EDITOR_REFERENCE width=" + map.width + " height=" + map.height
                + " x=" + x + " y=" + y + " floor=" + replacement.name + " export=ok");
        } finally {
            session.shutdown();
        }
    }

    private static void verifyLocaleTransfer(Arm11MapEditor editor, Fi directory) {
        String previous = editor.tags.get("locales");
        var initial = new MapLocales();
        initial.put("en", new StringMap());
        initial.get("en").put("message", "First\nSecond \\n");
        String original = JsonIO.write(initial);
        editor.tags.put("locales", original);
        try {
            var locales = new UpstreamNativeEditorLocales(editor, () -> {}, directory);
            if (!locales.show()) throw new AssertionError("Open stock locales");
            locales.input(0, touch(160, 138)); // Transfer all locales.
            locales.input(0, touch(160, 86)); // Export map-locales.txt.
            Fi all = directory.child("map-locales.txt");
            if (!"en:\nmessage = First\\nSecond \\\\n\n".equals(all.readString("UTF-8"))) {
                throw new AssertionError("Stock clipboard uses locale headers and escaped newlines");
            }
            all.writeString("en:\r\nmessage = First\\nSecond \\\\n\r\nde:\r\nmessage = Bereit\r\n",
                false, "UTF-8");
            locales.input(0, touch(160, 58)); // Import clipboard.
            locales.input(0, touch(240, 130));
            if (!original.equals(editor.tags.get("locales"))) {
                throw new AssertionError("Imported locale bundles must remain staged");
            }
            locales.input(1, -1); // Apply from the map locales list.
            var imported = JsonIO.read(MapLocales.class, editor.tags.get("locales"));
            if (!"First\nSecond \\n".equals(imported.get("en").get("message"))
                || !"Bereit".equals(imported.get("de").get("message"))) {
                throw new AssertionError("Stock clipboard import must decode CRLF and both escape forms");
            }
            System.out.println("UPSTREAM_NATIVE_EDITOR_LOCALE_TRANSFER format=stock newlines=preserved");
        } finally {
            if (previous == null) editor.tags.remove("locales");
            else editor.tags.put("locales", previous);
        }
    }

    private static void verifyLocales(Arm11MapEditor editor) {
        var seeded = new MapLocales();
        seeded.put("en", new StringMap());
        seeded.put("de", new StringMap());
        seeded.put("fr", new StringMap());
        seeded.get("en").put("welcome", "Ready");
        seeded.get("de").put("welcome", "Bereit");
        String original = JsonIO.write(seeded);
        editor.tags.put("locales", original);
        var liveLocales = Vars.state.mapLocales;
        var session = new UpstreamNativeEditorSession(editor);
        session.show();
        session.input(0, touch(160, 86)); // Map metadata.
        session.input(1 << 4, -1); // Map settings.
        session.input(0, touch(160, 58)); // Map locales.
        session.input(0, touch(160, 138)); // English.
        session.input(0, touch(160, 190)); // Welcome.
        session.input(0, touch(160, 58)); // Edit text.
        session.input(0, touch(75, 80)); // Append 3.
        session.input(0, touch(260, 224)); // Done.
        session.input(0, touch(160, 138)); // Copy to missing locales.
        if (!original.equals(editor.tags.get("locales")) || Vars.state.mapLocales != liveLocales) {
            throw new AssertionError("Map locale forms must keep edits private until Apply");
        }
        session.input(2, -1);
        session.input(2, -1);
        session.input(0, touch(160, 58));
        if (original.equals(editor.tags.get("locales")) || Vars.state.mapLocales != liveLocales) {
            throw new AssertionError("Apply must commit only the stock map locale tag");
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_LOCALES edit=stock copy=missing-only staged=ok");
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

    private static void verifyResize(Arm11MapEditor editor) {
        editor.beginEdit(64, 64);
        editor.stroke(23, 25, Blocks.sand, false);
        var controls = new UpstreamNativeEditorSession(editor);
        controls.show();
        controls.input(0, touch(160, 86));
        controls.input(0, touch(160, 136));
        if (controls.input(0, touch(160, 164)) != UpstreamNativeEditorSession.Action.NONE || !editor.canUndo()) {
            throw new AssertionError("An unchanged resize preserves the undo history");
        }

        controls.input(0, touch(160, 60));
        controls.input(0, touch(138, 224));
        controls.input(0, touch(176, 80));
        controls.input(0, touch(260, 224));
        controls.input(2, -1);
        controls.input(1, -1);
        if (controls.resize().width() != 64 || !editor.canUndo()) {
            throw new AssertionError("Cancel discards the proposed dimensions");
        }

        controls.input(1, -1);
        controls.input(0, touch(138, 224));
        controls.input(0, touch(260, 224));
        if (controls.resize().width() != 64) throw new AssertionError("Dimensions below 50 are rejected");
        controls.input(1, -1);
        controls.input(0, touch(138, 224));
        controls.input(0, touch(176, 80));
        controls.input(0, touch(260, 224));

        controls.input(0, touch(160, 136));
        controls.input(0, touch(138, 224));
        controls.input(0, touch(304, 154));
        controls.input(0, touch(48, 80));
        controls.input(0, touch(260, 224));
        controls.input(1 << 7, -1);
        if (controls.input(1, -1) != UpstreamNativeEditorSession.Action.RESIZE) {
            throw new AssertionError("Button confirmation applies the resize");
        }
        var resize = controls.resize();
        if (resize.width() != 66 || resize.height() != 64 || resize.shiftX() != 0 || resize.shiftY() != -2) {
            throw new AssertionError("Resize supplies the exact dimensions and signed shift: " + resize);
        }
        editor.resize(resize.width(), resize.height(), resize.shiftX(), resize.shiftY());
        controls.resized();
        if (editor.width() != 66 || editor.height() != 64 || editor.tile(24, 23).floor() != Blocks.sand
            || editor.tile(0, 0).floor() != Blocks.stone || editor.canUndo() || editor.canRedo()) {
            throw new AssertionError("Stock resize shifts tiles, fills new space and clears history");
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_RESIZE_REFERENCE width=66 height=64 shiftY=-2 cancel=ok floor=sand");
    }

    private static void verifyPlaytest(UpstreamSinglePlayerSession session, Arm11MapEditor editor, Fi directory,
                                       int x, int y, mindustry.world.Block replacement) throws Exception {
        var form = new UpstreamNativeEditorSession(editor, true);
        form.show();
        form.input(0, touch(160, 87));
        if (form.input(0, touch(160, 164)) != UpstreamNativeEditorSession.Action.PREPARE_PLAYTEST) {
            throw new AssertionError("Touch opens editor playtest");
        }
        if (form.choosePlaytestMode(java.util.List.of())
            || form.input(1 << 7, -1) != UpstreamNativeEditorSession.Action.NONE
            || form.input(0, touch(160, 164)) != UpstreamNativeEditorSession.Action.PREPARE_PLAYTEST) {
            throw new AssertionError("An empty stock mode list keeps the metadata form usable");
        }
        var scratch = UpstreamEditorPlaytest.snapshot(editor, directory);
        try (scratch) {
            var modes = scratch.modes();
            if (!modes.contains(mindustry.game.Gamemode.sandbox) || modes.contains(mindustry.game.Gamemode.editor)) {
                throw new AssertionError("Expose stock available playtest modes");
            }
            form.choosePlaytestMode(modes);
            if (form.input(2, -1) != UpstreamNativeEditorSession.Action.CANCEL_PLAYTEST
                || editor.tile(x, y).floor() != replacement) {
                throw new AssertionError("Back preserves edits before playtesting");
            }
            form.choosePlaytestMode(modes);
            int sandbox = modes.indexOf(mindustry.game.Gamemode.sandbox);
            for (int i = 0; i < sandbox; i++) form.input(1 << 7, -1);
            if (form.input(1, -1) != UpstreamNativeEditorSession.Action.PLAYTEST) {
                throw new AssertionError("Button selection starts the focused stock mode");
            }
            boolean returned = scratch.play((map, mode) -> {
                if (session.startCustomGame(map, mode) != mindustry.game.Gamemode.sandbox
                    || !Vars.state.rules.infiniteResources || Vars.player == null || Vars.player.dead()) {
                    throw new AssertionError("Stock playtest starts an actual world with a player and rules");
                }
                if (!"Ready3".equals(Vars.state.mapLocales.get("fr").get("welcome"))) {
                    throw new AssertionError("The stock playtest must load the authored translations");
                }
                var pause = new UpstreamNativeSessionMenu(new UpstreamNativeTextEntry()::request);
                pause.show(false, false, true, false, true);
                pause.input(0, touch(160, 111));
                pause.input(1, -1);
                if (!pause.open() || pause.takeAction() != null) {
                    throw new AssertionError("Return to editor defaults to staying in the playtest");
                }
                pause.input(0, touch(160, 111));
                pause.input(0, touch(240, 125));
                if (pause.open() || pause.takeAction() != UpstreamNativeSessionMenu.Action.RETURN_EDITOR) {
                    throw new AssertionError("Explicit return exits the isolated gameplay session");
                }
                var tile = Vars.world.tile(x, y);
                tile.setBlock(Blocks.copperWall);
                Vars.player.clearUnit();
                Vars.logic.reset();
                return true;
            }, form.playtestMode());
            if (!returned) throw new AssertionError("Expected to return from the playtest");
            scratch.restore(editor);
            if (editor.tile(x, y).floor() != replacement || editor.tile(x, y).block() == Blocks.copperWall) {
                throw new AssertionError("Gameplay changes must leave the editor draft intact");
            }
        }
        if (java.util.Arrays.stream(directory.list()).anyMatch(file -> file.name().startsWith("editor-playtest-"))) {
            throw new AssertionError("Playtest did not remove its isolated snapshot");
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_PLAYTEST_REFERENCE mode=sandbox player=stock draft=restored snapshot=cleaned");
    }

    private static int touch(int x, int y) {
        return x | (y << 16);
    }

}
