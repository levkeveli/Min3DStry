import mindustry.Vars;
import mindustry.entities.Units;
import mindustry.gen.Building;
import mindustry.world.Block;
import mindustry.world.blocks.distribution.ItemBridge;
import mindustry.world.blocks.distribution.ItemBridge.ItemBridgeBuild;
import mindustry.world.blocks.distribution.MassDriver;
import mindustry.world.blocks.distribution.MassDriver.MassDriverBuild;
import mindustry.world.blocks.logic.LogicBlock;
import mindustry.world.blocks.logic.LogicBlock.LogicBuild;
import mindustry.world.blocks.payloads.PayloadMassDriver;
import mindustry.world.blocks.payloads.PayloadMassDriver.PayloadDriverBuild;
import mindustry.world.blocks.power.PowerNode;

/** A World cursor target for the stock link/configuration callbacks. */
final class UpstreamNativeLinkTarget {
    private Building source;

    static String sourceUnavailable(Building build) {
        if (build == null || !build.isValid()) return "No visible building";
        if (Vars.player == null || Vars.player.dead()) return "No active unit";
        if (!Units.canInteract(Vars.player, build) || !build.block.configurable || !build.shouldShowConfigure(Vars.player)) {
            return "Cannot change this building's links";
        }
        return supportsLink(build.block) ? null : "Building has no link action";
    }

    static boolean supportsLink(Block block) {
        return block instanceof LogicBlock || block instanceof ItemBridge || block instanceof MassDriver
            || block instanceof PayloadMassDriver || block instanceof PowerNode;
    }

    boolean active() {
        return source != null;
    }

    void begin(Building building) {
        source = building;
        System.out.println("UPSTREAM_NATIVE_LINK_BEGIN x=" + source.tileX() + " y=" + source.tileY());
    }

    void close() {
        source = null;
    }

    String unavailable(Building other) {
        if (UpstreamNativeInspectMenu.visibleBuilding(source.tile) != source || sourceUnavailable(source) != null) {
            return "Link source is no longer available";
        }
        if (other == null || !other.isValid()) return "Select a visible building";
        if (other == source) return "Select the other building";
        if (source instanceof LogicBuild logic) return logic.validLink(other) ? null : "Processor cannot link here";
        if (other.team != source.team || !Units.canInteract(Vars.player, other)) return "Select a building on the same team";
        if (source instanceof ItemBridgeBuild && source.block instanceof ItemBridge bridge) {
            return bridge.linkValid(source.tile, other.tile, false) ? null : "Bridge target must line up in range";
        }
        if (source instanceof MassDriverBuild driver && source.block instanceof MassDriver block) {
            return driver.link == other.pos() || (other.block == block && other.dst(source.tile) <= block.range)
                ? null : "Select a matching mass driver in range";
        }
        if (source instanceof PayloadDriverBuild driver && source.block instanceof PayloadMassDriver block) {
            return driver.link == other.pos() || (other.block instanceof PayloadMassDriver && other.dst(source.tile) <= block.range)
                ? null : "Select a payload driver in range";
        }
        if (source.block instanceof PowerNode node) {
            if (!node.linkValid(source, other)) return "Power connection is invalid or out of range";
            if (!source.power.links.contains(other.pos()) && source.power.links.size >= node.maxNodes) {
                return "Power node has no free links";
            }
            return null;
        }
        return "Building has no link action";
    }

    boolean confirm(Building other) {
        if (unavailable(other) != null) return false;
        if (source instanceof LogicBuild logic) {
            if (!UpstreamProcessorConfiguration.toggleLink(logic, other)) return false;
        } else {
            source.onConfigureBuildTapped(other);
        }
        System.out.println("UPSTREAM_NATIVE_LINK_CONFIRM source=" + source.tileX() + "," + source.tileY()
            + " target=" + other.tileX() + "," + other.tileY());
        close();
        return true;
    }

    String label(Building other) {
        return source.block.localizedName + " -> " + other.block.localizedName;
    }

    String action(Building other) {
        if (source instanceof ItemBridgeBuild bridge && other instanceof ItemBridgeBuild reverse) {
            if (reverse.link == bridge.pos()) return "Reverse link";
            if (bridge.link == other.pos()) return "Unlink";
        } else if (source instanceof MassDriverBuild driver && driver.link == other.pos()) {
            return "Unlink";
        } else if (source instanceof PayloadDriverBuild driver && driver.link == other.pos()) {
            return "Unlink";
        } else if (source.block instanceof PowerNode && source.power.links.contains(other.pos())) {
            return "Unlink";
        } else if (source instanceof LogicBuild logic
            && logic.links.contains(entry -> Vars.world.build(entry.x, entry.y) == other)) {
            return "Unlink";
        }
        return "Link";
    }
}
