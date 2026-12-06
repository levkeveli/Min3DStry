import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import arc.Core;
import arc.graphics.g2d.Draw;
import arc.struct.IntSeq;
import arc.graphics.g2d.Lines;
import mindustry.Vars;
import mindustry.io.JsonIO;
import mindustry.ai.UnitCommand;
import mindustry.ai.UnitStance;
import mindustry.graphics.Pal;
import port.input.LinkedWorldCamera;
import port.input.WorldDraftGesture;

/** Native World command selection and explicit order targeting. */
final class UpstreamNativeCommand {
    private enum Panel { COMMAND, ORDERS, STANCES, GROUPS }
    private enum Mode { SELECT, RECTANGLE, DESTINATION }
    private record Row(String label, Runnable action) {}

    private static final int rowsPerPage = 6;
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private final UpstreamCommandOrders orders = new UpstreamCommandOrders();
    // The pinned InputHandler has ten stock control-group key slots.
    private final UpstreamCommandOrders.Group[] groups = new UpstreamCommandOrders.Group[10];
    private Consumer<String> groupChanges;
    private final WorldDraftGesture rectangle = new WorldDraftGesture();
    private UpstreamCommandOrders.Selection selection = UpstreamCommandOrders.Selection.REPLACE;
    private Mode mode = Mode.SELECT;
    private Panel panel;
    private UnitCommand pending;
    private boolean active, savingGroup, rally;
    private int focus;
    private String notice = "";

    boolean active() { return active; }
    boolean panelOpen() { return panel != null; }
    boolean captured() { return rectangle.captured(); }
    boolean blocked() { return rectangle.blocked(); }
    boolean staged() { return rectangle.endpoints() != null || mode == Mode.DESTINATION; }

    void enter() {
        active = true;
        notice = "";
        System.out.println("UPSTREAM_NATIVE_COMMAND open=true");
    }

    void leave() {
        active = false;
        panel = null;
        rectangle.cancel();
        mode = Mode.SELECT;
        pending = null;
    }

    void reset() {
        leave();
        rectangle.release();
        for (int i = 0; i < groups.length; i++) groups[i] = null;
        orders.resetNative();
        selection = UpstreamCommandOrders.Selection.REPLACE;
        savingGroup = false;
    }

    void groupChanges(Consumer<String> changes) { groupChanges = changes; }

    void restoreGroups(String saved) {
        if (saved == null || saved.equals("null")) return;
        try {
            IntSeq[] restored = JsonIO.read(IntSeq[].class, saved);
            if (restored == null || restored.length != groups.length) return;
            for (int i = 0; i < restored.length; i++) {
                var ids = restored[i];
                if (ids != null && !ids.isEmpty()) groups[i] = UpstreamCommandOrders.Group.savedUnits(ids);
            }
        } catch (RuntimeException invalid) {
            System.out.println("UPSTREAM_NATIVE_COMMAND_GROUPS invalid-metadata");
        }
    }

    private void saveGroup(int index) {
        var group = orders.saveGroup();
        if (Core.settings.getBool("distinctcontrolgroups", true)) {
            for (int i = 0; i < groups.length; i++) {
                if (i != index && groups[i] != null) groups[i].units().removeAll(group.units());
            }
        }
        groups[index] = group;
        if (groupChanges == null) return;
        var unitGroups = new IntSeq[groups.length];
        for (int i = 0; i < groups.length; i++) {
            var saved = groups[i];
            if (saved != null && !saved.units().isEmpty()) unitGroups[i] = saved.units();
        }
        groupChanges.accept(JsonIO.write(unitGroups));
    }

    void interrupt(boolean touching) { rectangle.interrupt(touching); }
    void release() { rectangle.release(); }
    void extend(int x, int y) { rectangle.extend(x, y); }

    void worldPress(int x, int y) {
        if (mode == Mode.RECTANGLE) rectangle.beginTouch(x, y);
    }

    void back() {
        if (mode != Mode.SELECT) {
            rectangle.cancel();
            mode = Mode.SELECT;
            pending = null;
            notice = "";
        } else {
            leave();
        }
    }

    void showMenu() {
        setPanel(Panel.COMMAND);
    }

