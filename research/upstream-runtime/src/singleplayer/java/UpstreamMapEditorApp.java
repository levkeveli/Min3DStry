import arc.Core;
import arc.files.Fi;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Lines;
import arc.math.Mathf;
import arc.struct.Seq;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.editor.Arm11MapEditor;
import mindustry.graphics.Pal;
import mindustry.io.MapIO;
import mindustry.world.Block;
import mindustry.world.blocks.environment.OverlayFloor;
import mindustry.world.blocks.storage.CoreBlock;
import mindustry.world.meta.BuildVisibility;
import port.input.Arm11HidInput;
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
    private final LinkedWorldCamera camera = new LinkedWorldCamera(Vars.tilesize);
    private final SelectGesture select = new SelectGesture();
    private LinkedWorldCamera.View drawn;
    private final Runnable renderWorld = this::drawMap;
    private final Runnable renderLegacyWorld = this::drawLegacyMap;
    private final Runnable renderControls = this::drawNativeControls;
    private final Seq<Block> palette = new Seq<>();
    private UpstreamTerrainDrawProbe.Viewport viewport;
    private int x, y, selected;
    private byte[] label;
    private int[] glyphs;
    private int lastX, lastY;
    private long nextMove;
    private int exportNumber = 1;

    UpstreamMapEditorApp(UpstreamTerrainRenderProbe target, Fi source, Fi export, Fi mapDirectory, boolean nativeUi) {
        this.target = target;
        this.source = source;
        this.export = export;
        this.mapDirectory = mapDirectory;
        session = nativeUi ? new UpstreamNativeEditorSession(editor) : null;
    }

    void open() throws IOException {
        if (source.exists()) editor.beginEdit(MapIO.createMap(source, true));
        else editor.beginEdit(200, 200);
        x = editor.width() / 2;
        y = editor.height() / 2;
        System.out.println("UPSTREAM_EDITOR_OPEN source=" + (source.exists() ? source.name() : "new")
            + " width=" + editor.width() + " height=" + editor.height());
    }

    void run(UpstreamTerrainDrawProbe.Viewport viewport) {
        this.viewport = viewport;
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
        selected = Math.max(0, palette.indexOf(Blocks.stone, true));
        updateLabel(palette.get(selected).localizedName);
        if (session != null) {
            runNative();
            return;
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
    }

    private void runNative() {
        camera.followPlayer(x * Vars.tilesize, y * Vars.tilesize);
        Arm11HidInput.poll();
        int held;
        int focusEpoch = Arm11HidInput.focusEpoch();
        long lastFrame = System.nanoTime();
        boolean previousPanel = false;
        while ((held = Arm11HidInput.poll()) >= 0) {
            long now = System.nanoTime();
            int pressed = Arm11HidInput.pressed();
            int touch = (pressed & stylus) != 0 ? Arm11HidInput.touch() : -1;
            boolean panel = session.open();
            int currentFocusEpoch = Arm11HidInput.focusEpoch();
            boolean focusChanged = currentFocusEpoch != focusEpoch;
            focusEpoch = currentFocusEpoch;
            var sample = select.update(held, pressed, Arm11HidInput.released(), !panel, focusChanged || previousPanel != panel, false);
            previousPanel = panel;
            if (panel) {
                var action = session.input(pressed, touch);
                switch (action) {
                    case EXIT -> { return; }
                    case EXPORT -> { if (save()) session.exported(); else session.exportFailed(); }
                    case UNDO -> undoNative();
                    case REDO -> redoNative();
                    case NONE -> { }
                }
            } else if ((pressed & start) != 0 || touch >= 0 && touch >>> 16 >= 216 && (touch & 0xffff) >= 216) {
                session.show();
            } else {
                float seconds = Math.min(0.05f, (now - lastFrame) / 1_000_000_000f);
                applyNativeWorldInput(sample, touch, now, seconds);
            }
            lastFrame = now;
            camera.followPlayer(x * Vars.tilesize, y * Vars.tilesize);
            drawn = camera.snapshot();
            viewport.drawLinked(drawn, null, renderWorld, !session.open(), renderControls);
            while (System.nanoTime() - now < FRAME_NS) Thread.yield();
        }
    }

    private void applyNativeWorldInput(SelectGesture.Sample sample, int touch, long now, float seconds) {
        if (sample.zoomStep() != 0) camera.stepZoom(sample.zoomStep());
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
        if (previous != selected) updateLabel(palette.get(selected).localizedName);
        if ((pressed & xButton) != 0) undoNative();
        if ((pressed & yButton) != 0) redoNative();
        if ((pressed & a) != 0) stroke(false);
        if ((pressed & b) != 0) stroke(true);
        if (touch < 0) return;
        int tx = touch & 0xffff, ty = touch >>> 16;
        if (ty >= 216 && tx < 216) {
            stroke(tx >= 108);
        } else if (drawn != null) {
            var tile = drawn.touchTile(tx, ty, editor.width(), editor.height());
            if (tile != null) {
                x = tile.x();
                y = tile.y();
                stroke(false);
            }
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
        else target.linkedEditorFooter(session.caption(palette.get(selected).localizedName), camera.zoom());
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
        // EditorRenderer renders center tiles with the original full block icon and team overlay.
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
                Draw.rect(block.fullIcon, tile.drawx(), tile.drawy(), rotation);
                if (block.teamRegions != null && block.teamRegions[tile.build.team.id] != null) {
                    Draw.rect(block.teamRegions[tile.build.team.id], tile.drawx(), tile.drawy());
                }
            }
        }
        Draw.color(Pal.accent);
        Lines.stroke(0.5f);
        float half = Vars.tilesize / 2f;
        Lines.rect(x * Vars.tilesize - half, y * Vars.tilesize - half, Vars.tilesize, Vars.tilesize);
        Draw.reset();
    }

    private void drawLegacyMap() {
        drawMap();
        target.drawObjective(label, glyphs, null, 6f);
    }
}
