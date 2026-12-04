import arc.Core;
import arc.math.Mathf;
import arc.util.Strings;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.entities.units.BuildPlan;
import mindustry.game.Team;
import mindustry.gen.BlockUnitc;
import mindustry.gen.Building;
import mindustry.gen.Groups;
import mindustry.gen.Unit;
import mindustry.type.Category;
import mindustry.type.ItemStack;
import mindustry.world.Block;
import mindustry.world.Build;
import mindustry.world.Tile;
import port.input.Arm11HidInput;
import port.input.SelectGesture;

/** Variant C bottom-screen Command Deck, visual 4x2 Build Selection, camera/zoom, and D-pad cursor. */
final class VariantCDeck {
    static final int BUILD_PAGE_SIZE = 8;
    static final int GRID_X = 40;
    static final int GRID_Y = 42;
    static final int GRID_W = 240;
    static final int GRID_H = 144;

    // libctru KEY_* bits from Arm11HidInput.
    private static final int KEY_A = 1 << 0;
    private static final int KEY_B = 1 << 1;
    private static final int KEY_DRIGHT = 1 << 4;
    private static final int KEY_DLEFT = 1 << 5;
    private static final int KEY_DUP = 1 << 6;
    private static final int KEY_DDOWN = 1 << 7;
    private static final int KEY_R = 1 << 8;
    private static final int KEY_L = 1 << 9;
    private static final int KEY_TOUCH = 1 << 20;
    private static final int KEY_CSTICK_UP = 1 << 26;
    private static final int KEY_CSTICK_DOWN = 1 << 27;

    interface Actions {
        default void onPause() {}
        default void onWave() {}
        default void onSave() {}
        default void onChat() {}
        default void onToggleMap() {}
        default boolean isMapOpen() { return false; }
        default boolean isOffline() { return true; }
    }

    private final SelectGesture selectGesture = new SelectGesture();
    private final byte[] tacticalPixels = new byte[80 * 48 * 4];
    private int lastTacLeft = Integer.MIN_VALUE;
    private int lastTacBottom = Integer.MIN_VALUE;
    private int lastTacW = -1;
    private int lastTacH = -1;
    private int tacFrameCounter;

    private boolean cameraFollow = true;
    private float freeCamX = -1f, freeCamY = -1f;
    private boolean cursorActive;
    private boolean touchDownInGrid;
    private int lastDpadDir;
    private long dpadRepeatAt;
    private int catalogFocus;
    private String transientHint;
    private long hintUntilNs;

    boolean cameraFollow() { return cameraFollow; }
    float freeCamX() { return freeCamX; }
    float freeCamY() { return freeCamY; }

    boolean usesDpad(UpstreamLiveBuildControls controls) {
        return controls.blocksWeaponInput() || cursorActive || controls.removing()
            || controls.configuring() || controls.selectingMine()
            || controls.inventoryAction() != 0 || controls.orders().active()
            || controls.schematics().active();
    }

    void reset() {
        cameraFollow = true;
        freeCamX = freeCamY = -1f;
        cursorActive = false;
        touchDownInGrid = false;
        lastTacLeft = lastTacBottom = Integer.MIN_VALUE;
        lastTacW = lastTacH = -1;
        catalogFocus = 0;
        transientHint = null;
    }

    void setHint(String text) {
        transientHint = text;
        hintUntilNs = System.nanoTime() + 2_000_000_000L;
    }

    /** Updates camera tracking / C-Stick pan from current unit & HID axes. */
    void updateCamera(UpstreamTerrainDrawProbe.Viewport viewport, Unit unit, boolean modalOpen) {
        if (viewport == null || Vars.world == null) return;
        int axes = Arm11HidInput.axes();
        int cstickX = (byte)((axes >> 16) & 0xff);
        int cstickY = (byte)((axes >> 24) & 0xff);
        if (!modalOpen && (Math.abs(cstickX) > 28 || Math.abs(cstickY) > 28)) {
            if (cameraFollow) {
                cameraFollow = false;
                float cx = unit != null ? unit.x() : Vars.player.x();
                float cy = unit != null ? unit.y() : Vars.player.y();
                freeCamX = cx;
                freeCamY = cy;
            }
            float panSpeed = (Vars.tilesize * 0.45f) / Math.max(0.25f, viewport.zoom());
            freeCamX = Mathf.clamp(freeCamX + (cstickX / 127f) * panSpeed, 0f, Vars.world.unitWidth());
            freeCamY = Mathf.clamp(freeCamY + (cstickY / 127f) * panSpeed, 0f, Vars.world.unitHeight());
        }
        float targetX = cameraFollow || freeCamX < 0f ? (unit != null ? unit.x() : Vars.player.x()) : freeCamX;
        float targetY = cameraFollow || freeCamY < 0f ? (unit != null ? unit.y() : Vars.player.y()) : freeCamY;
        viewport.moveTo(
            Math.round(targetX / Vars.tilesize - viewport.width() / 2f),
            Math.round(targetY / Vars.tilesize - viewport.height() / 2f));
    }