    void primary(int x, int y) {
        if (x < 0 || Vars.world.tile(x, y) == null || captured()) return;
        switch (mode) {
            case SELECT -> {
                boolean found = orders.selectEntity(x, y, selection);
                notice = found ? "" : "No commandable ally at the cursor";
            }
            case RECTANGLE -> {
                var area = rectangle.endpoints();
                if (area == null) {
                    rectangle.anchor(x, y);
                } else {
                    orders.selectArea(area.startX(), area.startY(), area.endX(), area.endY(), selection);
                    rectangle.cancel();
                    mode = Mode.SELECT;
                }
            }
            case DESTINATION -> {
                if (orders.issueAt(x, y, pending, rally)) {
                    notice = "Destination sent";
                    pending = null;
                    mode = Mode.SELECT;
                } else {
                    notice = "Selected allies are unavailable";
                }
            }
        }
    }

    private void target(UnitCommand unitCommand, boolean factory) {
        pending = unitCommand;
        rally = factory;
        mode = Mode.DESTINATION;
        rectangle.cancel();
        panel = null;
        notice = "";
    }

    private void setPanel(Panel next) {
        panel = next;
        focus = 0;
        notice = "";
    }

    void input(int pressed, int touch, LinkedWorldCamera.View camera) {
        int tx = touch & 0xffff, ty = touch >>> 16;
        boolean footer = touch >= 0 && ty >= 216;
        if ((pressed & b) != 0 || (footer && tx >= 80 && tx < 240)) {
            setPanel(panel == Panel.COMMAND ? null : Panel.COMMAND);
            return;
        }
        var rows = rows(camera);
        int size = rows.size();
        focus = Math.min(focus, size - 1);
        int page = focus / rowsPerPage;
        int step = ((pressed & right) != 0 || (footer && tx >= 240) ? 1 : 0)
            - ((pressed & left) != 0 || (footer && tx < 80) ? 1 : 0);
        if (step != 0) {
            focus = Math.max(0, Math.min(page + step, (size - 1) / rowsPerPage)) * rowsPerPage;
            return;
        }
        focus = Math.floorMod(focus + ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0), size);
        int row = (ty - 54) / 26, index = page * rowsPerPage + row;
        boolean hit = touch >= 0 && tx >= 8 && tx < 312 && ty >= 54 && row < rowsPerPage && index < size
            && ty < 54 + row * 26 + 24;
        if (hit) focus = index;
        if (hit || (pressed & a) != 0) {
            var action = rows.get(focus).action();
            if (action != null) action.run();
        }
    }

    private static boolean visible(LinkedWorldCamera.View camera, float x, float y, float radius) {
        return x + radius >= camera.left() && x - radius < camera.left() + camera.width()
            && y + radius >= camera.bottom() && y - radius < camera.bottom() + camera.height();
    }

    private List<Row> rows(LinkedWorldCamera.View camera) {
        var rows = new ArrayList<Row>();
        int units = orders.unitCount(), buildings = orders.buildingCount();
        switch (panel) {
            case COMMAND -> {
                rows.add(new Row("Orders", () -> setPanel(Panel.ORDERS)));
                rows.add(new Row(units == 0 ? "Stances  /  Select units first" : "Stances",
                    units == 0 ? null : () -> setPanel(Panel.STANCES)));
                rows.add(new Row("Groups", () -> setPanel(Panel.GROUPS)));
                rows.add(new Row("Selection  /  " + selection.name(), () -> {
                    var choices = UpstreamCommandOrders.Selection.values();
                    selection = choices[(selection.ordinal() + 1) % choices.length];
                }));
                rows.add(new Row("Select rectangle", () -> {
                    pending = null;
                    mode = Mode.RECTANGLE;
                    setPanel(null);
                    rectangle.cancel();
                }));
                rows.add(new Row("Select same type", orders.selectionType() == null ? null : () -> {
                    var type = orders.selectionType();
                    orders.selectUnits(unit -> unit.type() == type, selection);
                }));
                rows.add(new Row("Select visible units", camera == null ? null : () -> orders.selectUnits(
                    unit -> unit.x >= camera.left() && unit.x < camera.left() + camera.width()
                        && unit.y >= camera.bottom() && unit.y < camera.bottom() + camera.height(), selection)));
                rows.add(new Row("Select all team units", () -> orders.selectUnits(unit -> true, selection)));
                rows.add(new Row("Clear selection", orders::clearSelection));
            }
            case ORDERS -> {
                rows.add(new Row(units == 0 ? "Destination  /  Select units first" : "Choose destination",
                    units == 0 ? null : () -> target(null, false)));
                rows.add(new Row(buildings == 0 ? "Rally  /  Select factories first" : "Set factory rally",
                    buildings == 0 ? null : () -> target(null, true)));
                rows.add(new Row("Queue  /  " + (orders.queued() ? "On" : "Off"), orders::toggleQueue));
                rows.add(new Row("Cancel unit orders", units == 0 ? null : () -> {
                    if (orders.cancelOrders()) notice = "Stop sent";
                }));
                for (var choice : UpstreamCommandMenu.choices(orders.selectedUnits(), false)) {
                    var command = (UnitCommand)choice;
                    rows.add(new Row(command.localized(), () -> {
                        if (command.drawTarget) target(command, false);
                        else {
                            UpstreamCommandMenu.choose(orders.selectedUnits(), command);
                            notice = command.localized();
                        }
                    }));
                }
            }
            case STANCES -> {
                for (var choice : UpstreamCommandMenu.choices(orders.selectedUnits(), true)) {
                    var stance = (UnitStance)choice;
                    boolean enabled = UpstreamCommandMenu.active(orders.selectedUnits(), stance);
                    rows.add(new Row(stance.localized().split("\\n", 2)[0] + (enabled ? "  /  On" : ""),
                        () -> UpstreamCommandMenu.choose(orders.selectedUnits(), stance)));
                }
                if (rows.isEmpty()) rows.add(new Row("Select commandable units first", null));
            }
            case GROUPS -> {
                rows.add(new Row(savingGroup ? "Mode  /  Save current selection" : "Mode  /  Recall group",
                    () -> savingGroup = !savingGroup));
                for (int i = 0; i < groups.length; i++) {
                    int index = i;
                    var group = groups[i];
                    boolean populated = group != null && !group.empty();
                    String label = "Group " + (i + 1) + (populated ? "" : "  /  Empty");
                    boolean enabled = savingGroup ? units + buildings > 0 : populated;
                    rows.add(new Row(label, !enabled ? null : () -> {
                        if (savingGroup) saveGroup(index);
                        else orders.recallGroup(group);
                        notice = (savingGroup ? "Saved group " : "Recalled group ") + (index + 1);
                    }));
                }
            }
        }
        return rows;
    }

    void drawPanel(UpstreamTerrainRenderProbe target, LinkedWorldCamera.View camera) {
        var rows = rows(camera);
        int first = Math.min(focus, rows.size() - 1) / rowsPerPage * rowsPerPage, enabled = 0;
        var labels = new ArrayList<String>();
        for (int i = first; i < Math.min(first + rowsPerPage, rows.size()); i++) {
            var row = rows.get(i);
            labels.add(row.label());
            if (row.action() != null) enabled |= 1 << (i - first);
        }
        String title = switch (panel) {
            case COMMAND -> "Command  /  " + orders.unitCount() + " units  " + orders.buildingCount() + " factories";
            case ORDERS -> "Orders";
            case STANCES -> "Stances";
            case GROUPS -> "Control groups";
        };
        target.linkedSession(labels, title, notice, Math.min(focus, rows.size() - 1) - first, first > 0,
            first + rowsPerPage < rows.size(), "", false, enabled);
    }

    void drawWorld(UpstreamTerrainRenderProbe target, LinkedWorldCamera.View camera, int x, int y, float zoom,
                   boolean following) {
        orders.drawSelection(unit -> visible(camera, unit.x, unit.y, unit.hitSize),
            build -> visible(camera, build.x, build.y, build.hitSize()));
        var area = rectangle.endpoints();
        if (area != null) {
            float size = Vars.tilesize;
            Lines.stroke(1f, Pal.accent);
            Lines.rect((Math.min(area.startX(), area.endX()) - 0.5f) * size,
                (Math.min(area.startY(), area.endY()) - 0.5f) * size,
                (Math.abs(area.endX() - area.startX()) + 1) * size, (Math.abs(area.endY() - area.startY()) + 1) * size);
            Draw.reset();
        }
        String action = switch (mode) {
            case SELECT -> "Select";
            case RECTANGLE -> area == null ? "Set start" : "Select area";
            case DESTINATION -> rally ? "Set rally" : "Send order";
        };
        String label = notice.isEmpty() ? "Command  /  " + orders.unitCount() + " units  " + orders.buildingCount()
            + " factories" : notice;
        boolean allowed = !captured() && x >= 0;
        if (mode == Mode.DESTINATION) {
            String orderName = rally ? "Factory rally" : pending == null ? "Destination" : pending.localized();
            boolean eligible = rally ? orders.buildingCount() > 0 : orders.unitCount() > 0;
            label = eligible ? orderName + "  /  " + x + ", " + y : "Selected allies are unavailable";
            allowed &= eligible;
        }
        target.linkedWorldControls(zoom, following, x * Vars.tilesize, y * Vars.tilesize, Vars.tilesize, false);
        target.linkedTargetFooter(label, action, allowed, true);
    }
}
