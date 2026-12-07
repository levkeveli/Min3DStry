import arc.Core;
import arc.files.Fi;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Lines;
import arc.math.Mathf;
import arc.struct.IntSeq;
import arc.struct.Seq;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.editor.Arm11MapEditor;
import mindustry.editor.EditorTool;
import mindustry.graphics.Pal;
import mindustry.io.MapIO;
import mindustry.world.Block;
import mindustry.world.blocks.environment.OverlayFloor;
import mindustry.world.blocks.storage.CoreBlock;
import mindustry.world.meta.BuildVisibility;
import port.input.Arm11HidInput;
import port.input.GameplayTabs;
import port.input.LinkedWorldCamera;
import port.input.SelectGesture;

/** 3DS controller and viewport for the stock editor session. */
final class UpstreamMapEditorApp {
    private static final long FRAME_NS = 16_666_667L;
    private static final long CURSOR_REPEAT_NS = 125_000_000L;
    private static final int a = 1, b = 2, start = 8, right = 1 << 4, left = 1 << 5;
    private static final int up = 1 << 6, down = 1 << 7, xButton = 1 << 10, yButton = 1 << 11, stylus = 1 << 20;
    private final UpstreamTerrainRenderProbe target;
    private final Fi source;
    private final Fi export;
    private final Fi mapDirectory;
    private final Arm11MapEditor editor = new Arm11MapEditor();
    private final UpstreamNativeEditorSession session;
    private final UpstreamEditorPlaytest.Runner playtestRunner;
    private UpstreamEditorPlaytest playtest;
    private final Seq<Block> palette = new Seq<>();
    private final UpstreamNativeEditorTools tools = new UpstreamNativeEditorTools(editor, palette);
    private final IntSeq linePreview = new IntSeq();
    private boolean stylusStroke, buttonLine;
    private final LinkedWorldCamera camera = new LinkedWorldCamera(Vars.tilesize);
    private final UpstreamLinkedMap overview = UpstreamLinkedMap.editorOverview();
    private final SelectGesture select = new SelectGesture();
    private LinkedWorldCamera.View drawn;
    private final Runnable renderWorld = this::drawMap;
    private final Runnable renderLegacyWorld = this::drawLegacyMap;
    private final Runnable renderControls = this::drawNativeControls;
    private UpstreamTerrainDrawProbe.Viewport viewport;
    private int x, y, selected;
    private byte[] label;
    private int[] glyphs;
    private int lastX, lastY;
    private long nextMove;
    private int exportNumber = 1;

    UpstreamMapEditorApp(UpstreamTerrainRenderProbe target, Fi source, Fi export, Fi mapDirectory, boolean nativeUi,
                         UpstreamEditorPlaytest.Runner playtestRunner) {
        this.target = target;
        this.source = source;
        this.export = export;
        this.mapDirectory = mapDirectory;
        this.playtestRunner = playtestRunner;
        session = nativeUi ? new UpstreamNativeEditorSession(editor, mapDirectory.parent().child("logic-clipboard.mlog"), playtestRunner != null) : null;
    }

    void open() throws IOException {
        boolean existing = source != null && source.exists();
        if (existing) editor.beginEdit(MapIO.createMap(source, true));
        else editor.beginEdit(200, 200);
        x = editor.width() / 2;
        y = editor.height() / 2;
        if (mapDirectory.parent().child("editor-undo-diagnostics.txt").exists()) editor.traceHistoryAt(x, y);
        System.out.println("UPSTREAM_EDITOR_OPEN source=" + (existing ? source.name() : "new")
            + " width=" + editor.width() + " height=" + editor.height());
    }