    /** Processes SelectGesture zoom chords + plain SELECT + deck touch/button input. */
    SelectGesture.Sample processInput(UpstreamLiveBuildControls controls, UpstreamTerrainDrawProbe.Viewport viewport,
                                       Unit unit, boolean modalOpen, Actions actions) {
        int held = Arm11HidInput.held();
        int pressed = Arm11HidInput.pressed();
        int released = Arm11HidInput.released();
        int touch = Arm11HidInput.touch();

        boolean touchPressed = (pressed & KEY_TOUCH) != 0 && touch >= 0;
        boolean touchHeld = (held & KEY_TOUCH) != 0 && touch >= 0;
        boolean touchReleased = (released & KEY_TOUCH) != 0;

        var sample = selectGesture.update(held, pressed, released, !modalOpen, false, touchDownInGrid);
        if (sample.dragBlocksZoom()) {
            setHint("Release drag to zoom");
        } else if (sample.zoomStep() != 0 && viewport != null) {
            viewport.stepZoom(sample.zoomStep());
            System.out.println("UPSTREAM_CAMERA_ZOOM zoom=" + viewport.zoom()
                + " span=" + viewport.width() + "x" + viewport.height());
        }

        // Also support C-Stick up/down zoom if not panning? Wait: keep legacy C-stick up/down key bits only if CStick zoom is pressed,
        // or let Select+L/R and bottom Z+/Z- handle zoom while C-Stick pans!
        //Wait: keep UpstreamLiveBuildControls.ZOOM_IN_PRESSED/OUT_PRESSED working if C-Stick is tapped briefly? No, C-Stick pans!
        if (modalOpen) {
            touchDownInGrid = false;
            return sample;
        }

        var catalog = controls.catalog();
        var config = controls.buildingConfig();
        var inventory = controls.inventory();
        var commandMenu = controls.orders().menu();
        var schematics = controls.schematics();

        // 1. Sub-modals (Config / Inventory / Command Menu / Schematics Picker)
        if (schematics.isOpen() || commandMenu.isOpen() || config.isOpen() || inventory.isOpen()) {
            if ((pressed & KEY_B) != 0) {
                if (schematics.isOpen()) schematics.cancel();
                else if (commandMenu.isOpen()) commandMenu.close();
                else if (config.isOpen()) config.close();
                else if (inventory.isOpen()) inventory.close();
                VariantCTheme.playClick();
            } else if (touchPressed) {
                int tx = touch & 0xffff, ty = touch >>> 16;
                if (schematics.isOpen()) schematics.tap(tx, ty);
                else if (commandMenu.isOpen()) controls.orders().tapMenu(tx, ty);
                else if (config.isOpen()) config.tap(tx, ty);
                else if (inventory.isOpen()) inventory.tap(tx, ty);
                VariantCTheme.playClick();
            }
            return sample;
        }

        // 2. Variant C 4x2 Visual Build Catalog
        if (catalog.isOpen()) {
            handleBuildCatalogInput(controls, catalog, sample.pressed(), touchPressed ? touch : -1);
            return sample;
        }

        // 3. World Command Deck
        if (touchPressed) {
            int tx = touch & 0xffff, ty = touch >>> 16;
            if (handleDeckTouch(controls, viewport, unit, tx, ty, actions)) {
                VariantCTheme.playClick();
                return sample;
            }
            if (hitGrid(viewport, tx, ty) != null) {
                touchDownInGrid = true;
                int[] tile = hitGrid(viewport, tx, ty);
                controls.tapWorldTile(unit, tile[0], tile[1]);
                cursorActive = true;
                return sample;
            }
        } else if (touchHeld && touchDownInGrid) {
            int tx = touch & 0xffff, ty = touch >>> 16;
            int[] tile = hitGrid(viewport, tx, ty);
            if (tile != null && controls.orders().active()) {
                controls.tapWorldTile(unit, tile[0], tile[1]);
            }
        } else if (touchReleased) {
            if (touchDownInGrid) {
                touchDownInGrid = false;
                controls.releaseWorldDrag();
            }
        }

        // Physical button controls on World Deck (respecting SelectGesture suppression).
        int cleanPressed = sample.pressed();
        if ((cleanPressed & KEY_R) != 0) {
            if (controls.orders().active()) {
                controls.orders().toggleQueue();
            } else if (controls.schematics().active()) {
                controls.schematics().rotate(unit);
            } else if (cursorActive && controls.block().rotate && !controls.removing() && !controls.configuring()
                    && !controls.selectingMine() && controls.inventoryAction() == 0 && !controls.selectingControl()) {
                controls.rotateBlock();
            } else {
                actions.onToggleMap();
            }
        }
        if ((cleanPressed & KEY_B) != 0) {
            if (controls.schematics().active()) {
                controls.schematics().cancel();
            } else if (controls.isLinking()) {
                controls.buildingConfig().close();
            } else if (controls.orders().active()) {
                controls.toggleCommandTool();
            } else if (controls.selectingControl()) {
                controls.toggleControlTool();
            } else if (controls.configuring() || controls.selectingMine() || controls.inventoryAction() != 0 || controls.removing()) {
                controls.clearToolModes();
            } else {
                controls.toggleRemovalTool();
            }
        }
        if ((cleanPressed & KEY_A) != 0) {
            if (controls.selectingControl()) {
                controls.releaseControlTool();
            } else {
                if (controls.cursorX() < 0 && unit != null) {
                    controls.setCursorTile(unit.tileX() + 2, unit.tileY());
                }
                controls.placeAtCursor(unit);
            }
        }
        handleDpadCursor(controls, viewport, unit, held, cleanPressed);
        return sample;
    }

    private void handleDpadCursor(UpstreamLiveBuildControls controls, UpstreamTerrainDrawProbe.Viewport viewport,
                                  Unit unit, int held, int pressed) {
        // Only step cursor with D-pad when an active tool/cursor mode is selected so normal play
        // preserves D-pad unit movement for existing tests and handheld convenience.
        boolean cursorTool = cursorActive || controls.removing() || controls.configuring()
            || controls.selectingMine() || controls.inventoryAction() != 0
            || controls.orders().active() || controls.schematics().active();
        if (!cursorTool || viewport == null || Vars.world == null) return;

        int dx = ((held & KEY_DRIGHT) != 0 ? 1 : 0) - ((held & KEY_DLEFT) != 0 ? 1 : 0);
        int dy = ((held & KEY_DUP) != 0 ? 1 : 0) - ((held & KEY_DDOWN) != 0 ? 1 : 0);
        int packed = (dx + 2) * 10 + (dy + 2);
        long now = System.nanoTime();
        boolean step = false;
        if (dx == 0 && dy == 0) {
            lastDpadDir = 0;
            return;
        }
        boolean fresh = (pressed & (KEY_DRIGHT | KEY_DLEFT | KEY_DUP | KEY_DDOWN)) != 0 || packed != lastDpadDir;
        if (fresh) {
            step = true;
            lastDpadDir = packed;
            dpadRepeatAt = now + 260_000_000L;
        } else if (now >= dpadRepeatAt) {
            step = true;
            dpadRepeatAt = now + 75_000_000L;
        }
        if (step) {
            int cx = controls.cursorX() < 0 ? (unit != null ? unit.tileX() : viewport.left + viewport.width() / 2) : controls.cursorX();
            int cy = controls.cursorY() < 0 ? (unit != null ? unit.tileY() : viewport.bottom + viewport.height() / 2) : controls.cursorY();
            controls.setCursorTile(cx + dx, cy + dy);
        }
    }

    private void handleBuildCatalogInput(UpstreamLiveBuildControls controls, UpstreamBuildMenu catalog,
                                         int pressed, int touch) {
        var entries = catalog.entries();
        int pageOffset = catalog.page() * BUILD_PAGE_SIZE;
        int onPage = Math.max(0, Math.min(BUILD_PAGE_SIZE, entries.size - pageOffset));
        catalogFocus = Math.max(0, Math.min(Math.max(0, onPage - 1), catalogFocus));

        if ((pressed & KEY_B) != 0) {
            catalog.close();
            VariantCTheme.playClick();
            return;
        }
        if ((pressed & KEY_L) != 0) {
            catalog.stepCategory(-1, BUILD_PAGE_SIZE);
            catalogFocus = 0;
            VariantCTheme.playClick();
            return;
        }
        if ((pressed & KEY_R) != 0) {
            catalog.stepCategory(1, BUILD_PAGE_SIZE);
            catalogFocus = 0;
            VariantCTheme.playClick();
            return;
        }
        if ((pressed & KEY_DLEFT) != 0 && catalogFocus > 0) { catalogFocus--; VariantCTheme.playClick(); }
        if ((pressed & KEY_DRIGHT) != 0 && catalogFocus + 1 < onPage) { catalogFocus++; VariantCTheme.playClick(); }
        if ((pressed & KEY_DUP) != 0 && catalogFocus >= 4) { catalogFocus -= 4; VariantCTheme.playClick(); }
        if ((pressed & KEY_DDOWN) != 0 && catalogFocus + 4 < onPage) { catalogFocus += 4; VariantCTheme.playClick(); }

        if ((pressed & KEY_A) != 0 && pageOffset + catalogFocus < entries.size) {
            var chosen = entries.get(pageOffset + catalogFocus);
            controls.selectBlock(chosen);
            catalog.close();
            cursorActive = true;
            System.out.println("UPSTREAM_CATALOG_SELECTED " + chosen.name);
            VariantCTheme.playClick();
            return;
        }

        if (touch < 0) return;
        int x = touch & 0xffff, y = touch >>> 16;
        // Category strip: y=2..30
        if (y >= 2 && y <= 32) {
            if (x < 32) {
                catalog.stepCategory(-1, BUILD_PAGE_SIZE);
                catalogFocus = 0;
                VariantCTheme.playClick();
            } else if (x >= 288) {
                catalog.stepCategory(1, BUILD_PAGE_SIZE);
                catalogFocus = 0;
                VariantCTheme.playClick();
            } else {
                var cats = catalog.availableCategories();
                int vis = Math.min(5, cats.size);
                if (vis > 0) {
                    int currentIdx = Math.max(0, cats.indexOf(catalog.category(), true));
                    int first = Math.max(0, Math.min(cats.size - vis, currentIdx - vis / 2));
                    float pillW = 252f / vis;
                    int hit = (int)((x - 34f) / pillW);
                    if (hit >= 0 && hit < vis) {
                        catalog.setCategory(cats.get(first + hit), BUILD_PAGE_SIZE);
                        catalogFocus = 0;
                        VariantCTheme.playClick();
                    }
                }
            }
            return;
        }
        // 4 x 2 Grid: x=6..314, y=34..166
        if (x >= 6 && x < 314 && y >= 34 && y < 166) {
            int col = (x - 6) / 78;
            int row = (y - 34) / 68;
            if (col >= 0 && col < 4 && row >= 0 && row < 2) {
                int slot = row * 4 + col;
                int idx = pageOffset + slot;
                if (idx < entries.size) {
                    var chosen = entries.get(idx);
                    controls.selectBlock(chosen);
                    catalog.close();
                    cursorActive = true;
                    System.out.println("UPSTREAM_CATALOG_SELECTED " + chosen.name);
                    VariantCTheme.playClick();
                }
            }
            return;
        }
        // Footer: y=210..238
        if (y >= 210 && y <= 238) {
            if (x < 78 && catalog.page() > 0) {
                catalog.setPage(catalog.page() - 1, BUILD_PAGE_SIZE);
                catalogFocus = 0;
                VariantCTheme.playClick();
            } else if (x >= 242) {
                catalog.close();
                VariantCTheme.playClick();
            } else if (x >= 80 && x < 240) {
                if (x >= 180 && catalog.page() + 1 < catalog.pageCount(BUILD_PAGE_SIZE)) {
                    catalog.setPage(catalog.page() + 1, BUILD_PAGE_SIZE);
                    catalogFocus = 0;
                    VariantCTheme.playClick();
                } else if (pageOffset + catalogFocus < entries.size) {
                    var chosen = entries.get(pageOffset + catalogFocus);
                    controls.selectBlock(chosen);
                    catalog.close();
                    cursorActive = true;
                    System.out.println("UPSTREAM_CATALOG_SELECTED " + chosen.name);
                    VariantCTheme.playClick();
                }
            }
        }
    }

