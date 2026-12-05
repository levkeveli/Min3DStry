import java.util.ArrayList;
import java.util.List;

import arc.util.Tmp;
import mindustry.Vars;
import mindustry.entities.Units;
import mindustry.gen.Building;
import mindustry.gen.Call;
import mindustry.gen.Payloadc;
import mindustry.gen.Unit;
import mindustry.world.Tile;
import mindustry.world.blocks.payloads.Payload;
import mindustry.world.blocks.payloads.PayloadBlock.PayloadBlockBuild;
import mindustry.world.blocks.payloads.PayloadConveyor.PayloadConveyorBuild;
import mindustry.world.meta.BuildVisibility;

/** Inspect and operate on real v160.8 unit and building payloads. */
final class UpstreamNativePayloadMenu {
    private static final int pickBuilding = 1, pickUnit = 2, inspectCargo = 3, drop = 4, enter = 5;
    private static final int cargoPageSize = 6;
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private boolean open, cargo;
    private int focus, page;
    private DropTarget pendingDrop;

    boolean open() {
        return open;
    }

    void show() {
        open = true;
        cargo = false;
        focus = pickBuilding;
        page = 0;
    }

    void close() {
        open = false;
        pendingDrop = null;
    }

    DropTarget takeDropTarget() {
        var target = pendingDrop;
        pendingDrop = null;
        return target;
    }

    static Unit controlledUnit() {
        return Vars.player == null || Vars.player.dead() || Vars.state.isPaused() ? null : Vars.player.unit();
    }

    static String buildingPickupUnavailable(Unit carrier, Building building) {
        if (!(carrier instanceof Payloadc pay)) return "Controlled unit cannot carry payloads";
        if (building == null || !building.isValid()) return "No visible building";
        if (!Vars.state.teams.canInteract(carrier.team, building.team)) return "Building belongs to another team";
        if (!carrier.within(building, Vars.tilesize * building.block.size * 1.2f + Vars.tilesize * 5f)) {
            return "Building is out of pickup range";
        }
        Payload current = building.getPayload();
        if ((current != null && pay.canPickupPayload(current)) || (building.block.buildVisibility != BuildVisibility.hidden
            && building.canPickup() && pay.canPickup(building))) return null;
        return "Building or cargo cannot be picked up";
    }

    static String unitPickupUnavailable(Unit carrier, Unit target) {
        if (!(carrier instanceof Payloadc pay)) return "Controlled unit cannot carry payloads";
        if (target == null || !target.isValid() || !target.isAI() || !target.isGrounded() || !pay.canPickup(target)) {
            return "No eligible unit at the cursor";
        }
        return target.within(carrier, carrier.type.hitSize * 2f + target.type.hitSize * 2f)
            ? null : "Unit is out of pickup range";
    }

    static String entryUnavailable(Unit unit, Building building) {
        if (unit == null) return "No active unit";
        if (!(building instanceof PayloadBlockBuild<?> || building instanceof PayloadConveyorBuild)) {
            return "Select a payload structure";
        }
        if (!building.isValid() || building.team != unit.team || !Vars.state.rules.possessionAllowed) {
            return "Payload entry is unavailable here";
        }
        return building.canControlSelect(unit) ? null : "Structure cannot take this unit here";
    }

    static Unit targetUnit(Unit carrier, Tile tile) {
        if (carrier == null || !UpstreamNativeInspectMenu.discovered(tile)) return null;
        return Units.closestOverlap(carrier.team, tile.worldx(), tile.worldy(), Vars.tilesize / 2f,
            unit -> unit != carrier && unit.isValid() && unit.isAI() && unit.isGrounded() && !unit.inFogTo(carrier.team));
    }

