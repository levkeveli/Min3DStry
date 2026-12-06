import arc.Core;
import arc.files.Fi;
import arc.graphics.Blending;
import arc.graphics.Color;
import arc.graphics.Texture;
import arc.graphics.g2d.Batch;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.SpriteBatch;
import arc.graphics.g2d.TextureAtlas;
import arc.graphics.g2d.TextureAtlas.AtlasRegion;
import arc.graphics.g2d.TextureAtlas.TextureAtlasData;
import arc.graphics.g2d.TextureRegion;
import arc.math.Mathf;
import arc.struct.Seq;
import arc.util.ArcRuntimeException;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.gen.Building;
import mindustry.graphics.CacheLayer;
import mindustry.world.Tile;
import mindustry.world.blocks.environment.Floor;
import mindustry.world.blocks.units.UnitCargoLoader;
import port.render.UpstreamUnitBuildTarget;
import port.render.UpstreamCanvasTexture;
import port.render.UpstreamLogicFramebuffer.RasterTexture;
import port.render.WeatherNoiseTexture;
import port.input.LinkedWorldCamera;

/** Captures the upstream terrain draw calls before they reach a GPU. */
public final class UpstreamTerrainDrawProbe {
    static final int VIEW_WIDTH = 16;
    static final int VIEW_HEIGHT = 12;
    static final float MIN_ZOOM = 0.5f, MAX_ZOOM = 2f, ZOOM_STEP = 0.25f;

    public static void main(String[] args) throws IOException {
        capture(args, null);
    }

    interface TerrainTarget {
        void begin(int left, int bottom, int width, int height);
        default void beginLinked(LinkedWorldCamera.View view) {
            throw new UnsupportedOperationException("Linked screens");
        }
        default void beginLinkedBottom() {
            throw new UnsupportedOperationException("Linked screens");
        }
        default void finishTerrain() {}
        void draw(int page, int left, int top, int width, int height,
                  float x, float y, float originX, float originY, float drawWidth, float drawHeight,
                  float rotation, int color, int mixColor, Blending blending);
        void drawSolidQuad(float[] vertices, int offset, Blending blending);
        default void drawTexturedQuad(int page, int pageWidth, int pageHeight, float[] vertices, int offset, Blending blending) {
            throw new IllegalStateException("Unsupported Arc textured geometry");
        }
        default void drawUnitBuild(int page, int left, int top, int width, int height,
                                   float x, float y, float drawWidth, float drawHeight, float rotation,
                                   float progress, Color tint, float alpha, float phase, int vertexColor) {
            throw new UnsupportedOperationException("This terrain target does not draw stock unit construction");
        }
        default void drawCanvas(UpstreamCanvasTexture texture, float x, float y, float originX, float originY,
                                float width, float height, float rotation, int color, int mixColor, Blending blending) {
            throw new IllegalStateException("Unsupported Arc Canvas texture");
        }
        default void drawCanvasQuad(UpstreamCanvasTexture texture, float[] vertices, int offset, Blending blending) {
            throw new IllegalStateException("Unsupported Arc Canvas quad");
        }
        default void drawLogicDisplay(RasterTexture texture, float[] vertices, int offset, Blending blending) {
            throw new IllegalStateException("Unsupported Arc Logic Display texture");
        }
        default void drawWeatherNoise(WeatherNoiseTexture texture, float x, float y, float width, float height,
                                      float u, float v, float u2, float v2, int tint, int mix, Blending blending) {
            throw new IllegalStateException("Unsupported Arc weather noise texture");
        }

        default void overlay() {
        }

        void end();
    }

    static void capture(String[] args, TerrainTarget target) throws IOException {
        CacheLayer.init();
        UpstreamWorldLoadProbe.load(mapArgs(args));
        loadAtlas(atlasFile(args), null);
        var viewport = traceViewport(target);
        viewport.draw(() -> {});
        var batch = viewport.batch;
        if (batch.commands < VIEW_WIDTH * VIEW_HEIGHT || batch.copper == 0 || batch.edges == 0) {
            throw new IllegalStateException("Incomplete upstream terrain trace");
        }
        System.out.println("UPSTREAM_TERRAIN viewport=" + viewport.left + "," + viewport.bottom + "+" +
            VIEW_WIDTH + "x" + VIEW_HEIGHT + " commands=" + batch.commands + " copper=" +
            batch.copper + " edges=" + batch.edges + " hash=" +
            Long.toUnsignedString(batch.hash, 16));
    }

