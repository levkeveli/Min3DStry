import arc.Core;
import arc.files.Fi;
import arc.math.Mathf;
import mindustry.Vars;
import mindustry.entities.units.BuildPlan;
import mindustry.gen.Groups;
import mindustry.gen.Unit;
import mindustry.world.Block;
import mindustry.world.Tiles;
import mindustry.world.blocks.defense.turrets.Turret;
import mindustry.world.blocks.distribution.Conveyor.ConveyorBuild;
import mindustry.world.blocks.distribution.Duct.DuctBuild;
import port.input.Arm11HidInput;
import port.input.GameplayTabs;
import port.input.LinkedWorldCamera;
import port.input.SelectGesture;

/** Linked camera during the staged native UI rollout. */
final class UpstreamLinkedWorldView {
    private static final String zoomSetting = "new3ds-world-magnification";
    private static final int right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private static final int dpad = left | right | up | down;
    private final SelectGesture select = new SelectGesture();
    private final LinkedWorldCamera camera = new LinkedWorldCamera(Vars.tilesize);
    private final UpstreamLinkedMap map = new UpstreamLinkedMap();
    private final UpstreamNativeStatusTab status = new UpstreamNativeStatusTab();
    private final UpstreamNativeBuildTab build = new UpstreamNativeBuildTab();
    private GameplayTabs tab = GameplayTabs.WORLD;
    private Block recipe;
    private int rotation;
    private boolean placing, staged, tools;
    private int toolFocus;
    private boolean previousTools;
    private boolean recipeOpenedWorld;
    private boolean restored;
    private boolean previousPanel;
    private boolean previousMap;
    private final UpstreamLinkedFramePacing framePacing = framePacing();
    private boolean reportedFrame;
    private float presentedZoom;
    private boolean requireNeutralStick;
    private long previousInputTime;
    private long nextCursorRepeat;
    private int heldCursorDirections;
    private int suppressedCursorDirections;
    private LinkedWorldCamera.View drawn;
    private Tiles worldTiles;
    private int cursorX = -1, cursorY = -1;

    static UpstreamLinkedWorldView activate() {
        var flag = new Fi("/3ds/min3dstry/native-view.txt");
        return flag.exists() && !flag.isDirectory() ? new UpstreamLinkedWorldView() : null;
    }

    private static UpstreamLinkedFramePacing framePacing() {
        var flag = new Fi("/3ds/min3dstry/linked-frame-perf.txt");
        return flag.exists() && !flag.isDirectory() ? new UpstreamLinkedFramePacing() : null;
    }

    SelectGesture.Sample input(boolean panel, int touch, long now) {
        if (panel && framePacing != null) framePacing.reset();
        boolean mapOpen = map.open();
        int pressed = Arm11HidInput.pressed();
        GameplayTabs next = panel || mapOpen || tools ? tab : tab.navigate(pressed, touch);
        boolean changed = previousPanel != panel || previousMap != mapOpen || previousTools != tools
            || next != tab || recipeOpenedWorld;
        recipeOpenedWorld = false;
        setTab(next);
        var result = select.update(Arm11HidInput.held(), pressed, Arm11HidInput.released(),
            !panel && !tools, changed, false);
        previousPanel = panel;
        previousMap = mapOpen;
        previousTools = tools;
        float seconds = Math.min(0.05f, Math.max(0f, (now - previousInputTime) / 1_000_000_000f));
        previousInputTime = now;
        if (changed || panel || mapOpen) {
            drawn = null;
            requireNeutralStick = true;
            heldCursorDirections = 0;
            suppressedCursorDirections = result.held() & dpad;
        }
        if (panel) return result;
        if (result.toggleMap() && Vars.player != null) {
            if (mapOpen) {
                map.close();
                reportMapReturn();
            } else {
                map.open(Vars.player.x(), Vars.player.y());
            }
            drawn = null;
            return result;
        }
        if (mapOpen) {
            if (!changed) map.input(result, touch, seconds, camera);
            if (!map.open()) reportMapReturn();
            return result;
        }
        if (changed) return result;

        int direction = result.zoomStep();
        if (tools) {
            worldToolsInput(result.pressed(), touch);
            return result;
        } else if (tab == GameplayTabs.STATUS) {
            status.input(result.pressed(), touch);
        } else if (tab == GameplayTabs.BUILD) {
            Block block = build.input(result, touch);
            if (block != null) {
                recipe = block;
                rotation = recipe.planRotation(rotation);
                placing = true;
                staged = false;
                setTab(GameplayTabs.WORLD);
                recipeOpenedWorld = true;
                System.out.println("UPSTREAM_NATIVE_RECIPE name=" + recipe.name + " staged=false");
            }
        } else if (touch >= 0 && drawn != null) {
            int x = touch & 0xffff;
            int y = touch >>> 16;
            if (y >= 216) {
                worldFooter(x);
            } else if (y >= 192 && x < 80) {
                camera.follow();
                requireNeutralStick = true;
            } else if (y >= 192 && y < 216 && x >= 232) {
                if (direction == 0 && x < 256) direction = -1;
                if (direction == 0 && x >= 296) direction = 1;
            } else if (direction == 0 && !result.toggleMap()) {
                var picked = drawn.touchTile(x, y, Vars.world.width(), Vars.world.height());
                if (picked != null) {
                    setCursor(picked.x(), picked.y());
                    if (placing) staged = true;
                }
            }
        }
        if (direction != 0) {
            restore();
            camera.stepZoom(direction);
            if (Core.settings != null && Core.settings.getFloat(zoomSetting, 1f) != camera.zoom()) {
                Core.settings.put(zoomSetting, camera.zoom());
                Core.settings.forceSave();
            }
            var view = camera.snapshot();
            System.out.println("UPSTREAM_LINKED_WORLD_ZOOM factor=" + camera.zoom()
                + " span=" + view.width() / Vars.tilesize + "x" + view.height() / Vars.tilesize);
        }
        if (tab == GameplayTabs.WORLD && !tools && !recipeOpenedWorld && drawn != null) {
            panFromStick(seconds);
            moveCursor(result, now);
            if ((result.pressed() & (1 << 11)) != 0) tools = true;
            if ((result.pressed() & (1 << 1)) != 0) cancelPlacement();
            if (placing && !tools) {
                if ((result.pressed() & SelectGesture.L) != 0) rotate(-1);
                if ((result.pressed() & SelectGesture.R) != 0) rotate(1);
                if ((result.pressed() & 1) != 0) confirmPlacement();
            }
        }
        return result;
    }

