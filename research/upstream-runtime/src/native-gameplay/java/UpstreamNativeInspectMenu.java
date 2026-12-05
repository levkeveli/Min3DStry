import java.util.List;
import java.util.function.BiFunction;

import arc.files.Fi;
import arc.math.geom.Rect;
import mindustry.Vars;
import mindustry.gen.Building;
import mindustry.gen.Call;
import mindustry.gen.Unit;
import mindustry.world.Block;
import mindustry.world.Tile;
import mindustry.world.blocks.ConstructBlock.ConstructBuild;
import mindustry.world.blocks.logic.CanvasBlock.CanvasBuild;
import mindustry.world.blocks.campaign.Accelerator.AcceleratorBuild;
import mindustry.world.blocks.logic.LogicBlock.LogicBuild;

/** Bottom-screen details and stock actions for the selected World tile. */
final class UpstreamNativeInspectMenu {
    private static final int detailsRow = 3;
    private static final int mineRow = 4, recipeRow = 5, rotateLeftRow = 1, rotateRightRow = 2, configureRow = 3, linkRow = 4, inventoryRow = 5;
    private final UpstreamNativeDetailsMenu details = new UpstreamNativeDetailsMenu();
    private final UpstreamNativeBuildingConfig configuration = new UpstreamNativeBuildingConfig();
    private final UpstreamNativeCanvasEditor canvas;
    private final UpstreamNativePossessionMenu possession = new UpstreamNativePossessionMenu();
    private final UpstreamNativePayloadMenu payload = new UpstreamNativePayloadMenu();
    private final UpstreamNativeInventory inventory = new UpstreamNativeInventory();
    private final UpstreamNativeAcceleratorMenu accelerator = new UpstreamNativeAcceleratorMenu();
    private final UpstreamNativeTextEntry.Editor editor;
    private final UpstreamNativeLogicEditor logic;
    private Building linkSource;
    private boolean open, actions;
    private int tileX, tileY, focus;

    record Recipe(Block block, Object config, Tile tile) {
        void select() {
            // Pinned PlacementFragment.updatePick; nextConfig applies the block's saveConfig policy.
            block.lastConfig = config;
            block.onPicked(tile);
        }
    }

    UpstreamNativeInspectMenu(BiFunction<String, Integer, String> editor) {
        this(UpstreamNativeTextEntry.immediate(editor));
    }

    UpstreamNativeInspectMenu(UpstreamNativeTextEntry.Editor editor) {
        this.editor = editor;
        canvas = new UpstreamNativeCanvasEditor(new Fi("/"), editor);
        logic = new UpstreamNativeLogicEditor(new Fi("/3ds/min3dstry/logic-clipboard.mlog"), editor, new Fi("/"));
    }

    boolean open() {
        return open;
    }

    Building takeLinkSource() {
        var source = linkSource;
        linkSource = null;
        return source;
    }

    UpstreamNativePayloadMenu.DropTarget takeDropTarget() {
        return payload.takeDropTarget();
    }

    UpstreamNativeAcceleratorMenu.Request takeAcceleratorRequest() {
        return accelerator.takeRequest();
    }

    void reset() {
        logic.close();
        details.close();
        configuration.close();
        canvas.close();
        inventory.close();
        payload.close();
        possession.close();
        accelerator.close();
        linkSource = null;
        open = false;
    }

    void show(int x, int y) {
        tileX = x;
        tileY = y;
        open = true;
        actions = false;
        focus = mineRow;
        System.out.println("UPSTREAM_NATIVE_INSPECT open=" + x + "," + y);
    }

    Recipe input(int pressed, int touch, boolean staged, long now) {
        return input(pressed, touch, -1, staged, now);
    }

    void endPointer() {
        canvas.endPointer();
    }

