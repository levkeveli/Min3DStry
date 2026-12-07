package mindustry.editor;

import arc.files.Fi;
import arc.math.geom.Bresenham2;
import arc.struct.Seq;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.core.GameState.State;
import mindustry.game.Team;
import mindustry.gen.TileOp;
import mindustry.io.JsonIO;
import mindustry.io.MapIO;
import mindustry.type.MapLocales;
import mindustry.world.Block;
import mindustry.world.Tile;
import mindustry.world.blocks.environment.StaticWall;
import mindustry.world.blocks.logic.LogicBlock.LogicBuild;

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

    /** Rebind compact tile IDs after stock map content is reloaded. */
    public void rebindDraftBlocks(Seq<Block> previous) {
        Block[] replacements = new Block[previous.size];
        boolean changed = false;
        for (int id = 0; id < previous.size; id++) {
            Block original = previous.get(id);
            Block current = Vars.content.block(original.name);
            replacements[id] = current != null && current.getClass() == original.getClass() ? current : Blocks.air;
            changed |= replacements[id] != original;
        }
        if (!changed) return;
        var removed = new Seq<Tile>();
        for (Tile tile : tiles()) {
            int floor = tile.floorID(), overlay = tile.overlayID(), wall = tile.blockID();
            if (floor >= 0 && replacements[floor] != previous.get(floor)) {
                ((EditorTile)tile).rebindFloor(replacements[floor].asFloor());
            }
            if (overlay >= 0 && replacements[overlay] != previous.get(overlay)) tile.setOverlayQuiet(replacements[overlay]);
            if (wall < 0) continue;
            Block replacement = replacements[wall];
            if (replacement == previous.get(wall)) continue;
            tile.updateBlockReference(replacement);
            if (tile.build != null && tile.isCenter()) {
                if (replacement == Blocks.air) removed.add(tile);
                else tile.build.block = replacement;
            }
        }
        load(() -> removed.each(Tile::remove));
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

    /** Match the stock map editor list, which scans tiles even when Groups.build is empty. */
    public List<LogicBuild> worldProcessors(String search) {
        String query = search.toLowerCase(Locale.ROOT);
        var result = new ArrayList<LogicBuild>();
        tiles().eachTile(tile -> {
            if (tile.isCenter() && tile.block() == Blocks.worldProcessor && tile.build instanceof LogicBuild build
                && (query.isEmpty() || build.tag != null && build.tag.toLowerCase(Locale.ROOT).contains(query))) {
                result.add(build);
            }
        });
        return result;
    }

    public LogicBuild addWorldProcessor() {
        for (int y = 0; y < height(); y++) {
            for (int x = 0; x < width(); x++) {
                var tile = tile(x, y);
                if (tile.synthetic()) continue;
                tile.setBlock(Blocks.worldProcessor, Team.sharded, 0);
                flushOp();
                return (LogicBuild)tile.build;
            }
        }
        return null;
    }

    public boolean hasWorldProcessor(LogicBuild processor) {
        return processor != null && processor.block == Blocks.worldProcessor
            && tiles().in(processor.tileX(), processor.tileY())
            && tile(processor.tileX(), processor.tileY()).build == processor;
    }

    public boolean removeWorldProcessor(LogicBuild processor) {
        if (!hasWorldProcessor(processor)) return false;
        var tile = processor.tile;
        boolean surrounded = true;
        for (int direction = 0; direction < 4; direction++) {
            var other = tile.nearby(direction);
            if (other != null && !(other.block().privileged || other.block().isStatic())) {
                surrounded = false;
                break;
            }
        }
        var wall = tile.floor().wall;
        tile.setBlock(surrounded ? (wall instanceof StaticWall ? wall : Blocks.stoneWall) : Blocks.air);
        flushOp();
        return true;
    }
    public void export(Fi file, String name) throws IOException {
        if (file.exists()) throw new IOException("Map already exists: " + file.name());
        writeDraft(file, name);
    }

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
        var map = createMap(file);
        // The stock writer reads metadata from state.map, which is unset for a new standalone editor.
        var previousMap = Vars.state.map;
        Vars.state.map = map;
        Vars.state.mapLocales = mapLocales;
        try {
            MapIO.writeMap(file, map);
        } finally {
            Vars.state.map = previousMap;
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