    private void setTab(GameplayTabs next) {
        if (next == tab) return;
        tab = next;
        System.out.println("UPSTREAM_NATIVE_TAB tab=" + tab);
    }

    private void worldFooter(int x) {
        if (!placing) {
            if (x >= 128 && x < 192) tools = true;
            return;
        }
        switch (x / 64) {
            case 0 -> rotate(-1);
            case 1 -> rotate(1);
            case 2 -> tools = true;
            case 3 -> { if (staged) confirmPlacement(); }
            case 4 -> cancelPlacement();
            default -> {}
        }
    }

    private void worldToolsInput(int pressed, int touch) {
        if ((pressed & (1 << 5)) != 0) toolFocus = 0;
        if ((pressed & (1 << 4)) != 0 && recipe != null) toolFocus = 1;
        int selected = (pressed & 1) != 0 ? toolFocus : -1;
        if (touch >= 0 && (touch >>> 16) >= 76 && (touch >>> 16) < 116) {
            selected = (touch & 0xffff) < 160 ? 0 : 1;
        }
        if ((pressed & ((1 << 1) | (1 << 11))) != 0) {
            tools = false;
        } else if (selected == 0 || (selected == 1 && recipe != null)) {
            if (selected == 0) {
                placing = staged = false;
            } else placing = true;
            tools = false;
        }
    }

    private void cancelPlacement() {
        if (staged) staged = false;
        else placing = false;
    }

    private void rotate(int step) {
        if (recipe != null && recipe.rotate) rotation = Math.floorMod(rotation + step, 4);
    }

    private BuildPlan plan() {
        return placing && recipe != null && cursorX >= 0 ? new BuildPlan(cursorX, cursorY, rotation, recipe) : null;
    }

    private boolean placeable(Unit unit, BuildPlan plan) {
        return unit != null && unit.canBuild() && plan != null && plan.placeable(unit.team());
    }

    private void confirmPlacement() {
        var unit = Vars.player.unit();
        var plan = plan();
        if (placeable(unit, plan)) {
            UpstreamLiveBuildControls.queuePlan(unit, plan, recipe, rotation);
            staged = false;
        }
    }

    private void reportMapReturn() {
        System.out.println("UPSTREAM_LINKED_MAP_RETURN worldFactor=" + camera.zoom());
    }

    private void panFromStick(float seconds) {
        int axes = Arm11HidInput.axes();
        float x = (byte)(axes >> 16) / 127f;
        float y = (byte)(axes >> 24) / 127f;
        float length = (float)Math.sqrt(x * x + y * y);
        if (length <= 0.2f) {
            requireNeutralStick = false;
            return;
        }
        if (requireNeutralStick) return;
        float speed = 160f * seconds * (Math.min(1f, length) - 0.2f) / (0.8f * length);
        camera.pan(x * speed, y * speed, Vars.world.width(), Vars.world.height());
    }

    private void moveCursor(SelectGesture.Sample input, long now) {
        suppressedCursorDirections &= input.held();
        int held = input.held() & dpad & ~suppressedCursorDirections;
        int pressed = input.pressed() & dpad & ~suppressedCursorDirections;
        int move = 0;
        if (held != heldCursorDirections) {
            heldCursorDirections = held;
            nextCursorRepeat = now + 330_000_000L;
            move = pressed;
        } else if (held != 0 && now >= nextCursorRepeat) {
            nextCursorRepeat = now + 105_000_000L;
            move = held;
        }
        int dx = ((move & right) != 0 ? 1 : 0) - ((move & left) != 0 ? 1 : 0);
        int dy = ((move & up) != 0 ? 1 : 0) - ((move & down) != 0 ? 1 : 0);
        if (dx != 0 || dy != 0) {
            setCursor(Mathf.clamp(cursorX + dx, 0, Vars.world.width() - 1),
                Mathf.clamp(cursorY + dy, 0, Vars.world.height() - 1));
            if (placing) staged = true;
        }
    }