    private boolean handleDeckTouch(UpstreamLiveBuildControls controls, UpstreamTerrainDrawProbe.Viewport viewport,
                                    Unit unit, int x, int y, Actions actions) {
        // 1. Top Action Strip: y=2..36
        if (y >= 2 && y <= 37) {
            if (x >= 3 && x < 68) {
                controls.selectBlock(controls.shortcut(0));
                cursorActive = true;
                return true;
            }
            if (x >= 70 && x < 135) {
                controls.selectBlock(controls.shortcut(1));
                cursorActive = true;
                return true;
            }
            if (x >= 137 && x < 200) {
                controls.openCatalogTool(BUILD_PAGE_SIZE);
                catalogFocus = 0;
                return true;
            }
            if (x >= 202 && x < 241) {
                if (controls.orders().active()) controls.orders().toggleQueue();
                else if (controls.schematics().active()) controls.schematics().rotate(unit);
                else controls.rotateBlock();
                return true;
            }
            if (x >= 243 && x < 282) {
                if (controls.schematics().active()) controls.schematics().cancel();
                else if (controls.orders().active()) controls.toggleCommandTool();
                else controls.toggleRemovalTool();
                return true;
            }
            if (x >= 284) {
                actions.onPause();
                return true;
            }
            return true;
        }

        // 2. Left Tool Dock: x=3..38, y=42..185
        if (x >= 2 && x <= 39 && y >= 40 && y <= 186) {
            int row = (y - 42) / 36;
            if (controls.orders().active()) {
                switch (row) {
                    case 0 -> controls.orders().openMenu(false);
                    case 1 -> controls.orders().openMenu(true);
                    case 2 -> controls.orders().toggleQueue();
                    case 3 -> controls.toggleCommandTool();
                }
                return true;
            }
            switch (row) {
                case 0 -> controls.toggleMineTool();
                case 1 -> controls.toggleConfigTool();
                case 2 -> controls.toggleInventoryTool(1);
                case 3 -> controls.toggleInventoryTool(2);
            }
            return true;
        }

        // 3. Right Tool Dock: x=282..317, y=42..185
        if (x >= 281 && x <= 318 && y >= 40 && y <= 186) {
            int row = (y - 42) / 36;
            switch (row) {
                case 0 -> controls.toggleCommandTool();
                case 1 -> {
                    if (controls.selectingControl() || unit instanceof BlockUnitc) controls.releaseControlTool();
                    else controls.toggleControlTool();
                }
                case 2 -> controls.openSchematicsTool();
                case 3 -> actions.onToggleMap();
            }
            return true;
        }

        // 4. Bottom Footer Row 2 (Camera, Zoom, Wave/Chat, Save/Place): y=214..239
        if (y >= 214) {
            if (x >= 3 && x < 87) {
                cameraFollow = !cameraFollow;
                if (cameraFollow) {
                    freeCamX = freeCamY = -1f;
                } else if (unit != null) {
                    freeCamX = unit.x();
                    freeCamY = unit.y();
                }
                return true;
            }
            if (x >= 89 && x < 122 && viewport != null) {
                viewport.stepZoom(-1);
                System.out.println("UPSTREAM_CAMERA_ZOOM zoom=" + viewport.zoom()
                    + " span=" + viewport.width() + "x" + viewport.height());
                return true;
            }
            if (x >= 123 && x < 164 && viewport != null) {
                viewport.setZoom(1f);
                System.out.println("UPSTREAM_CAMERA_ZOOM zoom=" + viewport.zoom()
                    + " span=" + viewport.width() + "x" + viewport.height());
                return true;
            }
            if (x >= 165 && x < 198 && viewport != null) {
                viewport.stepZoom(1);
                System.out.println("UPSTREAM_CAMERA_ZOOM zoom=" + viewport.zoom()
                    + " span=" + viewport.width() + "x" + viewport.height());
                return true;
            }
            if (x >= 200 && x < 258) {
                if (actions.isOffline()) actions.onWave();
                else actions.onChat();
                return true;
            }
            if (x >= 260) {
                if (actions.isOffline() && !cursorActive && !controls.schematics().active()) {
                    actions.onSave();
                } else {
                    if (controls.cursorX() < 0 && unit != null) {
                        controls.setCursorTile(unit.tileX() + 2, unit.tileY());
                    }
                    controls.placeAtCursor(unit);
                }
                return true;
            }
            return true;
        }

        // Row 1 Inspector Strip (y=188..213) consumes touch without leaking to world.
        return y >= 188;
    }

    private int[] hitGrid(UpstreamTerrainDrawProbe.Viewport viewport, int x, int y) {
        if (viewport == null || x < GRID_X || x >= GRID_X + GRID_W || y < GRID_Y || y >= GRID_Y + GRID_H) {
            return null;
        }
        int gx = Math.min(viewport.width() - 1, (x - GRID_X) * viewport.width() / GRID_W);
        int gy = Math.min(viewport.height() - 1, (y - GRID_Y) * viewport.height() / GRID_H);
        return new int[]{viewport.left + gx, viewport.bottom + viewport.height() - 1 - gy};
    }

