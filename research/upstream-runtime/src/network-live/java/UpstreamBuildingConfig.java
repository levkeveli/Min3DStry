import arc.Core;
import arc.files.Fi;
import arc.struct.Seq;
import arc.util.Strings;
import java.util.Arrays;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.function.Function;
import mindustry.Vars;
import mindustry.ai.UnitCommand;
import mindustry.core.GameState.State;
import mindustry.ctype.MappableContent;
import mindustry.ctype.UnlockableContent;
import mindustry.entities.Units;
import mindustry.gen.Building;
import mindustry.logic.LStatements.JumpStatement;
import mindustry.logic.LVar;
import mindustry.type.Item;
import mindustry.type.UnitType;
import mindustry.world.blocks.distribution.ItemBridge;
import mindustry.world.blocks.distribution.MassDriver;
import mindustry.world.blocks.payloads.PayloadMassDriver;
import mindustry.world.blocks.logic.LogicBlock;
import mindustry.world.blocks.logic.LogicBlock.LogicBuild;
import mindustry.world.blocks.payloads.PayloadRouter;
import mindustry.world.blocks.power.PowerNode;
import mindustry.world.blocks.units.Reconstructor.ReconstructorBuild;
import mindustry.world.blocks.units.UnitFactory;
import static mindustry.Vars.player;

/** Touch access to upstream configuration tables and building links. */
final class UpstreamBuildingConfig {
    private record Choice(MappableContent content, String label, Object value) {}

    private final Seq<Choice> choices = new Seq<>();
    private Building target;
    private boolean linking;
    private int page;
    private byte[] labels;
    private final int[] iconIds = new int[UpstreamBuildMenu.ROWS];

    private Function<String, String> processorEditor, processorSearch, processorNameEditor;
    private Fi logicClipboard;
    private enum LogicView { program, statement, palette, jumpTarget, variables, globals, globalInfo, actions, confirmClear }
    private static final int FIRST_STATEMENT_ROW = 4;
    private String paletteQuery = "";
    private int paletteInsertIndex;
    private UpstreamLogicStatements instructionProgram;
    private LogicView instructionView;
    private int focusedStatement;
    private boolean instructionsChanged;
    private boolean pauseForInstructions;
    private final Seq<LVar> variableRows = new Seq<>();
    private long nextVariableRefresh;
    private boolean globalsFromLocals;
    private String globalName;
    private Seq<String> descriptionRows;
    private int globalsPage;

    void editProcessorsWith(Function<String, String> editor, Function<String, String> search,
                            Function<String, String> rename, Fi clipboard) {
        processorEditor = editor;
        processorSearch = search;
        processorNameEditor = rename;
        logicClipboard = clipboard;
    }