    Recipe input(int pressed, int touch, int pointer, boolean staged, long now) {
        if (accelerator.open()) {
            accelerator.input(pressed, touch, visibleBuilding(Vars.world.tile(tileX, tileY)));
            return null;
        }
        if (canvas.open()) {
            canvas.input(pressed, touch, pointer, visibleBuilding(Vars.world.tile(tileX, tileY)));
            return null;
        }
        if (logic.open()) {
            var visible = visibleBuilding(Vars.world.tile(tileX, tileY));
            logic.input(pressed, touch, visible instanceof LogicBuild processor ? processor : null);
            linkSource = logic.takeLinkSource();
            return null;
        }
        if (details.open()) {
            details.input(pressed, touch);
            return null;
        }
        if (payload.open()) {
            var tile = Vars.world.tile(tileX, tileY);
            payload.input(pressed, touch, tile, visibleBuilding(tile));
            return null;
        }
        if (possession.open()) {
            var tile = Vars.world.tile(tileX, tileY);
            if (possession.input(pressed, touch, tile, visibleBuilding(tile), editor)) payload.show();
            return null;
        }
        if (inventory.open()) {
            inventory.input(pressed, touch, visibleBuilding(Vars.world.tile(tileX, tileY)), now);
            return null;
        }
        if (configuration.open()) {
            configuration.input(pressed, touch, visibleBuilding(Vars.world.tile(tileX, tileY)), editor);
            return null;
        }
        int x = touch & 0xffff, y = touch >>> 16;
        if ((pressed & 2) != 0 || (touch >= 0 && y >= 216 && x >= 80 && x < 240)) {
            if (actions) {
                actions = false;
                focus = mineRow;
            } else {
                open = false;
            }
            return null;
        }
        if (!actions && ((pressed & (1 << 4)) != 0 || (touch >= 0 && y >= 216 && x >= 240))) {
            actions = true;
            focus = rotateLeftRow;
            System.out.println("UPSTREAM_NATIVE_INSPECT_ACTIONS x=" + tileX + " y=" + tileY);
            return null;
        }
        if (actions && ((pressed & (1 << 4)) != 0 || (touch >= 0 && y >= 216 && x >= 240))) {
            possession.show();
            return null;
        }
        if (actions && ((pressed & (1 << 5)) != 0 || (touch >= 0 && y >= 216 && x < 80))) {
            actions = false;
            focus = mineRow;
            return null;
        }
        int first = actions ? rotateLeftRow : detailsRow, last = actions ? inventoryRow : recipeRow;
        int step = ((pressed & (1 << 7)) != 0 ? 1 : 0) - ((pressed & (1 << 6)) != 0 ? 1 : 0);
        focus = first + Math.floorMod(focus + step - first, last - first + 1);
        int row = (y - 54) / 26;
        boolean rowTouch = touch >= 0 && x >= 8 && x < 312 && row >= first && row <= last
            && y < 54 + row * 26 + 24;
        if (rowTouch) focus = row;
        if (!rowTouch && (pressed & 1) == 0) return null;

        var tile = Vars.world.tile(tileX, tileY);
        if (actions) {
            var building = visibleBuilding(tile);
            if (focus == configureRow) {
                if (building instanceof AcceleratorBuild launcher) accelerator.show(launcher);
                else if (building instanceof LogicBuild processor) logic.show(processor);
                else if (building instanceof CanvasBuild editable) canvas.show(editable);
                else configuration.show(building);
            } else if (focus == linkRow) {
                if (UpstreamNativeLinkTarget.sourceUnavailable(building) == null) linkSource = building;
            } else if (focus == inventoryRow) {
                inventory.show(building);
            } else if (rotationUnavailable(building) == null) {
                boolean clockwise = focus == rotateRightRow;
                Call.rotateBlock(Vars.player, building, clockwise);
                System.out.println("UPSTREAM_NATIVE_ROTATE_REQUEST x=" + building.tileX() + " y=" + building.tileY()
                    + " clockwise=" + clockwise);
            }
            return null;
        }
        if (focus == detailsRow) {
            details.show(tile);
            return null;
        }
        if (focus == mineRow) {
            var unit = Vars.player == null ? null : Vars.player.unit();
            if (miningUnavailable(tile, unit) == null) UpstreamLiveBuildControls.selectMine(unit, tile);
            return null;
        }
        var recipe = recipeAt(tile);
        if (recipeUnavailable(recipe, staged) != null) return null;
        open = false;
        return recipe;
    }

