package mindustry.maps.filters;

import arc.func.Boolc;
import arc.func.Boolf;
import arc.func.Boolp;
import arc.func.Cons;
import arc.func.Floatc;
import arc.func.Floatp;
import arc.func.Prov;
import arc.struct.Seq;
import mindustry.content.Blocks;
import mindustry.world.Block;
import mindustry.world.blocks.environment.Floor;
import mindustry.world.blocks.environment.OverlayFloor;

/** Exposes the stock option bindings without constructing Scene2D widgets. */
public final class Arm11FilterOptions {
    private Arm11FilterOptions() {}

    public interface Option {}
    public record Number(String name, Floatp get, Floatc set, float min, float max, float step) implements Option {}
    public record Toggle(String name, Boolp get, Boolc set) implements Option {}
    public record Content(String name, Prov<Block> get, Cons<Block> set, Boolf<Block> choices) implements Option {}

    public static Seq<Option> describe(GenerateFilter filter) {
        var result = new Seq<Option>();
        for (var option : filter.options()) {
            if (option instanceof FilterOption.SliderOption slider) {
                result.add(new Number(slider.name, slider.getter, slider.setter, slider.min, slider.max, slider.step));
            } else if (option instanceof FilterOption.ToggleOption toggle) {
                result.add(new Toggle(toggle.name, toggle.getter, toggle.setter));
            } else if (option instanceof FilterOption.BlockOption content) {
                result.add(new Content(content.name, content.supplier, content.consumer, inNativeEditor(content.filter)));
            }
        }
        return result;
    }

    // Stock choices use a desktop atlas check and disable browsing when headless. The port
    // renders the original content atlas directly, and runs the stock simulation headless.
    private static Boolf<Block> inNativeEditor(Boolf<Block> stock) {
        if (stock == FilterOption.floorsOnly) return Arm11FilterOptions::floor;
        if (stock == FilterOption.wallsOnly) return b -> wall(b) && b.inEditor;
        if (stock == FilterOption.floorsOptional) return b -> b == Blocks.air || floor(b);
        if (stock == FilterOption.wallsOptional) return b -> b.inEditor && (b == Blocks.air || wall(b));
        if (stock == FilterOption.wallsOresOptional) {
            return b -> b.inEditor && (b == Blocks.air || wall(b) || b instanceof OverlayFloor);
        }
        if (stock == FilterOption.oresOnly) return b -> b instanceof OverlayFloor;
        if (stock == FilterOption.oresFloorsOptional) return b -> b instanceof Floor;
        if (stock == FilterOption.anyOptional) {
            return b -> b.inEditor && (b == Blocks.air || b instanceof Floor || wall(b));
        }
        return stock;
    }

    private static boolean floor(Block b) {
        return b instanceof Floor && !(b instanceof OverlayFloor);
    }

    private static boolean wall(Block b) {
        return !b.synthetic() && !(b instanceof Floor);
    }
}
