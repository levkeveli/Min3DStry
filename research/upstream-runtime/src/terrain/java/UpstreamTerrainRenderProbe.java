import arc.Core;
import arc.graphics.Blending;
import arc.graphics.Color;
import arc.graphics.Pixmap;
import arc.graphics.Texture;
import arc.graphics.g2d.TextureRegion;
import arc.graphics.g3d.Camera3D;
import arc.math.geom.Mat3D;
import arc.util.Align;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import mindustry.Vars;
import mindustry.maps.Map;
import mindustry.type.Planet;
import mindustry.world.Tiles;
import org.teavm.interop.Import;
import org.teavm.interop.Address;
import org.teavm.interop.c.Include;
import port.input.LinkedWorldCamera;
import port.render.UpstreamCanvasTexture;
import port.render.UpstreamLogicFramebuffer.RasterTexture;
import port.render.WeatherNoiseTexture;

public final class UpstreamTerrainRenderProbe implements UpstreamTerrainDrawProbe.TerrainTarget {
    private static final float[] EMPTY_FLOATS = new float[0];
    private static final int[] EMPTY_INTS = new int[0];
    static final int PALETTE_LABEL_COUNT = 15;

    private final boolean reportFrame;
    private final float[] campaignCamera = new float[7];
    private final float[] atmosphere = new float[11];
    private final Mat3D atmosphereProjection = new Mat3D(), atmosphereModel = new Mat3D();
    private final int[] stockObjectiveFont = new int[1];
    private static final int MINIMAP_SIZE = 64;
    private final byte[] minimapPixels;
    private Map minimapMap;
    private Tiles minimapTiles;
    private int minimapFrames;
    private boolean fullscreenMinimap;
    private float cameraTileX, cameraTileY;

    UpstreamTerrainRenderProbe(boolean reportFrame) {
        this(reportFrame, false);
    }

    UpstreamTerrainRenderProbe(boolean reportFrame, boolean showMinimap) {
        this.reportFrame = reportFrame;
        minimapPixels = showMinimap ? new byte[MINIMAP_SIZE * MINIMAP_SIZE * 4] : null;
    }

    public static void main(String[] args) throws IOException {
        UpstreamTerrainDrawProbe.capture(args, new UpstreamTerrainRenderProbe(true));
    }

    void initialize() {
        int result = NativeTerrain.initialize();
        if (result != 1) throw new IllegalStateException("Unable to initialize Citro2D terrain: " + result);
    }

    int mountAssets() throws IOException {
        if (NativeTerrain.mountAssets() == 0) throw new IOException("Unable to mount the original game assets");
        return NativeTerrain.systemLanguage();
    }

    boolean loadStockFont(boolean japanese) {
        return NativeTerrain.loadStockFont(japanese ? 1 : 0) != 0;
    }

    void buildLabels(byte[] labels) {
        if (NativeTerrain.buildLabels(Address.ofData(labels)) == 0) {
            throw new IllegalStateException("Unable to create the Citro2D label buffer");
        }
    }

    void buildOverlay(int column, int row, int block, int rotation,
                      boolean removing, boolean rotatable, boolean catalogOpen, boolean configuring,
                      boolean selectingMine, int inventoryAction, int commandMode, boolean selectingControl,
                      boolean placingSchematic) {
        if (NativeTerrain.buildOverlay(column, row, block, rotation, removing ? 1 : 0, Vars.tilesize,
                rotatable ? 1 : 0, catalogOpen ? 1 : 0, configuring ? 1 : 0, selectingMine ? 1 : 0,
                inventoryAction, commandMode, selectingControl ? 1 : 0, placingSchematic ? 1 : 0) == 0) {
            throw new IllegalStateException("Unable to draw the Citro2D build palette");
        }
    }

    float drawChatLine(byte[] text, int[] characters, float bottom) {
        return NativeTerrain.drawChatLine(Address.ofData(text), Address.ofData(characters), characters.length / 7, bottom);
    }

    void drawChatKeyboard(byte[] labels) {
        if (NativeTerrain.drawChatKeyboard(Address.ofData(labels)) == 0) {
            throw new IllegalStateException("Unable to draw the live chat keyboard");
        }
    }

    static String readSchematicName() {
        byte[] text = new byte[4001];
        byte[] hint = (Core.bundle.get("schematic.add") + " · " + Core.bundle.get("name") + "\0")
            .getBytes(StandardCharsets.UTF_8);
        System.out.println("UPSTREAM_SCHEMATIC_NAME_PROMPT");
        int length = NativeTerrain.schematicPrompt(Address.ofData(text), text.length, Address.ofData(hint), 0);
        return length > 0 && length < text.length ? new String(text, 0, length, StandardCharsets.UTF_8) : null;
    }

    static boolean confirmSchematicReplacement(String name) {
        byte[] text = new byte[5];
        byte[] hint = (Core.bundle.get("schematic.replace") + " " + name + "\0").getBytes(StandardCharsets.UTF_8);
        System.out.println("UPSTREAM_SCHEMATIC_REPLACE_PROMPT");
        return NativeTerrain.schematicPrompt(Address.ofData(text), text.length, Address.ofData(hint), 1) != 0;
    }

    static String editSchematicName(String original) {
        System.out.println("UPSTREAM_SCHEMATIC_EDIT_PROMPT field=name");
        return editText(Core.bundle.get("schematic.edit") + " · " + Core.bundle.get("name"), original, 2);
    }