    static String[] mapArgs(String[] args) {
        return args.length == 0 ? args : new String[]{args[0]};
    }

    static void ensureAtlas(Fi atlas, Runnable prepareLiveAtlas) {
        if (Core.atlas == null || !(Core.atlas.white().texture instanceof AtlasPageTexture)) {
            loadAtlas(atlas, prepareLiveAtlas);
        }
    }

    static void loadAtlas(Fi atlas, Runnable prepareLiveAtlas) {
        Core.atlas = readAtlas(atlas);
        if (prepareLiveAtlas != null) prepareLiveAtlas.run();
        Draw.scl = 1f / Core.atlas.find("scale_marker").width;
        boolean wasHeadless = Vars.headless;
        Vars.headless = false;
        try {
            if (prepareLiveAtlas != null) {
                // Conveyors and stack conveyors draw the original Item.fullIcon.
                for (var item : Vars.content.items()) item.loadIcon();
            }
            for (var block : Vars.content.blocks()) {
                if (block == Blocks.air) continue;
                if (block instanceof Floor || prepareLiveAtlas != null) {
                    block.load();
                }
                if (prepareLiveAtlas != null) {
                    block.loadIcon();
                    if (block instanceof UnitCargoLoader loader) loader.unitType.loadIcon();
                }
            }
        } finally {
            Vars.headless = wasHeadless;
        }
    }

    static Viewport liveViewport(TerrainTarget target) {
        var batch = new TerrainBatch(target, false);
        Core.batch = batch;
        return new Viewport(0, 0, batch, true);
    }

    private static Viewport traceViewport(TerrainTarget target) {
        var batch = new TerrainBatch(target, true);
        Core.batch = batch;

        Tile copper = null;
        for (Tile tile : Vars.world.tiles) {
            if (tile.overlay() == Blocks.oreCopper) {
                copper = tile;
                break;
            }
        }
        if (copper == null) throw new IllegalStateException("Glacier has no copper");
        int left = Math.max(0, Math.min(copper.x - VIEW_WIDTH / 2, Vars.world.width() - VIEW_WIDTH));
        int bottom = Math.max(0, Math.min(copper.y - VIEW_HEIGHT / 2, Vars.world.height() - VIEW_HEIGHT));
        return new Viewport(left, bottom, batch, false);
    }

    static float clampZoom(float zoom) {
        if (Float.isNaN(zoom)) return 1f;
        return Mathf.clamp(zoom, MIN_ZOOM, MAX_ZOOM);
    }

    static int zoomWidth(float zoom) {
        return Math.max(4, Math.round(VIEW_WIDTH / clampZoom(zoom)));
    }

    static int zoomHeight(float zoom) {
        return Math.max(3, Math.round(VIEW_HEIGHT / clampZoom(zoom)));
    }

    static final class Viewport {
        int left;
        int bottom;
        private int width = zoomWidth(1f);
        private int height = zoomHeight(1f);
        private float zoom = 1f;
        private float linkedPixelsPerWorldUnit;
        private final TerrainBatch batch;
        private final boolean drawStaticBlocks;

        Viewport(int left, int bottom, TerrainBatch batch, boolean drawStaticBlocks) {
            this.left = left;
            this.bottom = bottom;
            this.batch = batch;
            this.drawStaticBlocks = drawStaticBlocks;
        }

        int width() {
            return width;
        }

        int height() {
            return height;
        }

        float zoom() {
            return zoom;
        }

        float pixelsPerWorldUnit() {
            if (linkedPixelsPerWorldUnit != 0f) return linkedPixelsPerWorldUnit;
            return Math.min((float)LinkedWorldCamera.TOP_WIDTH / width,
                (float)LinkedWorldCamera.TOP_HEIGHT / height) / Vars.tilesize;
        }

        void moveTo(int x, int y) {
            left = Mathf.clamp(x, 0, Math.max(0, Vars.world.width() - width));
            bottom = Mathf.clamp(y, 0, Math.max(0, Vars.world.height() - height));
        }

