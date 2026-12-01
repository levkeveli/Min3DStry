import java.util.ArrayList;
import java.util.List;

import arc.struct.Seq;
import mindustry.Vars;
import mindustry.gen.Building;
import mindustry.gen.Call;
import mindustry.gen.Unit;
import mindustry.type.Item;

/** Stock inventory, quantity selection and a separate confirmation for disposal. */
final class UpstreamNativeInventory {
    private static final int pageSize = 3;
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private final UpstreamInventoryMenu transfers = new UpstreamInventoryMenu();
    private final Seq<Item> entries = new Seq<>();
    private Building target;
    private Item selectedItem, discardItem;
    private Unit discardUnit;
    private int focus, page, amount, discardAmount;
    private boolean open, discardFocused;
    private String notice;

    boolean open() {
        return open;
    }

    static boolean available(Building building) {
        return canRead(building) || activeUnit() != null;
    }

    private static boolean canRead(Building building) {
        return UpstreamInventoryMenu.valid(building) && building.block.isAccessible();
    }

    private static Unit activeUnit() {
        return Vars.player == null || Vars.player.dead() ? null : Vars.player.unit();
    }

    void show(Building building) {
        if (!available(building)) return;
        target = building;
        open = true;
        focus = 1;
        page = 0;
        notice = "";
        selectedItem = discardItem = null;
        discardUnit = null;
        if (canRead(building) && Vars.net.client()) Call.requestBlockSnapshot(building.pos());
        refresh(building);
        System.out.println("UPSTREAM_NATIVE_INVENTORY_OPEN");
    }

    void close() {
        open = false;
        target = null;
        selectedItem = discardItem = null;
        discardUnit = null;
        entries.clear();
    }

    private Building currentTarget(Building visible) {
        return visible == target ? target : null;
    }

    private void refresh(Building visible) {
        entries.clear();
        var building = currentTarget(visible);
        if (canRead(building)) {
            for (var item : Vars.content.items()) {
                if (building.items.has(item)) entries.add(item);
            }
        }
        page = Math.min(page, Math.max(0, entries.size - 1) / pageSize);
    }

    void input(int pressed, int touch, Building visible, long now) {
        int x = touch & 0xffff, y = touch >>> 16;
        var building = currentTarget(visible);
        boolean footer = touch >= 0 && y >= 216;
        boolean back = (pressed & b) != 0 || (footer && x >= 80 && x < 240);
        if (discardItem != null) {
            discardInput(pressed, x, y, touch >= 0, back);
            return;
        }
        if (back) {
            if (selectedItem == null) close();
            else {
                selectedItem = null;
                focus = 1;
            }
            return;
        }

        if (selectedItem != null) {
            int limit = UpstreamInventoryMenu.withdrawalLimit(building, selectedItem);
            amount = limit > 0 ? Math.max(1, Math.min(amount, limit)) : 0;
            int row = activateRow(pressed, touch, 4);
            if (row == 1) amount = Math.max(limit > 0 ? 1 : 0, amount - 1);
            else if (row == 2) amount = Math.min(limit, amount + 1);
            else if (row == 3) amount = limit;
            else if (row == 4 && UpstreamInventoryMenu.withdraw(building, selectedItem, amount) > 0) {
                selectedItem = null;
                focus = 1;
                refresh(visible);
            }
            return;
        }

        int step = ((pressed & right) != 0 || (footer && x >= 240) ? 1 : 0)
            - ((pressed & left) != 0 || (footer && x < 80) ? 1 : 0);
        if (step != 0) {
            page = Math.max(0, Math.min(page + step, Math.max(0, entries.size - 1) / pageSize));
            focus = 1;
            return;
        }

        int count = visibleCount(), row = activateRow(pressed, touch, count + 2);
        if (row >= 1 && row <= count) {
            var item = entries.get(page * pageSize + row - 1);
            int limit = UpstreamInventoryMenu.withdrawalLimit(building, item);
            if (limit == 0) {
                notice = "Item unavailable, out of range or stack full";
            } else {
                selectedItem = item;
                amount = limit;
                focus = 4;
                notice = "";
            }
        } else if (row == count + 1) {
            notice = transfers.deposit(building, now) ? "" : transfers.depositUnavailable(building, now);
        } else if (row == count + 2) {
            var unit = activeUnit();
            if (unit == null || unit.stack().amount <= 0 || Vars.state.isPaused()) return;
            discardUnit = unit;
            discardItem = unit.item();
            discardAmount = unit.stack().amount;
            discardFocused = false;
        }
    }