    /** Renders the top-screen world cursor/footprint overlay when placing or editing. */
    void drawTopWorldCursor(UpstreamTerrainRenderProbe target, UpstreamLiveBuildControls controls,
                            UpstreamTerrainDrawProbe.Viewport viewport, Unit unit) {
        if (viewport == null || Vars.world == null || controls.catalog().isOpen()
                || controls.buildingConfig().isOpen() || controls.inventory().isOpen()
                || controls.orders().menu().isOpen() || controls.schematics().isOpen()) return;
        int cx = controls.cursorX();
        int cy = controls.cursorY();
        if (cx < 0 || cy < 0) return;
        if (!cursorActive && !controls.removing() && !controls.configuring()
                && !controls.selectingMine() && controls.inventoryAction() == 0 && !controls.selectingControl()) {
            return;
        }
        var block = controls.block();
        int size = controls.removing() || controls.configuring() || controls.selectingMine()
            || controls.inventoryAction() != 0 || controls.selectingControl() ? 1 : block.size;
        int low = (size - 1) / 2;
        int leftTile = cx - low;
        int bottomTile = cy - low;

        float tileW = 400f / viewport.width();
        float tileH = 240f / viewport.height();
        float sx = (leftTile - viewport.left) * tileW;
        float sy = (viewport.bottom + viewport.height() - (bottomTile + size)) * tileH;
        float sw = size * tileW;
        float sh = size * tileH;
        if (sx + sw <= 0f || sx >= 400f || sy + sh <= 0f || sy >= 240f) return;

        int border = VariantCTheme.BORDER_AMBER;
        if (controls.removing()) {
            border = VariantCTheme.BORDER_RED;
        } else if (controls.configuring() || controls.selectingControl()) {
            border = VariantCTheme.BORDER_CYAN;
        } else if (controls.selectingMine()) {
            border = VariantCTheme.BORDER_GREEN;
        } else if (unit != null) {
            boolean ok = new BuildPlan(cx, cy, controls.rotation(), block).placeable(unit.team());
            border = ok ? VariantCTheme.BORDER_GREEN : VariantCTheme.BORDER_RED;
        }
        target.uiBox(sx, sy, sw, sh, 0, border, 0);
        if (sw >= 6f && sh >= 6f) {
            target.uiBox(sx + 1f, sy + 1f, sw - 2f, sh - 2f, 0, border, 0);
        }
    }

    /** Renders the 320x240 bottom screen for Variant C gameplay (Deck or Build Grid or Submenus). */
    void drawBottom(UpstreamTerrainRenderProbe target, UpstreamLiveBuildControls controls,
                    UpstreamTerrainDrawProbe.Viewport viewport, Unit unit, Actions actions) {
        var catalog = controls.catalog();
        var config = controls.buildingConfig();
        var inventory = controls.inventory();
        var commandMenu = controls.orders().menu();
        var schematics = controls.schematics();

        target.uiBeginScreen(VariantCTheme.BOTTOM_SCREEN, VariantCTheme.BG_DEEP);

        if (schematics.isOpen()) {
            target.buildCatalogRows(schematics.labels(), schematics.icons(), 0,
                schematics.previousPage(), schematics.nextPage(), UpstreamTerrainRenderProbe.SCHEMATIC_CATALOG);
            return;
        }
        if (commandMenu.isOpen()) {
            target.buildCatalogRows(commandMenu.labels(), commandMenu.icons(), controls.orders().activeMenuRows(),
                commandMenu.previous(), commandMenu.next(),
                commandMenu.stances() ? UpstreamTerrainRenderProbe.STANCE_CATALOG : UpstreamTerrainRenderProbe.COMMAND_CATALOG);
            return;
        }
        if (config.isOpen()) {
            target.buildCatalog(config.labels(), config.iconIds(), config.selectedRow(),
                config.previousPage(), config.nextPage(),
                config.reconstructorCommands() ? UpstreamTerrainRenderProbe.COMMAND_CATALOG
                    : config.unitPlans() ? UpstreamTerrainRenderProbe.UNIT_CATALOG
                    : config.blockPlans() ? UpstreamTerrainRenderProbe.BLOCK_CATALOG
                    : UpstreamTerrainRenderProbe.ITEM_CATALOG);
            return;
        }
        if (inventory.isOpen()) {
            target.buildCatalog(inventory.labels(), inventory.iconIds(), -1,
                inventory.previousPage(), inventory.nextPage(), UpstreamTerrainRenderProbe.ITEM_CATALOG);
            return;
        }
        if (catalog.isOpen()) {
            drawBuildSelectionGrid(target, controls, catalog);
            return;
        }

        drawCommandDeck(target, controls, viewport, unit, actions);
    }