        void zoomBy(float delta) {
            float next = clampZoom(zoom + delta);
            if (next == zoom) return;
            float centerX = left + width / 2f;
            float centerY = bottom + height / 2f;
            zoom = next;
            width = zoomWidth(zoom);
            height = zoomHeight(zoom);
            moveTo(Math.round(centerX - width / 2f), Math.round(centerY - height / 2f));
        }

        boolean contains(int tileX, int tileY) {
            return tileX >= left && tileX < left + width
                && tileY >= bottom && tileY < bottom + height;
        }

        boolean contains(Building building) {
            var tile = building.tile;
            int low = (building.block.size - 1) / 2;
            int high = building.block.size / 2;
            return tile.x + high >= left && tile.x - low < left + width
                && tile.y + high >= bottom && tile.y - low < bottom + height;
        }

        void draw(Runnable buildings) {
            draw(null, buildings);
        }

        void draw(Runnable debris, Runnable buildings) {
            if (batch.target != null) batch.target.begin(left, bottom, width, height);
            drawPass(debris, buildings, true, true);
            if (batch.target != null) {
                batch.target.overlay();
                batch.target.end();
            }
        }

        void drawLinked(LinkedWorldCamera.View view, Runnable debris, Runnable world, boolean bottomWorld,
                        Runnable controls) {
            drawLinked(view, debris, world, null, bottomWorld, controls);
        }

        void drawLinked(LinkedWorldCamera.View view, Runnable debris, Runnable world, Runnable topOverlay,
                        boolean bottomWorld, Runnable controls) {
            drawLinked(view, debris, world, topOverlay, bottomWorld, controls, true, true);
        }

        void drawLinked(LinkedWorldCamera.View view, Runnable debris, Runnable world, boolean bottomWorld,
                        Runnable controls, boolean floor, boolean terrain) {
            drawLinked(view, debris, world, null, bottomWorld, controls, floor, terrain);
        }

        private void drawLinked(LinkedWorldCamera.View view, Runnable debris, Runnable world, Runnable topOverlay,
                                boolean bottomWorld, Runnable controls, boolean floor, boolean terrain) {
            // The old integer viewport also serves culling. Round out to include edge tiles.
            int oldLeft = left, oldBottom = bottom, oldWidth = width, oldHeight = height;
            float oldPixelsPerWorldUnit = linkedPixelsPerWorldUnit;
            float tile = view.tileSize();
            left = Math.max(0, (int)Math.floor(view.left() / tile + 0.5f));
            bottom = Math.max(0, (int)Math.floor(view.bottom() / tile + 0.5f));
            width = (int)Math.ceil((view.left() + view.width()) / tile + 0.5f) - left;
            height = (int)Math.ceil((view.bottom() + view.height()) / tile + 0.5f) - bottom;
            try {
                batch.target.beginLinked(view);
                try {
                    linkedPixelsPerWorldUnit = LinkedWorldCamera.TOP_WIDTH / view.width();
                    drawPass(debris, world, floor, terrain);
                    if (topOverlay != null) topOverlay.run();
                    batch.target.beginLinkedBottom();
                    linkedPixelsPerWorldUnit = LinkedWorldCamera.BOTTOM_WIDTH / view.width();
                    if (bottomWorld) drawPass(debris, world, floor, terrain);
                    controls.run();
                } finally {
                    batch.target.end();
                }
            } finally {
                left = oldLeft;
                bottom = oldBottom;
                width = oldWidth;
                height = oldHeight;
                linkedPixelsPerWorldUnit = oldPixelsPerWorldUnit;
            }
        }

        private void drawPass(Runnable debris, Runnable buildings, boolean floor, boolean terrain) {
            Draw.reset();
            Draw.z(0f);
            int top = Math.min(bottom + height, Vars.world.height());
            int right = Math.min(left + width, Vars.world.width());
            int firstRow = Math.max(0, bottom);
            int firstCol = Math.max(0, left);
            if (floor) {
                for (int y = firstRow; y < top; y++) {
                    for (int x = firstCol; x < right; x++) {
                        Tile tile = Vars.world.tile(x, y);
                        tile.floor().drawBase(tile);
                    }
                }
            }
            if (debris != null) debris.run();
            if (drawStaticBlocks && terrain) {
                for (int y = firstRow; y < top; y++) {
                    for (int x = firstCol; x < right; x++) {
                        Tile tile = Vars.world.tile(x, y);
                        if (tile.build == null && tile.block() != Blocks.air) tile.block().drawBase(tile);
                    }
                }
            }
            if (batch.target != null) batch.target.finishTerrain();
            buildings.run();
        }
    }