    private void refreshPalette(String previousSelection) {
        palette.clear();
        for (Block block : Vars.content.blocks()) {
            if (block.inEditor && block.buildVisibility != BuildVisibility.debugOnly
                    && Core.atlas.isFound(block.uiIcon)) palette.add(block);
        }
        // Match the stock editor's core, environment, synthetic and overlay ordering.
        palette.sort((a, b) -> {
            int core = -Boolean.compare(a instanceof CoreBlock, b instanceof CoreBlock);
            if (core != 0) return core;
            int synthetic = Boolean.compare(a.synthetic(), b.synthetic());
            if (synthetic != 0) return synthetic;
            int overlay = Boolean.compare(a instanceof OverlayFloor, b instanceof OverlayFloor);
            return overlay != 0 ? overlay : Integer.compare(a.id, b.id);
        });
        int previous = palette.indexOf(block -> block.name.equals(previousSelection));
        selected = previous >= 0 ? previous : Math.max(0, palette.indexOf(Blocks.stone, true));
        updateLabel(palette.get(selected).localizedName);
    }

    boolean run(UpstreamTerrainDrawProbe.Viewport viewport) throws IOException {
        this.viewport = viewport;
        refreshPalette(null);
        if (session != null) {
            try {
                return runNative();
            } finally {
                clearPlaytest();
                session.stopAssetAudioPreview();
            }
        }
        UpstreamSinglePlayerInput.poll();
        int input;
        while ((input = UpstreamSinglePlayerInput.poll()) >= 0) {
            long now = System.nanoTime();
            move(input, now);
            if ((input & (1 << 18)) != 0) {
                int step = (input & UpstreamSinglePlayerInput.L_HELD) != 0 ? -1 : 1;
                selected = Mathf.mod(selected + step, palette.size);
                updateLabel(palette.get(selected).localizedName);
            }
            if ((input & UpstreamSinglePlayerInput.A_PRESSED) != 0) stroke(false);
            if ((input & UpstreamSinglePlayerInput.B_PRESSED) != 0) stroke(true);
            if ((input & UpstreamSinglePlayerInput.X_PRESSED) != 0 && editor.canUndo()) {
                editor.undo();
                report("undo");
            }
            if ((input & UpstreamSinglePlayerInput.WAVE_PRESSED) != 0 && editor.canRedo()) {
                editor.redo();
                report("redo");
            }
            if ((input & UpstreamSinglePlayerInput.SAVE_PRESSED) != 0) save();
            viewport.moveTo(x - UpstreamTerrainDrawProbe.VIEW_WIDTH / 2,
                y - UpstreamTerrainDrawProbe.VIEW_HEIGHT / 2);
            viewport.draw(renderLegacyWorld);
            while (System.nanoTime() - now < FRAME_NS) Thread.yield();
        }
        return false;
    }

