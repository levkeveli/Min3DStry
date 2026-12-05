import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Predicate;

import arc.files.Fi;
import arc.struct.Seq;
import mindustry.Vars;
import mindustry.core.GameState.State;
import mindustry.entities.Units;
import mindustry.logic.LStatements.JumpStatement;
import mindustry.logic.LVar;
import mindustry.world.blocks.logic.LogicBlock;
import mindustry.world.blocks.logic.LogicBlock.LogicBuild;

/** Paged native editor backed by the original statement objects and processor config. */
final class UpstreamNativeLogicEditor {
    private enum View { MENU, PROGRAM, PALETTE, STATEMENT, OPERANDS, JUMP, VARIABLES, GLOBALS, VALUE, LINKS }
    private enum Confirmation { DISCARD, EXPORT }
    private static final int rowsPerPage = 6, valueColumns = 30;
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private static final List<String> menuRows = List.of("Apply", "Instructions", "Edit source text", "Import clipboard",
        "Export clipboard", "Variables", "Links", "Import .mlog from SD", "Export .mlog to SD");
    private static final int nameRow = 7;
    private static final List<String> statementRows = List.of("Edit operands", "Jump destination", "Duplicate",
        "Move up", "Move down", "Delete");

    private final Fi clipboard;
    private final UpstreamNativeFilePicker files;
    private final UpstreamNativeTextEntry.Editor editText;
    private final Predicate<LogicBuild> mapTarget;
    private final Runnable mapChanged;
    private final Seq<LVar> variables = new Seq<>();
    private final List<String> valueRows = new ArrayList<>();
    private List<String> operandTokens = List.of();
    private LogicBuild target, requestedLink;
    private UpstreamLogicStatements program;
    private View view, valueParent;
    private Confirmation confirmation;
    private String original, pending, notice, valueTitle;
    private int focus, statement, operand, valueReturnFocus;
    private boolean confirmFocused, pauseForEditor, targetVisible;

    UpstreamNativeLogicEditor(Fi clipboard, BiFunction<String, Integer, String> editText) {
        this(clipboard, UpstreamNativeTextEntry.immediate(editText));
    }

    UpstreamNativeLogicEditor(Fi clipboard, UpstreamNativeTextEntry.Editor editText) {
        this(clipboard, editText, clipboard.parent());
    }

    UpstreamNativeLogicEditor(Fi clipboard, UpstreamNativeTextEntry.Editor editText, Fi fileRoot) {
        this(clipboard, editText, fileRoot, null, null);
    }

    UpstreamNativeLogicEditor(Fi clipboard, UpstreamNativeTextEntry.Editor editText,
                              Predicate<LogicBuild> mapTarget, Runnable mapChanged) {
        this(clipboard, editText, new Fi("/"), mapTarget, mapChanged);
    }

    private UpstreamNativeLogicEditor(Fi clipboard, UpstreamNativeTextEntry.Editor editText, Fi fileRoot,
                                      Predicate<LogicBuild> mapTarget, Runnable mapChanged) {
        this.clipboard = clipboard;
        this.editText = editText;
        this.mapTarget = mapTarget;
        this.mapChanged = mapChanged;
        files = new UpstreamNativeFilePicker(fileRoot, editText);
    }

    private boolean canEdit(LogicBuild processor) {
        return mapTarget == null ? available(processor) : mapTarget.test(processor);
    }


    static boolean available(LogicBuild processor) {
        return processor != null && processor.isValid() && Vars.player != null && !Vars.player.dead()
            && processor.block.configurable && Units.canInteract(Vars.player, processor)
            && processor.shouldShowConfigure(Vars.player) && !processor.shouldHideConfigure(Vars.player);
    }

    boolean open() {
        return target != null;
    }

    void show(LogicBuild processor) {
        if (!canEdit(processor)) return;
        try {
            program = new UpstreamLogicStatements(processor.code, processor.block.privileged, Vars.state.rules.logicUnitControl);
        } catch (RuntimeException invalid) {
            program = null;
        }
        files.close();
        target = processor;
        original = pending = processor.code;
        confirmation = null;
        pauseForEditor = !Vars.net.active() && Vars.state.isPlaying();
        setView(View.MENU, 0);
        System.out.println("UPSTREAM_NATIVE_LOGIC_OPEN x=" + target.tileX() + " y=" + target.tileY());
    }