    private static Fi atlasFile(String[] args) {
        if (args.length < 2) return new Fi("/3ds/min3dstry/sprites.aatls");
        return new Fi(args[1]);
    }

    static TextureAtlas readAtlas(Fi atlasFile) {
        var atlas = new TextureAtlas();
        try (var read = openReservedAtlas(atlas, atlasFile)) {
            for (byte magic : TextureAtlasData.formatHeader) {
                if (read.b() != magic) throw new IOException("Invalid binary atlas header");
            }
            if (read.b() != TextureAtlasData.formatVersion) {
                throw new IOException("Unsupported binary atlas version");
            }
            for (int index = 0; read.checkEOF() != -1; index++) {
                String image = atlasFile.parent().child(read.str()).name();
                var texture = new AtlasPageTexture(index, image, read.s(), read.s());
                // The native renderer owns each page's texture filtering and wrapping.
                read.i();
                int count = read.i();
                if (count < 0) throw new IOException("Invalid atlas region count");
                for (int regionIndex = 0; regionIndex < count; regionIndex++) {
                    String name = read.str();
                    var region = atlas.addRegion(name, texture, read.s(), read.s(), read.s(), read.s());
                    if (read.bool()) {
                        region.offsetX = read.s();
                        region.offsetY = read.s();
                        region.originalWidth = read.s();
                        region.originalHeight = read.s();
                    } else {
                        // Match Arc's descriptor defaults used by the existing handheld loader.
                        region.originalWidth = region.originalHeight = 0;
                    }
                    if (read.bool()) region.splits = readAtlasInsets(read);
                    if (read.bool()) region.pads = readAtlasInsets(read);
                }
            }
        } catch (Exception failure) {
            throw new ArcRuntimeException("Error reading pack file: " + atlasFile, failure);
        }
        if (!atlas.setErrorRegion("error")) throw new IllegalStateException("Atlas has no error region");
        return atlas;
    }

    private static arc.util.io.Reads openReservedAtlas(TextureAtlas atlas, Fi atlasFile) throws IOException {
        int regions = countAtlasRegions(atlasFile);
        atlas.getRegions().ensureCapacity(regions);
        atlas.getRegionMap().ensureCapacity(regions);
        return atlasFile.reads();
    }

    static int countAtlasRegions(Fi atlasFile) throws IOException {
        int total = 0;
        try (var in = new DataInputStream(atlasFile.read(512))) {
            for (byte magic : TextureAtlasData.formatHeader) {
                if (in.readByte() != magic) throw new IOException("Invalid binary atlas header");
            }
            if (in.readByte() != TextureAtlasData.formatVersion) {
                throw new IOException("Unsupported binary atlas version");
            }
            // Arc records a byte before each page so the reader can detect EOF.
            while (in.read() != -1) {
                skipAtlasBytes(in, in.readUnsignedShort() + 8);
                int count = in.readInt();
                if (count < 0 || count > Integer.MAX_VALUE - total) {
                    throw new IOException("Invalid atlas region count");
                }
                total += count;
                for (int index = 0; index < count; index++) {
                    skipAtlasBytes(in, in.readUnsignedShort() + 8);
                    for (int optional = 0; optional < 3; optional++) {
                        if (in.readBoolean()) skipAtlasBytes(in, 8);
                    }
                }
            }
        }
        return total;
    }

    private static void skipAtlasBytes(DataInputStream in, int remaining) throws IOException {
        // Keep the ROMFS preflight sequential, as in the stock descriptor reader.
        for (int index = 0; index < remaining; index++) in.readUnsignedByte();
    }

    private static int[] readAtlasInsets(arc.util.io.Reads read) {
        return new int[]{read.s(), read.s(), read.s(), read.s()};
    }

    static final class AtlasPageTexture extends Texture {
        final int index;
        final String pageName;