    private boolean runNative() throws IOException {
        camera.followPlayer(x * Vars.tilesize, y * Vars.tilesize);
        var bindings = new UpstreamNativeBindings.Router();
        Arm11HidInput.poll();
        int held;
        int focusEpoch = Arm11HidInput.focusEpoch();
        long lastFrame = System.nanoTime();
        boolean previousPanel = false, previousOverview = false;
        while ((held = Arm11HidInput.poll()) >= 0) {
            long now = System.nanoTime();
            int pressed = Arm11HidInput.pressed();
            int pointer = Arm11HidInput.touch();
            int touch = (pressed & stylus) != 0 ? pointer : -1;
            boolean panel = session.open() || tools.open();
            int currentFocusEpoch = Arm11HidInput.focusEpoch();
            boolean focusChanged = currentFocusEpoch != focusEpoch;
            focusEpoch = currentFocusEpoch;
            if (focusChanged) session.stopAssetAudioPreview();
            if (focusChanged && stylusStroke) endNativeStroke(false);
            boolean overviewOpen = overview.open();
            boolean changed = focusChanged || previousPanel != panel || previousOverview != overviewOpen;
            var sample = select.update(held, pressed, Arm11HidInput.released(), !panel, changed, stylusStroke);
            var context = panel ? null : overviewOpen ? UpstreamNativeBindings.Context.MAP
                : UpstreamNativeBindings.Context.EDITOR;
            sample = bindings.route(session.bindings(), context, sample, changed);
            previousPanel = panel;
            previousOverview = overviewOpen;
            float seconds = Math.min(0.05f, (now - lastFrame) / 1_000_000_000f);
            if (overviewOpen) {
                if (sample.toggleMap()) overview.close();
                else if (!changed) {
                    var tile = overview.input(sample, touch, seconds, camera, Arm11HidInput::axes);
                    if (tile != null) {
                        if (!buttonLine) {
                            x = tile.x();
                            y = tile.y();
                        }
                        System.out.println("UPSTREAM_NATIVE_EDITOR_OVERVIEW view=" + tile.x() + "," + tile.y()
                            + " canvasZoom=" + camera.zoom());
                    }
                }
            } else if (!panel && !stylusStroke && sample.toggleMap()) {
                overview.open(x * Vars.tilesize, y * Vars.tilesize);
            } else if (tools.open()) {
                if (!changed) tools.input(sample.pressed(), touch);
                selected = tools.blockIndex();
            } else if (session.open()) {
                var action = session.input(sample.pressed(), touch);
                switch (action) {
                    case EXIT -> { return true; }
                    case EXPORT -> { if (save()) session.exported(); else session.exportFailed(); }
                    case UNDO -> undoNative();
                    case REDO -> redoNative();
                    case RESIZE -> resizeNative(session.resize());
                    case REFRESH_PALETTE -> refreshPalette(palette.get(selected).name);
                    case PREPARE_PLAYTEST -> preparePlaytest();
                    case CANCEL_PLAYTEST -> clearPlaytest();
                    case PLAYTEST -> { if (!runPlaytest()) return false; }
                    case NONE -> { }
                }
            } else if ((pressed & start) != 0 || touch >= 0 && touch >>> 16 >= 216 && (touch & 0xffff) >= 216) {
                endNativeStroke(false);
                session.show();
            } else if ((pressed & GameplayTabs.ZL) != 0
                || touch >= 0 && touch >>> 16 >= 216 && (touch & 0xffff) >= 108) {
                endNativeStroke(false);
                tools.blockIndex(selected);
                tools.show();
            } else {
                applyNativeWorldInput(sample, touch, pointer, now, seconds);
            }
            lastFrame = now;
            if (!stylusStroke) camera.followPlayer(x * Vars.tilesize, y * Vars.tilesize);
            drawn = camera.snapshot();
            viewport.drawLinked(drawn, null, renderWorld, !session.open() && !tools.open() && !overview.open(),
                renderControls, editor.showFloor, editor.showTerrain);
            while (System.nanoTime() - now < FRAME_NS) Thread.yield();
        }
        return false;
    }

    private void preparePlaytest() {
        try {
            playtest = UpstreamEditorPlaytest.snapshot(editor, mapDirectory.parent());
            if (!session.choosePlaytestMode(playtest.modes())) {
                clearPlaytest();
                return;
            }
            System.out.println("UPSTREAM_EDITOR_PLAYTEST_READY");
        } catch (IOException | RuntimeException failed) {
            clearPlaytest();
            session.playtestFinished("Could not prepare playtest");
            System.out.println("UPSTREAM_EDITOR_PLAYTEST_PREPARE_FAILED " + failed.getMessage());
        }
    }

    private void clearPlaytest() {
        if (playtest == null) return;
        playtest.close();
        playtest = null;
    }

    private boolean runPlaytest() throws IOException {
        var snapshot = playtest;
        playtest = null;
        String previousSelection = palette.get(selected).name;
        boolean returnToEditor = true;
        String notice = "Returned from playtest";
        try (snapshot) {
            try {
                returnToEditor = snapshot.play(playtestRunner, session.playtestMode());
            } catch (IOException | RuntimeException failed) {
                notice = "Could not start playtest";
                System.out.println("UPSTREAM_EDITOR_PLAYTEST_FAILED " + failed.getMessage());
            } finally {
                if (returnToEditor) snapshot.restore(editor);
            }
        }
        if (returnToEditor) {
            refreshPalette(previousSelection);
            session.playtestFinished(notice);
            Arm11HidInput.poll();
            System.out.println("UPSTREAM_EDITOR_PLAYTEST_RESTORED width=" + editor.width() + " height=" + editor.height());
        }
        return returnToEditor;
    }

