package mindustry.editor;

import arc.files.Fi;
import arc.math.geom.Bresenham2;
import java.io.IOException;
import mindustry.Vars;
import mindustry.core.GameState.State;
import mindustry.gen.TileOp;
import mindustry.io.JsonIO;
import mindustry.io.MapIO;
import mindustry.type.MapLocales;
import mindustry.world.Block;

/** Platform boundary for the pinned editor. The 3DS viewport draws the world directly. */
public final class Arm11MapEditor extends MapEditor {
    private EditorTool tool;
    private int startX, startY, endX, endY;
    private boolean traceHistory;
    private int historyX, historyY;
    public Arm11MapEditor() {
        renderer = new DirectViewport();
        Vars.editor = this;
        Vars.state.set(State.menu);
    }

    public void traceHistoryAt(int x, int y) {
        traceHistory = true;
        historyX = x;
        historyY = y;
        System.out.println("UPSTREAM_EDITOR_HISTORY initial x=" + x + " y=" + y
            + " floor=" + tile(x, y).floor().name + " id=" + tile(x, y).floorID());
    }

    @Override
    public void addTileOp(long op) {
        super.addTileOp(op);
        traceHistory("record", op);
    }

    void traceHistory(String phase, long op) {
        if (!traceHistory || TileOp.x(op) != historyX || TileOp.y(op) != historyY) return;
        var tile = tile(historyX, historyY);
        System.out.println("UPSTREAM_EDITOR_HISTORY " + phase + " type=" + TileOp.type(op)
            + " value=" + TileOp.value(op) + " floor=" + tile.floor().name + " id=" + tile.floorID());
    }

    void traceHistoryEntries(String phase, int size) {
        if (traceHistory) System.out.println("UPSTREAM_EDITOR_HISTORY " + phase + " entries=" + size);
    }

    void traceHistoryEntry(int index, long op) {
        if (traceHistory) System.out.println("UPSTREAM_EDITOR_HISTORY apply index=" + index
            + " x=" + TileOp.x(op) + " y=" + TileOp.y(op) + " type=" + TileOp.type(op)
            + " value=" + TileOp.value(op));
    }

    public boolean stroke(int x, int y, Block block, boolean erase) {
        var brush = erase ? EditorTool.eraser : EditorTool.pencil;
        int mode = brush.mode;
        brush.mode = -1;
        try {
            beginStroke(brush, x, y, block);
            return finishStroke(true);
        } finally {
            brush.mode = mode;
        }
    }

    public void beginStroke(EditorTool brush, int x, int y, Block block) {
        if (tool != null || tile(x, y) == null) return;
        tool = brush;
        drawBlock = block;
        startX = endX = x;
        startY = endY = y;
        tool.touched(x, y);
    }

    public void moveStroke(int x, int y) {
        if (tool == null || tile(x, y) == null || x == endX && y == endY) return;
        if (tool.draggable) {
            Bresenham2.line(endX, endY, x, y, (tx, ty) -> tool.touched(tx, ty));
        }
        endX = x;
        endY = y;
    }

    public boolean finishStroke(boolean commitLine) {
        if (tool == null) return false;
        if (tool == EditorTool.line && commitLine) tool.touchedLine(startX, startY, endX, endY);
        tool = null;
        int entries = ops();
        traceHistoryEntries("flush", entries);
        flushOp();
        return entries > 0;
    }

    public Block pickedBlock() {
        return drawBlock;
    }

    /** Reports the same tile path as the stock Line tool, without painting. */
    public void previewLine(arc.func.Intc2 tile) {
        if (tool != EditorTool.line) return;
        int x = endX, y = endY;
        if (tool.mode == 1) {
            if (Math.abs(x - startX) > Math.abs(y - startY)) y = startY;
            else x = startX;
        }
        Bresenham2.line(startX, startY, x, y, tile);
    }

    public void export(Fi file, String name) throws IOException {
        if (file.exists()) throw new IOException("Map already exists: " + file.name());
        writeDraft(file, name);
    }

    /** Writes the current editor draft to a private playtest snapshot. */
    public void writeDraft(Fi file) throws IOException {
        writeDraft(file, null);
    }

    private void writeDraft(Fi file, String exportName) throws IOException {
        MapLocales previousLocales = Vars.state.mapLocales;
        // SaveVersion writes the live locale object even when the map has a locales tag.
        MapLocales mapLocales;
        try {
            mapLocales = JsonIO.read(MapLocales.class, tags.get("locales", "{}"));
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid map locales", invalid);
        }
        if (exportName != null) tags.put("name", exportName);
        Vars.state.mapLocales = mapLocales;
        try {
            MapIO.writeMap(file, createMap(file));
        } finally {
            Vars.state.mapLocales = previousLocales;
        }
    }

    private static final class DirectViewport extends EditorRenderer {
        @Override public void resize(int width, int height) {}
        @Override void updateStatic(int x, int y) {}
        @Override void updateBlock(int x, int y) {}
        @Override void updateBlock(mindustry.world.Tile tile) {}
    }
}