    static String editSchematicDescription(String original) {
        System.out.println("UPSTREAM_SCHEMATIC_EDIT_PROMPT field=editor.description");
        return editText(Core.bundle.get("schematic.edit") + " · " + Core.bundle.get("editor.description"), original, 3);
    }

    static String editProcessorText(String original, int maxCharacters) {
        byte[] text = new byte[4 * maxCharacters + 1];
        byte[] initial = original.getBytes(StandardCharsets.UTF_8);
        if (initial.length >= text.length) return null;
        System.arraycopy(initial, 0, text, 0, initial.length);
        byte[] hint = (Core.bundle.get("edit") + "\0").getBytes(StandardCharsets.UTF_8);
        int length = NativeTerrain.schematicPrompt(Address.ofData(text), text.length, Address.ofData(hint), 3);
        return length >= 0 && length < text.length ? new String(text, 0, length, StandardCharsets.UTF_8) : null;
    }

    static String readDatabaseSearch(String original) {
        return editText(Core.bundle.get("players.search"), original, 2);
    }

    static String readServerSearch(String original) {
        return editText(Core.bundle.get("search"), original, 2);
    }

    private static String editText(String caption, String original, int mode) {
        byte[] text = new byte[Math.max(1000, original.length()) * 4 + 1];
        byte[] initialBytes = original.getBytes(StandardCharsets.UTF_8);
        System.arraycopy(initialBytes, 0, text, 0, initialBytes.length);
        byte[] hint = (caption + "\0").getBytes(StandardCharsets.UTF_8);
        int length = NativeTerrain.schematicPrompt(Address.ofData(text), text.length, Address.ofData(hint), mode);
        return length >= 0 && length < text.length ? new String(text, 0, length, StandardCharsets.UTF_8) : null;
    }

    // Keep the catalog kinds in the same order as the native renderer.
    static final int EDITOR_BLOCK_ICON = -3;
    static final int ITEM_CATALOG = 0, BLOCK_CATALOG = 1, UNIT_CATALOG = 2, COMMAND_CATALOG = 3, STANCE_CATALOG = 4, SCHEMATIC_CATALOG = 5;

    int buildCatalog(byte[] labels, int[] icons, int selected, boolean previous, boolean next, int catalog) {
        int activeRows = selected >= 0 && selected < Integer.SIZE ? 1 << selected : 0;
        return buildCatalogRows(labels, icons, activeRows, previous, next, catalog);
    }

    int buildCatalogRows(byte[] labels, int[] icons, int activeRows, boolean previous, boolean next, int catalog) {
        return NativeTerrain.buildCatalog(Address.ofData(labels), Address.ofData(icons), activeRows,
            previous ? 1 : 0, next ? 1 : 0, catalog);
    }

    boolean campaignPlanetAvailable() {
        return NativeTerrain.campaignPlanetAvailable() != 0;
    }

    boolean drawCampaignPlanet(int planet, float[] matrix, float[] lighting, float[] overlay,
            int vertices, int sectorVertices, int[] surface) {
        return NativeTerrain.drawCampaignPlanet(planet, Address.ofData(matrix), Address.ofData(lighting),
            Address.ofData(overlay), vertices, sectorVertices, Address.ofData(surface), surface.length / 3) != 0;
    }

    void drawCampaignMarkers(int planet, float[] matrix, int[] ids, float[] planes, int markers) {
        NativeTerrain.drawCampaignMarkers(planet, Address.ofData(matrix), Address.ofData(ids),
            Address.ofData(planes), markers);
    }

    void releaseCampaignPlanet() {
        NativeTerrain.releaseCampaignPlanet();
    }

    boolean drawCampaignBody(int planet, float[] matrix, float[] lighting) {
        return drawCampaignPlanet(planet, matrix, lighting, EMPTY_FLOATS, 0, 0, EMPTY_INTS);
    }

    private void setCampaignCamera(Camera3D camera) {
        campaignCamera[0] = camera.direction.x;
        campaignCamera[1] = camera.direction.y;
        campaignCamera[2] = camera.direction.z;
        campaignCamera[3] = camera.up.x;
        campaignCamera[4] = camera.up.y;
        campaignCamera[5] = camera.up.z;
        campaignCamera[6] = (float)Math.tan(Math.toRadians(camera.fov * 0.5f));
    }

    void drawCampaignSkybox(Camera3D camera) {
        setCampaignCamera(camera);
        NativeTerrain.drawCampaignSkybox(Address.ofData(campaignCamera));
    }

    boolean drawCampaignAtmosphere(int index, Planet planet, Camera3D camera) {
        if (planet.parent == null || !planet.hasAtmosphere || !Core.settings.getBool("atmosphere", true)
            || !camera.frustum.containsSphere(planet.position, planet.clipRadius)) return true;
        setCampaignCamera(camera);
        atmosphereProjection.set(camera.combined).mul(planet.getTransform(atmosphereModel));
        atmosphere[0] = planet.radius + planet.atmosphereRadIn;
        atmosphere[1] = planet.radius + planet.atmosphereRadOut;
        atmosphere[2] = planet.atmosphereColor.r;
        atmosphere[3] = planet.atmosphereColor.g;
        atmosphere[4] = planet.atmosphereColor.b;
        var light = planet.getLightNormal();
        atmosphere[5] = light.x;
        atmosphere[6] = light.y;
        atmosphere[7] = light.z;
        atmosphere[8] = camera.position.x - planet.position.x;
        atmosphere[9] = camera.position.y - planet.position.y;
        atmosphere[10] = camera.position.z - planet.position.z;
        return NativeTerrain.drawCampaignAtmosphere(index, Address.ofData(atmosphereProjection.val),
            Address.ofData(campaignCamera), Address.ofData(atmosphere)) != 0;
    }