    private void drawBuildSelectionGrid(UpstreamTerrainRenderProbe target, UpstreamLiveBuildControls controls,
                                        UpstreamBuildMenu catalog) {
        // 1. Category Strip (y=2..30)
        target.uiBox(3f, 2f, 28f, 28f, VariantCTheme.BG_CARD, VariantCTheme.BORDER_SUBTLE, 0);
        VariantCTheme.drawText(target, "<", 17f, 8f, 22f, 0.64f, VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_PRIMARY);
        target.uiBox(289f, 2f, 28f, 28f, VariantCTheme.BG_CARD, VariantCTheme.BORDER_SUBTLE, 0);
        VariantCTheme.drawText(target, ">", 303f, 8f, 22f, 0.64f, VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_PRIMARY);

        var cats = catalog.availableCategories();
        int vis = Math.min(5, cats.size);
        if (vis > 0) {
            int currentIdx = Math.max(0, cats.indexOf(catalog.category(), true));
            int first = Math.max(0, Math.min(cats.size - vis, currentIdx - vis / 2));
            float pillW = (252f - (vis - 1) * 2f) / vis;
            for (int i = 0; i < vis; i++) {
                var cat = cats.get(first + i);
                boolean active = cat == catalog.category();
                float px = 34f + i * (pillW + 2f);
                target.uiBox(px, 2f, pillW, 28f,
                    active ? VariantCTheme.BG_ACTIVE_AMBER : VariantCTheme.BG_CARD,
                    active ? VariantCTheme.BORDER_AMBER : VariantCTheme.BORDER_SUBTLE, 0);
                String catName = shortCategory(cat);
                VariantCTheme.drawText(target, catName, px + pillW * 0.5f, 9f, pillW - 4f, 0.50f,
                    VariantCTheme.ALIGN_CENTER, active ? VariantCTheme.TEXT_AMBER : VariantCTheme.TEXT_PRIMARY);
            }
        }

        // 2. 4 x 2 Block Grid (y=34..166)
        var entries = catalog.entries();
        int pageOffset = catalog.page() * BUILD_PAGE_SIZE;
        var core = Vars.player != null && Vars.player.team() != null ? Vars.player.team().core() : null;
        Block currentBlock = controls.block();
        int onPage = Math.max(0, Math.min(BUILD_PAGE_SIZE, entries.size - pageOffset));
        catalogFocus = Math.max(0, Math.min(Math.max(0, onPage - 1), catalogFocus));

        for (int slot = 0; slot < BUILD_PAGE_SIZE; slot++) {
            int idx = pageOffset + slot;
            if (idx >= entries.size) break;
            var block = entries.get(idx);
            int col = slot % 4, row = slot / 4;
            float cx = 6f + col * 78f;
            float cy = 34f + row * 68f;
            boolean focused = slot == catalogFocus;
            boolean selected = block == currentBlock;
            boolean affordable = canAfford(block, core);

            int fill = focused ? VariantCTheme.BG_ACTIVE_AMBER
                : selected ? VariantCTheme.BG_ACTIVE_CYAN : VariantCTheme.BG_CARD;
            int border = focused ? VariantCTheme.BORDER_AMBER
                : !affordable ? VariantCTheme.BORDER_RED
                : selected ? VariantCTheme.BORDER_CYAN : VariantCTheme.BORDER_SUBTLE;
            target.uiBox(cx, cy, 74f, 62f, fill, border, focused ? VariantCTheme.BORDER_AMBER : 0);

            target.uiCatalogIcon(VariantCTheme.CATALOG_BLOCK, block.id, cx + 21f, cy + 5f, 32f,
                affordable ? -1 : VariantCTheme.abgr(255, 160, 150, 220));
            String name = Strings.stripColors(block.localizedName == null ? block.name : block.localizedName)
                .replace(" Conveyor", " Conv.")
                .replace(" Processor", " Proc.")
                .replace(" Generator", " Gen.");
            VariantCTheme.drawText(target, name, cx + 37f, cy + 42f, 68f, 0.52f,
                VariantCTheme.ALIGN_CENTER, focused ? VariantCTheme.TEXT_AMBER
                    : affordable ? VariantCTheme.TEXT_PRIMARY : VariantCTheme.TEXT_RED);
            if (block.size > 1) {
                VariantCTheme.drawText(target, block.size + "x" + block.size, cx + 70f, cy + 3f, 20f, 0.48f,
                    VariantCTheme.ALIGN_RIGHT, VariantCTheme.TEXT_MUTED);
            }
        }

        // 3. Focused Block Inspector & Resource Costs (y=170..206)
        target.uiBox(6f, 170f, 308f, 36f, VariantCTheme.BG_PANEL, VariantCTheme.BORDER_SUBTLE, VariantCTheme.BORDER_AMBER);
        if (pageOffset + catalogFocus < entries.size) {
            Block info = entries.get(pageOffset + catalogFocus);
            target.uiCatalogIcon(VariantCTheme.CATALOG_BLOCK, info.id, 12f, 176f, 24f, -1);
            String fullName = Strings.stripColors(info.localizedName == null ? info.name : info.localizedName);
            VariantCTheme.drawText(target, fullName + " (" + info.size + "x" + info.size + ")",
                42f, 173f, 264f, 0.56f, VariantCTheme.ALIGN_LEFT, VariantCTheme.TEXT_AMBER);

            float costX = 42f;
            ItemStack[] req = info.requirements;
            if (req == null || req.length == 0) {
                VariantCTheme.drawText(target, "Free / Sandbox", costX, 190f, 140f, 0.48f,
                    VariantCTheme.ALIGN_LEFT, VariantCTheme.TEXT_GREEN);
            } else {
                for (int i = 0; i < req.length && costX + 52f <= 310f; i++) {
                    var stack = req[i];
                    boolean ok = Vars.state.rules.infiniteResources || (core != null && core.items.get(stack.item) >= stack.amount);
                    target.uiCatalogIcon(VariantCTheme.CATALOG_ITEM, stack.item.id, costX, 189f, 13f, -1);
                    VariantCTheme.drawText(target, String.valueOf(stack.amount), costX + 15f, 190f, 36f, 0.50f,
                        VariantCTheme.ALIGN_LEFT, ok ? VariantCTheme.TEXT_GREEN : VariantCTheme.TEXT_RED);
                    costX += 50f;
                }
            }
        }

        // 4. Footer (y=210..238)
        int pages = catalog.pageCount(BUILD_PAGE_SIZE);
        boolean hasPrev = catalog.page() > 0;
        boolean hasNext = catalog.page() + 1 < pages;
        target.uiBox(6f, 210f, 70f, 28f,
            hasPrev ? VariantCTheme.BG_CARD : VariantCTheme.BG_CARD_ALT,
            VariantCTheme.BORDER_SUBTLE, 0);
        VariantCTheme.drawText(target, "< Prev", 41f, 217f, 62f, 0.54f, VariantCTheme.ALIGN_CENTER,
            hasPrev ? VariantCTheme.TEXT_PRIMARY : VariantCTheme.TEXT_MUTED);

        target.uiBox(80f, 210f, 96f, 28f, VariantCTheme.BG_ACTIVE_AMBER, VariantCTheme.BORDER_AMBER, 0);
        VariantCTheme.drawText(target, "Place (A)", 128f, 217f, 88f, 0.54f,
            VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_AMBER);

        target.uiBox(180f, 210f, 58f, 28f,
            hasNext ? VariantCTheme.BG_CARD : VariantCTheme.BG_CARD_ALT,
            VariantCTheme.BORDER_SUBTLE, 0);
        VariantCTheme.drawText(target, (catalog.page() + 1) + "/" + pages + " >", 209f, 217f, 52f, 0.50f,
            VariantCTheme.ALIGN_CENTER, hasNext ? VariantCTheme.TEXT_PRIMARY : VariantCTheme.TEXT_MUTED);

        target.uiBox(242f, 210f, 72f, 28f, VariantCTheme.BG_CARD, VariantCTheme.BORDER_SUBTLE, 0);
        VariantCTheme.drawText(target, Core.bundle.get("back") + " (B)", 278f, 217f, 66f, 0.52f,
            VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_PRIMARY);
    }