    static Recipe recipeAt(Tile tile) {
        if (tile == null || Vars.player == null || !Vars.player.isBuilder()) return null;
        // The stock eyedropper prefers the player's pending placement over the visible building.
        var bounds = new Rect();
        for (var plan : Vars.player.unit().plans()) {
            if (!plan.breaking && plan.block.bounds(plan.x, plan.y, bounds).contains(tile.worldx(), tile.worldy())) {
                return new Recipe(plan.block, plan.config, tile);
            }
        }
        var build = visibleBuilding(tile);
        if (build == null) return null;
        var block = build instanceof ConstructBuild construct ? construct.current : build.block;
        return block == null ? null : new Recipe(block, build.block.copyConfig ? build.config() : null, tile);
    }

    static String recipeUnavailable(Recipe recipe, boolean staged) {
        if (staged) return "Finish or cancel the current draft";
        if (Vars.player == null || !Vars.player.isBuilder()) return "No active builder";
        if (recipe == null || !recipe.block().isVisible()) return "No placeable recipe here";
        var block = recipe.block();
        if (!block.unlockedNowHost()) return "Research required";
        if (!block.environmentBuildable() || !block.supportsEnv(Vars.state.rules.env)) {
            return "Unavailable in this environment";
        }
        return block.placeablePlayer ? null : "Player cannot place this block";
    }

    static boolean discovered(Tile tile) {
        if (tile == null || Vars.player == null) return false;
        var rules = Vars.state.rules;
        if (rules.limitMapArea && Vars.world.getDarkness(tile.x, tile.y) >= 3) return false;
        return !rules.fog || !rules.staticFog
            || (Vars.fogControl != null && Vars.fogControl.isDiscovered(Vars.player.team(), tile.x, tile.y));
    }

    static Building visibleBuilding(Tile tile) {
        if (!discovered(tile) || tile.build == null) return null;
        var building = tile.build;
        if (Vars.state.rules.fog && (Vars.fogControl == null || building.inFogTo(Vars.player.team()))) return null;
        return building;
    }

    private static String rotationUnavailable(Building building) {
        if (building == null || !building.isValid()) return "No visible building";
        if (Vars.player.dead()) return "No active unit";
        if (!building.interactable(Vars.player.team())) return "Cannot rotate this team's building";
        if (!building.block.rotate || !building.block.quickRotate) return "Building cannot rotate in place";
        return null;
    }

    static String miningUnavailable(Tile tile, Unit unit) {
        if (tile != null && unit != null && unit.mineTile == tile) return null;
        if (!discovered(tile)) return "Tile is undiscovered";
        if (!inVision(tile)) return "Ore is outside current vision";
        return UpstreamLiveBuildControls.mineUnavailable(unit, tile);
    }

    private static boolean inVision(Tile tile) {
        return !Vars.state.rules.fog || (Vars.fogControl != null
            && Vars.fogControl.isVisibleTile(Vars.player.team(), tile.x, tile.y));
    }