    boolean drawCampaignOrbits(float[] matrix, float[] vertices, int count) {
        return NativeTerrain.drawCampaignOrbits(Address.ofData(matrix), Address.ofData(vertices), count) != 0;
    }

    float drawObjective(byte[] label, int[] characters, TextureRegion icon, float y) {
        int page = icon == null ? -1 : UpstreamTerrainDrawProbe.pageIndex(icon);
        return NativeTerrain.drawObjective(Address.ofData(label), Address.ofData(characters), characters.length / 7, page,
            icon == null ? 0 : icon.getX(), icon == null ? 0 : icon.getY(),
            icon == null ? 0 : icon.width, icon == null ? 0 : icon.height, y, Address.ofData(stockObjectiveFont));
    }

    float drawObjectivePlain(byte[] label, int[] characters, TextureRegion icon, float y) {
        int page = icon == null ? -1 : UpstreamTerrainDrawProbe.pageIndex(icon);
        return NativeTerrain.drawObjectivePlain(Address.ofData(label), Address.ofData(characters),
            characters.length / 7, page,
            icon == null ? 0 : icon.getX(), icon == null ? 0 : icon.getY(),
            icon == null ? 0 : icon.width, icon == null ? 0 : icon.height,
            y, Address.ofData(stockObjectiveFont));
    }

    void drawMenuHelp(byte[] labels, int count) {
        NativeTerrain.drawMenuHelp(Address.ofData(labels), count);
    }

    static int menuHelpAction(int touch, int count) {
        if (touch < 0) return -1;
        int x = touch & 0xffff;
        int offset = (touch >>> 16) - 60;
        if (x < 20 || x >= 300 || offset < 0 || offset >= count * 30 || offset % 30 >= 26) return -1;
        return offset / 30;
    }

    boolean drawWorldMessage(byte[] label, int[] characters, int kind, float opacity) {
        return NativeTerrain.drawWorldMessage(Address.ofData(label), Address.ofData(characters),
            characters.length / 7, kind, opacity) != 0;
    }

    void hudLabel(byte[] label, int[] characters, float x, float y, float width, float height) {
        NativeTerrain.hudLabel(Address.ofData(label), Address.ofData(characters), characters.length / 7,
            x, y, width, height);
    }

    int hudSprite(TextureRegion region, int left, int top, int sourceWidth, int sourceHeight,
                  float x, float y, float width, float height, int color) {
        return NativeTerrain.hudSprite(UpstreamTerrainDrawProbe.pageIndex(region), region.getX() + left,
            region.getY() + top, sourceWidth, sourceHeight, x, y, width, height, color);
    }

    int hudPanel(float x, float y, float width, float height, int color) {
        return NativeTerrain.hudPanel(x, y, width, height, color);
    }

    void hudLine(float x1, float y1, float x2, float y2, float thickness, int color) {
        NativeTerrain.hudLine(x1, y1, x2, y2, thickness, color);
    }

    float drawObjectiveAt(byte[] label, int[] characters, TextureRegion icon, float x, float y) {
        int page = icon == null ? -1 : UpstreamTerrainDrawProbe.pageIndex(icon);
        return NativeTerrain.drawObjectiveAt(Address.ofData(label), Address.ofData(characters), characters.length / 7, page,
            icon == null ? 0 : icon.getX(), icon == null ? 0 : icon.getY(),
            icon == null ? 0 : icon.width, icon == null ? 0 : icon.height, x, y,
            Address.ofData(stockObjectiveFont));
    }

    boolean drewStockObjectiveFont() {
        return stockObjectiveFont[0] != 0;
    }

    int drawWorldLabel(String label, int[] characters, float x, float y, int flags, float size, int align, int lineAlign) {
        int horizontal = Align.isLeft(align) ? -1 : Align.isRight(align) ? 1 : 0;
        int vertical = Align.isTop(align) ? -1 : Align.isBottom(align) ? 1 : 0;
        int lines = Align.isLeft(lineAlign) ? -1 : Align.isRight(lineAlign) ? 1 : 0;
        byte[] text = (label + "\0").getBytes(StandardCharsets.UTF_8);
        return NativeTerrain.drawWorldLabel(Address.ofData(text), Address.ofData(characters), characters.length / 7,
            x, y, flags, size, horizontal, vertical, lines);
    }

    @Override
    public void begin(int left, int bottom, int width, int height) {
        cameraTileX = left + (width - 1) / 2f;
        cameraTileY = bottom + (height - 1) / 2f;
        int result = NativeTerrain.begin(left, bottom, width, height, Vars.tilesize);
        if (result != 1) {
            throw new IllegalStateException("Unable to start Citro2D terrain frame: " + result);
        }
    }

    @Override
    public void finishTerrain() {
        NativeTerrain.finishTerrain();
    }