        AtlasPageTexture(int index, String pageName, int width, int height) {
            this.index = index;
            this.pageName = pageName;
            this.width = width;
            this.height = height;
        }
    }

    static int pageIndex(TextureRegion region) {
        return pageIndex(region.texture);
    }

    static int pageIndex(Texture texture) {
        return ((AtlasPageTexture) texture).index;
    }

    private static final class TerrainBatch extends Batch implements UpstreamUnitBuildTarget {
        // Arc SpriteBatch queues draw requests while sorting. A deferred callback can
        // draw immediately during the flush, and equal depths retain submission order.
        private record DrawRequest(float depth, Blending blending, Runnable draw) {}
        private final Seq<DrawRequest> requests = new Seq<>();
        private boolean sort, flushing;

        final Seq<AtlasRegion> edgeSources;
        final TerrainTarget target;
        long hash = 0xcbf29ce484222325L;
        int commands;
        int copper;
        int edges;

        TerrainBatch(TerrainTarget target, boolean trace) {
            this.target = target;
            edgeSources = trace ? Core.atlas.getRegions().select(r -> r.name.endsWith("-edge")) : null;
        }

        @Override
        protected void draw(Texture texture, float[] vertices, int offset, int count) {
            if (!(texture instanceof AtlasPageTexture || texture instanceof UpstreamCanvasTexture || texture instanceof RasterTexture)
                    || offset < 0 || count < 0
                    || offset > vertices.length - count || count % SpriteBatch.SPRITE_SIZE != 0) {
                throw new IllegalStateException("Unsupported Arc vertex batch");
            }
            if (sort && !flushing) {
                // Arc reuses the Fill vertex array for the next command.
                float[] snapshot = Arrays.copyOfRange(vertices, offset, offset + count);
                draw(() -> emitQuads(texture, snapshot, 0, snapshot.length));
            } else {
                emitQuads(texture, vertices, offset, count);
            }
        }

        private void emitQuads(Texture texture, float[] vertices, int offset, int count) {
            if (texture instanceof RasterTexture display) {
                if (target != null && !display.isDisposed()) {
                    for (int i = offset; i < offset + count; i += SpriteBatch.SPRITE_SIZE) {
                        target.drawLogicDisplay(display, vertices, i, blending);
                    }
                }
                return;
            }
            if (texture instanceof UpstreamCanvasTexture canvas) {
                if (target != null && !canvas.isDisposed()) {
                    for (int i = offset; i < offset + count; i += SpriteBatch.SPRITE_SIZE) {
                        target.drawCanvasQuad(canvas, vertices, i, blending);
                    }
                }
                return;
            }
            var page = (AtlasPageTexture) texture;
            var white = Core.atlas.white();
            for (int i = offset; i < offset + count; i += SpriteBatch.SPRITE_SIZE) {
                boolean solid = page == white.texture;
                for (int v = i; solid && v < i + SpriteBatch.SPRITE_SIZE; v += SpriteBatch.VERTEX_SIZE) {
                    float u = vertices[v + 3], t = vertices[v + 4];
                    solid = u >= white.u && u <= white.u2 && t >= white.v && t <= white.v2
                        && vertices[v + 5] == Color.clearFloatBits;
                }
                if (solid) {
                    if (target != null) target.drawSolidQuad(vertices, i, blending);
                } else if (target != null && !emitTexturedRectangle(page, vertices, i)) {
                    target.drawTexturedQuad(page.index, page.width, page.height, vertices, i, blending);
                }
            }
        }