    private void setCursor(int x, int y) {
        if (cursorX == x && cursorY == y) return;
        cursorX = x;
        cursorY = y;
        System.out.println("UPSTREAM_LINKED_WORLD_CURSOR x=" + x + " y=" + y + " factor=" + camera.zoom());
    }

    LinkedWorldCamera.View view(float x, float y) {
        restore();
        if (worldTiles != Vars.world.tiles) {
            worldTiles = Vars.world.tiles;
            if (framePacing != null) framePacing.reset();
            if (map.open()) map.close();
            camera.follow();
            cursorX = cursorY = -1;
            staged = placing = false;
        }
        camera.followPlayer(x, y);
        if (cursorX < 0 || cursorX >= Vars.world.width() || cursorY >= Vars.world.height()) {
            cursorX = Mathf.clamp(Math.round(x / Vars.tilesize), 0, Vars.world.width() - 1);
            cursorY = Mathf.clamp(Math.round(y / Vars.tilesize), 0, Vars.world.height() - 1);
        }
        drawn = camera.snapshot();
        return drawn;
    }

    float zoom() {
        return camera.zoom();
    }

    boolean blocksGameplay() {
        return map.open() || tools;
    }

    boolean worldVisibleBelow() {
        return tab == GameplayTabs.WORLD && !map.open() && !tools;
    }

    boolean statusActive() {
        return tab == GameplayTabs.STATUS && !map.open();
    }

    void drawControls(UpstreamTerrainRenderProbe target) {
        if (map.open()) {
            map.draw(target);
            return;
        }
        switch (tab) {
            case STATUS -> status.draw(target, zoom());
            case BUILD -> build.draw(target, zoom());
            case WORLD -> {
                if (!tools) drawWorldControls(target);
                target.linkedWorldFooter(placing, staged, placeable(Vars.player.unit(), plan()), tools,
                    recipe != null, toolFocus);
            }
        }
        target.linkedTabs(tab.ordinal());
    }

    private void drawWorldControls(UpstreamTerrainRenderProbe target) {
        float offset = placing && recipe != null ? recipe.offset : 0f;
        int size = placing && recipe != null ? recipe.size : 1;
        target.linkedWorldControls(zoom(), camera.following(), cursorX * Vars.tilesize + offset,
            cursorY * Vars.tilesize + offset, size * Vars.tilesize);
    }

    void frameDrawn() {
        if (!reportedFrame) {
            reportedFrame = true;
            System.out.println("UPSTREAM_LINKED_WORLD_READY top=400x240 bottom=320x192 factor=" + camera.zoom());
        }
        if (presentedZoom != camera.zoom()) {
            presentedZoom = camera.zoom();
            System.out.println("UPSTREAM_LINKED_WORLD_PRESENT factor=" + presentedZoom);
        }
        if (framePacing != null) sampleFramePacing();
    }

    private void sampleFramePacing() {
        if (!worldVisibleBelow() || !Vars.state.isGame() || Vars.state.isPaused() || Vars.state.gameOver) {
            framePacing.reset();
            return;
        }
        String mode = Vars.net.client() ? "client" : Vars.net.server() ? "host" : "offline";
        var sample = framePacing.frame(zoom(), mode, System.nanoTime(), UpstreamTerrainRenderProbe.linearFreeBytes());
        if (sample == null) return;

        int turrets = 0, loadedBelts = 0;
        for (var building : Groups.build) {
            if (building.block instanceof Turret) turrets++;
            if ((building instanceof ConveyorBuild conveyor && conveyor.len > 0)
                    || (building instanceof DuctBuild duct && duct.current != null)) loadedBelts++;
        }
        System.out.println("UPSTREAM_LINKED_PERF mode=" + mode + " zoom=" + zoom()
            + " frames=" + UpstreamLinkedFramePacing.windowSize + " fps_milli=" + sample.fpsMilli()
            + " elapsed_us=" + sample.elapsedNanos() / 1000 + " p95_us=" + sample.p95Nanos() / 1000
            + " max_us=" + sample.maxNanos() / 1000 + " min_linear_free=" + sample.minLinearBytes()
            + " camera=" + (int)drawn.left() + "," + (int)drawn.bottom()
            + " wave=" + Vars.state.wave + " enemies=" + Vars.state.enemies + " units=" + Groups.unit.size()
            + " buildings=" + Groups.build.size() + " turrets=" + turrets + " loaded_belts=" + loadedBelts);
    }

    private void restore() {
        if (!restored && Core.settings != null) {
            camera.restoreZoom(Core.settings.getFloat(zoomSetting, 1f));
            restored = true;
        }
    }
}
