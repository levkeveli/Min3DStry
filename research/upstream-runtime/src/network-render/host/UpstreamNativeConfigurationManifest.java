import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import mindustry.Vars;
import mindustry.ai.UnitCommand;
import mindustry.type.Item;
import mindustry.type.Liquid;
import mindustry.type.UnitType;
import mindustry.world.Block;
import mindustry.world.blocks.campaign.Accelerator;
import mindustry.world.blocks.campaign.LaunchPad;
import mindustry.world.blocks.defense.TargetDummy;
import mindustry.world.blocks.logic.CanvasBlock;
import mindustry.world.blocks.logic.LogicBlock;
import mindustry.world.blocks.logic.MessageBlock;
import mindustry.world.blocks.payloads.Constructor;
import mindustry.world.blocks.payloads.PayloadRouter;
import mindustry.world.blocks.payloads.PayloadSource;
import mindustry.world.blocks.power.LightBlock;
import mindustry.world.blocks.units.Reconstructor;
import mindustry.world.blocks.units.UnitFactory;

/** Reports stock callback shapes separately from proof that a panel can exercise them. */
final class UpstreamNativeConfigurationManifest {
    private record Field(String type, String route) {}

    static void write(Path output) throws IOException {
        var lines = new ArrayList<>(List.of("# Stock building configuration inventory", "",
            "Generated from the pinned v160.8 content registry by the unified native JVM fixture.",
            "Routes identify native source dispatch. See the action audit for verification status and restrictions.",
            "", "| Stock block | Callback input | Native route |", "| --- | --- | --- |"));
        var blocks = new ArrayList<Block>();
        for (var block : Vars.content.blocks()) {
            if (block.configurable || !block.configurations.isEmpty()) blocks.add(block);
        }
        blocks.sort(Comparator.comparing(block -> block.name));
        int count = 0;
        for (var block : blocks) {
            var fields = new ArrayList<Field>();
            for (var input : block.configurations.keys()) {
                fields.add(new Field(input.getSimpleName(), route(block, input)));
            }
            fields.sort(Comparator.comparing(Field::type));
            if (fields.isEmpty()) {
                String route = "No native Configure form";
                if (block instanceof LaunchPad) route = "Campaign export destination";
                if (block instanceof Accelerator) route = "Inspect Actions / Launch / Campaign destination";
                fields.add(new Field("Stock configuration action", route));
            }
            for (var field : fields) {
                lines.add("| " + block.name + " | " + field.type() + " | " + field.route() + " |");
                count++;
            }
        }
        Files.write(output, lines);
        System.out.println("UPSTREAM_NATIVE_CONFIG_MANIFEST blocks=" + blocks.size() + " fields=" + count);
    }

    private static String route(Block block, Class<?> input) {
        if (!block.configurable) return "Stock building does not expose Configure";
        if (block instanceof LogicBlock) {
            if (input == byte[].class) return "Logic editor Apply";
            if (input == Integer.class) return "Logic link target";
            if (input == String.class) {
                return block.privileged ? "World processor name" : "Ignored by stock callback for non-privileged blocks";
            }
            if (input == Character.class) {
                return block.privileged ? "Privileged processor icon has no live field"
                    : "Ignored by stock callback for non-privileged blocks";
            }
        }
        if (UpstreamNativeLinkTarget.supportsLink(block)) {
            if (input == Integer.class) return "Link target";
            if (input.getSimpleName().equals("Point2")) return "Placement offset, Link target edits one connection";
            if (input.isArray()) return "Placement array, Link target edits one connection at a time";
        }
        if (!UpstreamNativeBuildingConfig.supportsForm(block)) return "Native Configure form unavailable";
        if (block instanceof TargetDummy && input == int[].class) {
            return "Enemy team, flying, armor, reset time, hit size";
        }
        if (block instanceof CanvasBlock && input == byte[].class) {
            return "Canvas editor pencil, fill, color pick, grid and Apply";
        }
        if (block instanceof LightBlock && input == Integer.class) return "Light color";
        if (block instanceof MessageBlock && input == String.class) return "Message text";
        if (block instanceof UnitFactory && input == Integer.class) return "Factory production plan";
        if (block instanceof UnitFactory && input == UnitType.class) return "Equivalent factory plan via stock index";
        if ((block instanceof UnitFactory || block instanceof Reconstructor) && input == void.class) {
            return "Reset output command";
        }
        if ((block instanceof UnitFactory || block instanceof Reconstructor) && input == UnitCommand.class) {
            return "Output unit command";
        }
        if (input == Boolean.class) return "Switch";
        if (input == Item.class) return "Item selection";
        if (input == Liquid.class) return "Liquid selection";
        if (input == void.class) return "Clear selection where listed";
        if ((block instanceof Constructor || block instanceof PayloadRouter || block instanceof PayloadSource)
            && (input == Block.class || input == UnitType.class)) return "Payload content selection";
        return "Native form has no direct field for this input";
    }
}