        // Arc Lines submits a rectangle through Fill.quad, with the top-left UV
        // first. Recover the sprite transform from the UV corners instead of
        // assuming the same vertex order as SpriteBatch's region draw.
        private boolean emitTexturedRectangle(AtlasPageTexture page, float[] v, int a) {
            int b = a + SpriteBatch.VERTEX_SIZE, c = b + SpriteBatch.VERTEX_SIZE, d = c + SpriteBatch.VERTEX_SIZE;
            float u0 = v[a + 3], u1 = v[d + 3], t0 = v[a + 4], t1 = v[b + 4];
            float tint = v[a + 2], mixTint = v[a + 5];
            if (v[b + 3] != u0 || v[c + 3] != u1 || v[c + 4] != t1 || v[d + 4] != t0
                    || v[b + 2] != tint || v[c + 2] != tint || v[d + 2] != tint
                    || v[b + 5] != mixTint || v[c + 5] != mixTint || v[d + 5] != mixTint) {
                return false;
            }
            int leftFirst = u0 <= u1 ? a : d, leftSecond = u0 <= u1 ? b : c;
            int bottomLeft = t0 <= t1 ? leftSecond : leftFirst;
            int topLeft = t0 <= t1 ? leftFirst : leftSecond;
            int bottomRight = a + d - bottomLeft, topRight = a + d - topLeft;
            float x = v[bottomLeft], y = v[bottomLeft + 1];
            float dx = v[bottomRight] - x, dy = v[bottomRight + 1] - y;
            float ux = v[topLeft] - x, uy = v[topLeft + 1] - y;
            float width = Mathf.len(dx, dy);
            if (width == 0f) {
                // Both edges must collapse. A quad with only one collapsed edge can still be visible.
                return v[topRight] == v[topLeft] && v[topRight + 1] == v[topLeft + 1];
            }
            float height = (dx * uy - dy * ux) / width;
            float error = 0.005f; // Leave room for rounding at the far edge of a large map.
            if (Math.abs((dx * ux + dy * uy) / width) > error
                    || Math.abs(v[topRight] - x - dx - ux) > error
                    || Math.abs(v[topRight + 1] - y - dy - uy) > error) {
                return false;
            }
            int left = Math.round(Math.min(u0, u1) * page.width);
            int right = Math.round(Math.max(u0, u1) * page.width);
            int top = Math.round(Math.min(t0, t1) * page.height);
            int bottom = Math.round(Math.max(t0, t1) * page.height);
            if (height == 0f) {
                return v[topLeft] == x && v[topLeft + 1] == y
                    && v[topRight] == v[bottomRight] && v[topRight + 1] == v[bottomRight + 1];
            }
            // Rounded-empty UV bounds can still sample a texel on a visible quad.
            if (right <= left || bottom <= top) return false;
            float rotation = (float)Math.toDegrees(Math.atan2(dy, dx));
            target.draw(page.index, left, top, right - left, bottom - top, x, y, 0f, 0f, width, height,
                rotation, Color.floatToIntColor(tint), Color.floatToIntColor(mixTint), blending);
            return true;
        }

        @Override
        public void drawUnitBuild(TextureRegion region, float x, float y, float rotation, float progress,
                                  Color tint, float alpha, float phase) {
            if (region == Core.atlas.find("error")) throw new IllegalStateException("Missing unit construction sprite");
            var page = (AtlasPageTexture)region.texture;
            int left = region.getX(), top = region.getY(), width = region.width, height = region.height;
            float drawWidth = width * region.scl() * Draw.xscl;
            float drawHeight = height * region.scl() * Draw.yscl;
            int vertexColor = Color.floatToIntColor(colorPacked);
            if (sort && !flushing) {
                Color savedTint = tint.cpy();
                draw(() -> target.drawUnitBuild(page.index, left, top, width, height, x, y, drawWidth,
                    drawHeight, rotation, progress, savedTint, alpha, phase, vertexColor));
            } else {
                target.drawUnitBuild(page.index, left, top, width, height, x, y, drawWidth,
                    drawHeight, rotation, progress, tint, alpha, phase, vertexColor);
            }
        }

