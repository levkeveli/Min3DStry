import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import arc.Core;
import arc.Settings;
import arc.files.Fi;
import arc.graphics.Pixmap;
import arc.struct.Seq;
import arc.struct.StringMap;
import mindustry.Vars;
import mindustry.audio.MusicContainer;
import mindustry.content.Blocks;
import mindustry.content.Planets;
import mindustry.ctype.ContentType;
import mindustry.editor.Arm11MapEditor;
import mindustry.editor.EditorTool;
import mindustry.game.MapObjectives.CoreItemObjective;
import mindustry.game.MapObjectives.PointMarker;
import mindustry.game.MapObjectives.TimerObjective;
import mindustry.game.Rules;
import mindustry.game.Team;
import mindustry.io.JsonIO;
import mindustry.io.MapIO;
import mindustry.type.MapLocales;
import mindustry.maps.filters.ClearFilter;
import mindustry.maps.filters.MirrorFilter;
import port.input.LinkedWorldCamera;
import port.input.SelectGesture;
import mindustry.mod.data.ContentAsset;
import mindustry.mod.data.DataAssetType;
import mindustry.world.Block;
import mindustry.world.blocks.distribution.Duct;
import mindustry.world.blocks.logic.LogicBlock.LogicLink;
import mindustry.world.meta.Attribute;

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
            var clearPreview = new ClearFilter();
            clearPreview.target = Blocks.stone;
            clearPreview.replace = Blocks.yellowStonePlates;
            var preview = new UpstreamNativeGenerationPreview(editor, arc.struct.Seq.with(clearPreview));
            int expected = MapIO.colorFor(Blocks.air, Blocks.yellowStonePlates, Blocks.air, Team.derelict);
            if (preview.colorAt(10, 10) != expected || editor.tile(10, 10).floor() != Blocks.stone) {
                throw new AssertionError("Generation preview must sample the stock filter without modifying the editor");
            }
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
            verifyResize(editor);

            var map = MapIO.createMap(source, true);
            verifyNativePicker(source);
            editor.beginEdit(map);
            if (editor.width() != map.width || editor.height() != map.height) throw new AssertionError("Open map");
            String originalFilters = editor.tags.get("genfilters");
            var legacyFilters = new UpstreamNativeEditorGeneration(editor, () -> {
                throw new AssertionError("Opening the original Glacier filter list changed the map");
            });
            if (!legacyFilters.show()) throw new AssertionError("Open the legacy Glacier filters");
            legacyFilters.input(2, -1);
            if (legacyFilters.open() || !java.util.Objects.equals(originalFilters, editor.tags.get("genfilters"))) {
                throw new AssertionError("Close the filter form without rewriting the legacy tag");
            }
            String stockRules = editor.tags.get("rules");
            var stockObjectives = new UpstreamNativeEditorObjectives(editor, () -> {
                throw new AssertionError("Opening the legacy Glacier objective panel changed the map");
            });
            if (!stockObjectives.show()) throw new AssertionError("Open objectives from the original rules");
            stockObjectives.input(2, -1);
            if (stockObjectives.open() || !java.util.Objects.equals(stockRules, editor.tags.get("rules"))) {
                throw new AssertionError("Close the legacy objective panel without rewriting the rules");
            }
            int x = map.width / 2, y = map.height / 2;
            var original = editor.tile(x, y).floor();
            var replacement = original == Blocks.sand ? Blocks.stone : Blocks.sand;
            editor.stroke(x, y, replacement, false);
            if (editor.tile(x, y).floor() != replacement) throw new AssertionError("Edit world");
            verifyLocaleTransfer(editor, exported.parent().child("locale-transfer"));
            verifyLocales(editor);
            verifyPlaytest(session, editor, exported.parent(), x, y, replacement);
            verifyWaveEditing(editor);
            verifyRuleEditing(editor);
            verifyRuleMusic(editor);
            verifyRuleSearch(editor);
            verifyRuleClipboard(editor, exported.sibling("rules-clipboard.json"));
            verifyObjectiveEditing(editor);
            verifyGenerationEditing(session, editor, exported.parent());
            verifyEditorBindings(editor, exported.parent().child("editor-bindings"));
            verifyNativeSession(editor, exported.sibling("logic-clipboard.mlog"));
            editor.export(exported, "3DS edited " + map.name());
            var readback = MapIO.createMap(exported, true);
            if (!readback.name().equals("3DS edited " + map.name()) || !readback.tags.get("author", "").equals("3")) {
                throw new AssertionError("Save metadata");
            }
            var waveRules = readback.rules();
            if (waveRules.spawns.size != 2 || waveRules.spawns.first().begin != 2 || waveRules.spawns.first().spacing != 2
                || waveRules.spawns.first().team != Team.derelict || !waveRules.waves || !waveRules.lighting
                || !waveRules.fog || waveRules.waveTeam != Team.malis) {
                throw new AssertionError("Stock map readback must preserve fog, teams and edited wave rules");
            }
            var goals = waveRules.objectives;
            if (goals.all.size != 2 || !(goals.get(0) instanceof TimerObjective timer) || !timer.hidden
                || !(goals.get(1) instanceof CoreItemObjective item) || !item.parents.contains(timer, true)
                || item.amount != 2 || timer.duration != 1800f || timer.markers.length != 1
                || !(timer.markers[0] instanceof PointMarker point) || point.minimap != 1) {
                throw new AssertionError("Stock map readback must retain edited objectives and prerequisites");
            }
            var filters = Vars.maps.readFilters(readback.tags.get("genfilters"));
            if (filters.size != 3 || !(filters.first() instanceof ClearFilter)
                || !(filters.get(1) instanceof MirrorFilter mirror) || !mirror.rotate
                || !((MirrorFilter)filters.get(2)).rotate || mirror.seed != 0) {
                throw new AssertionError("Stock map readback must retain the ordered filter definitions");
            }
            if (!waveRules.ambientMusic.first().name.equals("game2") || waveRules.darkMusic != null) {
                throw new AssertionError("Stock map readback must preserve the custom and default music lists");
            }
            if (waveRules.planet != Planets.sun || waveRules.env != Vars.defaultEnv
                || waveRules.attributes.get(Attribute.heat) != 0f) {
                throw new AssertionError("Stock map readback must preserve the unrestricted environment");
            }
            var locales = JsonIO.read(MapLocales.class, readback.tags.get("locales", "{}"));
            if (!"Ready3".equals(locales.get("en").get("welcome"))
                || !"Bereit".equals(locales.get("de").get("welcome"))
                || !"Ready3".equals(locales.get("fr").get("welcome"))) {
                throw new AssertionError("Stock map readback must retain the authored translations");
            }
            editor.beginEdit(readback);
            if (Vars.world.tile(x, y).floor() != replacement) throw new AssertionError("Save tiles");
            verifyDataPatches(editor, exported.parent().child("patch-fixture"));
            verifyAssetArchive(session, editor, exported.parent().child("assets-fixture"));
            verifyIndividualAssets(editor, exported.parent().child("individual-assets"));
            verifyClipboardContent(editor, exported.parent().child("content-clipboard"));
            var sprite = exported.parent().child("sprite-preview.png");
            verifySpritePreview(sprite);
            verifySpriteArchive(exported.parent().child("sprite-archive"), sprite);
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
        session.input(1 << 4, -1); // Map settings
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
            session.input(1 << 4, -1);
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

    private static void verifySpritePreview(Fi fixture) {
        var image = new Pixmap(256, 128);
        try {
            for (int y = 0; y < image.height; y++) {
                for (int x = 0; x < image.width; x++) image.set(x, y, x < 128 ? 0xc67342ff : 0x24a8ddff);
            }
            fixture.writePng(image);
        } finally {
            image.dispose();
        }
        var preview = UpstreamNativeEditorAssets.decodePreview(fixture);
        try {
            if (preview.width != 128 || preview.height != 64 || preview.pixels[0] != 0xc67342ff
                || preview.pixels[preview.pixels.length - 1] != 0x24a8ddff) {
                throw new AssertionError("Sprite preview must retain asset colors and aspect ratio");
            }
        } finally {
            preview.dispose();
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_SPRITE_PREVIEW size=128x64 rgba=preserved");
    }

    private static void verifySpriteArchive(Fi directory, Fi fixture) throws Exception {
        directory.mkdirs();
        Fi input = directory.child("input.zip");
        byte[] png = fixture.readBytes();
        try (var zip = new ZipOutputStream(input.write(false))) {
            for (String path : List.of("nested/preview.png", "other/PREVIEW.PNG")) {
                zip.putNextEntry(new ZipEntry(path));
                zip.write(png);
                zip.closeEntry();
            }
            zip.putNextEntry(new ZipEntry("notes.txt"));
            zip.write("Ignore this file".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        var data = Vars.state.data;
        var bundle = UpstreamEditorAssetArchive.readAsset(DataAssetType.bundle, null, "bundle.properties",
            "fixture=unchanged\n".getBytes(StandardCharsets.UTF_8));
        data.load(Seq.with(bundle));
        try {
            var menu = new UpstreamNativeEditorAssets(() -> {}, directory);
            menu.show();
            menu.input(0, touch(160, 164)); // Individual assets.
            menu.input(0, touch(160, 112)); // Sprites.
            menu.input(0, touch(160, 112)); // Sprites ZIP.
            menu.input(0, touch(160, 58)); // Import sprite ZIP.
            menu.input(0, touch(160, 58)); // input.zip.
            if (!data.getImages().isEmpty()) throw new AssertionError("Import must stage the sprites");
            menu.input(0, touch(160, 86)); // Export sprite ZIP.
            menu.input(0, touch(160, 58)); // Save as.
            menu.input(0, touch(260, 224));
            try (var zip = new ZipFile(directory.child("images.zip").file())) {
                var entry = zip.getEntry("nested/preview.png");
                if (zip.size() != 1 || entry == null) {
                    throw new AssertionError("Export must use the stock sprite-only paths and skip duplicates");
                }
                try (var imageData = zip.getInputStream(entry)) {
                    var image = new Pixmap(imageData.readAllBytes());
                    try {
                        if (image.get(16, 32) != 0xc67342ff || image.get(240, 32) != 0x24a8ddff) {
                            throw new AssertionError("Sprite ZIP must preserve the image pixels");
                        }
                    } finally {
                        image.dispose();
                    }
                }
            }
            menu.input(2, -1);
            menu.input(2, -1);
            menu.input(2, -1);
            menu.input(1, -1); // Apply sprites.
            if (data.getImages().size != 1 || data.getBundles().size != 1) {
                throw new AssertionError("Apply must keep the sprite and the original bundle");
            }
            menu.show();
            menu.input(0, touch(160, 164));
            menu.input(0, touch(160, 112));
            menu.input(0, touch(160, 112));
            menu.input(0, touch(160, 112)); // Clear sprites.
            menu.input(0, touch(240, 130)); // Confirm.
            menu.input(2, -1);
            menu.input(2, -1);
            menu.input(2, -1);
            menu.input(1, -1); // Apply the clear.
            if (!data.getImages().isEmpty() || data.getBundles().size != 1
                || !"fixture=unchanged\n".equals(data.getBundles().first().getCacheFileNoNull().readString("UTF-8"))) {
                throw new AssertionError("Clear sprites must preserve the original bundle bytes");
            }
        } finally {
            data.load(new Seq<>());
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_SPRITE_ZIP paths=stock pixels=exact duplicate=skipped clear=sprite-only");
    }

    private static void verifyIndividualAssets(Arm11MapEditor editor, Fi directory) throws Exception {
        directory.mkdirs();
        Fi bundle = directory.child("bundle.properties");
        bundle.writeString("fixture=first\n", false, "UTF-8");
        directory.child("replacement.txt").writeString("fixture=updated\n", false, "UTF-8");
        var data = Vars.state.data;
        var menu = new UpstreamNativeEditorAssets(() -> {}, directory);
        menu.show();
        menu.input(0, touch(160, 164)); // Individual assets.
        menu.input(0, touch(160, 86)); // Bundles.
        menu.input(0, touch(160, 58)); // Import asset.
        menu.input(0, touch(160, 58)); // Choose .properties.
        menu.input(0, touch(160, 58)); // Select the bundle.
        menu.input(0, touch(160, 112)); // Open the imported asset.
        menu.input(0, touch(160, 58)); // Inspect the original property text.
        menu.input(2, -1);
        menu.input(0, touch(160, 86)); // Replace asset.
        menu.input(0, touch(160, 86)); // Choose .txt.
        menu.input(0, touch(160, 58)); // Select replacement text.
        menu.input(0, touch(160, 112)); // Export asset.
        menu.input(0, touch(160, 58)); // Save as.
        menu.input(0, touch(260, 224)); // Keep bundle.properties, prompt for overwrite.
        menu.input(2, -1); // Cancel overwrite.
        if (!"fixture=first\n".equals(bundle.readString("UTF-8")) || !data.getAllAssets().isEmpty()) {
            throw new AssertionError("Pending asset changes must preserve the existing file and live data");
        }
        menu.input(0, touch(160, 58));
        menu.input(0, touch(260, 224));
        menu.input(0, touch(240, 130));
        if (!"fixture=updated\n".equals(bundle.readString("UTF-8"))) {
            throw new AssertionError("Export must write the staged replacement bytes after confirmation");
        }
        Fi clipboard = directory.child("asset-clipboard.txt");
        clipboard.writeString("fixture=clipboard\n", false, "UTF-8");
        menu.input(0, touch(160, 86)); // Replace asset.
        menu.input(0, touch(160, 112)); // Read asset clipboard.
        clipboard.writeString("keep\n", false, "UTF-8");
        menu.input(0, touch(160, 164)); // Write asset clipboard.
        menu.input(2, -1); // Cancel overwrite.
        if (!"keep\n".equals(clipboard.readString("UTF-8")) || !data.getAllAssets().isEmpty()) {
            throw new AssertionError("Cancel must preserve the clipboard and the live asset set");
        }
        menu.input(0, touch(160, 164));
        menu.input(0, touch(240, 130));
        if (!"fixture=clipboard\n".equals(clipboard.readString("UTF-8"))) {
            throw new AssertionError("The clipboard must receive the original staged text");
        }
        menu.input(2, -1);
        menu.input(2, -1);
        menu.input(2, -1);
        menu.input(1, -1); // Apply from the top of Map assets.
        if (data.getBundles().size != 1 || !"bundle.properties".equals(data.getBundles().first().path)
            || !"fixture=clipboard\n".equals(data.getBundles().first().getCacheFileNoNull().readString("UTF-8"))) {
            throw new AssertionError("Apply must keep the bundle path and the new bytes");
        }
        editor.export(directory.child("edited-bundle.msav"), "Glacier with edited bundle");
        menu.show();
        menu.input(0, touch(160, 164));
        menu.input(0, touch(160, 86));
        menu.input(0, touch(160, 112));
        menu.input(0, touch(160, 138)); // Confirm Delete in two steps.
        menu.input(0, touch(240, 130));
        menu.input(2, -1);
        menu.input(2, -1);
        menu.input(1, -1);
        if (!data.getAllAssets().isEmpty()) throw new AssertionError("Applied deletion must remove the original bundle");
        System.out.println("UPSTREAM_NATIVE_EDITOR_INDIVIDUAL_ASSET import=stock replace=stock export=exact clipboard=exact delete=confirmed");
    }

    private static void verifyClipboardContent(Arm11MapEditor editor, Fi directory) {
        directory.mkdirs();
        Fi clipboard = directory.child("asset-clipboard.txt");
        String text = "{\"color\":\"aabbcc\"}\n";
        clipboard.writeString(text, false, "UTF-8");
        var menu = new UpstreamNativeEditorAssets(() -> {}, directory);
        menu.show();
        menu.input(0, touch(160, 164)); // Individual assets.
        menu.input(0, touch(160, 58)); // Content.
        menu.input(0, touch(160, 58)); // Import asset.
        menu.input(0, touch(160, 58)); // Items.
        menu.input(0, touch(160, 138)); // Read asset clipboard.
        menu.input(0, touch(75, 80)); // Name the new item "3".
        menu.input(0, touch(260, 224));
        menu.input(0, touch(160, 112)); // Open the staged item.
        clipboard.writeString("previous\n", false, "UTF-8");
        menu.input(0, touch(160, 164)); // Write asset clipboard.
        menu.input(0, touch(240, 130));
        if (!text.equals(clipboard.readString("UTF-8")) || !Vars.state.data.getAllAssets().isEmpty()) {
            throw new AssertionError("New stock content clipboard data must stay staged and export unchanged");
        }
        menu.input(2, -1);
        menu.input(2, -1);
        menu.input(2, -1);
        menu.input(1, -1); // Apply the new item.
        var content = Vars.state.data.getContent();
        if (content.size != 1 || content.first().content == null
            || !"content/items/3.json".equals(content.first().getFullPath()) || !text.equals(content.first().data)) {
            throw new AssertionError("The stock content loader must accept the named clipboard item");
        }
        menu.show();
        menu.input(0, touch(160, 138)); // Assets ZIP.
        menu.input(0, touch(160, 112)); // Clear.
        menu.input(0, touch(240, 130));
        menu.input(1, -1);
        if (!Vars.state.data.getAllAssets().isEmpty()) throw new AssertionError("Clear the new content asset");

        var definition = new ContentAsset("fixture-router.json", ContentType.block,
            "{\"type\":\"Router\",\"health\":80,\"size\":1,\"requirements\":[]}");
        Vars.state.data.load(Seq.with(definition));
        var router = (Block)definition.content;
        if (router == null || definition.errored) throw new AssertionError("Stock Router fixture did not load");
        var tile = editor.tile(75, 125);
        if (tile.block() != Blocks.air) throw new AssertionError("Expected an empty tile for the fixture");
        tile.setBlock(router, Team.sharded);
        if (tile.block() != router || tile.build == null) throw new AssertionError("Router fixture did not place");
        var editorMenu = new UpstreamNativeEditorSession(editor);
        editorMenu.show();
        editorMenu.input(0, touch(160, 86)); // Map metadata.
        editorMenu.input(0, touch(280, 228)); // Map settings.
        editorMenu.input(0, touch(280, 228)); // Map files.
        editorMenu.input(0, touch(160, 60)); // Map assets.
        editorMenu.input(0, touch(160, 138)); // Assets ZIP.
        editorMenu.input(0, touch(160, 112)); // Clear.
        editorMenu.input(0, touch(240, 130));
        if (editorMenu.input(1, -1) != UpstreamNativeEditorSession.Action.REFRESH_PALETTE) {
            throw new AssertionError("Applying content removal must refresh the editor palette");
        }
        if (!Vars.state.data.getContent().isEmpty() || tile.block() != Blocks.air || tile.build != null) {
            throw new AssertionError("Removing a content asset must clear its stale editor buildings");
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_CONTENT_CLIPBOARD name=stock item=loaded bytes=exact");
        System.out.println("UPSTREAM_NATIVE_EDITOR_CONTENT_REMOVAL stock=router tile=cleared");
    }

    private static void verifyAssetArchive(UpstreamSinglePlayerSession session, Arm11MapEditor editor, Fi directory)
        throws Exception {
        directory.mkdirs();
        String patch = "{\"name\":\"ZIP patch\",\"block\":{\"duct\":{\"speed\":7.5}}}";
        Map<String, byte[]> files = Map.of(
            "patches/duct.hjson", patch.getBytes(StandardCharsets.UTF_8),
            "content/items/fixture.json", "{\"color\":\"ffcc88\"}".getBytes(StandardCharsets.UTF_8),
            "bundles/bundle.properties", "name=Map fixture\n".getBytes(StandardCharsets.UTF_8),
            "sprites/fixture.png", new byte[] {1, 2, 3},
            "sounds/fixture.ogg", new byte[] {4, 5, 6},
            "music/fixture.mp3", new byte[] {7, 8, 9}
        );
        Fi source = directory.child("assets-input.zip");
        try (var zip = new ZipOutputStream(source.write(false))) {
            for (var entry : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
            zip.putNextEntry(new ZipEntry("patches/../ignored.json"));
            zip.write(patch.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        var imported = UpstreamEditorAssetArchive.read(source, new Seq<>());
        if (imported.assets().size != files.size() || imported.skipped() != 1) {
            throw new AssertionError("Read all six original asset folders and skip an invalid path");
        }
        var duplicate = UpstreamEditorAssetArchive.read(source, imported.assets());
        if (!duplicate.assets().isEmpty() || duplicate.skipped() != files.size() + 1) {
            throw new AssertionError("An import must preserve existing same-name and same-path assets");
        }
        Fi output = directory.child("assets-output.zip");
        output.writeString("Existing export", false);
        try {
            UpstreamEditorAssetArchive.write(output, imported.assets(), false);
            throw new AssertionError("Existing exports require explicit overwrite");
        } catch (java.io.IOException expected) {
            if (!"Existing export".equals(output.readString())) throw expected;
        }
        UpstreamEditorAssetArchive.write(output, imported.assets(), true);
        var roundTrip = UpstreamEditorAssetArchive.read(output, new Seq<>());
        if (roundTrip.assets().size != files.size() || roundTrip.skipped() != 0) {
            throw new AssertionError("Read back the complete stock ZIP layout");
        }
        for (var asset : roundTrip.assets()) {
            byte[] bytes = asset.isAlwaysEmbedded() ? asset.getData() : asset.getCacheFileNoNull().readBytes();
            if (!Arrays.equals(files.get(asset.getFullPath()), bytes)) {
                throw new AssertionError("Stock ZIP changed " + asset.getFullPath());
            }
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_ASSET_ZIP types=6 bytes=exact duplicates=preserved overwrite=confirmed");

        Fi interactive = directory.child("interactive");
        interactive.mkdirs();
        UpstreamEditorAssetArchive.write(interactive.child("assets.zip"),
            imported.assets().select(asset -> asset.getType() == DataAssetType.patch
                || asset.getType() == DataAssetType.bundle), false);
        var duct = (Duct)Blocks.duct;
        float speed = duct.speed;
        var data = Vars.state.data;
        var menu = new UpstreamNativeEditorAssets(() -> {}, interactive);
        menu.show();
        menu.input(0, touch(160, 138)); // Assets ZIP.
        menu.input(0, touch(160, 58)); // Import.
        menu.input(0, touch(160, 58)); // assets.zip.
        if (duct.speed != speed || !data.getAllAssets().isEmpty()) {
            throw new AssertionError("ZIP import must stay staged");
        }
        menu.input(2, -1);
        menu.input(1, -1);
        if (duct.speed != 7.5f || data.getPatches().size != 1 || data.getBundles().size != 1) {
            throw new AssertionError("Apply ZIP assets through the stock map data manager");
        }
        editor.export(directory.child("zip-assets.msav"), "Glacier with ZIP assets");
        var paths = data.getAllAssets().map(asset -> asset.getFullPath());
        try (var playtest = UpstreamEditorPlaytest.snapshot(editor, directory)) {
            boolean returned = playtest.play((map, mode) -> {
                session.startCustomGame(map, mode);
                verifyPlaytestAssets(duct, paths, files);
                Vars.player.clearUnit();
                Vars.logic.reset();
                return true;
            }, mindustry.game.Gamemode.sandbox);
            if (!returned) throw new AssertionError("The asset fixture must return to the editor");
            playtest.restore(editor);
            verifyPlaytestAssets(duct, paths, files);
        }
        menu.show();
        menu.input(0, touch(160, 164)); // Assets ZIP after the imported patch.
        menu.input(0, touch(160, 112)); // Clear.
        menu.input(0, touch(240, 130));
        menu.input(1, -1); // Apply the empty draft.
        if (duct.speed != speed || !Vars.state.data.getAllAssets().isEmpty()) {
            throw new AssertionError("Clear and Apply must unload the map assets");
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_ASSET_ZIP_APPLY patch=stock bundle=stock playtest=preserved clear=stock");
    }

    private static void verifyPlaytestAssets(Duct duct, Seq<String> paths, Map<String, byte[]> files) {
        var assets = Vars.state.data.getAllAssets();
        if (duct.speed != 7.5f || assets.size != paths.size) {
            throw new AssertionError("Playtest and restoration must keep the applied stock assets");
        }
        for (int index = 0; index < paths.size; index++) {
            var asset = assets.get(index);
            String path = paths.get(index);
            byte[] bytes = asset.isAlwaysEmbedded() ? asset.getData() : asset.getCacheFileNoNull().readBytes();
            if (!path.equals(asset.getFullPath()) || !Arrays.equals(files.get(path), bytes)) {
                throw new AssertionError("Playtest changed the order or bytes for " + path);
            }
        }
    }

    private static void verifyDataPatches(Arm11MapEditor editor, Fi directory) throws Exception {
        var duct = (Duct)Blocks.duct;
        float speed = duct.speed;
        var shoot = Vars.content.unit("dagger").weapons.first().shoot;
        int originalShots = shoot.shots;
        String patch = """
            {
              "name": "Stock content fixture",
              "block": {"duct": {"speed": 7.5, "hasLiquids": true}},
              "unit": {"dagger": {"weapons.0.shoot.shots": 3}}
            }
            """;
        directory.child("patch-clipboard.txt").writeString(patch, false, "UTF-8");
        var data = Vars.state.data;
        var initial = data.getPatches().copy();
        int[] edits = {0};
        var menu = new UpstreamNativeEditorAssets(() -> edits[0]++, directory);
        menu.show();
        menu.input(0, touch(160, 86)); // Import patch.
        menu.input(0, touch(160, 138)); // Read the text transfer file.
        if (duct.speed != speed || shoot.shots != originalShots || data.getPatches().size != initial.size || edits[0] != 0) {
            throw new AssertionError("Import must stage the patch without touching the stock simulation");
        }
        menu.input(1, -1); // Apply.
        if (duct.speed != 7.5f || shoot.shots != 3 || data.getPatches().size != initial.size + 1 || edits[0] != 1) {
            throw new AssertionError("Apply must activate the real stock data patch");
        }
        var warnings = data.getPatches().peek().warnings;
        if (duct.hasLiquids || warnings.size != 1 || !warnings.first().contains("hasLiquids")) {
            throw new AssertionError("The stock patcher must keep the protected Duct field unchanged");
        }
        editor.export(directory.child("patched.msav"), "Patched Glacier");

        menu.show();
        menu.input(0, touch(160, 138)); // First patch.
        menu.input(0, touch(160, 138)); // Patch warnings.
        menu.input(2, -1); // Return to patch details.
        menu.input(0, touch(160, 164)); // Delete patch.
        menu.input(2, -1); // Cancel deletion.
        if (data.getPatches().size != initial.size + 1 || duct.speed != 7.5f) {
            throw new AssertionError("Cancel must keep the map patch active");
        }
        menu.input(0, touch(160, 164));
        menu.input(0, touch(240, 130));
        menu.input(1, -1); // Apply deletion.
        if (duct.speed != speed || shoot.shots != originalShots || data.getPatches().size != initial.size || edits[0] != 2) {
            throw new AssertionError("Delete must restore the original stock content fields");
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_PATCHES stock=applied reset=stock export=ok staged=ok");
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
        session.input(0, touch(160, 190)); // Map locales.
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

    private static void verifyNativeTools(Arm11MapEditor editor) {
        editor.beginEdit(32, 32);
        var palette = Seq.<mindustry.world.Block>with(Blocks.stone, Blocks.sand);
        var menu = new UpstreamNativeEditorTools(editor, palette);
        menu.show();
        menu.input(0, touch(280, 226));
        menu.input(0, touch(280, 226));
        menu.input(0, touch(160, 60));
        menu.input(0, touch(160, 86));
        menu.input(1 << 7, -1);
        menu.input(1, -1);
        menu.input(0, touch(160, 112));
        menu.input(2, -1);
        menu.input(2, -1);
        if (menu.open() || palette.get(menu.blockIndex()) != Blocks.sand || editor.brushSize != 2f) {
            throw new AssertionError("Touch selects a stock floor and the radius 2 brush through Paint");
        }
        editor.beginStroke(EditorTool.pencil, 20, 20, palette.get(menu.blockIndex()));
        if (!editor.finishStroke(true)) throw new AssertionError("The selected floor is painted");
        int painted = 0;
        for (var tile : editor.tiles()) if (tile.floor() == Blocks.sand) painted++;
        if (painted != 9 || editor.tile(22, 20).floor() != Blocks.stone) {
            throw new AssertionError("The selected radius uses the stock nine-tile brush");
        }
        editor.undo();
        for (var tile : editor.tiles()) {
            if (tile.floor() != Blocks.stone) throw new AssertionError("Undo restores the whole brush stroke");
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_PAINT floor=sand radius=2 tiles=9 undo=ok");
        editor.brushSize = mindustry.editor.MapEditor.brushSizes[0];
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
        menu.show();
        menu.input(SelectGesture.R, -1);
        menu.input(1 << 7, -1);
        menu.input(1 << 7, -1);
        menu.input(1, -1);
        if (!menu.grid() || !editor.showFloor || !editor.showTerrain || !editor.showBuildings) {
            throw new AssertionError("A on the Grid row enables only the grid");
        }
        menu.input(0, touch(150, 136));
        menu.input(0, touch(150, 162));
        menu.input(0, touch(150, 188));
        if (!menu.grid() || editor.showFloor || editor.showTerrain || editor.showBuildings
            || editor.ops() != 0 || editor.tile(16, 16).block() != Blocks.conveyor) {
            throw new AssertionError("Grid and layer toggles change view state only");
        }
        for (int row = 2; row < 6; row++) menu.input(0, touch(150, 58 + row * 26));
        if (menu.grid() || !editor.showFloor || !editor.showTerrain || !editor.showBuildings) {
            throw new AssertionError("Toggling the display options again restores the original view");
        }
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

    private static void verifyEditorBindings(Arm11MapEditor editor, Fi directory) throws Exception {
        Settings previous = Core.settings;
        var settings = new Settings();
        settings.setDataDirectory(directory);
        Core.settings = settings;
        try {
            settings.load();
            var context = UpstreamNativeBindings.Context.EDITOR;
            var menu = new UpstreamNativeEditorSession(editor);
            menu.show();
            menu.input(0, touch(160, 86)); // Map metadata.
            menu.input(1 << 4, -1); // Map settings.
            menu.input(0, touch(160, 164)); // Editor controls.
            menu.input(0, touch(160, 112)); // Move Undo to Y and Redo to X.
            if (!menu.bindings().hint(context, false, false, false).contains("Y Undo   X Redo")) {
                throw new AssertionError("The editor canvas hint must display both remapped actions");
            }
            var loaded = new Settings();
            loaded.setDataDirectory(directory);
            loaded.loadValues(settings.getSettingsFile());
            Core.settings = loaded;
            var router = new UpstreamNativeBindings.Router();
            int x = 1 << 10, y = 1 << 11;
            var physicalY = new SelectGesture.Sample(y, y, 0, false, false);
            var released = new SelectGesture.Sample(0, 0, -1, false, false);
            if (router.route(menu.bindings(), null, physicalY, false).pressed() != y
                || router.route(menu.bindings(), context, physicalY, true).held() != 0
                || router.route(menu.bindings(), context, released, false).zoomStep() != -1
                || router.route(menu.bindings(), context, physicalY, false).pressed() != x
                || router.route(menu.bindings(), context, new SelectGesture.Sample(x, x, 0, false, false), false)
                    .pressed() != y) {
                throw new AssertionError("Editor remapping must survive reload and apply only after leaving modal input");
            }
            menu.input(0, touch(160, 164)); // Restore this context.
            if (!menu.bindings().rows(context).get(2).equals("Undo  /  X")) {
                throw new AssertionError("Restoring the editor context must return Undo to X");
            }
            System.out.println("UPSTREAM_NATIVE_EDITOR_BINDINGS swap=ok persisted=ok modal=owned restore=ok");
        } finally {
            Core.settings = previous;
        }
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

    private static void verifyWaveEditing(Arm11MapEditor editor) {
        String stockRules = editor.tags.get("rules");
        var legacy = new UpstreamNativeEditorWaves(editor, () -> {
            throw new AssertionError("Opening Glacier's rules must not alter the map");
        });
        if (!legacy.show()) throw new AssertionError("Open Glacier's original stock rule tag");
        legacy.input(2, -1);
        if (legacy.open() || !java.util.Objects.equals(stockRules, editor.tags.get("rules"))) {
            throw new AssertionError("Back must preserve the legacy stock metadata");
        }
        String initial = "{\"waves\":true,\"lighting\":true,\"spawns\":[{\"type\":\"dagger\"}]}";
        editor.tags.put("rules", initial);
        Vars.state.rules.waves = Vars.state.rules.lighting = true;
        var form = new UpstreamNativeEditorSession(editor, true);
        form.show();
        form.input(0, touch(160, 86));
        form.input(0, touch(160, 188));
        form.input(1 << 7, -1);
        form.input(1 << 7, -1);
        form.input(1 << 7, -1);
        form.input(1, -1);
        form.input(0, touch(160, 86));
        form.input(0, touch(138, 224));
        form.input(0, touch(80, 80));
        form.input(0, touch(260, 224));
        form.input(0, touch(160, 136));
        form.input(0, touch(138, 224));
        form.input(0, touch(48, 80));
        form.input(0, touch(260, 224));
        form.input(1 << 4, -1);
        form.input(0, touch(160, 138));
        form.input(0, touch(160, 86));
        form.input(1 << 4, -1);
        form.input(0, touch(160, 58));
        form.input(2, -1);
        if (!editor.tags.get("rules").equals(initial)) {
            throw new AssertionError("Wave edits must stay in the subpanel until Apply");
        }
        form.input(0, touch(160, 58));
        String saved = editor.tags.get("rules");
        var rules = arc.util.serialization.Jval.read(saved);
        var groups = Vars.maps.readWaves(rules.get("spawns").toString());
        if (!rules.getBool("waves", false) || !rules.getBool("lighting", false)
            || groups.size != 2 || groups.first().begin != 2 || groups.first().spacing != 2
            || groups.first().team != Team.derelict || groups.get(1).begin != 2) {
            throw new AssertionError("Retain stock wave data and unrelated rules: " + saved);
        }
        form.input(0, touch(160, 188));
        form.input(0, touch(160, 138));
        form.input(0, touch(160, 111)); // Sort the display without changing the groups.
        form.input(0, touch(160, 164)); // Clear all groups, then keep them.
        form.input(0, touch(80, 125));
        form.input(2, -1);
        form.input(0, touch(160, 164));
        form.input(1 << 4, -1);
        form.input(1 << 4, -1);
        form.input(0, touch(160, 86)); // Remove the second group inside the draft.
        form.input(2, -1);
        form.input(0, touch(240, 125));
        if (!editor.tags.get("rules").equals(saved)) throw new AssertionError("Back must preserve applied waves");
        System.out.println("UPSTREAM_NATIVE_EDITOR_WAVES unit=stock duplicate=ok begin=3 interval=2 rules=preserved");
    }

    private static void verifyRuleEditing(Arm11MapEditor editor) {
        String initial = editor.tags.get("rules");
        var form = new UpstreamNativeEditorSession(editor, true);
        form.show();
        form.input(0, touch(160, 86));
        form.input(1 << 4, -1);
        form.input(1, -1);
        form.input(0, touch(160, 190));
        form.input(0, touch(160, 58));
        form.input(2, -1);
        if (!initial.equals(editor.tags.get("rules")) || Vars.state.rules.fog) {
            throw new AssertionError("Rule edits must stay staged");
        }
        form.input(2, -1);
        form.input(0, touch(240, 125));
        if (!initial.equals(editor.tags.get("rules")) || Vars.state.rules.fog) {
            throw new AssertionError("Discard preserves the current map rules");
        }
        form.input(0, touch(160, 58));
        form.input(0, touch(160, 190));
        form.input(1, -1);
        form.input(2, -1);
        form.input(1 << 4, -1);
        form.input(1, -1);
        form.input(0, touch(160, 86));
        form.input(0, touch(160, 138));
        form.input(2, -1);
        form.input(1 << 5, -1);
        form.input(0, touch(160, 58));
        if (!Vars.state.rules.fog || Vars.state.rules.spawns.size != 2 || !Vars.state.rules.lighting
            || Vars.state.rules.waveTeam != Team.malis) {
            throw new AssertionError("Apply preserves previously authored behavior");
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_RULES fog=applied waveTeam=malis cancel=preserved waves=preserved");
    }

    private static void verifyObjectiveEditing(Arm11MapEditor editor) {
        String initial = editor.tags.get("rules");
        var form = new UpstreamNativeEditorSession(editor, true);
        form.show();
        form.input(0, touch(160, 86)); // Metadata.
        form.input(1 << 4, -1);
        form.input(0, touch(160, 86)); // Map objectives.
        form.input(0, touch(160, 86)); // Add.
        form.input(1 << 4, -1);
        form.input(0, touch(160, 86)); // Timer.
        form.input(0, touch(160, 112)); // Hidden.
        form.input(1 << 4, -1);
        form.input(0, touch(160, 112)); // Markers.
        form.input(0, touch(160, 58)); // Add marker.
        form.input(0, touch(160, 86)); // Point marker.
        form.input(0, touch(160, 86)); // Show on minimap.
        form.input(2, -1);
        form.input(2, -1);
        form.input(2, -1);
        form.input(0, touch(160, 86)); // Add.
        form.input(0, touch(160, 138)); // Core item.
        form.input(1 << 4, -1);
        form.input(0, touch(160, 86)); // Prerequisites.
        form.input(1, -1);             // Link the timer with controller focus.
        form.input(2, -1);
        form.input(2, -1);
        if (!editor.tags.get("rules").equals(initial) || Vars.state.rules.objectives.all.size != 0) {
            throw new AssertionError("Objective edits must remain staged");
        }
        form.input(0, touch(160, 58)); // Apply.
        String applied = editor.tags.get("rules");
        form.input(0, touch(160, 86)); // Reopen.
        form.input(0, touch(160, 112)); // Transfer.
        form.input(0, touch(160, 112)); // Clear draft.
        form.input(0, touch(240, 125));
        form.input(2, -1);
        form.input(0, touch(240, 125)); // Discard clear.
        if (!editor.tags.get("rules").equals(applied) || Vars.state.rules.objectives.all.size != 2) {
            throw new AssertionError("Discard preserves authored objectives");
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_OBJECTIVES timer=stock coreItem=stock prerequisite=stock marker=stock discard=preserved");
    }

    private static void verifyGenerationEditing(UpstreamSinglePlayerSession session, Arm11MapEditor editor, Fi directory)
        throws Exception {
        var clear = new ClearFilter();
        clear.target = Blocks.ice;
        clear.replace = Blocks.yellowStonePlates;
        String initial = JsonIO.write(arc.struct.Seq.with(clear));
        editor.tags.put("genfilters", initial);
        var form = new UpstreamNativeEditorSession(editor, true);
        form.show();
        form.input(0, touch(160, 86));
        form.input(1 << 4, -1);
        form.input(0, touch(160, 112));
        form.input(0, touch(160, 86)); // Add.
        form.input(1 << 4, -1);
        form.input(0, touch(160, 138)); // Mirror.
        form.input(0, touch(160, 86)); // Toggle Rotate.
        form.input(0, touch(160, 190)); // Duplicate.
        form.input(0, touch(160, 164)); // Move earlier.
        form.input(2, -1);
        if (!editor.tags.get("genfilters").equals(initial)) throw new AssertionError("Filters must be staged");
        form.input(0, touch(160, 58)); // Apply.
        String written = editor.tags.get("genfilters");
        var filters = Vars.maps.readFilters(written);
        if (filters.size != 3 || !((MirrorFilter)filters.get(1)).rotate) {
            throw new AssertionError("Apply must write stock filters");
        }
        form.input(0, touch(160, 112));
        form.input(0, touch(160, 112)); // Transfer.
        form.input(0, touch(160, 112)); // Clear.
        form.input(0, touch(240, 125));
        form.input(2, -1);
        form.input(0, touch(240, 125)); // Discard.
        if (!editor.tags.get("genfilters").equals(written)) throw new AssertionError("Discard preserves filters");
        try (var scratch = UpstreamEditorPlaytest.snapshot(editor, directory)) {
            scratch.play((map, mode) -> {
                session.startCustomGame(map, mode);
                for (var tile : Vars.world.tiles) if (tile.floor() == Blocks.yellowStonePlates) {
                    Vars.player.clearUnit();
                    Vars.logic.reset();
                    return true;
                }
                throw new AssertionError("Stock playtest must apply the authored generation filters");
            }, mindustry.game.Gamemode.sandbox);
            scratch.restore(editor);
        }
        for (var tile : editor.tiles()) if (tile.floor() == Blocks.yellowStonePlates) {
            throw new AssertionError("Stock generation must leave the authored tiles unchanged");
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_GENERATION mirror=stock duplicate=ok reorder=ok discard=preserved playtest=stock");
    }

    private static void verifyRuleMusic(Arm11MapEditor editor) {
        var original = Vars.state.rules;
        original.ambientMusic = Seq.with(new MusicContainer("game1"));
        original.darkMusic = Seq.with(new MusicContainer("game3"));
        String initial = JsonIO.write(original);
        editor.tags.put("rules", initial);
        var rules = new UpstreamNativeEditorRules(editor, () -> {});
        if (!rules.show()) throw new AssertionError("Open stock music rules");
        rules.input(0, touch(160, 190)); // Environment.
        rules.input(1 << 4, -1);
        rules.input(1 << 4, -1);
        rules.input(0, touch(160, 112)); // Ambient music.
        rules.input(0, touch(138, 224)); // Replace the final digit.
        rules.input(0, touch(48, 80));
        rules.input(0, touch(260, 224));
        rules.input(0, touch(160, 138)); // Dark music.
        for (int i = 0; i < "game3".length(); i++) rules.input(0, touch(138, 224));
        rules.input(0, touch(260, 224));
        if (!editor.tags.get("rules").equals(initial)) throw new AssertionError("Music changes must stay staged");
        rules.input(2, -1);
        rules.input(0, touch(160, 58)); // Apply rules.
        var edited = Vars.state.rules;
        if (!edited.ambientMusic.first().name.equals("game2") || edited.darkMusic != null) {
            throw new AssertionError("Apply must store the chosen track and the cleared dark list");
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_RULES_MUSIC ambient=stock dark=default staged=ok");
    }

    private static void verifyRuleSearch(Arm11MapEditor editor) {
        var original = Vars.state.rules;
        original.planet = Planets.erekir;
        original.env = Planets.erekir.defaultEnv;
        original.attributes.set(Attribute.heat, 0.25f);
        String untouchedTeams = JsonIO.write(original.teams);
        String initial = JsonIO.write(original);
        editor.tags.put("rules", initial);
        var rules = new UpstreamNativeEditorRules(editor, () -> {});
        if (!rules.show()) throw new AssertionError("Open stock environment rules");
        rules.input(1 << 4, -1); // Next page.
        rules.input(0, touch(160, 86)); // Search rules.
        rules.input(0, touch(160, 58)); // Search field.
        rules.input(0, touch(304, 116)); // p
        rules.input(0, touch(272, 152)); // l
        rules.input(0, touch(16, 152)); // a
        rules.input(0, touch(176, 190)); // n
        rules.input(0, touch(80, 116)); // e
        rules.input(0, touch(144, 116)); // t
        rules.input(0, touch(260, 224));
        rules.input(0, touch(160, 86)); // Planet / Environment result.
        rules.input(1, -1); // Open the focused field.
        rules.input(1 << 6, -1); // Wrap to No planet restrictions.
        rules.input(1, -1);
        rules.input(2, -1); // Return to the search results.
        rules.input(2, -1); // Return to the rules index.
        if (Vars.state.rules != original || !editor.tags.get("rules").equals(initial)) {
            throw new AssertionError("Search and planet selection must stay staged");
        }
        rules.input(1 << 5, -1); // First page.
        rules.input(0, touch(160, 58)); // Apply.
        var edited = Vars.state.rules;
        if (edited.planet != Planets.sun || edited.env != Vars.defaultEnv || edited.attributes.get(Attribute.heat) != 0f
            || !JsonIO.write(edited.teams).equals(untouchedTeams)) {
            throw new AssertionError("The stock reset must clear attributes and environment flags without changing teams");
        }
        System.out.println("UPSTREAM_NATIVE_EDITOR_RULE_SEARCH route=stock reset=unrestricted teams=preserved");
    }

    private static void verifyRuleClipboard(Arm11MapEditor editor, Fi clipboard) {
        var original = Vars.state.rules;
        var seeded = original.copy();
        seeded.objectives.all.add(new TimerObjective());
        String initial = JsonIO.write(seeded);
        String originalTag = editor.tags.get("rules");
        Vars.state.rules = seeded;
        editor.tags.put("rules", initial);
        try {
            int[] changes = {0};
            var menu = new UpstreamNativeEditorRules(editor, () -> changes[0]++, clipboard);
            if (!menu.show()) throw new AssertionError("Open rules clipboard from real map");
            menu.input(1 << 4, -1);
            menu.input(0, touch(160, 112)); // Import, export and reset.
            menu.input(0, touch(160, 86)); // Export rules JSON.
            var copied = JsonIO.read(Rules.class, clipboard.readString("UTF-8"));
            if (!copied.spawns.isEmpty() || copied.objectives.all.size != 1 || !copied.fog
                || !initial.equals(JsonIO.write(seeded))) {
                throw new AssertionError("Stock clipboard export excludes waves without mutating the authored map");
            }

            clipboard.writeString("[]", false, "UTF-8");
            menu.input(0, touch(160, 86)); // Prompt before replacing the SD file.
            menu.input(2, -1);
            if (!"[]".equals(clipboard.readString("UTF-8"))) {
                throw new AssertionError("Cancel must keep the existing clipboard");
            }
            menu.input(0, touch(160, 58)); // Import invalid rules data.
            var incoming = new Rules();
            incoming.attackMode = true;
            clipboard.writeString(JsonIO.write(incoming), false, "UTF-8");
            menu.input(0, touch(160, 58)); // Import stock rules from SD.
            menu.input(0, touch(240, 130)); // Confirm replacement of the draft.
            menu.input(0, touch(160, 112)); // Reset.
            menu.input(2, -1); // Cancel reset.
            if (changes[0] != 0 || Vars.state.rules != seeded || !initial.equals(editor.tags.get("rules"))) {
                throw new AssertionError("Clipboard changes must remain staged until Apply");
            }
            menu.input(2, -1);
            menu.input(1 << 5, -1);
            menu.input(1, -1);
            var imported = JsonIO.read(Rules.class, editor.tags.get("rules"));
            if (changes[0] != 1 || !imported.attackMode || imported.fog
                || !JsonIO.write(imported.spawns).equals(JsonIO.write(seeded.spawns))
                || !JsonIO.write(imported.objectives).equals(JsonIO.write(seeded.objectives))) {
                throw new AssertionError("Apply imports stock settings while retaining this map's waves and objectives");
            }

            if (!menu.show()) throw new AssertionError("Reopen imported rules");
            menu.input(1 << 4, -1);
            menu.input(0, touch(160, 112));
            menu.input(0, touch(160, 112));
            menu.input(0, touch(240, 130));
            menu.input(2, -1);
            menu.input(1 << 5, -1);
            menu.input(1, -1);
            if (changes[0] != 2 || !JsonIO.write(new Rules()).equals(editor.tags.get("rules"))) {
                throw new AssertionError("Confirmed reset restores the stock editor defaults");
            }
            System.out.println("UPSTREAM_NATIVE_EDITOR_RULE_CLIPBOARD export=stock import=stock waves=preserved objectives=preserved reset=stock");
        } finally {
            Vars.state.rules = original;
            editor.tags.put("rules", originalTag);
        }
    }

    private static int touch(int x, int y) {
        return x | (y << 16);
    }

}
