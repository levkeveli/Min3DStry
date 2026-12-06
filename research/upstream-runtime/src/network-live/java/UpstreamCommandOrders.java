import arc.Events;
import arc.func.Boolf;
import arc.math.Mathf;
import arc.math.geom.Rect;
import arc.math.geom.Vec2;
import arc.struct.IntSeq;
import arc.struct.Seq;
import java.util.Arrays;
import mindustry.Vars;
import mindustry.game.EventType.Trigger;
import mindustry.gen.Building;
import mindustry.gen.Call;
import mindustry.gen.Groups;
import mindustry.gen.Unit;
import mindustry.ai.UnitCommand;
import mindustry.ai.UnitStance;
import mindustry.type.UnitType;
import mindustry.input.InputHandler;
import mindustry.graphics.Drawf;
import mindustry.graphics.Pal;

/** Adapts the touch grid to the stock InputHandler selection and command calls. */
final class UpstreamCommandOrders {
    enum Selection { REPLACE, ADD, REMOVE }
    private record BuildingIdentity(int position, int id) {}
    record Group(IntSeq units, Seq<BuildingIdentity> buildings) {
        static Group savedUnits(IntSeq units) {
            return new Group(units, new Seq<>());
        }

        boolean empty() {
            return units.isEmpty() && buildings.isEmpty();
        }
    }
    private static final int COMMAND_BATCH_SIZE = 200;
    private final Seq<Unit> units = new Seq<>();
    private final Seq<Building> buildings = new Seq<>();
    private final Rect hitBox = new Rect();
    private final Rect touchBox = new Rect();
    private final UpstreamCommandMenu menu = new UpstreamCommandMenu();
    private boolean active, queued;
    private boolean dragging;
    private int dragStartX = -1, dragStartY = -1, dragEndX = -1, dragEndY = -1;

    void toggle() {
        active = !active;
        queued = false;
        menu.close();
        clearSelection();
    }

    void clearSelection() {
        units.clear();
        buildings.clear();
        Events.fire(Trigger.unitCommandChange);
    }

    void resetNative() {
        queued = false;
        clearSelection();
    }

    void toggleQueue() {
        queued = !queued;
    }

    void press(int tileX, int tileY) {
        dragStartX = dragEndX = tileX;
        dragStartY = dragEndY = tileY;
        dragging = true;
    }

    void drag(int tileX, int tileY) {
        if (!dragging) press(tileX, tileY);
        dragEndX = tileX;
        dragEndY = tileY;
    }

    boolean dragging() {
        return dragging;
    }

    void release() {
        if (!dragging) return;
        dragging = false;
        if (Math.abs(dragEndX - dragStartX) > 1 || Math.abs(dragEndY - dragStartY) > 1) {
            selectRect(dragStartX, dragStartY, dragEndX, dragEndY);
        } else {
            tap(dragStartX, dragStartY);
        }
    }

    private void selectRect(int x1, int y1, int x2, int y2) {
        if (!canAct()) return;
        selectArea(x1, y1, x2, y2, Selection.REPLACE);
        System.out.println("UPSTREAM_COMMAND_SELECTION units=" + units.size + " buildings=0 drag=1");
    }

    void selectArea(int x1, int y1, int x2, int y2, Selection how) {
        int minX = Math.min(x1, x2), maxX = Math.max(x1, x2);
        int minY = Math.min(y1, y2), maxY = Math.max(y1, y2);
        selectUnits(unit -> unit.tileX() >= minX && unit.tileX() <= maxX
            && unit.tileY() >= minY && unit.tileY() <= maxY, how);
    }

    void selectUnits(Boolf<Unit> matches, Selection how) {
        if (!canAct()) return;
        prepareSelection(how);
        for (Unit unit : Groups.unit) {
            if (validUnit(unit) && matches.get(unit)) select(units, unit, how);
        }
        Events.fire(Trigger.unitCommandChange);
    }

    boolean selectEntity(int x, int y, Selection how) {
        var tile = Vars.world.tile(x, y);
        if (tile == null || !canAct()) return false;
        var unit = hitUnit(tile.worldx(), tile.worldy(), true);
        var building = tile.build;
        if (unit == null && !validBuilding(building)) return false;
        prepareSelection(how);
        if (unit != null) select(units, unit, how);
        else select(buildings, building, how);
        Events.fire(Trigger.unitCommandChange);
        return true;
    }