    void close() {
        files.close();
        if (pauseForEditor && !Vars.net.active() && Vars.state.isPaused()) Vars.state.set(State.playing);
        pauseForEditor = false;
        target = requestedLink = null;
        program = null;
        original = pending = null;
        confirmation = null;
        variables.clear();
        valueRows.clear();
        operandTokens = List.of();
    }

    LogicBuild takeLinkSource() {
        var source = requestedLink;
        requestedLink = null;
        return source;
    }

    private boolean dirty() {
        return !original.equals(pending);
    }

    private void setView(View next, int row) {
        view = next;
        focus = Math.max(0, row);
        notice = "";
        if (pauseForEditor && !Vars.net.active() && !Vars.state.isMenu()) {
            boolean inspecting = next == View.VARIABLES || next == View.GLOBALS
                || (next == View.VALUE && valueParent != View.OPERANDS);
            Vars.state.set(inspecting ? State.playing : State.paused);
        }
    }

    void input(int pressed, int touch, LogicBuild visible) {
        if (files.open()) {
            files.input(pressed, touch);
            return;
        }
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        boolean back = (pressed & b) != 0 || (footer && x >= 80 && x < 240);
        if (confirmation != null) {
            confirmInput(pressed, touch, back);
            return;
        }
        if (back) {
            switch (view) {
                case MENU -> {
                    if (dirty()) confirm(Confirmation.DISCARD);
                    else close();
                }
                case PROGRAM -> setView(View.MENU, 1);
                case PALETTE -> setView(View.PROGRAM, 0);
                case STATEMENT -> setView(View.PROGRAM, statement + 1);
                case OPERANDS, JUMP -> setView(View.STATEMENT, view == View.OPERANDS ? 0 : 1);
                case VARIABLES -> setView(View.MENU, 5);
                case GLOBALS -> setView(View.VARIABLES, 0);
                case VALUE -> setView(valueParent, valueReturnFocus);
                case LINKS -> setView(View.MENU, 6);
            }
            return;
        }

        refreshRows(visible);
        int count = count();
        if (count == 0) return;
        focus = Math.min(focus, count - 1);
        int page = focus / rowsPerPage;
        int pageStep = ((pressed & right) != 0 || (footer && x >= 240) ? 1 : 0)
            - ((pressed & left) != 0 || (footer && x < 80) ? 1 : 0);
        if (pageStep != 0) {
            focus = Math.max(0, Math.min((count - 1) / rowsPerPage, page + pageStep)) * rowsPerPage;
            return;
        }
        int step = ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0);
        focus = Math.floorMod(focus + step, count);
        int row = (y - 54) / 26, index = page * rowsPerPage + row;
        boolean touched = touch >= 0 && x >= 8 && x < 312 && y >= 54 && row < rowsPerPage && index < count
            && y < 54 + row * 26 + 24;
        if (touched) focus = index;
        if (!touched && (pressed & a) == 0) return;
        if (enabled(focus)) activate(focus, visible);
    }

    private void refreshRows(LogicBuild visible) {
        targetVisible = target == visible && canEdit(visible);
        if (view == View.VARIABLES) {
            if (targetVisible && UpstreamLogicVariables.showLocals(target.executor)) UpstreamLogicVariables.localRows(target.executor, variables);
            else variables.clear();
        }
    }

    private int count() {
        return switch (view) {
            case MENU -> menuRows.size() + (mapTarget == null && target.block.privileged ? 1 : 0);
            case PROGRAM, JUMP -> 1 + program.size();
            case PALETTE -> program.paletteSize();
            case STATEMENT -> statementRows.size();
            case OPERANDS -> operandTokens.size() - 1;
            case VARIABLES -> 1 + variables.size;
            case GLOBALS -> Vars.logicVars.getEntries().size;
            case VALUE -> valueRows.size();
            case LINKS -> targetVisible ? 1 + target.links.size : 1;
        };
    }

    private boolean enabled(int row) {
        return switch (view) {
            case MENU -> row == nameRow ? targetVisible : (row != 0 || dirty()) && (row != 1 || program != null);
            case PROGRAM -> row != 0 || program.canInsert();
            case STATEMENT -> switch (row) {
                case 0 -> program.tokens(statement).size() > 1;
                case 1 -> program.get(statement) instanceof JumpStatement;
                case 2 -> program.canInsert();
                case 3 -> statement > 0;
                case 4 -> statement < program.size() - 1;
                default -> true;
            };
            case GLOBALS -> !UpstreamLogicVariables.isSection(Vars.logicVars.getEntries().get(row));
            case VALUE -> valueParent == View.OPERANDS;
            case LINKS -> mapTarget == null && targetVisible && row == 0;
            default -> true;
        };
    }

    private void activate(int row, LogicBuild visible) {
        switch (view) {
            case MENU -> menuAction(row, visible);
            case PROGRAM -> {
                if (row == 0) setView(View.PALETTE, 0);
                else {
                    statement = row - 1;
                    setView(View.STATEMENT, 0);
                }
            }
            case PALETTE -> {
                statement = program.size();
                if (program.insert(statement, row)) updateProgram(View.PROGRAM, statement + 1);
            }
            case STATEMENT -> statementAction(row);
            case OPERANDS -> {
                operand = row + 1;
                showValue("Operand " + operand, operandTokens.get(operand), View.OPERANDS);
            }
            case JUMP -> {
                if (program.jumpTo(statement, row - 1)) updateProgram(View.STATEMENT, 1);
            }
            case VARIABLES -> {
                if (row == 0) setView(View.GLOBALS, 0);
                else {
                    var variable = variables.get(row - 1);
                    showValue(variable.name, UpstreamLogicVariables.localLabel(variable), View.VARIABLES);
                }
            }
            case GLOBALS -> {
                var entry = Vars.logicVars.getEntries().get(row);
                showValue(entry.name, UpstreamLogicVariables.descriptionRows(entry).toString("\n"), View.GLOBALS);
            }
            case VALUE -> editValue(row);
            case LINKS -> {
                if (target == visible && UpstreamNativeLinkTarget.sourceUnavailable(target) == null) requestedLink = target;
                else notice = "Processor is no longer available";
            }
        }
    }

    private void menuAction(int row, LogicBuild visible) {
        if (target.block.privileged && row >= nameRow) {
            if (row == nameRow) {
                editName(visible);
                return;
            }
            row--;
        }
        switch (row) {
            case 0 -> apply(visible);
            case 1 -> setView(View.PROGRAM, 0);
            case 2 -> editText.request("Logic source", pending,
                UpstreamProcessorConfiguration.MAX_SOURCE_BYTES, true, this::stageSource);
            case 3 -> importFile();
            case 4 -> {
                if (clipboard.exists()) confirm(Confirmation.EXPORT);
                else exportFile(false);
            }
            case 5 -> setView(View.VARIABLES, 0);
            case 6 -> setView(View.LINKS, 0);
            case 7 -> {
                files.show(clipboard.parent(), "mlog", null, (source, ignored) -> {
                    if (!importSource(source)) throw new IOException("Invalid processor source");
                });
                System.out.println("UPSTREAM_NATIVE_LOGIC_FILE open=import");
            }
            case 8 -> {
                files.show(clipboard.parent(), "mlog", "processor.mlog", this::exportSource);
                System.out.println("UPSTREAM_NATIVE_LOGIC_FILE open=export");
            }
        }
    }

    private void editName(LogicBuild processor) {
        if (processor != target || !available(processor) || !processor.block.privileged) return;
        String originalName = processor.tag;
        int nameLimit = LogicBlock.maxNameLength - 1;
        System.out.println("UPSTREAM_NATIVE_WORLD_PROCESSOR_NAME_EDIT x=" + processor.tileX() + " y=" + processor.tileY());
        editText.request("World processor name", originalName == null ? "" : originalName, nameLimit, false, name -> {
            if (target != processor || !available(processor)
                || UpstreamNativeInspectMenu.visibleBuilding(processor.tile) != processor) {
                notice = "Processor is no longer available";
                return;
            }
            if (!Objects.equals(originalName, processor.tag)) {
                notice = "Processor name changed. Reopen the name field.";
                return;
            }
            if (name.length() > nameLimit) {
                notice = "Name exceeds the stock limit";
                return;
            }
            if (!Objects.equals(originalName, name)) {
                processor.configure(name);
                notice = Vars.net.client() ? "Name change sent" : "Name updated";
                System.out.println("UPSTREAM_NATIVE_WORLD_PROCESSOR_NAME x=" + processor.tileX() + " y=" + processor.tileY());
            }
        });
    }

    private void statementAction(int row) {
        switch (row) {
            case 0 -> {
                operandTokens = program.tokens(statement);
                setView(View.OPERANDS, 0);
            }
            case 1 -> setView(View.JUMP, ((JumpStatement)program.get(statement)).destIndex + 1);
            case 2 -> {
                if (program.duplicate(statement)) updateProgram(View.PROGRAM, statement + 2);
            }
            case 3 -> {
                program.move(statement, statement - 1);
                updateProgram(View.PROGRAM, statement);
            }
            case 4 -> {
                program.move(statement, statement + 1);
                updateProgram(View.PROGRAM, statement + 2);
            }
            case 5 -> {
                program.remove(statement);
                updateProgram(View.PROGRAM, Math.min(statement + 1, program.size()));
            }
        }
    }

    private void showValue(String title, String value, View parent) {
        valueParent = parent;
        valueReturnFocus = focus;
        fillValue(title, value);
        setView(View.VALUE, 0);
    }

    private void fillValue(String title, String value) {
        valueTitle = title;
        valueRows.clear();
        for (String line : value.split("\n", -1)) {
            for (int start = 0; start < line.length();) {
                int end = Math.min(line.length(), start + valueColumns);
                if (end < line.length() && Character.isHighSurrogate(line.charAt(end - 1))) end--;
                valueRows.add(line.substring(start, end));
                start = end;
            }
            if (line.isEmpty()) valueRows.add("");
        }
    }

    private void editValue(int row) {
        editText.request("Logic operand", valueRows.get(row), UpstreamProcessorConfiguration.MAX_SOURCE_BYTES,
            false, result -> stageValue(row, result));
    }

    private void stageValue(int row, String result) {
        if (result.equals(valueRows.get(row))) return;
        var replacement = new ArrayList<>(valueRows);
        replacement.set(row, result);
        if (!program.replaceOperand(statement, operand, String.join("", replacement))) {
            notice = "Invalid operand. Previous value kept.";
            return;
        }
        pending = program.source();
        operandTokens = program.tokens(statement);
        fillValue(valueTitle, operandTokens.get(operand));
        notice = "";
    }

    private void updateProgram(View next, int row) {
        pending = program.source();
        setView(next, row);
    }

    private void importFile() {
        try {
            importSource(clipboard);
        } catch (RuntimeException error) {
            notice = "Import failed. Previous draft kept.";
        }
    }

    private boolean importSource(Fi file) {
        if (!file.file().isFile() || file.length() > UpstreamProcessorConfiguration.MAX_SOURCE_BYTES) {
            notice = "Cannot read " + file.name();
            return false;
        }
        return stageSource(file.readString("UTF-8"));
    }

    private boolean stageSource(String source) {
        try {
            if (source.getBytes(StandardCharsets.UTF_8).length > UpstreamProcessorConfiguration.MAX_SOURCE_BYTES
                || UpstreamProcessorConfiguration.encode(target, source) == null) {
                notice = "Source exceeds the stock processor limits.";
                return false;
            }
            var staged = UpstreamLogicStatements.checked(source, target.block.privileged, Vars.state.rules.logicUnitControl);
            program = staged;
            pending = source;
            notice = "Draft staged";
            return true;
        } catch (RuntimeException invalid) {
            notice = "Invalid source. Previous draft kept.";
            return false;
        }
    }

    private void exportSource(Fi destination, boolean replace) throws IOException {
        if (!destination.extEquals("mlog") || (destination.exists() && (!replace || !destination.file().isFile()))) {
            throw new IOException("Choose a processor source file");
        }
        File staged = File.createTempFile("mlog-", ".tmp", destination.parent().file());
        try {
            new Fi(staged).writeString(pending, false, "UTF-8");
            UpstreamSchematicPlacement.publishStagedFile(staged, destination, replace);
            notice = "Exported " + destination.name();
        } finally {
            staged.delete();
        }
    }

    private void exportFile(boolean replace) {
        try {
            exportSource(clipboard, replace);
        } catch (IOException | RuntimeException error) {
            notice = "Export failed";
        }
    }

    private void apply(LogicBuild visible) {
        if (target != visible || !canEdit(visible)) {
            notice = "Processor is no longer available";
            return;
        }
        if (!original.equals(target.code)) {
            notice = "Processor changed. Cancel and reopen.";
            return;
        }
        byte[] config = UpstreamProcessorConfiguration.encode(target, pending);
        if (config == null) {
            notice = "Draft exceeds the stock processor limits";
            return;
        }
        if (mapTarget == null) {
            target.configure(config);
        } else {
            target.readCompressed(config, true);
            mapChanged.run();
        }
        System.out.println("UPSTREAM_NATIVE_LOGIC_APPLY x=" + target.tileX() + " y=" + target.tileY());
        close();
    }

    private void confirm(Confirmation action) {
        confirmation = action;
        confirmFocused = false;
    }

    private void confirmInput(int pressed, int touch, boolean back) {
        int x = touch & 0xffff, y = touch >>> 16;
        if (back) {
            confirmation = null;
            return;
        }
        if ((pressed & left) != 0) confirmFocused = false;
        if ((pressed & right) != 0) confirmFocused = true;
        boolean tapped = touch >= 0 && y >= 110 && y < 150;
        if (tapped) confirmFocused = x >= 160;
        if ((pressed & a) != 0 || tapped) {
            var action = confirmation;
            confirmation = null;
            if (confirmFocused) {
                if (action == Confirmation.DISCARD) close();
                else exportFile(true);
            }
        }
    }

    void draw(UpstreamTerrainRenderProbe renderer, LogicBuild visible) {
        if (files.open()) {
            files.draw(renderer);
            return;
        }
        refreshRows(visible);
        int count = count(), enabled = 0;
        focus = Math.min(focus, Math.max(0, count - 1));
        int first = focus / rowsPerPage * rowsPerPage;
        List<String> rows = new ArrayList<>();
        for (int i = first; i < Math.min(first + rowsPerPage, count); i++) {
            rows.add(rowLabel(i));
            if (enabled(i)) enabled |= 1 << (i - first);
        }
        String prompt = confirmation == Confirmation.DISCARD ? "Discard logic edits?"
            : confirmation == Confirmation.EXPORT ? "Overwrite logic-clipboard.mlog?" : "";
        renderer.linkedSession(rows, title(), notice, focus - first, first > 0, first + rowsPerPage < count,
            prompt, confirmFocused, enabled);
    }

    private String title() {
        return switch (view) {
            case MENU -> dirty() ? "Processor  /  Pending edits" : "Processor";
            case PROGRAM -> "Instructions";
            case PALETTE -> "Add instruction";
            case STATEMENT -> statement + "  " + program.get(statement).localizedName();
            case OPERANDS -> "Operands";
            case JUMP -> "Jump destination";
            case VARIABLES -> "Live variables";
            case GLOBALS -> "Logic globals";
            case VALUE -> valueTitle;
            case LINKS -> "Processor links";
        };
    }

    private String rowLabel(int row) {
        return switch (view) {
            case MENU -> {
                if (target.block.privileged && row >= nameRow) {
                    if (row == nameRow) yield "Edit world processor name";
                    row--;
                }
                yield menuRows.get(row);
            }
            case PROGRAM -> row == 0 ? "Add instruction" : instructionLabel(row - 1);
            case PALETTE -> program.paletteEntry(row).localizedName();
            case STATEMENT -> statementRows.get(row);
            case OPERANDS -> "Operand " + (row + 1) + "  " + preview(operandTokens.get(row + 1));
            case JUMP -> (row - 1 == ((JumpStatement)program.get(statement)).destIndex ? "* " : "")
                + (row == 0 ? "No destination" : instructionLabel(row - 1));
            case VARIABLES -> row == 0 ? "Globals" : preview(UpstreamLogicVariables.localLabel(variables.get(row - 1)));
            case GLOBALS -> UpstreamLogicVariables.globalLabel(Vars.logicVars.getEntries().get(row));
            case VALUE -> valueRows.get(row);
            case LINKS -> !targetVisible ? "Processor no longer visible" : row == 0
                ? (mapTarget == null ? "Target link in World" : "Saved links") : linkLabel(target.links.get(row - 1));
        };
    }

    private static String linkLabel(mindustry.world.blocks.logic.LogicBlock.LogicLink link) {
        return link.name + "  " + link.x + "," + link.y + (link.valid ? "" : "  (inactive)");
    }

    private String instructionLabel(int index) {
        return index + "  " + program.get(index).localizedName();
    }

    private static String preview(String text) {
        return text.length() > 25 ? text.substring(0, 25) + "…" : text;
    }
}