        @Override
        protected void draw(TextureRegion region, float x, float y, float originX, float originY,
                            float width, float height, float rotation) {
            // OpenGL discards degenerate quads, including an empty payload crop.
            if (region.width == 0 || region.height == 0 || width == 0f || height == 0f) return;
            if (region.texture instanceof RasterTexture display) {
                if (target != null && !display.isDisposed()) {
                    // Preserve UVs for flipped framebuffer regions and individual display tiles.
                    float[] vertices = new float[SpriteBatch.SPRITE_SIZE];
                    float sin = Mathf.sinDeg(rotation), cos = Mathf.cosDeg(rotation);
                    for (int corner = 0; corner < 4; corner++) {
                        boolean right = corner >= 2, top = corner == 1 || corner == 2;
                        float px = (right ? width : 0f) - originX, py = (top ? height : 0f) - originY;
                        int i = corner * SpriteBatch.VERTEX_SIZE;
                        vertices[i] = x + originX + cos * px - sin * py;
                        vertices[i + 1] = y + originY + sin * px + cos * py;
                        vertices[i + 2] = colorPacked;
                        vertices[i + 3] = right ? region.u2 : region.u;
                        vertices[i + 4] = top ? region.v : region.v2;
                        vertices[i + 5] = mixColorPacked;
                    }
                    draw(() -> target.drawLogicDisplay(display, vertices, 0, blending));
                }
                return;
            }
            if (region.texture instanceof WeatherNoiseTexture noise) {
                if (target != null) {
                    int tint = Color.floatToIntColor(colorPacked), mix = Color.floatToIntColor(mixColorPacked);
                    float u = region.u, v = region.v, u2 = region.u2, v2 = region.v2;
                    draw(() -> target.drawWeatherNoise(noise, x, y, width, height, u, v, u2, v2,
                        tint, mix, blending));
                }
                return;
            }
            if (region.texture instanceof UpstreamCanvasTexture canvas) {
                if (target != null && !canvas.isDisposed()) {
                    int color = Color.floatToIntColor(colorPacked), mixColor = Color.floatToIntColor(mixColorPacked);
                    draw(() -> target.drawCanvas(canvas, x, y, originX, originY, width, height, rotation, color, mixColor, blending));
                }
                return;
            }
            if (region == Core.atlas.find("error")) throw new IllegalStateException("Missing terrain sprite");
            var page = (AtlasPageTexture) region.texture;
            if (edgeSources != null) collect(region, page, x, y, originX, originY, width, height, rotation);
            if (target != null) {
                int left = region.getX(), top = region.getY();
                int sourceWidth = region.width, sourceHeight = region.height;
                int color = Color.floatToIntColor(colorPacked);
                int mixColor = Color.floatToIntColor(mixColorPacked);
                if (sort && !flushing) {
                    draw(() -> target.draw(page.index, left, top, sourceWidth, sourceHeight,
                        x, y, originX, originY, width, height, rotation, color, mixColor, blending));
                } else {
                    target.draw(page.index, left, top, sourceWidth, sourceHeight,
                        x, y, originX, originY, width, height, rotation, color, mixColor, blending);
                }
            }
        }

        private void collect(TextureRegion region, AtlasPageTexture page, float x, float y,
                             float originX, float originY, float width, float height, float rotation) {
            commands++;
            if (region instanceof AtlasRegion named) {
                if (named.name.startsWith("ore-copper")) copper++;
            } else {
                for (AtlasRegion source : edgeSources) {
                    if (region.texture == source.texture && region.u >= source.u && region.u2 <= source.u2
                            && region.v >= source.v && region.v2 <= source.v2) {
                        edges++;
                        break;
                    }
                }
            }

            hash = mix(hash, page.pageName.hashCode());
            for (float value : new float[]{x, y, originX, originY, width, height, rotation,
                    region.u, region.v, region.u2, region.v2, z, colorPacked, mixColorPacked}) {
                hash = mix(hash, Float.floatToRawIntBits(value));
            }
        }

        private static long mix(long hash, int word) {
            return (hash ^ Integer.toUnsignedLong(word)) * 0x100000001b3L;
        }

        @Override
        protected void draw(Runnable draw) {
            if (sort && !flushing) requests.add(new DrawRequest(z, blending, draw));
            else draw.run();
        }

        @Override
        protected void setSort(boolean enabled) {
            if (sort != enabled) flush();
            sort = enabled;
        }

        @Override
        protected void setBlending(Blending mode) {
            blending = mode;
        }

        @Override
        protected void flush() {
            if (flushing || requests.isEmpty()) return;
            float colorBefore = colorPacked, mixBefore = mixColorPacked;
            Blending blendBefore = blending;
            flushing = true;
            try {
                requests.sort(Comparator.comparingDouble(DrawRequest::depth));
                for (var request : requests) {
                    blending = request.blending();
                    request.draw().run();
                }
            } finally {
                requests.clear();
                colorPacked = colorBefore;
                mixColorPacked = mixBefore;
                blending = blendBefore;
                flushing = false;
            }
        }
    }
}
