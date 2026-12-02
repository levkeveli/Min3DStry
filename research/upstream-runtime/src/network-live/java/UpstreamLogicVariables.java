import arc.Core;
import arc.struct.Seq;
import arc.util.Strings;
import mindustry.Vars;
import mindustry.logic.GlobalVars.VarEntry;
import mindustry.logic.LExecutor;
import mindustry.logic.LExecutor.PrintI;
import mindustry.logic.LVar;
import mindustry.logic.LogicDialog;

/** Reads the same executor values and documentation rows as the stock logic dialogs. */
final class UpstreamLogicVariables {
    private UpstreamLogicVariables() {}

    static boolean showLocals(LExecutor executor) {
        return executor != null && executor.vars.length > 0 && !Vars.state.isMenu();
    }

    static void localRows(LExecutor executor, Seq<LVar> rows) {
        rows.clear();
        for (var variable : executor.vars) {
            if (!variable.constant) rows.add(variable);
        }
    }

    static String localLabel(LVar variable) {
        return variable.name + "  " + value(variable).replace('\0', ' ').replace('\n', ' ').replace('\r', ' ')
            + "  " + LogicDialog.typeName(variable);
    }

    private static String value(LVar variable) {
        if (variable.isobj) return PrintI.toString(variable.objval);
        long integral = Math.round(variable.numval);
        return Math.abs(variable.numval - integral) < 0.00001
            ? Long.toString(integral) : Double.toString(variable.numval);
    }

    static String globalLabel(VarEntry entry) {
        return isSection(entry) ? Core.bundle.get("lglobal." + entry.name) : entry.name;
    }

    static boolean isSection(VarEntry entry) {
        return entry.name.startsWith("section");
    }

    static Seq<String> descriptionRows(VarEntry entry) {
        String description = entry.description == null || entry.description.isEmpty()
            ? Core.bundle.get("lglobal." + entry.name, "") : entry.description;
        return wrapRows(description);
    }

    static Seq<String> wrapRows(String description) {
        var rows = new Seq<String>();
        for (String paragraph : Strings.stripColors(description).split("\n", -1)) {
            var line = new StringBuilder();
            for (String word : paragraph.split("\\s+")) {
                if (line.length() > 0 && line.length() + word.length() + 1 > 38) {
                    rows.add(line.toString());
                    line.setLength(0);
                }
                if (line.length() > 0) line.append(' ');
                line.append(word);
            }
            rows.add(line.toString());
        }
        return rows;
    }
}