    void open(Building build) {
        if (build == null || !build.isValid() || !build.block.configurable || !Units.canInteract(player, build)
                || !build.shouldShowConfigure(player)) return;
        if (build instanceof LogicBuild && processorEditor != null) {
            if (!build.configTapped()) return;
            target = build;
            linking = false;
            page = 0;
            choices.clear();
            Arrays.fill(iconIds, -1);
            refreshProcessorLabels(build.block.localizedName);
            System.out.println("UPSTREAM_PROCESSOR_CONFIG_OPEN x=" + build.tileX() + " y=" + build.tileY());
            return;
        }
        if (build instanceof PowerNode.PowerNodeBuild || build instanceof ItemBridge.ItemBridgeBuild
                || build instanceof MassDriver.MassDriverBuild || build instanceof PayloadMassDriver.PayloadDriverBuild) {
            if (!build.configTapped()) return;
            target = build;
            linking = true;
            System.out.println("UPSTREAM_LINK_CONFIG x=" + build.tileX() + " y=" + build.tileY()
                + " block=" + build.block.name);
            return;
        }
        boolean itemSelector = build.block.configurations.containsKey(Item.class);
        if (build.block.configurations.containsKey(Boolean.class)) {
            // Stock switches toggle on tap; configTapped applies the boolean.
            boolean before = (Boolean)build.config();
            build.configTapped();
            System.out.println("UPSTREAM_CONFIG_TOGGLE x=" + build.tileX() + " y=" + build.tileY()
                + " before=" + before + " after=" + build.config());
            return;
        }
        if ((!itemSelector && !(build instanceof UnitFactory.UnitFactoryBuild)
                && !(build.block instanceof PayloadRouter) && !(build instanceof ReconstructorBuild))
                || !build.configTapped()) return;
        choices.clear();
        if (itemSelector) {
            for (var item : Vars.content.items()) {
                if (UpstreamItemChoices.accepts(item)) choices.add(new Choice(item, item.localizedName, item));
            }
        } else if (build.block instanceof PayloadRouter router) {
            for (var block : Vars.content.blocks()) {
                if (router.canSort(block) && block.unlockedNow() && !block.isBanned()) {
                    choices.add(new Choice(block, block.localizedName, block));
                }
            }
        } else if (build.block instanceof UnitFactory factory) {
            for (int index = 0; index < factory.plans.size; index++) {
                var unit = factory.plans.get(index).unit;
                if (unit.unlockedNow() && !unit.isBanned()) choices.add(new Choice(unit, unit.localizedName, index));
            }
        } else if (build instanceof ReconstructorBuild reconstructor) {
            // Stock lists the produced unit's commands, or every command when no output is set.
            var unit = reconstructor.unit();
            var commands = unit == null ? Vars.content.unitCommands() : unit.commands;
            for (var command : commands) choices.add(new Choice(command, command.localized(), command));
        }
        if (choices.isEmpty()) return;
        target = build;
        page = Math.max(0, selectedIndex()) / UpstreamBuildMenu.ROWS;
        refreshLabels();
        System.out.println("UPSTREAM_CONFIG_OPEN x=" + build.tileX() + " y=" + build.tileY());
    }

    void tapLink(Building other) {
        if (other == null) {
            close();
        } else if (target instanceof LogicBuild processor) {
            if (other == processor) {
                close();
            } else if (UpstreamProcessorConfiguration.toggleLink(processor, other)) {
                System.out.println("UPSTREAM_PROCESSOR_LINK x=" + other.tileX() + " y=" + other.tileY());
            }
        } else if (Units.canInteract(player, other)) {
            if (target.onConfigureBuildTapped(other)) {
                close();
                open(other);
            } else if (other == target && target instanceof PowerNode.PowerNodeBuild) {
                close();
            }
        }
    }

    void tap(int x, int y) {
        if (y >= UpstreamBuildMenu.FOOTER_TOP) {
            if (x < 100 && previousPage()) {
                page--;
                refreshLabels();
            } else if (x >= 220 && nextPage()) {
                page++;
                refreshLabels();
            } else if (x >= 100 && x < 220) {
                if (instructionView == LogicView.program) {
                    if (instructionsChanged && target instanceof LogicBuild processor) {
                        applyProgram(processor, instructionProgram.source());
                        return;
                    }
                    closeInstructions();
                    refreshProcessorLabels(target.block.localizedName);
                } else if (instructionView == LogicView.jumpTarget) {
                    showInstructions(LogicView.statement);
                } else if (instructionView == LogicView.confirmClear) {
                    showInstructions(LogicView.actions);
                } else if (instructionView == LogicView.globalInfo) {
                    showInstructions(LogicView.globals);
                    page = globalsPage;
                    refreshInstructionLabels();
                } else if (instructionView == LogicView.globals && globalsFromLocals) {
                    showInstructions(LogicView.variables);
                } else if (instructionView != null) {
                    showInstructions(LogicView.program);
                } else {
                    close();
                }
            }
        } else if (y >= UpstreamBuildMenu.ROW_TOP && x >= 8 && x < 312) {
            int row = (y - UpstreamBuildMenu.ROW_TOP) / UpstreamBuildMenu.ROW_HEIGHT;
            if (row >= UpstreamBuildMenu.ROWS) return;
            if (target instanceof LogicBuild processor) {
                if (instructionView == null) tapProcessor(processor, row);
                else tapInstruction(processor, page * UpstreamBuildMenu.ROWS + row);
                return;
            }
            int index = page * UpstreamBuildMenu.ROWS + row;
            if (index >= choices.size) return;
            var choice = choices.get(index);
            boolean clear = Objects.equals(choice.value(), target.config());
            if (choice.value() instanceof UnitCommand command) {
                target.configure(command);
                System.out.println("UPSTREAM_RECONSTRUCTOR_COMMAND x=" + target.tileX() + " y=" + target.tileY()
                    + " command=" + command.name);
            } else if (target instanceof UnitFactory.UnitFactoryBuild && choice.content() instanceof UnitType unit) {
                if (!unit.unlockedNow() || unit.isBanned()) {
                    close();
                    return;
                }
                int plan = clear ? -1 : (Integer)choice.value();
                target.configure(plan);
                System.out.println("UPSTREAM_FACTORY_PLAN x=" + target.tileX() + " y=" + target.tileY()
                    + " plan=" + plan + " unit=" + (clear ? "none" : unit.name));
            } else {
                target.configure(clear ? null : choice.value());
                System.out.println("UPSTREAM_CONFIG_LOCAL x=" + target.tileX() + " y=" + target.tileY()
                    + " content=" + (clear ? "none" : choice.label()));
            }
            close();
        }
    }