    private void resizeNative(UpstreamNativeEditorSession.Resize resize) {
        int dx = (resize.width() - editor.width()) / 2 + resize.shiftX();
        int dy = (resize.height() - editor.height()) / 2 + resize.shiftY();
        editor.resize(resize.width(), resize.height(), resize.shiftX(), resize.shiftY());
        x = Mathf.clamp(x + dx, 0, resize.width() - 1);
        y = Mathf.clamp(y + dy, 0, resize.height() - 1);
        if (!camera.following()) {
            float tilesize = Vars.tilesize;
            float maxX = (resize.width() - 1) * tilesize, maxY = (resize.height() - 1) * tilesize;
            camera.viewLocation(Mathf.clamp(drawn.left() + drawn.width() / 2f + dx * tilesize, 0f, maxX),
                Mathf.clamp(drawn.bottom() + drawn.height() / 2f + dy * tilesize, 0f, maxY));
        }
        session.resized();
        System.out.println("UPSTREAM_NATIVE_EDITOR_RESIZED width=" + resize.width() + " height=" + resize.height()
            + " shift=" + resize.shiftX() + "," + resize.shiftY() + " cursor=" + x + "," + y + " zoom=" + camera.zoom());
    }

    private void applyNativeWorldInput(SelectGesture.Sample sample, int touch, int pointer, long now, float seconds) {
        if (stylusStroke) {
            var tile = canvasTile(pointer);
            if (tile != null) {
                x = tile.x();
                y = tile.y();
                editor.moveStroke(x, y);
            }
            if ((sample.held() & stylus) == 0) endNativeStroke(true);
            return;
        }
        if (sample.zoomStep() != 0) zoomCanvas(sample.zoomStep());
        if (cameraTouch(touch)) return;
        int axes = Arm11HidInput.axes();
        int sx = (byte)(axes >>> 16), sy = (byte)(axes >>> 24);
        if (sx * sx + sy * sy >= 24 * 24) {
            camera.pan(sx * 1.5f * seconds, sy * 1.5f * seconds, editor.width(), editor.height());
        }
        int held = sample.held(), pressed = sample.pressed();
        int dx = ((held & right) != 0 ? 1 : 0) - ((held & left) != 0 ? 1 : 0);
        int dy = ((held & up) != 0 ? 1 : 0) - ((held & down) != 0 ? 1 : 0);
        moveSteps(dx, dy, now);
        int previous = selected;
        if ((pressed & SelectGesture.L) != 0) selected = Mathf.mod(selected - 1, palette.size);
        if ((pressed & SelectGesture.R) != 0) selected = Mathf.mod(selected + 1, palette.size);
        if (previous != selected) {
            endNativeStroke(false);
            updateLabel(palette.get(selected).localizedName);
        }
        if (buttonLine) editor.moveStroke(x, y);
        if ((pressed & (xButton | yButton)) != 0) {
            endNativeStroke(false);
            if ((pressed & xButton) != 0) undoNative();
            else redoNative();
            return;
        }
        if ((pressed & b) != 0) {
            if (buttonLine) endNativeStroke(false);
            else stroke(true);
            return;
        }
        if ((pressed & a) != 0 || touch >= 0 && touch >>> 16 >= 216) {
            if (buttonLine) {
                endNativeStroke(true);
            } else {
                beginNativeStroke();
                buttonLine = tools.selected() == EditorTool.line;
                if (!buttonLine) endNativeStroke(true);
            }
            return;
        }
        var tile = canvasTile(touch);
        if (tile != null) {
            endNativeStroke(false);
            x = tile.x();
            y = tile.y();
            beginNativeStroke();
            stylusStroke = true;
        }
    }