    private void prepareSelection(Selection how) {
        if (how == Selection.REPLACE) {
            units.clear();
            buildings.clear();
        } else {
            prune();
        }
    }

    private static <T> void select(Seq<T> selected, T entity, Selection how) {
        if (how == Selection.REMOVE) selected.remove(entity, true);
        else if (!selected.contains(entity, true)) selected.add(entity);
    }

    UnitType selectionType() {
        prune();
        return units.isEmpty() ? null : units.first().type();
    }

    Seq<Unit> selectedUnits() {
        prune();
        return units;
    }

    int unitCount() {
        return selectedUnits().size;
    }

    int buildingCount() {
        prune();
        return buildings.size;
    }

    Group saveGroup() {
        prune();
        var unitIds = new IntSeq(units.size);
        var buildingIds = new Seq<BuildingIdentity>(buildings.size);
        for (var unit : units) unitIds.add(unit.id);
        for (var building : buildings) buildingIds.add(new BuildingIdentity(building.pos(), building.id));
        return new Group(unitIds, buildingIds);
    }

    void recallGroup(Group group) {
        if (!canAct()) return;
        units.clear();
        buildings.clear();
        for (int i = 0; i < group.units().size; i++) {
            var unit = Groups.unit.getByID(group.units().get(i));
            if (unit != null && validUnit(unit)) units.add(unit);
        }
        for (var identity : group.buildings()) {
            var building = Vars.world.build(identity.position());
            if (validBuilding(building) && building.id == identity.id()) buildings.add(building);
        }
        Events.fire(Trigger.unitCommandChange);
    }

    boolean issueAt(int x, int y, UnitCommand command, boolean rally) {
        var tile = Vars.world.tile(x, y);
        if (tile == null || !canAct()) return false;
        prune();
        if (rally) {
            if (buildings.isEmpty()) return false;
            issueRally(tile.worldx(), tile.worldy());
            return true;
        }
        var eligible = command == null ? units : units.select(unit -> unit.type().allowCommand(unit, command));
        if (eligible.isEmpty()) return false;
        if (command != null) UpstreamCommandMenu.choose(eligible, command);
        issueUnitOrder(tile.worldx(), tile.worldy(), tile.build, eligible);
        return true;
    }

    boolean cancelOrders() {
        if (!canAct()) return false;
        var ids = new IntSeq();
        for (var unit : selectedUnits()) {
            if (unit.type().allowStance(unit, UnitStance.stop)) ids.add(unit.id);
        }
        if (ids.isEmpty()) return false;
        InputHandler.setUnitStanceChunked(ids, UnitStance.stop, true);
        return true;
    }

    private static boolean canAct() {
        return Vars.player != null && !Vars.player.dead() && !Vars.state.isPaused();
    }

    private static boolean validUnit(Unit unit) {
        return unit.isValid() && unit.team() == Vars.player.team() && unit.isCommandable();
    }

    private static boolean validBuilding(Building building) {
        return building != null && building.isValid() && building.team == Vars.player.team() && building.isCommandable();
    }

    boolean active() { return active; }
    boolean queued() { return queued; }
    int mode() { return !active ? 0 : queued ? 2 : 1; }

    void openMenu(boolean stances) {
        prune();
        menu.open(units, stances);
    }

    void tapMenu(int x, int y) {
        prune();
        if (units.isEmpty()) menu.close();
        else menu.tap(units, x, y);
    }

    UpstreamCommandMenu menu() { return menu; }
    int activeMenuRows() { return menu.activeRows(units); }

    void tap(int tileX, int tileY) {
        var tile = Vars.world.tile(tileX, tileY);
        if (tile == null || Vars.player.dead() || Vars.state.isPaused()) return;
        prune();
        float x = tile.worldx(), y = tile.worldy();
        Unit friendly = hitUnit(x, y, true);
        Building building = tile.build;
        if (friendly != null) {
            if (!units.remove(friendly, true)) units.add(friendly);
            buildings.clear();
            Events.fire(Trigger.unitCommandChange);
            System.out.println("UPSTREAM_COMMAND_SELECTION units=" + units.size + " buildings=0");
        } else if (building != null && building.team == Vars.player.team() && building.isCommandable()) {
            units.clear();
            if (!buildings.remove(building, true)) buildings.add(building);
            Events.fire(Trigger.unitCommandChange);
            System.out.println("UPSTREAM_COMMAND_SELECTION units=0 buildings=" + buildings.size);
        } else if (!units.isEmpty() || !buildings.isEmpty()) {
            if (units.any()) issueUnitOrder(x, y, building, units);
            if (buildings.any()) issueRally(x, y);
        }
    }