    private void tapProcessor(LogicBuild processor, int row) {
        switch (row) {
            case 0 -> {
                if (processor.code.length() > UpstreamProcessorConfiguration.APPLET_CHARACTERS) {
                    refreshProcessorLabels(Core.bundle.get("logic.editor.keyboard-limit",
                        "Too long for keyboard. Use Import File."));
                    return;
                }
                String code = processorEditor.apply(processor.code);
                if (code != null) applyProgram(processor, code);
            }
            case 1 -> {
                try {
                    String source = readLogicClipboard();
                    if (source == null) refreshProcessorLabels(Core.bundle.get("editor.errorload"));
                    else applyProgram(processor, source);
                } catch (RuntimeException error) {
                    refreshProcessorLabels(Core.bundle.get("editor.errorload"));
                }
            }
            case 2 -> {
                try {
                    logicClipboard.writeString(processor.code, false, "UTF-8");
                    refreshProcessorLabels(Core.bundle.get("editor.saved"));
                    System.out.println("UPSTREAM_PROCESSOR_EXPORT file=" + logicClipboard.name());
                } catch (RuntimeException error) {
                    refreshProcessorLabels(Core.bundle.get("editor.errorsave"));
                }
            }
            case 3 -> linking = true;
            case 4 -> {
                instructionProgram = new UpstreamLogicStatements(processor.code, processor.block.privileged,
                    Vars.state.rules.logicUnitControl);
                instructionsChanged = false;
                focusedStatement = 0;
                pauseForInstructions = !Vars.net.active() && Vars.state.isPlaying();
                showInstructions(LogicView.program);
                System.out.println("UPSTREAM_PROCESSOR_INSTRUCTIONS count=" + instructionProgram.size());
            }
            default -> { }
        }
    }

    private void showInstructions(LogicView view) {
        instructionView = view;
        if (pauseForInstructions && !Vars.net.active() && !Vars.state.isMenu()) {
            boolean inspecting = view == LogicView.variables
                || (view == LogicView.globals || view == LogicView.globalInfo) && globalsFromLocals;
            Vars.state.set(inspecting ? State.playing : State.paused);
        }
        page = view == LogicView.program ? Math.max(0, focusedStatement + FIRST_STATEMENT_ROW) / UpstreamBuildMenu.ROWS : 0;
        if (view == LogicView.variables) nextVariableRefresh = System.nanoTime();
        if (view == LogicView.confirmClear) {
            descriptionRows = UpstreamLogicVariables.wrapRows(Core.bundle.get("logic.clear.confirm"));
        }
        refreshInstructionLabels();
        if (view == LogicView.actions) System.out.println("UPSTREAM_PROCESSOR_ACTION edit=opened");
        if (view == LogicView.confirmClear) System.out.println("UPSTREAM_PROCESSOR_ACTION clear=prompt");
        if (view == LogicView.variables || view == LogicView.globals || view == LogicView.globalInfo) {
            System.out.println("UPSTREAM_PROCESSOR_VARIABLES view=" + view + " rows=" + instructionRows()
                + " paused=" + Vars.state.isPaused());
        }
    }

