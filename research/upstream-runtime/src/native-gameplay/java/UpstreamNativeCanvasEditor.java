import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import arc.files.Fi;
import arc.graphics.Color;
import arc.graphics.Pixmap;
import arc.math.geom.Bresenham2;
import arc.struct.IntSeq;
import mindustry.gen.Building;
import mindustry.world.blocks.logic.CanvasBlock;
import mindustry.world.blocks.logic.CanvasBlock.CanvasBuild;
import port.input.GameplayTabs;

/** Adapts the stock CanvasEditDialog to the lower display and the native input model. */
final class UpstreamNativeCanvasEditor {
    private enum Tool { PENCIL, FILL, PICK }

    private static final int a = 1, b = 2, start = 8, right = 1 << 4, left = 1 << 5;
    private static final int up = 1 << 6, down = 1 << 7, r = 1 << 8, l = 1 << 9, xKey = 1 << 10, yKey = 1 << 11;
    private static final int canvasX = 8, canvasY = 54, canvasExtent = 144;
    private static final int paletteX = 168, paletteCell = 36, paletteRow = 18;
    private static final Tool[] tools = Tool.values();

    private final UpstreamNativeFilePicker files;
    private CanvasBuild target;
    private CanvasBlock block;
    private byte[] original;
    private Pixmap pixels;
    private int[] preview;
    private Tool tool;
    private int x, y, color;
    private boolean dirty, grid, stroke, confirming, discardFocused;
    private String notice;

    UpstreamNativeCanvasEditor(Fi root, UpstreamNativeTextEntry.Editor editor) {
        files = new UpstreamNativeFilePicker(root, editor);
    }

    boolean open() {
        return target != null;
    }

    void show(CanvasBuild canvas) {
        if (UpstreamNativeBuildingConfig.unavailable(canvas) != null) return;
        close();
        target = canvas;
        block = (CanvasBlock)canvas.block;
        original = canvas.config().clone();
        int size = block.canvasSize;
        pixels = block.makePixmap(original, new Pixmap(size, size));
        preview = new int[size * size];
        for (int row = 0; row < size; row++) {
            for (int col = 0; col < size; col++) preview[row * size + col] = pixels.getRaw(col, row);
        }
        tool = Tool.PENCIL;
        x = y = color = 0;
        dirty = confirming = discardFocused = false;
        grid = true;
        notice = "";
        System.out.println("UPSTREAM_NATIVE_CANVAS_OPEN x=" + target.tileX() + " y=" + target.tileY() + " size=" + size);
    }

    void close() {
        files.close();
        if (pixels != null) pixels.dispose();
        target = null;
        block = null;
        pixels = null;
        original = null;
        preview = null;
        stroke = false;
    }

    void endPointer() {
        stroke = false;
    }

    void input(int pressed, int touch, int pointer, Building visible) {
        int sx = touch & 0xffff, sy = touch >>> 16;
        if (files.open()) {
            files.input(pressed, touch);
            return;
        }
        if (confirming) {
            if ((pressed & left) != 0) discardFocused = false;
            if ((pressed & right) != 0) discardFocused = true;
            boolean hit = touch >= 0 && sy >= 110 && sy < 150;
            if (hit) discardFocused = sx >= 160;
            if ((pressed & b) != 0) confirming = false;
            else if (hit || (pressed & a) != 0) {
                confirming = false;
                if (discardFocused) close();
            }
            return;
        }
        if (stroke && pointer >= 0) {
            int px = pointer & 0xffff, py = pointer >>> 16;
            if (inside(px, py)) {
                int toX = cell(px - canvasX), toY = cell(py - canvasY);
                if (toX != x || toY != y) Bresenham2.line(x, y, toX, toY, this::paint);
                x = toX;
                y = toY;
            }
            return;
        }
        stroke = false;
        boolean footer = touch >= 0 && sy >= 216;
        if ((pressed & b) != 0 || footer && sx >= 160 && sx < 240) {
            if (dirty && !Arrays.equals(original, target.packPixmap(pixels))) {
                confirming = true;
                discardFocused = false;
            } else close();
            return;
        }
        if ((pressed & start) != 0 || footer && sx >= 240) {
            apply(visible);
            return;
        }
        if ((pressed & GameplayTabs.ZL) != 0 || footer && sx < 80) {
            files.showImport(new Fi("/3ds/min3dstry"), (file, replace) -> importImage(file), "png", "jpeg", "jpg");
            return;
        }
        if ((pressed & GameplayTabs.ZR) != 0 || footer && sx < 160) {
            files.show(new Fi("/3ds/min3dstry"), "png", "canvas.png", this::exportPng);
            return;
        }

        color = Math.floorMod(color + bit(pressed, r) - bit(pressed, l), block.palette.length);
        if ((pressed & xKey) != 0) grid = !grid;
        if ((pressed & yKey) != 0) tool = tools[(tool.ordinal() + 1) % tools.length];
        x = Math.max(0, Math.min(block.canvasSize - 1, x + bit(pressed, right) - bit(pressed, left)));
        y = Math.max(0, Math.min(block.canvasSize - 1, y + bit(pressed, down) - bit(pressed, up)));
        if (touch >= 0 && inside(sx, sy)) {
            x = cell(sx - canvasX);
            y = cell(sy - canvasY);
            act();
            stroke = tool == Tool.PENCIL && pointer >= 0;
        } else if (touch >= 0 && sx >= paletteX && sx < 312 && sy >= canvasY && sy < 126) {
            int chosen = (sy - canvasY) / paletteRow * 4 + (sx - paletteX) / paletteCell;
            if (chosen < block.palette.length) color = chosen;
        } else if (touch >= 0 && sx >= paletteX && sx < 312 && sy >= 134 && sy < 158) {
            grid = !grid;
        } else if (touch >= 0 && sx >= paletteX && sx < 312 && sy >= 164 && sy < 188) {
            tool = tools[(sx - paletteX) / 48];
        } else if ((pressed & a) != 0) {
            act();
        }
    }

