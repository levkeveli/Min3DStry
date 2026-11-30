import arc.graphics.g2d.Draw;
import java.nio.charset.StandardCharsets;
import mindustry.Vars;
import mindustry.core.UI;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.world.Block;
import mindustry.world.blocks.units.UnitAssembler.UnitAssemblerBuild;
import mindustry.world.blocks.units.UnitAssemblerModule.UnitAssemblerModuleBuild;
import port.render.UpstreamLabelText;

/** Stock Erekir assembler selection and the extra row from UnitAssemblerBuild.display. */
final class UpstreamAssemblerInspection {
    private static final float inset = 4f, rowWidth = 148f, rowHeight = 19f;
    private static final float iconSize = 14f, iconGap = 3f;
    private Building lastSelection;
    private UnitAssemblerBuild lastOutput;
    private String label;
    private byte[] encodedLabel;
    private int[] encodedGlyphs;

    static void refreshLinkedModule(Building building) {
        if (building instanceof UnitAssemblerModuleBuild module && module.lastChange != Vars.world.tileChanges) {
            module.lastChange = Vars.world.tileChanges;
            // Rebuild the original link on snapshots without advancing payload handling or production.
            module.findLink();
        }
    }

    static Building selected(int x, int y, Team viewer) {
        var building = Vars.world.build(x, y);
        if (!(building instanceof UnitAssemblerBuild || building instanceof UnitAssemblerModuleBuild)
                || building.team != viewer || building.inFogTo(viewer)) return null;
        return building;
    }

    void drawSelection(UpstreamLiveBuildControls controls, Team viewer) {
        if (controls.blocksWeaponInput() || controls.configuring() || controls.removing()) return;
        var building = selected(controls.cursorX(), controls.cursorY(), viewer);
        if (building == null) {
            lastSelection = null;
            return;
        }
        Draw.reset();
        building.drawSelect();
        Draw.reset();
        if (building != lastSelection) {
            lastSelection = building;
            System.out.println("UPSTREAM_ASSEMBLER_SELECT block=" + building.block.name
                + " tile=" + building.tileX() + "," + building.tileY());
        }
    }

    float drawOutput(UpstreamTerrainRenderProbe target, UpstreamLiveBuildControls controls, Team viewer, float y) {
        if (y + rowHeight > 236f
                || !(selected(controls.cursorX(), controls.cursorY(), viewer) instanceof UnitAssemblerBuild assembler)) {
            return y;
        }
        float x = inset;
        int icons = 0;
        Block previous = null;
        // Stock display skips adjacent modules with the same block after checkTier sorts them.
        for (var module : assembler.modules) {
            if (previous == module.block) continue;
            previous = module.block;
            var icon = module.block.uiIcon;
            if (icon == null || !icon.found()) continue;
            icons += target.hudSprite(icon, 0, 0, icon.width, icon.height,
                x, y + (rowHeight - iconSize) / 2f, iconSize, iconSize, 0xffffffff);
            x += iconSize + iconGap;
        }
        var output = assembler.unit();
        String name = "[accent] -> []" + output.emoji() + " " + output.localizedName;
        boolean planChanged = !name.equals(label);
        if (planChanged) {
            label = name;
            var formatted = UpstreamLabelText.parse(UI.formatIcons(name));
            encodedLabel = (formatted.plain() + "\0").getBytes(StandardCharsets.UTF_8);
            encodedGlyphs = UpstreamHudLabels.encodeLabel(formatted);
        }
        target.hudLabel(encodedLabel, encodedGlyphs, x, y, rowWidth - (x - inset), rowHeight);
        if (assembler != lastOutput || planChanged) {
            lastOutput = assembler;
            System.out.println("UPSTREAM_ASSEMBLER_DRAW tile=" + assembler.tileX() + "," + assembler.tileY()
                + " unit=" + output.name + " modules=" + assembler.modules.size
                + " icons=" + icons + " y=" + Math.round(y));
        }
        return y + rowHeight + 3f;
    }
}