    void input(int pressed, int touch, Tile tile, Building visible) {
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        if ((pressed & b) != 0 || (footer && x >= 80 && x < 240)) {
            if (cargo) cargo = false;
            else close();
            return;
        }
        var unit = controlledUnit();
        Payloadc carrier = unit instanceof Payloadc pay ? pay : null;
        if (cargo) {
            int delta = ((pressed & right) != 0 || (footer && x >= 240) ? 1 : 0)
                - ((pressed & left) != 0 || (footer && x < 80) ? 1 : 0);
            page = Math.max(0, Math.min(page + delta, lastCargoPage(carrier)));
            return;
        }

        focus = 1 + Math.floorMod(focus - 1 + ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0), enter);
        int row = (y - 54) / 26;
        boolean rowTouch = touch >= 0 && x >= 8 && x < 312 && row >= 1 && row <= enter && y < 54 + row * 26 + 24;
        if (rowTouch) focus = row;
        if (!rowTouch && (pressed & a) == 0) return;
        if (focus == pickBuilding && buildingPickupUnavailable(unit, visible) == null) {
            Call.requestBuildPayload(Vars.player, visible);
        } else if (focus == pickUnit) {
            var selected = targetUnit(unit, tile);
            if (unitPickupUnavailable(unit, selected) == null) Call.requestUnitPayload(Vars.player, selected);
        } else if (focus == inspectCargo && carrier != null && carrier.hasPayload()) {
            cargo = true;
            page = 0;
        } else if (focus == drop && carrier != null && carrier.hasPayload()) {
            pendingDrop = new DropTarget(unit, carrier.payloads().peek(), carrier.payloads().size);
        } else if (focus == enter && entryUnavailable(unit, visible) == null) {
            Call.buildingControlSelect(Vars.player, visible);
            close();
        }
    }

    private static int lastCargoPage(Payloadc carrier) {
        return carrier == null ? 0 : Math.max(0, carrier.payloads().size - 1) / cargoPageSize;
    }

    void draw(UpstreamTerrainRenderProbe renderer, Tile tile, Building visible) {
        var unit = controlledUnit();
        Payloadc carrier = unit instanceof Payloadc pay ? pay : null;
        if (cargo) {
            List<String> names = new ArrayList<>();
            page = Math.min(page, lastCargoPage(carrier));
            if (carrier != null) {
                for (int i = page * cargoPageSize; i < carrier.payloads().size && names.size() < cargoPageSize; i++) {
                    names.add(carrier.payloads().get(i).content().localizedName);
                }
            }
            if (names.isEmpty()) names.add("No carried payloads");
            renderer.linkedSession(names, "Carried payloads", "", -1, page > 0,
                page < lastCargoPage(carrier), "", false);
            return;
        }
        String buildingReason = buildingPickupUnavailable(unit, visible);
        String unitReason = unitPickupUnavailable(unit, targetUnit(unit, tile));
        String enterReason = entryUnavailable(unit, visible);
        boolean loaded = carrier != null && carrier.hasPayload();
        int enabled = 1;
        if (buildingReason == null) enabled |= 1 << pickBuilding;
        if (unitReason == null) enabled |= 1 << pickUnit;
        if (loaded) enabled |= (1 << inspectCargo) | (1 << drop);
        if (enterReason == null) enabled |= 1 << enter;
        renderer.linkedSession(List.of(carrier == null ? "No payload carrier"
                : "Carrying " + carrier.payloads().size + (carrier.payloads().size == 1 ? " payload" : " payloads"),
            buildingReason == null ? "Pick building or cargo" : buildingReason,
            unitReason == null ? "Pick unit" : unitReason,
            loaded ? "Inspect cargo" : "No carried cargo",
            loaded ? "Choose drop location" : "Nothing to drop",
            enterReason == null ? "Enter payload structure" : enterReason),
            "Payloads", "", focus, false, false, "", false, enabled);
    }

    record DropTarget(Unit carrier, Payload cargo, int cargoCount) {
        String unavailable(Tile tile) {
            if (carrier != controlledUnit() || !(carrier instanceof Payloadc pay)
                || pay.payloads().size != cargoCount || !cargo.contentEquals(pay.payloads().peek())) {
                return "Carried payload changed";
            }
            if (!UpstreamNativeInspectMenu.discovered(tile)) return "Select a discovered drop location";
            if (!carrier.within(tile.worldx(), tile.worldy(), Vars.tilesize * 4f)) return "Drop tile is out of range";
            float previousX = pay.x(), previousY = pay.y();
            float vectorX = Tmp.v1.x, vectorY = Tmp.v1.y;
            try {
                // v160.8 validates the landing point using the carrier position.
                pay.set(tile.worldx(), tile.worldy());
                Tmp.v1.setZero();
                return pay.canDropPayload() ? null : "Cannot drop this payload on the selected tile";
            } finally {
                pay.set(previousX, previousY);
                Tmp.v1.set(vectorX, vectorY);
            }
        }

        boolean confirm(Tile tile) {
            if (unavailable(tile) != null) return false;
            Call.requestDropPayload(Vars.player, tile.worldx(), tile.worldy());
            System.out.println("UPSTREAM_NATIVE_PAYLOAD_DROP x=" + tile.x + " y=" + tile.y);
            return true;
        }
    }
}