    private void drawCommandDeck(UpstreamTerrainRenderProbe target, UpstreamLiveBuildControls controls,
                                 UpstreamTerrainDrawProbe.Viewport viewport, Unit unit, Actions actions) {
        Block activeBlock = controls.block();
        Block s0 = controls.shortcut(0);
        Block s1 = controls.shortcut(1);
        boolean neutralTool = !controls.removing() && !controls.configuring() && !controls.selectingMine()
            && controls.inventoryAction() == 0 && !controls.orders().active()
            && !controls.selectingControl() && !controls.schematics().active();
        boolean s0Active = neutralTool && activeBlock == s0;
        boolean s1Active = neutralTool && activeBlock == s1;
        boolean otherBlock = neutralTool && activeBlock != s0 && activeBlock != s1;

        // 1. Top Action Strip (y=2..36)
        drawQuickSlot(target, s0, 3f, 2f, 64f, 34f, s0Active);
        drawQuickSlot(target, s1, 70f, 2f, 64f, 34f, s1Active);

        target.uiBox(137f, 2f, 62f, 34f,
            otherBlock ? VariantCTheme.BG_ACTIVE_AMBER : VariantCTheme.BG_CARD,
            otherBlock ? VariantCTheme.BORDER_AMBER : VariantCTheme.BORDER_AMBER, 0);
        if (otherBlock) {
            target.uiCatalogIcon(VariantCTheme.CATALOG_BLOCK, activeBlock.id, 141f, 8f, 22f, -1);
            VariantCTheme.drawText(target, "BUILD", 180f, 12f, 32f, 0.50f, VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_AMBER);
        } else {
            VariantCTheme.drawText(target, "BUILD", 168f, 12f, 54f, 0.58f, VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_AMBER);
        }

        String rotLabel = controls.orders().active() ? "QUE" : ("R " + rotArrow(controls.rotation()));
        boolean rotHighlight = controls.orders().active() && controls.orders().mode() == 2;
        target.uiBox(202f, 2f, 38f, 34f,
            rotHighlight ? VariantCTheme.BG_ACTIVE_RED : VariantCTheme.BG_CARD,
            rotHighlight ? VariantCTheme.BORDER_RED : VariantCTheme.BORDER_SUBTLE, 0);
        VariantCTheme.drawText(target, rotLabel, 221f, 12f, 34f, 0.52f,
            VariantCTheme.ALIGN_CENTER, rotHighlight ? VariantCTheme.TEXT_RED : VariantCTheme.TEXT_PRIMARY);

        boolean rem = controls.removing();
        target.uiBox(243f, 2f, 38f, 34f,
            rem ? VariantCTheme.BG_ACTIVE_RED : VariantCTheme.BG_CARD,
            rem ? VariantCTheme.BORDER_RED : VariantCTheme.BORDER_SUBTLE, 0);
        VariantCTheme.drawText(target, "DEL", 262f, 12f, 34f, 0.54f,
            VariantCTheme.ALIGN_CENTER, rem ? VariantCTheme.TEXT_RED : VariantCTheme.TEXT_PRIMARY);

        target.uiBox(284f, 2f, 33f, 34f, VariantCTheme.BG_PANEL, VariantCTheme.BORDER_SUBTLE, 0);
        VariantCTheme.drawText(target, actions.isOffline() ? "||" : "MENU", 300.5f, 12f, 29f, 0.52f,
            VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_AMBER);

        // 2. Left Tool Dock (x=3..38, y=42..185)
        if (controls.orders().active()) {
            drawDockButton(target, 3f, 42f, "Unit", false, VariantCTheme.BG_ACTIVE_AMBER, VariantCTheme.BORDER_AMBER);
            drawDockButton(target, 3f, 78f, "Stnc", false, VariantCTheme.BG_ACTIVE_AMBER, VariantCTheme.BORDER_AMBER);
            drawDockButton(target, 3f, 114f, "Que", controls.orders().mode() == 2,
                VariantCTheme.BG_ACTIVE_RED, VariantCTheme.BORDER_RED);
            drawDockButton(target, 3f, 150f, "Exit", false, VariantCTheme.BG_CARD, VariantCTheme.BORDER_SUBTLE);
        } else {
            drawDockButton(target, 3f, 42f, "Mine", controls.selectingMine(),
                VariantCTheme.BG_ACTIVE_GREEN, VariantCTheme.BORDER_GREEN);
            drawDockButton(target, 3f, 78f, "Cfg", controls.configuring(),
                VariantCTheme.BG_ACTIVE_CYAN, VariantCTheme.BORDER_CYAN);
            drawDockButton(target, 3f, 114f, "Item", controls.inventoryAction() == 1,
                VariantCTheme.BG_ACTIVE_AMBER, VariantCTheme.BORDER_AMBER);
            drawDockButton(target, 3f, 150f, "Give", controls.inventoryAction() == 2,
                VariantCTheme.BG_ACTIVE_AMBER, VariantCTheme.BORDER_AMBER);
        }

        // 3. Right Tool Dock (x=282..317, y=42..185)
        boolean cmdActive = controls.orders().active();
        boolean cmdQueue = controls.orders().mode() == 2;
        drawDockButton(target, 282f, 42f, "Cmd", cmdActive,
            cmdQueue ? VariantCTheme.BG_ACTIVE_RED : VariantCTheme.BG_ACTIVE_AMBER,
            cmdQueue ? VariantCTheme.BORDER_RED : VariantCTheme.BORDER_AMBER);
        boolean ctrlActive = controls.selectingControl() || unit instanceof BlockUnitc;
        drawDockButton(target, 282f, 78f, ctrlActive ? "Rel" : "Ctrl", ctrlActive,
            VariantCTheme.BG_ACTIVE_CYAN, VariantCTheme.BORDER_CYAN);
        drawDockButton(target, 282f, 114f, "Schm", controls.schematics().active(),
            VariantCTheme.BG_ACTIVE_AMBER, VariantCTheme.BORDER_AMBER);
        drawDockButton(target, 282f, 150f, "Map", actions.isMapOpen(),
            VariantCTheme.BG_ACTIVE_CYAN, VariantCTheme.BORDER_CYAN);

        // 4. Center 5:3 Interactive Tactical Viewport (x=40..279, y=42..185, 240x144)
        drawTacticalGrid(target, controls, viewport, unit);

        // 5. Bottom Context & Camera Footer (y=190..238)
        drawInspectorFooter(target, controls, viewport, unit, actions);
    }

    private void drawQuickSlot(UpstreamTerrainRenderProbe target, Block block,
                               float x, float y, float w, float h, boolean active) {
        target.uiBox(x, y, w, h,
            active ? VariantCTheme.BG_ACTIVE_AMBER : VariantCTheme.BG_CARD,
            active ? VariantCTheme.BORDER_AMBER : VariantCTheme.BORDER_SUBTLE,
            active ? VariantCTheme.BORDER_AMBER : 0);
        target.uiCatalogIcon(VariantCTheme.CATALOG_BLOCK, block.id, x + (w - 16f) * 0.5f, y + 3f, 16f, -1);
        String label = Strings.stripColors(block.localizedName == null ? block.name : block.localizedName);
        if (label.length() > 10) label = label.substring(0, 9) + ".";
        VariantCTheme.drawText(target, label, x + w * 0.5f, y + 20f, w - 6f, 0.50f,
            VariantCTheme.ALIGN_CENTER, active ? VariantCTheme.TEXT_AMBER : VariantCTheme.TEXT_PRIMARY);
    }

    private void drawDockButton(UpstreamTerrainRenderProbe target, float x, float y,
                                String label, boolean active, int activeFill, int activeBorder) {
        target.uiBox(x, y, 35f, 34f,
            active ? activeFill : VariantCTheme.BG_CARD,
            active ? activeBorder : VariantCTheme.BORDER_SUBTLE, 0);
        VariantCTheme.drawText(target, label, x + 17.5f, y + 11f, 31f, 0.48f,
            VariantCTheme.ALIGN_CENTER, active ? VariantCTheme.TEXT_AMBER : VariantCTheme.TEXT_PRIMARY);
    }