    private void tapInstruction(LogicBuild processor, int row) {
        switch (instructionView) {
            case program -> {
                if (row == 0 && instructionsChanged) {
                    applyProgram(processor, instructionProgram.source());
                } else if (row == 1 && instructionProgram.canInsert()) {
                    openInstructionPalette(instructionProgram.size());
                } else if (row == 2) {
                    globalsFromLocals = false;
                    showInstructions(UpstreamLogicVariables.showLocals(processor.executor)
                        ? LogicView.variables : LogicView.globals);
                } else if (row == 3) {
                    showInstructions(LogicView.actions);
                } else if (row >= FIRST_STATEMENT_ROW && row - FIRST_STATEMENT_ROW < instructionProgram.size()) {
                    focusedStatement = row - FIRST_STATEMENT_ROW;
                    showInstructions(LogicView.statement);
                }
            }
            case palette -> {
                if (row == 0) {
                    String result = processorSearch.apply(paletteQuery);
                    if (result != null && !result.equals(paletteQuery)) {
                        paletteQuery = result;
                        instructionProgram.searchPalette(result);
                        showInstructions(LogicView.palette);
                    }
                } else if (row <= instructionProgram.paletteSize()
                        && instructionProgram.insert(paletteInsertIndex, row - 1)) {
                    instructionsChanged = true;
                    focusedStatement = paletteInsertIndex;
                    showInstructions(LogicView.program);
                }
            }
            case statement -> {
                if (row >= instructionRows()) return;
                if (row == 0 && focusedJump() != null) {
                    showInstructions(LogicView.jumpTarget);
                    System.out.println("UPSTREAM_PROCESSOR_JUMP picker=opened");
                    return;
                }
                if (row == 5 && instructionProgram.canInsert()) {
                    openInstructionPalette(focusedStatement + 1);
                    return;
                }
                switch (row) {
                    case 0, 5, 6 -> {
                        var source = new StringBuilder();
                        instructionProgram.get(focusedStatement).write(source);
                        if (source.length() > UpstreamProcessorConfiguration.APPLET_CHARACTERS) return;
                        String result = processorEditor.apply(source.toString());
                        if (result == null || result.equals(source.toString())
                                || !instructionProgram.replace(focusedStatement, result)) return;
                    }
                    case 1 -> {
                        if (!instructionProgram.duplicate(focusedStatement)) return;
                        focusedStatement++;
                    }
                    case 2 -> {
                        if (focusedStatement == 0) return;
                        instructionProgram.move(focusedStatement, focusedStatement - 1);
                        focusedStatement--;
                    }
                    case 3 -> {
                        if (focusedStatement + 1 >= instructionProgram.size()) return;
                        instructionProgram.move(focusedStatement, focusedStatement + 1);
                        focusedStatement++;
                    }
                    case 4 -> {
                        instructionProgram.remove(focusedStatement);
                        focusedStatement = Math.min(focusedStatement, instructionProgram.size() - 1);
                    }
                    default -> { return; }
                }
                instructionsChanged = true;
                showInstructions(LogicView.program);
            }
            case jumpTarget -> {
                int destination = row - 1;
                if (destination >= instructionProgram.size() || destination == focusedStatement) return;
                if (instructionProgram.setJumpTarget(focusedStatement, destination)) {
                    instructionsChanged = true;
                    System.out.println("UPSTREAM_PROCESSOR_JUMP target=" + destination);
                }
                showInstructions(LogicView.statement);
            }
            case variables -> {
                if (row == 0) {
                    globalsFromLocals = true;
                    showInstructions(LogicView.globals);
                }
            }
            case globals -> {
                if (row >= Vars.logicVars.getEntries().size) return;
                var entry = Vars.logicVars.getEntries().get(row);
                if (UpstreamLogicVariables.isSection(entry)) return;
                globalsPage = page;
                globalName = entry.name;
                descriptionRows = UpstreamLogicVariables.descriptionRows(entry);
                showInstructions(LogicView.globalInfo);
            }
            case globalInfo -> { }
            case actions -> {
                switch (row) {
                    case 0 -> showInstructions(LogicView.confirmClear);
                    case 1 -> applyProgram(processor, instructionProgram.source(), true);
                    case 2 -> copyInstructionDraft();
                    case 3 -> loadInstructionDraft(processor);
                    case 4 -> renameWorldProcessor(processor);
                    default -> { }
                }
            }
            case confirmClear -> {
                if (row == descriptionRows.size) {
                    instructionsChanged |= instructionProgram.size() > 0;
                    instructionProgram.clear();
                    focusedStatement = 0;
                    showInstructions(LogicView.program);
                    System.out.println("UPSTREAM_PROCESSOR_ACTION clear=confirmed");
                } else if (row == descriptionRows.size + 1) {
                    showInstructions(LogicView.actions);
                    System.out.println("UPSTREAM_PROCESSOR_ACTION clear=cancelled");
                }
            }
        }
    }