    private Unit hitUnit(float x, float y, boolean friendly) {
        // InputHandler uses a four-world-unit query around the cursor. Read the live
        // entity group directly because the snapshot client does not run Logic's team trees.
        touchBox.set(x - 2f, y - 2f, 4f, 4f);
        var team = Vars.player.team();
        Unit closest = null;
        float closestDistance = Float.POSITIVE_INFINITY;
        for (Unit unit : Groups.unit) {
            if (!unit.isValid() || (unit.team() == team) != friendly) continue;
            if (friendly ? !unit.isCommandable() : unit.inFogTo(team)) continue;
            unit.hitbox(hitBox);
            if (!touchBox.overlaps(hitBox)) continue;
            float distance = unit.dst(x, y) - unit.hitSize / 2f;
            if (distance >= closestDistance) continue;
            closestDistance = distance;
            closest = unit;
        }
        return closest;
    }

    private void issueUnitOrder(float x, float y, Building building, Seq<Unit> commanded) {
        var player = Vars.player;
        var target = new Vec2(x, y);
        Building enemyBuilding = building != null && building.team != player.team()
            && !building.inFogTo(player.team()) ? building : null;
        Unit enemyUnit = enemyBuilding == null ? hitUnit(x, y, false) : null;
        int[] ids = new int[commanded.size];
        for (int i = 0; i < ids.length; i++) ids[i] = commanded.get(i).id;
        if (ids.length <= COMMAND_BATCH_SIZE) {
            Call.commandUnits(player, ids, enemyBuilding, enemyUnit, target, queued, true);
        } else {
            // Preserve the stock batching boundary and final formation signal.
            for (int start = 0; start < ids.length; start += COMMAND_BATCH_SIZE) {
                int end = Math.min(start + COMMAND_BATCH_SIZE, ids.length);
                Call.commandUnits(player, Arrays.copyOfRange(ids, start, end), enemyBuilding,
                    enemyUnit, target, queued, end == ids.length);
            }
        }
        String kind = enemyBuilding != null ? "building" : enemyUnit != null ? "unit" : "move";
        System.out.println("UPSTREAM_COMMAND_ORDER kind=" + kind + " units=" + ids.length
            + " queued=" + queued + " x=" + x + " y=" + y);
    }

    private void issueRally(float x, float y) {
        int[] positions = new int[buildings.size];
        for (int i = 0; i < positions.length; i++) positions[i] = buildings.get(i).pos();
        Call.commandBuilding(Vars.player, positions, new Vec2(x, y));
        System.out.println("UPSTREAM_COMMAND_RALLY buildings=" + positions.length + " x=" + x + " y=" + y);
    }

    private void prune() {
        units.removeAll(unit -> !validUnit(unit));
        buildings.removeAll(building -> !validBuilding(building));
    }

    void draw(UpstreamTerrainDrawProbe.Viewport viewport) {
        if (!active || Vars.player.dead()) return;
        prune();
        if (dragging) {
            float x = Math.min(dragStartX, dragEndX) * Vars.tilesize;
            float y = Math.min(dragStartY, dragEndY) * Vars.tilesize;
            float w = (Math.abs(dragEndX - dragStartX) + 1) * Vars.tilesize;
            float h = (Math.abs(dragEndY - dragStartY) + 1) * Vars.tilesize;
            Drawf.dashRect(Pal.accent, x, y, w, h);
        }
        drawSelection(unit -> viewport.contains(unit.tileX(), unit.tileY()), viewport::contains);
    }

    void drawSelection(Boolf<Unit> unitVisible, Boolf<Building> buildingVisible) {
        prune();
        for (Unit unit : units) {
            if (unitVisible.get(unit)) {
                Drawf.poly(unit.x, unit.y, 6, unit.hitSize + Mathf.absin(4f, 1f), 0f, Pal.remove);
            }
        }
        for (Building building : buildings) {
            if (buildingVisible.get(building)) {
                Drawf.poly(building.x, building.y, 4, building.hitSize() / 1.4f + 0.5f
                    + Mathf.absin(4f, 1f), 0f, Pal.remove);
            }
        }
    }
}