    private void drawTacticalGrid(UpstreamTerrainRenderProbe target, UpstreamLiveBuildControls controls,
                                  UpstreamTerrainDrawProbe.Viewport viewport, Unit unit) {
        target.uiBox(GRID_X - 1f, GRID_Y - 1f, GRID_W + 2f, GRID_H + 2f,
            VariantCTheme.BG_PANEL, VariantCTheme.BORDER_BRIGHT, 0);
        if (viewport == null || Vars.world == null) return;

        int cols = Math.min(80, Math.max(1, viewport.width()));
        int rows = Math.min(48, Math.max(1, viewport.height()));
        boolean moved = viewport.left != lastTacLeft || viewport.bottom != lastTacBottom
            || cols != lastTacW || rows != lastTacH;
        if (moved || ++tacFrameCounter >= 8) {
            tacFrameCounter = 0;
            lastTacLeft = viewport.left;
            lastTacBottom = viewport.bottom;
            lastTacW = cols;
            lastTacH = rows;
            sampleTacticalTiles(viewport.left, viewport.bottom, cols, rows);
            target.uiTacticalUpload(tacticalPixels, cols, rows);
        }
        target.uiTacticalDraw(GRID_X, GRID_Y, GRID_W, GRID_H, cols, rows);

        float tileW = (float)GRID_W / cols;
        float tileH = (float)GRID_H / rows;

        // Draw crisp grid lines when tiles are >= 6px (2x, 1x, 0.5x). Hide at 0.25x (3px) for clarity.
        if (tileW >= 6f) {
            int gridColor = VariantCTheme.abgr(95, 110, 128, 72);
            for (int c = 1; c < cols; c++) {
                target.uiRect(GRID_X + c * tileW, GRID_Y, 1f, GRID_H, gridColor);
            }
            for (int r = 1; r < rows; r++) {
                target.uiRect(GRID_X, GRID_Y + r * tileH, GRID_W, 1f, gridColor);
            }
        }

        // Draw player & visible unit markers.
        if (unit != null) {
            float px = GRID_X + (unit.tileX() - viewport.left + 0.5f) * tileW;
            float py = GRID_Y + (viewport.bottom + rows - 1 - unit.tileY() + 0.5f) * tileH;
            if (px >= GRID_X && px <= GRID_X + GRID_W && py >= GRID_Y && py <= GRID_Y + GRID_H) {
                target.uiRect(px - 3f, py - 1f, 6f, 2f, VariantCTheme.TEXT_PRIMARY);
                target.uiRect(px - 1f, py - 3f, 2f, 6f, VariantCTheme.TEXT_PRIMARY);
            }
        }
        if (Vars.player != null) {
            var viewerTeam = Vars.player.team();
            int drawnUnits = 0;
            for (Unit other : Groups.unit) {
                if (drawnUnits >= 32) break;
                if (other == unit || other.dead || !other.isAdded() || other.inFogTo(viewerTeam)) continue;
                int tx = other.tileX(), ty = other.tileY();
                if (tx < viewport.left || tx >= viewport.left + cols || ty < viewport.bottom || ty >= viewport.bottom + rows) continue;
                float ux = GRID_X + (tx - viewport.left + 0.5f) * tileW;
                float uy = GRID_Y + (viewport.bottom + rows - 1 - ty + 0.5f) * tileH;
                int dotColor = other.team == viewerTeam ? VariantCTheme.BORDER_GREEN : VariantCTheme.BORDER_RED;
                target.uiRect(ux - 2f, uy - 2f, 4f, 4f, dotColor);
                drawnUnits++;
            }
        }

        // Draw cursor / multi-tile footprint preview.
        int cx = controls.cursorX(), cy = controls.cursorY();
        if (cx >= viewport.left && cx < viewport.left + cols && cy >= viewport.bottom && cy < viewport.bottom + rows) {
            var block = controls.block();
            boolean singleCursor = controls.removing() || controls.configuring() || controls.selectingMine()
                || controls.inventoryAction() != 0 || controls.selectingControl() || controls.orders().active();
            int size = singleCursor ? 1 : block.size;
            int low = (size - 1) / 2;
            float fx = GRID_X + (cx - low - viewport.left) * tileW;
            float fy = GRID_Y + (viewport.bottom + rows - (cy - low + size)) * tileH;
            float fw = Math.max(4f, size * tileW);
            float fh = Math.max(4f, size * tileH);
            int color = VariantCTheme.BORDER_AMBER;
            int fill = VariantCTheme.abgr(255, 211, 127, 56);
            if (controls.removing()) {
                color = VariantCTheme.BORDER_RED;
                fill = VariantCTheme.abgr(240, 110, 91, 80);
            } else if (controls.configuring() || controls.selectingControl()) {
                color = VariantCTheme.BORDER_CYAN;
                fill = VariantCTheme.abgr(105, 200, 232, 70);
            } else if (controls.selectingMine()) {
                color = VariantCTheme.BORDER_GREEN;
                fill = VariantCTheme.abgr(132, 217, 162, 70);
            } else if (!controls.orders().active() && unit != null) {
                boolean ok = new BuildPlan(cx, cy, controls.rotation(), block).placeable(unit.team());
                color = ok ? VariantCTheme.BORDER_GREEN : VariantCTheme.BORDER_RED;
                fill = ok ? VariantCTheme.abgr(132, 217, 162, 70) : VariantCTheme.abgr(240, 110, 91, 80);
            }
            target.uiBox(fx, fy, fw, fh, fill, color, 0);
        }
    }

    private void drawInspectorFooter(UpstreamTerrainRenderProbe target, UpstreamLiveBuildControls controls,
                                     UpstreamTerrainDrawProbe.Viewport viewport, Unit unit, Actions actions) {
        // Row 1: Context / Cost / Hovered Tile Inspector (y=190..212)
        target.uiBox(3f, 190f, 314f, 22f, VariantCTheme.BG_PANEL, VariantCTheme.BORDER_SUBTLE, VariantCTheme.BORDER_AMBER);
        String leftMsg;
        int leftColor = VariantCTheme.TEXT_PRIMARY;
        if (transientHint != null && System.nanoTime() < hintUntilNs) {
            leftMsg = transientHint;
            leftColor = VariantCTheme.TEXT_AMBER;
        } else if (controls.isLinking()) {
            leftMsg = "LINK: Tap target building";
            leftColor = VariantCTheme.TEXT_CYAN;
        } else if (controls.configuring()) {
            leftMsg = "CONFIG: Tap building";
            leftColor = VariantCTheme.TEXT_CYAN;
        } else if (controls.selectingMine()) {
            leftMsg = "MINE: Tap ore tile";
            leftColor = VariantCTheme.TEXT_GREEN;
        } else if (controls.inventoryAction() == 1) {
            leftMsg = "ITEMS: Tap storage to take";
            leftColor = VariantCTheme.TEXT_AMBER;
        } else if (controls.inventoryAction() == 2) {
            leftMsg = "GIVE: Tap building to deposit";
            leftColor = VariantCTheme.TEXT_AMBER;
        } else if (controls.orders().active()) {
            leftMsg = controls.orders().mode() == 2 ? "CMD (QUEUE): Tap/Drag" : "CMD: Tap/Drag units";
            leftColor = controls.orders().mode() == 2 ? VariantCTheme.TEXT_RED : VariantCTheme.TEXT_AMBER;
        } else if (controls.selectingControl()) {
            leftMsg = "CTRL: Tap unit/turret";
            leftColor = VariantCTheme.TEXT_CYAN;
        } else if (controls.removing()) {
            leftMsg = "REMOVE: Tap block to break";
            leftColor = VariantCTheme.TEXT_RED;
        } else {
            Block b = controls.block();
            target.uiCatalogIcon(VariantCTheme.CATALOG_BLOCK, b.id, 7f, 193f, 16f, -1);
            String name = Strings.stripColors(b.localizedName == null ? b.name : b.localizedName);
            var core = Vars.player != null && Vars.player.team() != null ? Vars.player.team().core() : null;
            boolean ok = canAfford(b, core);
            leftMsg = "   " + name + costSummary(b);
            leftColor = ok ? VariantCTheme.TEXT_AMBER : VariantCTheme.TEXT_RED;
        }
        VariantCTheme.drawText(target, leftMsg, 10f, 195f, 184f, 0.48f, VariantCTheme.ALIGN_LEFT, leftColor);

        // Right side of Row 1: Cursor / Hovered Tile info
        String tileInfo = "";
        int cx = controls.cursorX(), cy = controls.cursorY();
        if (Vars.world != null && cx >= 0 && cy >= 0 && cx < Vars.world.width() && cy < Vars.world.height()) {
            Tile tile = Vars.world.tile(cx, cy);
            if (tile != null) {
                String what = tile.block() != Blocks.air ? Strings.stripColors(tile.block().localizedName)
                    : tile.overlay() != Blocks.air ? Strings.stripColors(tile.overlay().localizedName)
                    : Strings.stripColors(tile.floor().localizedName);
                tileInfo = cx + "," + cy + " " + what;
            }
        } else if (unit != null) {
            tileInfo = unit.tileX() + "," + unit.tileY();
        }
        if (!tileInfo.isEmpty()) {
            VariantCTheme.drawText(target, tileInfo, 312f, 195f, 114f, 0.46f,
                VariantCTheme.ALIGN_RIGHT, VariantCTheme.TEXT_MUTED);
        }

        // Row 2: Camera Follow/Free, Zoom Controls, Wave/Chat, Save/Place (y=215..238)
        target.uiBox(3f, 215f, 84f, 23f,
            cameraFollow ? VariantCTheme.BG_ACTIVE_CYAN : VariantCTheme.BG_ACTIVE_AMBER,
            cameraFollow ? VariantCTheme.BORDER_CYAN : VariantCTheme.BORDER_AMBER, 0);
        VariantCTheme.drawText(target, cameraFollow ? "Cam:Follow" : "Cam:Free", 45f, 220f, 78f, 0.48f,
            VariantCTheme.ALIGN_CENTER, cameraFollow ? VariantCTheme.TEXT_CYAN : VariantCTheme.TEXT_AMBER);

        float zoom = viewport == null ? 1f : viewport.zoom();
        boolean canZoomOut = zoom > 0.251f;
        boolean canZoomIn = zoom < 1.999f;
        target.uiBox(89f, 215f, 32f, 23f, VariantCTheme.BG_CARD, VariantCTheme.BORDER_SUBTLE, 0);
        VariantCTheme.drawText(target, "Z-", 105f, 220f, 28f, 0.50f, VariantCTheme.ALIGN_CENTER,
            canZoomOut ? VariantCTheme.TEXT_PRIMARY : VariantCTheme.TEXT_MUTED);

        target.uiBox(123f, 215f, 40f, 23f, VariantCTheme.BG_PANEL, VariantCTheme.BORDER_SUBTLE, 0);
        VariantCTheme.drawText(target, formatZoom(zoom), 143f, 220f, 36f, 0.48f,
            VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_AMBER);

        target.uiBox(165f, 215f, 32f, 23f, VariantCTheme.BG_CARD, VariantCTheme.BORDER_SUBTLE, 0);
        VariantCTheme.drawText(target, "Z+", 181f, 220f, 28f, 0.50f, VariantCTheme.ALIGN_CENTER,
            canZoomIn ? VariantCTheme.TEXT_PRIMARY : VariantCTheme.TEXT_MUTED);

        target.uiBox(200f, 215f, 57f, 23f, VariantCTheme.BG_CARD, VariantCTheme.BORDER_SUBTLE, 0);
        VariantCTheme.drawText(target, actions.isOffline() ? "Wave(Y)" : "Chat(Y)", 228.5f, 220f, 52f, 0.48f,
            VariantCTheme.ALIGN_CENTER, VariantCTheme.TEXT_PRIMARY);

        boolean showSave = actions.isOffline() && !cursorActive && !controls.schematics().active();
        target.uiBox(260f, 215f, 57f, 23f,
            showSave ? VariantCTheme.BG_CARD : VariantCTheme.BG_ACTIVE_AMBER,
            showSave ? VariantCTheme.BORDER_SUBTLE : VariantCTheme.BORDER_AMBER, 0);
        VariantCTheme.drawText(target, showSave ? "Save" : "Place(A)", 288.5f, 220f, 52f, 0.48f,
            VariantCTheme.ALIGN_CENTER, showSave ? VariantCTheme.TEXT_PRIMARY : VariantCTheme.TEXT_AMBER);
    }