    @Override
    public void beginLinked(LinkedWorldCamera.View view) {
        int result = NativeTerrain.beginLinked(view.left(), view.bottom(), view.width(), view.height(), view.tileSize());
        if (result != 1) throw new IllegalStateException("Unable to start linked terrain frame: " + result);
    }

    @Override
    public void beginLinkedBottom() {
        if (NativeTerrain.linkedBottom() != 1) {
            throw new IllegalStateException("Unable to start the bottom terrain pass");
        }
    }

    static int linearFreeBytes() {
        return NativeTerrain.linearFreeBytes();
    }

    void linkedWorldControls(float zoom, boolean following, float cursorX, float cursorY, int size) {
        linkedWorldControls(zoom, following, cursorX, cursorY, size, true);
    }

    void linkedWorldControls(float zoom, boolean following, float cursorX, float cursorY, int size, boolean showCamera) {
        NativeTerrain.linkedWorldControls(zoom, following ? 1 : 0, cursorX, cursorY, size, showCamera ? 1 : 0);
    }

    void linkedTargetFooter(String notice, String action, boolean available) {
        linkedTargetFooter(notice, action, available, false);
    }

    void linkedTargetFooter(String notice, String action, boolean available, boolean commandMenu) {
        byte[] label = text(notice), button = text(action);
        NativeTerrain.linkedTargetFooter(Address.ofData(label), Address.ofData(button), available ? 1 : 0,
            commandMenu ? 1 : 0);
    }

    void linkedMapControls(float x, float y, float[] pings, int count, boolean canPing, boolean editorOverview) {
        NativeTerrain.linkedMapControls(x, y, Address.ofData(pings), count, canPing ? 1 : 0, editorOverview ? 1 : 0);
    }

    void linkedEditorFooter(String caption) {
        byte[] text = text(caption);
        NativeTerrain.linkedEditorFooter(Address.ofData(text));
    }

    void linkedKeyboard(java.util.List<String> rows, int selected, boolean fits) {
        byte[] labels = text(String.join("\0", rows));
        NativeTerrain.linkedKeyboard(Address.ofData(labels), selected, fits ? 1 : 0);
    }

    void linkedCanvasEditor(int[] pixels, int size, int[] palette, int x, int y, int color, int tool,
                            boolean grid, boolean dirty, String title) {
        byte[] heading = text(title);
        NativeTerrain.linkedCanvasEditor(Address.ofData(pixels), size, Address.ofData(palette), palette.length,
            x, y, color, tool, grid ? 1 : 0, dirty ? 1 : 0, Address.ofData(heading));
    }

    void linkedTabs(int selected) {
        NativeTerrain.linkedTabs(selected);
    }

    void linkedBindingHint(String hint, int top) {
        byte[] label = text(hint);
        NativeTerrain.linkedBindingHint(Address.ofData(label), top);
    }

    void linkedWorldFooter(int tool, boolean staged, int count, boolean tools, boolean hasRecipe, int focus,
                           boolean zoomHint, boolean secondToolPage, boolean copyAllowed) {
        NativeTerrain.linkedWorldFooter(tool, staged ? 1 : 0, count, tools ? 1 : 0, hasRecipe ? 1 : 0, focus,
            zoomHint ? 1 : 0, secondToolPage ? 1 : 0, copyAllowed ? 1 : 0);
    }

    void linkedSchematicFooter(String title, int count) {
        byte[] name = text(title);
        NativeTerrain.linkedSchematicFooter(Address.ofData(name), count);
    }

    void linkedDraft(int[] quads, int count) {
        NativeTerrain.linkedDraft(Address.ofData(quads), count);
    }

    void linkedResourceGrid(int[] resources, int count, String heading, float zoom, String action) {
        byte[] label = text(heading), actionLabel = text(action);
        NativeTerrain.linkedResourceGrid(Address.ofData(resources), count, Address.ofData(label), zoom,
            Address.ofData(actionLabel));
    }

    void linkedConstructionResources(int[] resources, int count) {
        NativeTerrain.linkedConstructionResources(Address.ofData(resources), count);
    }

    void linkedStatusTab(java.util.List<String> rows, int page, int pages, int selected, float zoom,
                         String details, String more) {
        byte[] labels = text(String.join("\0", rows));
        NativeTerrain.linkedStatusTab(Address.ofData(labels), rows.size(), page, pages, selected, zoom,
            Address.ofData(text(details)), Address.ofData(text(more)));
    }

    void linkedAlert(String label, boolean showText) {
        byte[] message = text(label);
        NativeTerrain.linkedAlert(Address.ofData(message), showText ? 1 : 0);
    }

    void linkedPlanQueue(java.util.List<String> rows, String title, String notice, int rowFocus, int actionFocus,
                         boolean paused, boolean builder, boolean confirming, boolean confirmFocused) {
        byte[] labels = text(String.join("\0", rows)), heading = text(title), message = text(notice);
        NativeTerrain.linkedPlanQueue(Address.ofData(labels), rows.size(), Address.ofData(heading),
            Address.ofData(message), rowFocus, actionFocus, paused ? 1 : 0, builder ? 1 : 0,
            confirming ? 1 : 0, confirmFocused ? 1 : 0);
    }

    void linkedSession(java.util.List<String> rows, String title, String notice, int selected, boolean previous,
                       boolean next, String confirmation, boolean confirmFocused) {
        linkedSession(rows, title, notice, selected, previous, next, confirmation, confirmFocused, -1);
    }