    private boolean canRenameWorldProcessor(LogicBuild processor) {
        return processor.block.privileged && processor.shouldShowConfigure(player) && !Vars.state.isEditor();
    }

    private void renameWorldProcessor(LogicBuild processor) {
        if (!canRenameWorldProcessor(processor)) return;
        System.out.println("UPSTREAM_WORLD_PROCESSOR_NAME prompt=true");
        String tag = processorNameEditor.apply(processor.tag == null ? "" : processor.tag);
        validate();
        if (target != processor || !canRenameWorldProcessor(processor)) return;
        if (tag != null && tag.length() < LogicBlock.maxNameLength) {
            processor.configure(tag);
            processor.tag = tag;
            System.out.println("UPSTREAM_WORLD_PROCESSOR_NAME applied=true");
        } else if (tag == null) {
            System.out.println("UPSTREAM_WORLD_PROCESSOR_NAME cancelled=true");
        }
        showInstructions(LogicView.program);
    }

    private boolean hasLogicClipboard() {
        return logicClipboard.exists() && !logicClipboard.isDirectory();
    }

    private String readLogicClipboard() {
        if (!hasLogicClipboard() || logicClipboard.length() > UpstreamProcessorConfiguration.MAX_SOURCE_BYTES) {
            return null;
        }
        return logicClipboard.readString("UTF-8");
    }

    private void copyInstructionDraft() {
        showInstructions(LogicView.program);
        try {
            logicClipboard.writeString(instructionProgram.source(), false, "UTF-8");
            System.out.println("UPSTREAM_PROCESSOR_DRAFT clipboard=copied");
        } catch (RuntimeException error) {
            refreshInstructionLabels(Core.bundle.get("editor.errorsave"));
        }
    }

    private void loadInstructionDraft(LogicBuild processor) {
        if (!hasLogicClipboard()) return;
        showInstructions(LogicView.program);
        try {
            String source = readLogicClipboard();
            if (source == null) {
                refreshInstructionLabels(Core.bundle.get("editor.errorload"));
                return;
            }
            var draft = new UpstreamLogicStatements(source, processor.block.privileged,
                Vars.state.rules.logicUnitControl);
            instructionsChanged |= !draft.source().equals(instructionProgram.source());
            instructionProgram = draft;
            focusedStatement = 0;
            showInstructions(LogicView.program);
            System.out.println("UPSTREAM_PROCESSOR_DRAFT clipboard=loaded");
        } catch (RuntimeException error) {
            refreshInstructionLabels(Core.bundle.get("editor.errorload"));
        }
    }

    private void openInstructionPalette(int index) {
        paletteQuery = "";
        paletteInsertIndex = index;
        instructionProgram.searchPalette(paletteQuery);
        showInstructions(LogicView.palette);
        System.out.println("UPSTREAM_PROCESSOR_PALETTE index=" + index);
    }

    private JumpStatement focusedJump() {
        return instructionProgram.get(focusedStatement) instanceof JumpStatement jump ? jump : null;
    }

    private String instructionLabel(int index) {
        return index + " " + instructionProgram.get(index).localizedName();
    }

    private String jumpTargetLabel(int destination) {
        if (destination == focusedStatement) return "";
        var label = destination < 0 ? Core.bundle.get("none") : instructionLabel(destination);
        return destination == focusedJump().destIndex ? "> " + label : label;
    }