    private void sampleTacticalTiles(int left, int bottom, int cols, int rows) {
        Team viewer = Vars.player == null ? Team.sharded : Vars.player.team();
        for (int row = 0; row < rows; row++) {
            int ty = bottom + row;
            for (int col = 0; col < cols; col++) {
                int tx = left + col;
                int idx = (row * cols + col) * 4;
                if (tx < 0 || ty < 0 || tx >= Vars.world.width() || ty >= Vars.world.height()) {
                    tacticalPixels[idx] = 12;
                    tacticalPixels[idx + 1] = 15;
                    tacticalPixels[idx + 2] = 20;
                    tacticalPixels[idx + 3] = (byte)255;
                    continue;
                }
                Tile tile = Vars.world.tile(tx, ty);
                int rgba = 0x1a2028ff;
                if (tile != null) {
                    if (tile.build != null && !tile.build.inFogTo(viewer)) {
                        rgba = tile.team() == viewer ? 0xffd37fff
                            : tile.team() == Team.derelict ? 0x808a96ff : 0xf06e5bff;
                    } else if (tile.block() != Blocks.air) {
                        rgba = tile.block().mapColor.rgba8888();
                    } else if (tile.overlay() != Blocks.air && tile.overlay().itemDrop != null) {
                        rgba = tile.overlay().itemDrop.color.rgba8888();
                    } else {
                        int floor = tile.floor().mapColor.rgba8888();
                        // Slightly dim terrain floor so buildings, ores, and cursor pop on touch screen.
                        int r = ((floor >>> 24) & 0xff) * 2 / 3;
                        int g = ((floor >>> 16) & 0xff) * 2 / 3;
                        int b = ((floor >>> 8) & 0xff) * 2 / 3;
                        rgba = (r << 24) | (g << 16) | (b << 8) | 0xff;
                    }
                }
                tacticalPixels[idx] = (byte)((rgba >>> 24) & 0xff);
                tacticalPixels[idx + 1] = (byte)((rgba >>> 16) & 0xff);
                tacticalPixels[idx + 2] = (byte)((rgba >>> 8) & 0xff);
                tacticalPixels[idx + 3] = (byte)255;
            }
        }
    }

    private static boolean canAfford(Block block, mindustry.world.blocks.storage.CoreBlock.CoreBuild core) {
        if (Vars.state.rules.infiniteResources) return true;
        if (block.requirements == null || block.requirements.length == 0) return true;
        if (core == null) return false;
        for (var stack : block.requirements) {
            if (core.items.get(stack.item) < stack.amount) return false;
        }
        return true;
    }

    private static String costSummary(Block block) {
        if (block.requirements == null || block.requirements.length == 0) return "";
        var sb = new StringBuilder(" · ");
        for (int i = 0; i < Math.min(2, block.requirements.length); i++) {
            if (i > 0) sb.append(' ');
            var s = block.requirements[i];
            sb.append(s.amount).append(' ').append(shortItem(s.item.name));
        }
        return sb.toString();
    }

    private static String shortItem(String name) {
        return switch (name) {
            case "copper" -> "Cu";
            case "lead" -> "Pb";
            case "metaglass" -> "Mg";
            case "graphite" -> "Gr";
            case "sand" -> "Sd";
            case "coal" -> "Cl";
            case "titanium" -> "Ti";
            case "thorium" -> "Th";
            case "scrap" -> "Sc";
            case "silicon" -> "Si";
            case "plastanium" -> "Pl";
            case "phase-fabric" -> "Ph";
            case "surge-alloy" -> "Sg";
            case "beryllium" -> "Be";
            case "tungsten" -> "W";
            case "oxide" -> "Ox";
            case "carbide" -> "Cb";
            default -> name.length() > 3 ? name.substring(0, 3) : name;
        };
    }

    private static String shortCategory(Category cat) {
        return switch (cat) {
            case turret -> "Turret";
            case production -> "Drill";
            case distribution -> "Belt";
            case liquid -> "Liquid";
            case power -> "Power";
            case defense -> "Wall";
            case crafting -> "Craft";
            case units -> "Unit";
            case effect -> "Effect";
            case logic -> "Logic";
        };
    }

    private static String rotArrow(int rot) {
        return switch (rot & 3) {
            case 0 -> ">";
            case 1 -> "^";
            case 2 -> "<";
            default -> "v";
        };
    }

    private static String formatZoom(float zoom) {
        if (Math.abs(zoom - 0.25f) < 0.02f) return "0.25x";
        if (Math.abs(zoom - 0.5f) < 0.02f) return "0.5x";
        if (Math.abs(zoom - 2f) < 0.02f) return "2.0x";
        return "1.0x";
    }
}