    void linkedAssetPreview(UpstreamCanvasTexture texture) {
        NativeTerrain.linkedAssetPreview(texture.id, texture.width, texture.height, Address.ofData(texture.pixels));
    }

    void linkedSession(java.util.List<String> rows, String title, String notice, int selected, boolean previous,
                       boolean next, String confirmation, boolean confirmFocused, int enabledRows) {
        byte[] labels = text(String.join("\0", rows)), heading = text(title), message = text(notice);
        byte[] confirm = text(confirmation);
        NativeTerrain.linkedSession(Address.ofData(labels), rows.size(), Address.ofData(heading),
            Address.ofData(message), selected, previous ? 1 : 0, next ? 1 : 0, Address.ofData(confirm),
            confirmFocused ? 1 : 0, enabledRows);
    }

    void linkedDatabase(java.util.List<String> rows, String heading, int selected, boolean previous,
                        boolean next, int enabledRows, boolean browser) {
        byte[] labels = text(String.join("\0", rows)), title = text(heading);
        NativeTerrain.linkedDatabase(Address.ofData(labels), rows.size(), Address.ofData(title), selected,
            previous ? 1 : 0, next ? 1 : 0, enabledRows, browser ? 1 : 0);
    }

    void linkedSettingsSlider(String label, String display, int amount, int range) {
        byte[] title = text(label), value = text(display);
        NativeTerrain.linkedSettingsSlider(Address.ofData(title), Address.ofData(value), amount, range);
    }

    void linkedCampaignDefeat(String title, String loss, String proceed) {
        NativeTerrain.linkedCampaignDefeat(Address.ofData(text(title)), Address.ofData(text(loss)),
            Address.ofData(text(proceed)));
    }

    void linkedResearch(java.util.List<String> rows, String title, int selected, boolean previous,
                        boolean next, boolean tree, boolean switchable, boolean research) {
        byte[] labels = text(String.join("\0", rows)), heading = text(title);
        NativeTerrain.linkedResearch(Address.ofData(labels), rows.size(), Address.ofData(heading), selected,
            previous ? 1 : 0, next ? 1 : 0, tree ? 1 : 0, switchable ? 1 : 0, research ? 1 : 0);
    }

    void linkedSessionIcons(java.util.List<String> rows, String title, int selected, boolean previous,
                            boolean next, int[] icons) {
        byte[] labels = text(String.join("\0", rows)), heading = text(title), notice = text("");
        NativeTerrain.linkedSessionIcons(Address.ofData(labels), rows.size(), Address.ofData(heading),
            Address.ofData(notice), selected, previous ? 1 : 0, next ? 1 : 0, Address.ofData(icons));
    }

    void linkedBuildTab(int[] ids, int focus, String category, String name, String requirements,
                        int page, int pages, float zoom, int categoryFocus, int footerFocus, boolean favourites) {
        byte[] categoryLabel = text(category), nameLabel = text(name), costLabel = text(requirements);
        NativeTerrain.linkedBuildTab(Address.ofData(ids), focus, Address.ofData(categoryLabel), Address.ofData(nameLabel),
            Address.ofData(costLabel), page, pages, zoom, categoryFocus, footerFocus, favourites ? 1 : 0);
    }