    private int instructionRows() {
        return switch (instructionView) {
            case program -> FIRST_STATEMENT_ROW + instructionProgram.size();
            case statement -> 5 + (instructionProgram.canInsert() ? 1 : 0) + (focusedJump() != null ? 1 : 0);
            case palette -> 1 + instructionProgram.paletteSize();
            case jumpTarget -> 1 + instructionProgram.size();
            case variables -> 1 + variableRows.size;
            case globals -> Vars.logicVars.getEntries().size;
            case globalInfo -> descriptionRows.size;
            case actions -> canRenameWorldProcessor((LogicBuild)target) ? 5 : 4;
            case confirmClear -> descriptionRows.size + 2;
        };
    }

    private void refreshInstructionLabels() {
        refreshInstructionLabels(target.block.localizedName);
    }

    private void refreshInstructionLabels(String title) {
        var executor = ((LogicBuild)target).executor;
        if (instructionView == LogicView.variables) {
            UpstreamLogicVariables.localRows(executor, variableRows);
            int lastPage = (instructionRows() - 1) / UpstreamBuildMenu.ROWS;
            page = Math.min(page, lastPage);
        }
        var names = new String[UpstreamBuildMenu.ROWS + 1];
        Arrays.fill(names, "");
        names[0] = switch (instructionView) {
            case variables -> Core.bundle.get("variables");
            case globals -> Core.bundle.get("logic.globals");
            case palette -> Core.bundle.get("add");
            case jumpTarget -> focusedJump().localizedName();
            case globalInfo -> globalName;
            case actions -> Core.bundle.get("edit");
            case confirmClear -> Core.bundle.get("clear");
            default -> Strings.stripColors(title);
        };
        for (int slot = 0; slot < UpstreamBuildMenu.ROWS; slot++) {
            int row = page * UpstreamBuildMenu.ROWS + slot;
            if (row >= instructionRows()) break;
            names[slot + 1] = switch (instructionView) {
                case program -> switch (row) {
                    case 0 -> instructionsChanged ? Core.bundle.get("editor.apply") : "";
                    case 1 -> instructionProgram.canInsert() ? Core.bundle.get("add") : "";
                    case 2 -> Core.bundle.get(UpstreamLogicVariables.showLocals(executor) ? "variables" : "logic.globals");
                    case 3 -> Core.bundle.get("edit");
                    default -> instructionLabel(row - FIRST_STATEMENT_ROW);
                };
                case palette -> row == 0
                    ? (paletteQuery.isEmpty() ? Core.bundle.get("players.search") : Strings.stripColors(paletteQuery))
                    : instructionProgram.paletteEntry(row - 1).localizedName();
                case statement -> {
                    if (row == 0 && focusedJump() != null) yield focusedJump().localizedName();
                    yield Core.bundle.get(switch (row) {
                        case 1 -> "editor.copy";
                        case 2 -> "editor.moveup";
                        case 3 -> "editor.movedown";
                        case 4 -> "delete";
                        case 5 -> instructionProgram.canInsert() ? "add" : "edit";
                        default -> "edit";
                    });
                }
                case jumpTarget -> jumpTargetLabel(row - 1);
                case variables -> row == 0 ? Core.bundle.get("logic.globals")
                    : UpstreamLogicVariables.localLabel(variableRows.get(row - 1));
                case globals -> UpstreamLogicVariables.globalLabel(Vars.logicVars.getEntries().get(row));
                case globalInfo -> descriptionRows.get(row);
                case actions -> switch (row) {
                    case 0 -> Core.bundle.get("clear");
                    case 1 -> Core.bundle.get("logic.restart");
                    case 2 -> Core.bundle.get("copy.clipboard");
                    case 3 -> hasLogicClipboard() ? Core.bundle.get("load.clipboard") : "";
                    default -> Core.bundle.get("editor.worldprocessors.editname");
                };
                case confirmClear -> row < descriptionRows.size ? descriptionRows.get(row)
                    : Core.bundle.get(row == descriptionRows.size ? "ok" : "cancel");
            };
        }
        labels = (String.join("\0", names) + "\0").getBytes(StandardCharsets.UTF_8);
    }