    private static int bit(int value, int mask) {
        return (value & mask) == 0 ? 0 : 1;
    }

    private static boolean inside(int x, int y) {
        return x >= canvasX && x < canvasX + canvasExtent && y >= canvasY && y < canvasY + canvasExtent;
    }

    private int cell(int offset) {
        return offset * block.canvasSize / canvasExtent;
    }

    private void act() {
        switch (tool) {
            case PENCIL -> paint(x, y);
            case FILL -> fill();
            case PICK -> color = block.colorToIndex.get(pixels.getRaw(x, y), 0);
        }
    }

    private void paint(int x, int y) {
        int index = y * block.canvasSize + x;
        int rgba = block.palette[color];
        if (preview[index] == rgba) return;
        pixels.setRaw(x, y, rgba);
        preview[index] = rgba;
        dirty = true;
        notice = "";
    }

    private void fill() {
        int from = pixels.getRaw(x, y);
        if (from == block.palette[color]) return;
        var remaining = new IntSeq();
        fillNeighbor(x, y, from, remaining);
        int size = block.canvasSize;
        while (!remaining.isEmpty()) {
            int offset = remaining.pop(), col = offset % size, row = offset / size;
            fillNeighbor(col - 1, row, from, remaining);
            fillNeighbor(col + 1, row, from, remaining);
            fillNeighbor(col, row - 1, from, remaining);
            fillNeighbor(col, row + 1, from, remaining);
        }
    }

    private void fillNeighbor(int x, int y, int from, IntSeq remaining) {
        if (!pixels.in(x, y) || pixels.getRaw(x, y) != from) return;
        paint(x, y);
        remaining.add(y * block.canvasSize + x);
    }

    private void apply(Building visible) {
        if (target != visible || UpstreamNativeBuildingConfig.unavailable(visible) != null) {
            notice = "Canvas is no longer available";
            return;
        }
        if (!Arrays.equals(original, target.config())) {
            notice = "Canvas changed. Back and reopen.";
            return;
        }
        if (dirty) {
            byte[] packed = target.packPixmap(pixels);
            if (!Arrays.equals(original, packed)) {
                target.configure(packed);
                System.out.println("UPSTREAM_NATIVE_CANVAS_APPLY x=" + target.tileX() + " y=" + target.tileY()
                    + " bytes=" + packed.length);
            }
        }
        close();
    }

    private void importImage(Fi file) throws IOException {
        // The stock CanvasEditDialog centers the image, scales down larger images and maps to its palette.
        var source = UpstreamCanvasImages.read(file);
        int size = block.canvasSize;
        Pixmap transformed = source;
        try {
            if (source.width != size || source.height != size) {
                transformed = new Pixmap(size, size);
                if (source.width > size || source.height > size) {
                    float ratio = Math.max(source.width, source.height) / (float)size;
                    int width = (int)(source.width / ratio), height = (int)(source.height / ratio);
                    transformed.draw(source, 0, 0, source.width, source.height, (size - width) / 2,
                        (size - height) / 2, width, height);
                } else {
                    transformed.draw(source, (size - source.width) / 2, (size - source.height) / 2);
                }
            }
            var sample = new Color();
            var candidate = new Color();
            for (int row = 0; row < size; row++) {
                for (int col = 0; col < size; col++) {
                    int rgba = transformed.getRaw(col, row);
                    if (Color.ai(rgba) < 255) rgba = Pixmap.blend(block.palette[0], rgba);
                    sample.set(rgba);
                    float distance = Float.POSITIVE_INFINITY;
                    int closest = block.palette[0];
                    for (int entry : block.palette) {
                        float difference = sample.dst(candidate.set(entry));
                        if (difference < distance) {
                            closest = entry;
                            distance = difference;
                        }
                    }
                    pixels.setRaw(col, row, closest);
                    preview[row * size + col] = closest;
                }
            }
            dirty = true;
            notice = "Image imported";
        } finally {
            if (transformed != source) transformed.dispose();
            source.dispose();
        }
    }

    private void exportPng(Fi destination, boolean replacing) throws IOException {
        File pending = File.createTempFile("canvas-", ".tmp", destination.parent().file());
        try {
            new Fi(pending).writePng(pixels);
            UpstreamSchematicPlacement.publishStagedFile(pending, destination, replacing);
            notice = "PNG exported";
        } finally {
            pending.delete();
        }
    }

    void draw(UpstreamTerrainRenderProbe renderer) {
        if (files.open()) {
            files.draw(renderer);
            return;
        }
        if (confirming) {
            renderer.linkedSession(List.of(), block.localizedName, "", -1, false, false,
                "Discard Canvas edits?", discardFocused);
            return;
        }
        renderer.linkedCanvasEditor(preview, block.canvasSize, block.palette, x, y, color, tool.ordinal(),
            grid, dirty, notice.isEmpty() ? block.localizedName : notice);
    }
}