    private static byte[] text(String value) {
        return (value + "\0").getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public void draw(int page, int left, int top, int width, int height,
                     float x, float y, float originX, float originY, float drawWidth, float drawHeight,
                     float rotation, int color, int mixColor, Blending blending) {
        if (NativeTerrain.draw(page, left, top, width, height, x, y, originX, originY,
                drawWidth, drawHeight, rotation, color, mixColor, blendMode(blending)) == 0) {
            throw new IllegalStateException("Citro2D could not draw an upstream terrain region: "
                + page + "," + left + "," + top + "+" + width + "x" + height);
        }
    }

    @Override
    public void drawUnitBuild(int page, int left, int top, int width, int height,
                              float x, float y, float drawWidth, float drawHeight, float rotation,
                              float progress, Color tint, float alpha, float phase, int vertexColor) {
        if (NativeTerrain.drawUnitBuild(page, left, top, width, height, x, y, drawWidth, drawHeight,
                rotation, progress, tint.r, tint.g, tint.b, alpha, phase, vertexColor) == 0) {
            throw new IllegalStateException("Citro2D could not draw stock unit construction");
        }
    }

    @Override
    public void drawSolidQuad(float[] vertices, int offset, Blending blending) {
        if (NativeTerrain.drawSolidQuad(Address.ofData(vertices), offset, blendMode(blending)) == 0) {
            throw new IllegalStateException("Citro2D could not draw a stock Arc solid quad");
        }
    }

    @Override
    public void drawWeatherNoise(WeatherNoiseTexture texture, float x, float y, float width, float height,
                                 float u, float v, float u2, float v2, int tint, int mix, Blending blending) {
        if (NativeTerrain.drawWeatherNoise(texture.index, x, y, width, height, u, v, u2, v2,
                tint, mix, blendMode(blending)) == 0) {
            throw new IllegalStateException("Citro2D could not draw the stock weather noise texture");
        }
    }

    @Override
    public void drawTexturedQuad(int page, int pageWidth, int pageHeight, float[] vertices, int offset, Blending blending) {
        if (NativeTerrain.drawTexturedQuad(page, pageWidth, pageHeight, Address.ofData(vertices), offset,
                blendMode(blending)) == 0) {
            throw new IllegalStateException("Citro3D could not draw a stock Arc textured quad");
        }
    }

    @Override
    public void drawCanvas(UpstreamCanvasTexture texture, float x, float y, float originX, float originY,
                           float width, float height, float rotation, int color, int mixColor, Blending blending) {
        if (NativeTerrain.drawCanvas(texture.id, texture.revision, texture.width, texture.height,
                Address.ofData(texture.pixels), x, y, originX, originY, width, height, rotation, color, mixColor,
                blendMode(blending)) == 0) {
            throw new IllegalStateException("Citro2D could not draw the stock Canvas texture");
        }
    }

    @Override
    public void drawCanvasQuad(UpstreamCanvasTexture texture, float[] vertices, int offset, Blending blending) {
        if (NativeTerrain.drawCanvasQuad(texture.id, texture.revision, texture.width, texture.height,
                Address.ofData(texture.pixels), Address.ofData(vertices), offset, blendMode(blending)) == 0) {
            throw new IllegalStateException("Citro3D could not draw the stock Canvas quad");
        }
    }

    @Override
    public void drawLogicDisplay(RasterTexture texture, float[] vertices, int offset, Blending blending) {
        if (NativeTerrain.drawLogicDisplay(texture.id, texture.revision, texture.width, texture.height,
                Address.ofData(texture.pixels), Address.ofData(vertices), offset, blendMode(blending)) == 0) {
            throw new IllegalStateException("Citro3D could not draw a stock Logic Display");
        }
    }

    @Override
    public void overlay() {
        if (fullscreenMinimap || (Core.settings != null && !Core.settings.getBool("minimap", true))) return;
        if (minimapPixels == null || Vars.world.width() <= 0 || Vars.world.height() <= 0) {
            NativeTerrain.minimapDraw(336f, 8f, 56f, 56f, 0);
            return;
        }
        boolean changed = minimapMap != Vars.state.map || minimapTiles != Vars.world.tiles;
        if (changed || ++minimapFrames >= 2) {
            minimapFrames = 0;
            var region = UpstreamMinimap.region(Vars.world.width(), Vars.world.height(), cameraTileX, cameraTileY);
            UpstreamMinimap.sampleRegion(minimapPixels, MINIMAP_SIZE, region);
            NativeTerrain.minimapUpload(Address.ofData(minimapPixels), MINIMAP_SIZE, MINIMAP_SIZE, 0);
            if (changed) {
                minimapMap = Vars.state.map;
                minimapTiles = Vars.world.tiles;
                System.out.println("UPSTREAM_MINIMAP size=" + MINIMAP_SIZE + " hash="
                    + Long.toUnsignedString(UpstreamMinimap.hash(minimapPixels), 16)
                    + " map=" + (minimapMap == null ? "unknown" : minimapMap.name()));
            }
        }
        NativeTerrain.minimapDraw(336f, 8f, 56f, 56f, 0);
    }

    void fullscreenMinimap(boolean open) {
        fullscreenMinimap = open;
    }

    void uploadFullscreenMinimap(byte[] pixels, int size) {
        NativeTerrain.minimapUpload(Address.ofData(pixels), size, size, 1);
    }

    void drawMinimapAt(float x, float y, float width, float height) {
        NativeTerrain.minimapDraw(x, y, width, height, 1);
    }

    private static int blendMode(Blending blending) {
        if (blending == Blending.normal) return 0;
        if (blending == Blending.additive) return 1;
        if (blending == Blending.disabled) return 2;
        throw new IllegalArgumentException("Unsupported Arc sprite blending");
    }

    @Override
    public void end() {
        int draws = NativeTerrain.end();
        if (draws == 0) throw new IllegalStateException("Citro2D terrain frame has no draws");
        if (reportFrame) System.out.println("UPSTREAM_TERRAIN_FRAME draws=" + draws);
    }

    static void installMapAtlas(Runnable prepare) {
        port.render.NativeMapAtlas.install(prepare, UpstreamTerrainRenderProbe::uploadMapPage,
            NativeTerrain::clearMapPages);
    }

    private static Texture uploadMapPage(Pixmap pixmap) {
        byte[] rgba = new byte[pixmap.width * pixmap.height * 4];
        pixmap.pixels.duplicate().clear().get(rgba);
        int page = NativeTerrain.addMapPage(pixmap.width, pixmap.height, Address.ofData(rgba));
        if (page == 0) throw new IllegalStateException("Cannot allocate map atlas page");
        return new UpstreamTerrainDrawProbe.AtlasPageTexture(page, "map-page-" + page, pixmap.width, pixmap.height);
    }

    @Include(value = "m3ds_terrain_renderer.h", isSystem = true)
    private static final class NativeTerrain {
        @Import(name = "m3ds_terrain_add_map_page")
        static native int addMapPage(int width, int height, Address rgba);

        @Import(name = "m3ds_terrain_clear_map_pages")
        static native void clearMapPages();

        @Import(name = "m3ds_terrain_initialize")
        static native int initialize();

        @Import(name = "m3ds_terrain_mount_assets")
        static native int mountAssets();

        @Import(name = "m3ds_terrain_load_stock_font")
        static native int loadStockFont(int japanese);

        @Import(name = "m3ds_terrain_system_language")
        static native int systemLanguage();

        @Import(name = "m3ds_terrain_build_labels")
        static native int buildLabels(Address labels);

        @Import(name = "m3ds_terrain_begin")
        static native int begin(int left, int bottom, int width, int height, int tileSize);

        @Import(name = "m3ds_terrain_begin_linked")
        static native int beginLinked(float left, float bottom, float width, float height, int tileSize);

        @Import(name = "m3ds_terrain_linked_bottom")
        static native int linkedBottom();

        @Import(name = "m3ds_terrain_linear_free_bytes")
        static native int linearFreeBytes();

        @Import(name = "m3ds_terrain_linked_world_controls")
        static native void linkedWorldControls(float zoom, int follow, float cursorX, float cursorY, int tileSize,
                                               int showCamera);

        @Import(name = "m3ds_terrain_linked_target_footer")
        static native void linkedTargetFooter(Address notice, Address action, int available, int commandMenu);

        @Import(name = "m3ds_terrain_linked_map_controls")
        static native void linkedMapControls(float x, float y, Address pings, int count, int canPing, int editorOverview);

        @Import(name = "m3ds_terrain_linked_editor_footer")
        static native void linkedEditorFooter(Address caption);

        @Import(name = "m3ds_terrain_linked_keyboard")
        static native void linkedKeyboard(Address labels, int selected, int fits);

        @Import(name = "m3ds_terrain_linked_canvas_editor")
        static native void linkedCanvasEditor(Address pixels, int size, Address palette, int colors, int x, int y,
                                              int color, int tool, int grid, int dirty, Address title);

        @Import(name = "m3ds_terrain_linked_tabs")
        static native void linkedTabs(int selected);

        @Import(name = "m3ds_terrain_linked_binding_hint")
        static native void linkedBindingHint(Address hint, int top);

        @Import(name = "m3ds_terrain_linked_world_footer")
        static native void linkedWorldFooter(int tool, int staged, int count, int tools, int hasRecipe, int focus,
                                             int zoomHint, int secondToolPage, int copyAllowed);

        @Import(name = "m3ds_terrain_linked_schematic_footer")
        static native void linkedSchematicFooter(Address title, int count);

        @Import(name = "m3ds_terrain_linked_draft")
        static native void linkedDraft(Address quads, int count);

        @Import(name = "m3ds_terrain_linked_resource_grid")
        static native void linkedResourceGrid(Address values, int count, Address heading, float zoom, Address action);

        @Import(name = "m3ds_terrain_linked_construction_resources")
        static native void linkedConstructionResources(Address values, int count);

        @Import(name = "m3ds_terrain_linked_status_tab")
        static native void linkedStatusTab(Address rows, int count, int page, int pages, int selected, float zoom,
                                           Address details, Address more);

        @Import(name = "m3ds_terrain_linked_alert")
        static native void linkedAlert(Address message, int showText);

        @Import(name = "m3ds_terrain_linked_plan_queue")
        static native void linkedPlanQueue(Address rows, int count, Address title, Address notice, int rowFocus,
                                            int actionFocus, int paused, int builder, int confirming, int confirmFocused);

        @Import(name = "m3ds_terrain_linked_session_icons")
        static native void linkedSessionIcons(Address rows, int count, Address title, Address notice,
                                              int selected, int previous, int next, Address icons);

        @Import(name = "m3ds_terrain_linked_session")
        static native void linkedSession(Address rows, int count, Address title, Address notice, int selected,
                                         int previous, int next, Address confirmation, int confirmFocused, int enabledRows);

        @Import(name = "m3ds_terrain_linked_asset_preview")
        static native void linkedAssetPreview(int id, int width, int height, Address pixels);

        @Import(name = "m3ds_terrain_linked_database")
        static native void linkedDatabase(Address rows, int count, Address heading, int selected, int previous,
                                          int next, int enabledRows, int browser);

        @Import(name = "m3ds_terrain_linked_settings_slider")
        static native void linkedSettingsSlider(Address label, Address display, int amount, int range);

        @Import(name = "m3ds_terrain_linked_campaign_defeat")
        static native void linkedCampaignDefeat(Address title, Address loss, Address proceed);

        @Import(name = "m3ds_terrain_linked_research")
        static native void linkedResearch(Address rows, int count, Address title, int selected, int previous,
                                          int next, int tree, int switchable, int research);

        @Import(name = "m3ds_terrain_linked_build_tab")
        static native void linkedBuildTab(Address ids, int focus, Address category, Address name, Address requirements,
                                          int page, int pages, float zoom, int categoryFocus, int footerFocus, int favourites);

        @Import(name = "m3ds_terrain_draw_unit_build")
        static native int drawUnitBuild(int page, int left, int top, int width, int height,
                                        float x, float y, float drawWidth, float drawHeight, float rotation,
                                        float progress, float r, float g, float b, float alpha, float phase,
                                        int vertexColor);

        @Import(name = "m3ds_terrain_draw")
        static native int draw(int page, int left, int top, int width, int height,
                               float x, float y, float originX, float originY, float drawWidth,
                               float drawHeight, float rotation, int color, int mixColor, int blendMode);

        @Import(name = "m3ds_terrain_draw_solid_quad")
        static native int drawSolidQuad(Address vertices, int offset, int blendMode);

        @Import(name = "m3ds_terrain_draw_textured_quad")
        static native int drawTexturedQuad(int page, int pageWidth, int pageHeight, Address vertices, int offset, int blendMode);

        @Import(name = "m3ds_terrain_draw_canvas")
        static native int drawCanvas(int id, int revision, int width, int height, Address pixels,
                                     float x, float y, float originX, float originY, float drawWidth, float drawHeight,
                                     float rotation, int color, int mixColor, int blendMode);
        @Import(name = "m3ds_terrain_draw_weather_noise")
        static native int drawWeatherNoise(int texture, float x, float y, float width, float height,
                                           float u, float v, float u2, float v2, int tint, int mix, int blendMode);

        @Import(name = "m3ds_terrain_draw_canvas_quad")
        static native int drawCanvasQuad(int id, int revision, int width, int height, Address pixels,
                                         Address vertices, int offset, int blendMode);

        @Import(name = "m3ds_terrain_draw_logic_display")
        static native int drawLogicDisplay(int id, int revision, int width, int height, Address pixels,
                                           Address vertices, int offset, int blendMode);

        @Import(name = "m3ds_terrain_finish_terrain")
        static native void finishTerrain();

        @Import(name = "m3ds_terrain_end")
        static native int end();

        @Import(name = "m3ds_terrain_build_overlay")
        static native int buildOverlay(int column, int row, int block, int rotation, int removing, int tileSize,
                                       int rotatable, int catalogOpen, int configuring, int selectingMine,
                                       int inventoryAction, int commandMode, int selectingControl, int placingSchematic);

        @Import(name = "m3ds_terrain_draw_chat_line")
        static native float drawChatLine(Address text, Address characters, int count, float bottom);

        @Import(name = "m3ds_terrain_draw_chat_keyboard")
        static native int drawChatKeyboard(Address labels);

        @Import(name = "m3ds_terrain_schematic_prompt")
        static native int schematicPrompt(Address text, int capacity, Address hint, int confirm);

        @Import(name = "m3ds_terrain_build_catalog")
        static native int buildCatalog(Address labels, Address icons, int activeRows,
                                       int previous, int next, int catalog);

        @Import(name = "m3ds_terrain_campaign_planet_available")
        static native int campaignPlanetAvailable();

        @Import(name = "m3ds_terrain_draw_campaign_planet")
        static native int drawCampaignPlanet(int planet, Address matrix, Address lighting, Address overlay,
            int vertices, int sectorVertices, Address surface, int faces);

        @Import(name = "m3ds_terrain_draw_campaign_markers")
        static native void drawCampaignMarkers(int planet, Address matrix, Address ids, Address planes, int markers);

        @Import(name = "m3ds_terrain_release_campaign_planet")
        static native void releaseCampaignPlanet();

        @Import(name = "m3ds_terrain_draw_campaign_skybox")
        static native int drawCampaignSkybox(Address camera);

        @Import(name = "m3ds_terrain_draw_campaign_atmosphere")
        static native int drawCampaignAtmosphere(int planet, Address matrix, Address camera, Address atmosphere);

        @Import(name = "m3ds_terrain_draw_campaign_orbits")
        static native int drawCampaignOrbits(Address matrix, Address vertices, int count);

        @Import(name = "m3ds_terrain_draw_objective")
        static native float drawObjective(Address label, Address characters, int count,
                                          int page, int x, int y, int width, int height, float top, Address stockFont);

        @Import(name = "m3ds_terrain_draw_menu_help")
        static native void drawMenuHelp(Address labels, int count);

        @Import(name = "m3ds_terrain_draw_objective_plain")
        static native float drawObjectivePlain(Address label, Address characters, int count,
                                               int page, int x, int y, int width, int height,
                                               float top, Address stockFont);

        @Import(name = "m3ds_terrain_draw_world_message")
        static native int drawWorldMessage(Address label, Address characters, int count, int kind, float opacity);

        @Import(name = "m3ds_terrain_draw_hud_label")
        static native void hudLabel(Address label, Address characters, int count,
                                    float x, float y, float width, float height);

        @Import(name = "m3ds_terrain_draw_hud_sprite")
        static native int hudSprite(int page, int left, int top, int width, int height,
            float x, float y, float drawWidth, float drawHeight, int color);

        @Import(name = "m3ds_terrain_draw_hud_panel")
        static native int hudPanel(float x, float y, float width, float height, int color);

        @Import(name = "m3ds_terrain_draw_hud_line")
        static native void hudLine(float x1, float y1, float x2, float y2, float thickness, int color);

        @Import(name = "m3ds_terrain_draw_objective_at")
        static native float drawObjectiveAt(Address label, Address characters, int count,
                                            int page, int x, int y, int width, int height,
                                            float left, float top, Address stockFont);

        @Import(name = "m3ds_terrain_draw_world_label")
        static native int drawWorldLabel(Address label, Address characters, int count, float x, float y, int flags, float size,
                                         int horizontal, int vertical, int lines);

        @Import(name = "m3ds_terrain_minimap_upload")
        static native void minimapUpload(Address pixels, int width, int height, int fullscreen);

        @Import(name = "m3ds_terrain_minimap_draw")
        static native void minimapDraw(float x, float y, float width, float height, int fullscreen);
    }
}