    private boolean cameraTouch(int touch) {
        if (touch < 0) return false;
        int tx = touch & 0xffff, ty = touch >>> 16;
        if (ty < LinkedWorldCamera.BOTTOM_TOP && tx >= 248) {
            camera.restoreZoom(1f);
            reportEditorZoom();
            return true;
        }
        if (ty >= 192 && ty < 216) {
            if (tx < 80) {
                camera.follow();
                return true;
            }
            if (tx >= 232) {
                if (tx < 256) zoomCanvas(-1);
                else if (tx >= 296) zoomCanvas(1);
                return true;
            }
        }
        return false;
    }

    private void zoomCanvas(int direction) {
        camera.stepZoom(direction);
        reportEditorZoom();
    }

    private void reportEditorZoom() {
        System.out.println("UPSTREAM_NATIVE_EDITOR_CAMERA zoom=" + camera.zoom());
    }

    private LinkedWorldCamera.TileTarget canvasTile(int touch) {
        if (drawn == null || touch < 0) return null;
        int tx = touch & 0xffff, ty = touch >>> 16;
        if (ty < LinkedWorldCamera.BOTTOM_TOP || (ty >= 192 && (tx < 80 || tx >= 232))) return null;
        return drawn.touchTile(tx, ty, editor.width(), editor.height());
    }

    private void beginNativeStroke() {
        editor.beginStroke(tools.selected(), x, y, palette.get(selected));
        if (tools.selected() == EditorTool.pick) {
            int index = palette.indexOf(editor.pickedBlock(), true);
            if (index >= 0) selected = index;
        }
    }

    private void endNativeStroke(boolean commitLine) {
        boolean changed = editor.finishStroke(commitLine);
        stylusStroke = buttonLine = false;
        if (changed) {
            session.changed();
            report(tools.selected().name());
        }
    }

    private void undoNative() {
        if (!editor.canUndo()) return;
        editor.undo();
        session.changed();
        report("undo");
    }

    private void redoNative() {
        if (!editor.canRedo()) return;
        editor.redo();
        session.changed();
        report("redo");
    }

    private void drawNativeControls() {
        if (session.open()) session.draw(target);
        else if (tools.open()) tools.draw(target);
        else if (overview.open()) {
            overview.draw(target);
            var bindings = session.bindings();
            var context = UpstreamNativeBindings.Context.MAP;
            String view = bindings.actionLabel(context, 0, "View");
            String back = bindings.actionLabel(context, 1, "Back");
            if (!view.equals("View")) target.linkedBindingHint(view + "   " + back, 26);
        }
        else {
            if (tools.grid()) UpstreamNativeEditorGrid.draw(drawn, editor.width(), editor.height());
            linePreview.clear();
            editor.previewLine((tx, ty) -> {
                int worldX = tx * Vars.tilesize, worldY = ty * Vars.tilesize;
                if (worldX + Vars.tilesize / 2f < drawn.left()
                    || worldX - Vars.tilesize / 2f >= drawn.left() + drawn.width()
                    || worldY + Vars.tilesize / 2f < drawn.bottom()
                    || worldY - Vars.tilesize / 2f >= drawn.bottom() + drawn.height()) return;
                linePreview.add(worldX);
                linePreview.add(worldY);
                linePreview.add(Vars.tilesize);
                linePreview.add(1);
            });
            if (linePreview.size > 0) target.linkedDraft(linePreview.items, linePreview.size / 4);
            String detail = tools.caption() + " / " + palette.get(selected).localizedName + " / " + tools.brushLabel();
            var bindings = session.bindings();
            var context = UpstreamNativeBindings.Context.EDITOR;
            if (buttonLine) detail = "Line: set end / " + bindings.buttonName(context, 1) + " cancels";
            target.linkedWorldControls(camera.zoom(), camera.following(), x * Vars.tilesize, y * Vars.tilesize,
                Vars.tilesize, true);
            target.linkedEditorFooter(session.caption(detail));
            String hint = bindings.hint(context, false, false, false);
            if (!hint.isEmpty()) target.linkedBindingHint(hint, 26);
        }
    }