    private int activateRow(int pressed, int touch, int rows) {
        int x = touch & 0xffff, y = touch >>> 16, row = (y - 54) / 26;
        int step = ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0);
        focus = 1 + Math.floorMod(focus + step - 1, rows);
        if (touch >= 0 && x >= 8 && x < 312 && row >= 1 && row <= rows && y < 54 + row * 26 + 24) {
            return focus = row;
        }
        return (pressed & a) != 0 ? focus : -1;
    }

    private void discardInput(int pressed, int x, int y, boolean touching, boolean back) {
        if (back) {
            discardItem = null;
            discardUnit = null;
            return;
        }
        if ((pressed & left) != 0) discardFocused = false;
        if ((pressed & right) != 0) discardFocused = true;
        boolean hit = touching && y >= 110 && y < 150;
        if (hit) discardFocused = x >= 160;
        if (!hit && (pressed & a) == 0) return;
        if (discardFocused) {
            var unit = activeUnit();
            if (unit == discardUnit && unit != null && unit.item() == discardItem
                && unit.stack().amount == discardAmount && !Vars.state.isPaused()) {
                Call.dropItem(unit.rotation());
                System.out.println("UPSTREAM_NATIVE_INVENTORY_DISCARD item=" + discardItem.name + " amount=" + discardAmount);
                notice = "";
            } else {
                notice = "Carried stack changed. Choose Discard again.";
            }
        }
        discardItem = null;
        discardUnit = null;
    }

    private int visibleCount() {
        return Math.min(pageSize, entries.size - page * pageSize);
    }

    void draw(UpstreamTerrainRenderProbe renderer, Building visible, long now) {
        refresh(visible);
        var building = currentTarget(visible);
        if (selectedItem != null) {
            int limit = UpstreamInventoryMenu.withdrawalLimit(building, selectedItem);
            amount = limit > 0 ? Math.max(1, Math.min(amount, limit)) : 0;
            renderer.linkedSession(List.of(limit == 0 ? "Item is no longer available" : amount + " of " + limit,
                "Take one fewer", "Take one more", "Maximum", "Take"), selectedItem.localizedName,
                "", focus, false, false, "", false, limit > 0 ? -1 : 1);
            return;
        }
        var unit = activeUnit();
        boolean carrying = unit != null && unit.stack().amount > 0;
        List<String> labels = new ArrayList<>();
        labels.add(carrying ? "Carrying  " + unit.item().localizedName + "  " + unit.stack().amount : "No items carried");
        int count = visibleCount(), enabled = 1;
        for (int i = 0; i < count; i++) {
            var item = entries.get(page * pageSize + i);
            labels.add(item.localizedName + "  " + building.items.get(item));
            if (UpstreamInventoryMenu.withdrawalLimit(building, item) > 0) enabled |= 1 << (i + 1);
        }
        String deposit = transfers.depositUnavailable(building, now);
        labels.add(deposit == null ? "Deposit carried stack" : deposit);
        if (deposit == null) enabled |= 1 << (count + 1);
        labels.add("Discard carried stack");
        if (carrying && !Vars.state.isPaused()) enabled |= 1 << (count + 2);
        String confirmation = discardItem == null ? "" : "Discard " + discardAmount + " " + discardItem.localizedName + "?";
        renderer.linkedSession(labels, "Inventory", notice,
            Math.min(focus, count + 2), page > 0, (page + 1) * pageSize < entries.size,
            confirmation, discardFocused, enabled);
    }
}