    private void applyProgram(LogicBuild processor, String code) {
        applyProgram(processor, code, false);
    }

    private void applyProgram(LogicBuild processor, String code, boolean restart) {
        validate();
        if (target != processor) return;
        if (!restart && processor.code.equals(code)) {
            close();
            return;
        }
        byte[] config = UpstreamProcessorConfiguration.encode(processor, code);
        if (config == null) {
            String error = Core.bundle.get("editor.errorload");
            if (instructionView == null) refreshProcessorLabels(error);
            else refreshInstructionLabels(error);
            return;
        }
        processor.configure(config);
        if (restart) System.out.println("UPSTREAM_PROCESSOR_ACTION restart=sent");
        System.out.println("UPSTREAM_PROCESSOR_EDIT x=" + processor.tileX() + " y=" + processor.tileY()
            + " bytes=" + config.length);
        close();
    }

    private void refreshProcessorLabels(String title) {
        var names = new String[]{Strings.stripColors(title), Core.bundle.get("edit"),
            Core.bundle.get("editor.importfile"), Core.bundle.get("editor.exportfile"),
            Core.bundle.get("link", "Link"), Core.bundle.get("logic", "Logic"), ""};
        labels = (String.join("\0", names) + "\0").getBytes(StandardCharsets.UTF_8);
    }

    void validate() {
        if (target != null && (!target.isValid() || !Units.canInteract(player, target)
                || target.shouldHideConfigure(player))) close();
    }

    void close() {
        target.onConfigureClosed();
        target = null;
        linking = false;
        closeInstructions();
    }

    private void closeInstructions() {
        if (pauseForInstructions && !Vars.net.active() && Vars.state.isPaused()) Vars.state.set(State.playing);
        pauseForInstructions = false;
        instructionProgram = null;
        instructionView = null;
        focusedStatement = 0;
        variableRows.clear();
        globalName = null;
        descriptionRows = null;
    }

    private void refreshLabels() {
        if (instructionView != null) {
            refreshInstructionLabels();
            return;
        }
        int pages = Math.max(1, (choices.size + UpstreamBuildMenu.ROWS - 1) / UpstreamBuildMenu.ROWS);
        var result = new StringBuilder(target.block.localizedName).append("  ")
            .append(page + 1).append('/').append(pages).append('\0');
        for (int row = 0; row < UpstreamBuildMenu.ROWS; row++) {
            int index = page * UpstreamBuildMenu.ROWS + row;
            if (index < choices.size) {
                var choice = choices.get(index);
                result.append(choice.label());
                var content = choice.content();
                iconIds[row] = content == null ? -1 : content.id;
            } else {
                iconIds[row] = -1;
            }
            result.append('\0');
        }
        labels = result.toString().getBytes(StandardCharsets.UTF_8);
    }

    boolean isOpen() { return target != null && !linking; }
    boolean editingInstructions() { return instructionView != null; }
    boolean isLinking() { return linking; }
    Building linkSource() { return linking ? target : null; }
    byte[] labels() {
        if (instructionView == LogicView.variables) {
            long now = System.nanoTime();
            if (now - nextVariableRefresh >= 0) {
                refreshInstructionLabels();
                nextVariableRefresh = now + 250_000_000L;
            }
        }
        return labels;
    }
    int[] iconIds() { return iconIds; }
    boolean previousPage() { return page > 0; }
    boolean nextPage() {
        int count = instructionView == null ? choices.size : instructionRows();
        return (page + 1) * UpstreamBuildMenu.ROWS < count;
    }
    boolean unitPlans() { return target instanceof UnitFactory.UnitFactoryBuild; }
    boolean blockPlans() { return target != null && target.block instanceof PayloadRouter; }
    boolean reconstructorCommands() { return target instanceof ReconstructorBuild; }
    int selectedRow() { return target instanceof LogicBuild ? -1 : selectedIndex() - page * UpstreamBuildMenu.ROWS; }

    private int selectedIndex() {
        Object value = target.config();
        for (int index = 0; index < choices.size; index++) {
            if (Objects.equals(choices.get(index).value(), value)) return index;
        }
        return -1;
    }
}