    void draw(UpstreamTerrainRenderProbe target, boolean staged, long now) {
        if (accelerator.open()) {
            accelerator.draw(target);
            return;
        }
        if (canvas.open()) {
            canvas.draw(target);
            return;
        }
        if (logic.open()) {
            var visible = visibleBuilding(Vars.world.tile(tileX, tileY));
            logic.draw(target, visible instanceof LogicBuild processor ? processor : null);
            return;
        }
        if (details.open()) {
            details.draw(target);
            return;
        }
        if (payload.open()) {
            var tile = Vars.world.tile(tileX, tileY);
            payload.draw(target, tile, visibleBuilding(tile));
            return;
        }
        if (possession.open()) {
            var tile = Vars.world.tile(tileX, tileY);
            possession.draw(target, tile, visibleBuilding(tile));
            return;
        }
        if (inventory.open()) {
            inventory.draw(target, visibleBuilding(Vars.world.tile(tileX, tileY)), now);
            return;
        }
        if (configuration.open()) {
            configuration.draw(target);
            return;
        }
        var tile = Vars.world.tile(tileX, tileY);
        var unit = Vars.player == null ? null : Vars.player.unit();
        boolean known = discovered(tile);
        var building = visibleBuilding(tile);
        if (actions) {
            drawActions(target, building);
            return;
        }
        var ore = known && inVision(tile) ? tile.wallDrop() : null;
        if (known && ore == null) ore = tile.drop();
        String unavailable = miningUnavailable(tile, unit);
        boolean mining = tile != null && unit != null && unit.mineTile == tile;
        var recipe = recipeAt(tile);
        String pickUnavailable = recipeUnavailable(recipe, staged);
        int enabled = (1 << mineRow) - 1;
        if (unavailable == null) enabled |= 1 << mineRow;
        if (pickUnavailable == null) enabled |= 1 << recipeRow;
        target.linkedSession(List.of(
            known ? "Floor: " + tile.floor().localizedName : "Undiscovered terrain",
            building == null ? "No visible building" : building.block.localizedName + " / " + building.team.localized(),
            ore == null ? (building == null ? "No visible ore" :
                "Health " + Math.round(building.health) + " / " + Math.round(building.maxHealth)) : "Ore  " + ore.localizedName,
            "Stats and contents",
            mining ? "Stop mining" : unavailable == null ? "Mine" : unavailable,
            pickUnavailable == null ? "Pick recipe: " + recipe.block().localizedName : pickUnavailable),
            "Inspect  /  " + tileX + ", " + tileY, "", focus, false, true, "", false, enabled);
    }

    private void drawActions(UpstreamTerrainRenderProbe target, Building building) {
        String unavailable = rotationUnavailable(building);
        boolean enabled = unavailable == null;
        String configUnavailable = configurationUnavailable(building);
        String linkUnavailable = UpstreamNativeLinkTarget.sourceUnavailable(building);
        int enabledRows = enabled ? (1 << configureRow) - 1 : (1 << rotateLeftRow) - 1;
        if (configUnavailable == null) enabledRows |= 1 << configureRow;
        if (linkUnavailable == null) enabledRows |= 1 << linkRow;
        boolean inventoryAvailable = UpstreamNativeInventory.available(building);
        if (inventoryAvailable) enabledRows |= 1 << inventoryRow;
        String configure = building instanceof AcceleratorBuild ? "Launch" : "Configure";
        target.linkedSession(List.of(
            enabled ? "Rotation: " + building.rotation * 90 + " degrees" : unavailable,
            "Rotate left", "Rotate right", configUnavailable == null ? configure : configUnavailable,
            linkUnavailable == null ? "Link" : linkUnavailable,
            inventoryAvailable ? "Inventory" : "No accessible inventory"),
            building == null ? "Inspect  /  Actions" : "Actions  /  " + building.block.localizedName,
            "", focus, true, true, "", false, enabledRows);
    }

    private static String configurationUnavailable(Building building) {
        if (building instanceof AcceleratorBuild launcher) {
            return UpstreamNativeAcceleratorMenu.sourceAvailable(launcher) ? null : "Launch unavailable";
        }
        return building instanceof LogicBuild processor
            ? (UpstreamNativeLogicEditor.available(processor) ? null : "Processor configuration unavailable")
            : UpstreamNativeBuildingConfig.unavailable(building);
    }
}