    private void move(int input, long now) {
        moveSteps(axis((byte)input), axis((byte)(input >> 8)), now);
    }

    private void moveSteps(int dx, int dy, long now) {
        if (dx != lastX || dy != lastY || now >= nextMove) {
            x = Mathf.clamp(x + dx, 0, editor.width() - 1);
            y = Mathf.clamp(y + dy, 0, editor.height() - 1);
            nextMove = now + CURSOR_REPEAT_NS;
        }
        lastX = dx;
        lastY = dy;
    }

    private static int axis(int value) {
        return value > 60 ? 1 : value < -60 ? -1 : 0;
    }

    private void stroke(boolean erase) {
        boolean changed = editor.stroke(x, y, palette.get(selected), erase);
        if (changed && session != null) session.changed();
        report(erase ? "erase" : "pencil");
    }

    private void report(String action) {
        var tile = editor.tile(x, y);
        System.out.println("UPSTREAM_EDITOR_STROKE action=" + action + " x=" + x + " y=" + y
            + " floor=" + tile.floor().name + " block=" + tile.block().name);
    }

    private boolean save() {
        Fi file = export;
        if (file == null) {
            do {
                file = mapDirectory.child("Edited-" + exportNumber++ + "." + Vars.mapExtension);
            } while (file.exists());
        }
        try {
            var parent = file.parent();
            if (parent != null && !parent.exists()) parent.mkdirs();
            String name = editor.tags.get("name", file.nameWithoutExtension());
            editor.export(file, name);
            updateLabel(Core.bundle.get("editor.saved"));
            System.out.println("UPSTREAM_EDITOR_EXPORTED file=" + file.name());
            return true;
        } catch (IOException failure) {
            updateLabel(Core.bundle.get("editor.errorsave"));
            System.out.println("UPSTREAM_EDITOR_EXPORT_ERROR " + failure.getMessage());
            return false;
        }
    }

    private void updateLabel(String detail) {
        String caption = Core.bundle.get("editor") + " / " + detail;
        label = (caption + "\0").getBytes(StandardCharsets.UTF_8);
        glyphs = UpstreamSinglePlayerApp.encodePlainMenuLabel(caption);
    }

    private void drawMap() {
        if (!editor.showBuildings) return;
        // The stock EditorRenderer draws the full icon and a tinted block border.
        var teamBorder = Core.atlas.find("block-border");
        float borderWidth = teamBorder.width * teamBorder.scl(), borderHeight = teamBorder.height * teamBorder.scl();
        for (int row = Math.max(0, viewport.bottom - Vars.maxBlockSize);
                row < Math.min(editor.height(), viewport.bottom + viewport.height() + Vars.maxBlockSize);
                row++) {
            for (int column = Math.max(0, viewport.left - Vars.maxBlockSize);
                    column < Math.min(editor.width(), viewport.left + viewport.width() + Vars.maxBlockSize);
                    column++) {
                var tile = editor.tile(column, row);
                var block = tile.block();
                if (tile.build == null || !tile.isCenter() || !viewport.contains(tile.build)) continue;
                float rotation = block.rotate && block.rotateDrawEditor ? tile.build.rotdeg() : 0f;
                var icon = block.fullIcon;
                Draw.rect(icon, tile.drawx(), tile.drawy(), rotation);
                Draw.color(tile.build.team.color);
                Draw.rect(teamBorder, tile.drawx() + (borderWidth - icon.width * icon.scl()) / 2f,
                    tile.drawy() + (borderHeight - icon.height * icon.scl()) / 2f, borderWidth, borderHeight);
                Draw.color();
            }
        }
    }

    private void drawLegacyMap() {
        drawMap();
        Draw.color(Pal.accent);
        Lines.stroke(0.5f);
        float half = Vars.tilesize / 2f;
        Lines.rect(x * Vars.tilesize - half, y * Vars.tilesize - half, Vars.tilesize, Vars.tilesize);
        Draw.reset();
        target.drawObjective(label, glyphs, null, 6f);
    }
}
