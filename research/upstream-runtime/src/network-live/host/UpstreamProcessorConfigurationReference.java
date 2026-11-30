import arc.Events;
import arc.files.Fi;
import arc.func.Cons;
import arc.struct.Seq;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.content.SectorPresets;
import mindustry.core.GameState.State;
import mindustry.game.EventType.ConfigEvent;
import mindustry.gen.Player;
import mindustry.io.SaveIO;
import mindustry.logic.LAssembler;
import mindustry.logic.LCategory;
import mindustry.logic.LStatements.JumpStatement;
import mindustry.logic.LStatements.PrintFlushStatement;
import mindustry.net.Net;
import mindustry.world.blocks.logic.CanvasBlock.CanvasBuild;
import mindustry.world.blocks.logic.LogicBlock;
import mindustry.world.blocks.logic.LogicBlock.LogicBuild;

/** Runs inside the unmodified v160.8 Java server. */
public final class UpstreamProcessorConfigurationReference {
    public static String run() throws Exception {
        Vars.logic.reset();
        Vars.world.loadSector(SectorPresets.groundZero.sector);
        var team = Vars.state.rules.defaultTeam;
        var processorTile = Vars.world.tile(129, 60);
        var canvasTile = Vars.world.tile(131, 60);
        processorTile.setBlock(Blocks.microProcessor, team);
        canvasTile.setBlock(Blocks.canvas, team);
        var processor = (LogicBuild)processorTile.build;
        var canvas = (CanvasBuild)canvasTile.build;

        processor.configured(null, canvas.pos());
        if (processor.links.size != 1 || processor.links.first().x != canvas.tileX()) {
            throw new AssertionError("Original processor did not link the Canvas");
        }

        String program = "# keep original text and links\ngetlink canvas 0\nop add color 2 3\nwrite color canvas 0\nend\n";
        byte[] config = UpstreamProcessorConfiguration.encode(processor, program);
        if (config == null) throw new AssertionError("A legal stock program was rejected");
        processor.configured(null, config);
        if (!processor.code.equals(program) || processor.links.size != 1 || processor.executor.links[0] != canvas
                || processor.links.first().x != canvas.tileX() || processor.links.first().y != canvas.tileY()) {
            throw new AssertionError("Editing code lost its original source or relative building link");
        }
        processor.executor.team = team;
        for (int tick = 0; tick < 8; tick++) processor.executor.runOnce();
        if (canvas.getPixel(0) != 5) throw new AssertionError("Edited stock program did not draw to Canvas");

        // Read the pinned desktop class, not the handheld helper, for the expected limits.
        int maxSource = stockLimit("maxByteLen");
        int maxCompressed = stockLimit("maxCompressedLen");
        if (UpstreamProcessorConfiguration.MAX_SOURCE_BYTES != maxSource
                || UpstreamProcessorConfiguration.MAX_COMPRESSED_BYTES != maxCompressed) {
            throw new AssertionError("Processor editor limits differ from stock LogicBlock");
        }
        String boundary = "#" + "é".repeat((maxSource - 2) / 2) + "\n";
        byte[] boundaryConfig = UpstreamProcessorConfiguration.encode(processor, boundary);
        if (boundaryConfig == null) throw new AssertionError("The stock UTF-8 byte boundary was rejected");
        processor.configured(null, boundaryConfig);
        if (!processor.code.equals(boundary)) throw new AssertionError("Stock processor rejected the boundary program");
        processor.configured(null, config);

        String tooLarge = boundary + " ";
        if (UpstreamProcessorConfiguration.encode(processor, tooLarge) != null) {
            throw new AssertionError("The raw program size limit was ignored");
        }
        var random = new Random(160_008);
        var noisy = new StringBuilder(30_000);
        for (int i = 0; i < 30_000; i++) noisy.append((char)('!' + random.nextInt(94)));
        if (UpstreamProcessorConfiguration.encode(processor, noisy.toString()) != null) {
            throw new AssertionError("The compressed program size limit was ignored");
        }
        if (UpstreamProcessorConfiguration.encode(processor, "") == null || !processor.code.equals(program)) {
            throw new AssertionError("Validation changed the running program");
        }
        checkInstructionEditing();
        checkProcessorPalette(processor);
        return "UPSTREAM_PROCESSOR_EDIT_REFERENCE source=exact links=preserved canvas=5 limits=checked instructions=stock palette=ok";
    }

    private static int stockLimit(String field) throws ReflectiveOperationException {
        var limit = LogicBlock.class.getDeclaredField(field);
        limit.setAccessible(true);
        return limit.getInt(null);
    }

    private static void checkProcessorPalette(LogicBuild processor) throws Exception {
        var previousPlayer = Vars.player;
        var clipboard = Files.createTempFile("min3ds-processor-palette-", ".mlog");
        try {
            Vars.player = Player.create();
            Vars.player.team(processor.team);
            var config = new UpstreamBuildingConfig();
            config.editProcessorsWith(original -> original, query -> query, original -> null, new Fi(clipboard.toFile()));

            String source = "getlink canvas 0\nwrite 8 canvas 0\nend\n";
            Files.writeString(clipboard, source);
            config.open(processor);
            if (!config.isOpen()) throw new AssertionError("The stock processor did not open its palette");
            config.tap(160, 81);
            if (!processor.code.equals(source) || config.isOpen()) {
                throw new AssertionError("The import action did not submit the original mlog");
            }

            config.open(processor);
            config.tap(160, 156);
            config.tap(268, 215);
            config.tap(160, 56);
            config.tap(160, 81);
            config.tap(50, 215);
            config.tap(160, 56);
            var expected = LAssembler.read(source, false);
            expected.add(expected.peek().copy());
            if (!processor.code.equals(LAssembler.write(expected)) || processor.links.size != 1 || config.isOpen()) {
                throw new AssertionError("The instruction palette did not apply the edit or preserve its link");
            }
            checkSearchedInsertion(config, processor, clipboard);
            checkJumpTarget(config, processor);
            checkDraftClipboard(config, processor, clipboard);
            checkVariables(config, processor);
            checkProgramActions(config, processor);
            checkWorldProcessorName(config, processor, clipboard);
        } finally {
            Vars.player = previousPlayer;
            Files.deleteIfExists(clipboard);
        }
    }

    private static void checkSearchedInsertion(UpstreamBuildingConfig config, LogicBuild processor,
                                               Path clipboard) {
        var printFlush = new PrintFlushStatement();
        String source = "jump 2 always x false\nset color 5\nend\n";
        String absent = "no-stock-statement-matches-this";
        String[] responses = {null, absent, printFlush.typeName()};
        int[] next = {0};
        config.editProcessorsWith(original -> original, initial -> {
            int attempt = next[0]++;
            if (!initial.equals(attempt < 2 ? "" : absent)) {
                throw new AssertionError("The stock search query was lost or replaced on cancellation");
            }
            return responses[attempt];
        }, original -> null, new Fi(clipboard.toFile()));
        processor.configured(null, UpstreamProcessorConfiguration.encode(processor, source));
        config.open(processor);
        config.tap(160, 156); // Logic
        config.tap(160, 156); // Jump
        config.tap(160, 181); // Add after Jump
        config.tap(160, 56);  // Cancel search
        config.tap(160, 56);  // Search for an absent statement
        config.tap(160, 81);  // No result can be selected
        if (!processor.code.equals(source)) throw new AssertionError("Search changed the running program");
        config.tap(160, 56);
        config.tap(160, 81);  // Select the filtered stock Print Flush statement
        config.tap(160, 56);  // Apply the insertion

        var expected = LAssembler.read(source, false);
        ((JumpStatement)expected.first()).destIndex = 3;
        expected.insert(1, printFlush);
        if (config.isOpen() || !processor.code.equals(LAssembler.write(expected)) || processor.links.size != 1) {
            throw new AssertionError("Filtered insertion changed the target, source, or building link");
        }
        System.out.println("UPSTREAM_PROCESSOR_SEARCH_REFERENCE insertion=stock empty=checked cancel=preserved");
    }

    private static void checkJumpTarget(UpstreamBuildingConfig config, LogicBuild processor) {
        String source = "jump 3 always x false\nset unused 1\nend\nend\n"
            + "set unused 2\nset unused 3\ngetlink canvas 0\nwrite 6 canvas 0\nend\n";
        processor.configured(null, UpstreamProcessorConfiguration.encode(processor, source));

        config.open(processor);
        config.tap(160, 156); // Logic.
        config.tap(160, 156); // Jump instruction.
        config.tap(160, 56);  // Destination picker.
        config.tap(160, 81);  // The Jump itself has no selectable destination row.
        config.tap(160, 215); // Return to the Jump actions.
        config.tap(160, 215); // Return to the program.
        config.tap(160, 56);  // Apply is inactive after dismissing the picker.
        if (!config.isOpen() || !source.equals(processor.code)) {
            throw new AssertionError("Dismissing the destination picker changed the program");
        }

        config.tap(160, 156);
        config.tap(160, 56);
        config.tap(160, 56);  // Clear the target in the draft.
        config.tap(160, 56);  // Reopen the picker without applying.
        config.tap(268, 215); // Next page.
        config.tap(160, 81);  // Statement 6.
        if (!source.equals(processor.code)) throw new AssertionError("Retargeting applied the draft early");
        config.tap(160, 215);
        config.tap(160, 56);

        var expected = LAssembler.read(source, false);
        ((JumpStatement)expected.first()).destIndex = 6;
        var canvas = (CanvasBuild)processor.executor.links[0];
        for (int i = 0; i < 12; i++) processor.executor.runOnce();
        if (config.isOpen() || !LAssembler.write(expected).equals(processor.code)
                || processor.links.size != 1 || canvas.getPixel(0) != 6) {
            throw new AssertionError("The stock processor did not apply and execute the selected destination");
        }

        var draft = new UpstreamLogicStatements(source, false, true);
        var destination = draft.get(6);
        if (!draft.setJumpTarget(0, 6) || draft.setJumpTarget(0, 0)
                || !draft.insert(2, 0)) {
            throw new AssertionError("Could not set a legal target and insert a stock instruction");
        }
        draft.move(7, 5);
        var jump = (JumpStatement)draft.get(0);
        if (jump.destIndex != 5 || draft.get(5) != destination
                || !draft.setJumpTarget(0, -1) || jump.destIndex != -1) {
            throw new AssertionError("Editing changed the target statement or failed to clear the link");
        }
        System.out.println("UPSTREAM_PROCESSOR_JUMP_REFERENCE selected=stock cancelled=preserved "
            + "self=ignored cleared=ok reordered=stable canvas=6");
    }

    private static void checkDraftClipboard(UpstreamBuildingConfig config, LogicBuild processor,
                                           Path clipboard) throws Exception {
        var running = LAssembler.read("set result 7\nend\n", false);
        String source = LAssembler.write(running);
        processor.configured(null, UpstreamProcessorConfiguration.encode(processor, source));
        running.insert(1, running.first().copy());
        String expected = LAssembler.write(running);
        config.open(processor);
        config.tap(160, 156); // Logic
        config.tap(160, 156); // Select the Set instruction.
        config.tap(160, 81);  // Duplicate it in the draft.
        config.tap(160, 131); // Edit
        config.tap(160, 106); // Copy to Clipboard
        if (!Files.readString(clipboard).equals(expected) || !processor.code.equals(source)) {
            throw new AssertionError("Copy did not preserve the running program and export its visual draft");
        }

        Files.writeString(clipboard, "x".repeat(UpstreamProcessorConfiguration.MAX_SOURCE_BYTES + 1));
        config.tap(160, 131);
        config.tap(160, 131); // Reject an oversized clipboard.
        config.tap(160, 131);
        config.tap(160, 106); // The previous draft must still be available to copy.
        if (!Files.readString(clipboard).equals(expected) || !processor.code.equals(source)) {
            throw new AssertionError("Invalid clipboard data replaced the previous draft");
        }

        config.tap(160, 131);
        config.tap(160, 56);  // Clear the draft.
        config.tap(160, 106); // Confirm.
        config.tap(160, 131);
        config.tap(160, 131); // Load the copied draft.
        if (!processor.code.equals(source)) {
            throw new AssertionError("Loading a draft configured the running processor early");
        }
        config.tap(160, 56);  // Apply the copied draft through the stock config.
        if (config.isOpen() || !processor.code.equals(expected) || processor.links.size != 1) {
            throw new AssertionError("Applying the loaded draft changed its source or link");
        }
        System.out.println("UPSTREAM_PROCESSOR_DRAFT_REFERENCE copied=stock load=deferred oversized=preserved links=unchanged");
    }

    private static void checkWorldProcessorName(UpstreamBuildingConfig config, LogicBuild ordinary,
                                                 Path clipboard) throws Exception {
        var rules = Vars.state.rules;
        boolean previous = rules.allowEditWorldProcessors, previousLinks = rules.worldProcessorPlayerLink;
        var tile = Vars.world.tile(128, 60);
        tile.setBlock(Blocks.worldProcessor, ordinary.team);
        var processor = (LogicBuild)tile.build;
        var names = new Seq<String>();
        Cons<ConfigEvent> capture = event -> {
            if (event.tile == processor && event.value instanceof String name) names.add(name);
        };
        Events.on(ConfigEvent.class, capture);
        try {
            rules.allowEditWorldProcessors = false;
            config.open(processor);
            if (config.isOpen()) throw new AssertionError("Stock rules did not lock the World Processor");
            rules.allowEditWorldProcessors = true;
            rules.worldProcessorPlayerLink = true;
            String program = "set result 7\nend\n";
            processor.configured(null, UpstreamProcessorConfiguration.encode(processor, program));
            var canvas = Vars.world.build(131, 60);
            processor.configured(null, canvas.pos());
            if (processor.links.size != 1 || processor.executor.links[0] != canvas) {
                throw new AssertionError("The stock World Processor did not link the fixture Canvas");
            }
            processor.configured(null, "Original");
            String replacement = "\u00c5".repeat(LogicBlock.maxNameLength - 1);
            String[] answers = {null, "X".repeat(LogicBlock.maxNameLength), replacement, "Forbidden"};
            int[] attempts = {0};
            config.editProcessorsWith(source -> source, query -> query, initial -> {
                int attempt = attempts[0]++;
                if (!initial.equals(attempt < 3 ? "Original" : replacement)) {
                    throw new AssertionError("Edit Name did not load the original stock tag");
                }
                if (attempt == 3) rules.allowEditWorldProcessors = false;
                return answers[attempt];
            }, new Fi(clipboard.toFile()));

            config.open(ordinary);
            config.tap(160, 156);
            config.tap(160, 131);
            config.tap(160, 156);
            if (attempts[0] != 0) throw new AssertionError("An ordinary processor offered Edit Name");
            config.close();

            config.open(processor);
            config.tap(160, 156);
            for (int i = 0; i < 4; i++) {
                config.tap(160, 131); // Edit
                config.tap(160, 156); // Edit Name
                String expected = i < 2 ? "Original" : replacement;
                if (!expected.equals(processor.tag) || names.size != (i < 2 ? 0 : 1)) {
                    throw new AssertionError("The stock tag or configuration changed unexpectedly");
                }
            }
            if (!names.first().equals(replacement) || !processor.code.equals(program)
                    || processor.links.size != 1 || processor.executor.links[0] != canvas) {
                throw new AssertionError("Naming changed the running program or link");
            }
            if (config.isOpen()) config.close();
            Path directory = Files.createTempDirectory("min3ds-world-processor-name-");
            Path save = directory.resolve("named.msav");
            try {
                SaveIO.save(new Fi(save.toFile()));
                SaveIO.load(new Fi(save.toFile()));
                var reopened = (LogicBuild)Vars.world.build(128, 60);
                if (!replacement.equals(reopened.tag) || !program.equals(reopened.code)
                        || reopened.links.size != 1 || reopened.links.first().x != 131 || reopened.links.first().y != 60) {
                    throw new AssertionError("The original save lost the World Processor tag, program or link");
                }
            } finally {
                Files.deleteIfExists(save);
                Files.deleteIfExists(directory);
            }
            System.out.println("UPSTREAM_WORLD_PROCESSOR_NAME_REFERENCE stock=ok cancel=preserved oversized=rejected "
                + "access=rechecked save=stock");
        } finally {
            if (config.isOpen()) config.close();
            Events.remove(ConfigEvent.class, capture);
            Vars.state.rules.allowEditWorldProcessors = previous;
            Vars.state.rules.worldProcessorPlayerLink = previousLinks;
        }
    }

    private static void checkVariables(UpstreamBuildingConfig config, LogicBuild processor) throws InterruptedException {
        var net = Vars.net;
        var state = Vars.state.getState();
        String program = "set result 1\nop add result result 1.5\nend\n";
        try {
            Vars.net = new Net(null);
            Vars.state.set(State.playing);
            processor.configured(null, UpstreamProcessorConfiguration.encode(processor, program));
            processor.executor.runOnce();

            config.open(processor);
            config.tap(160, 156);
            if (!Vars.state.isPaused()) throw new AssertionError("The local instruction editor did not pause");
            config.tap(160, 106);
            String rows = new String(config.labels(), StandardCharsets.UTF_8);
            if (!Vars.state.isPlaying() || !rows.contains("result  1  number")) {
                throw new AssertionError("The Variables view did not show the live stock number: " + rows);
            }
            processor.executor.runOnce();
            Thread.sleep(260);
            rows = new String(config.labels(), StandardCharsets.UTF_8);
            if (!rows.contains("result  2.5  number")) {
                throw new AssertionError("The Variables view did not refresh the running value: " + rows);
            }
            config.tap(160, 56);
            rows = new String(config.labels(), StandardCharsets.UTF_8);
            if (!Vars.state.isPlaying() || !rows.contains("@this")) {
                throw new AssertionError("The Globals view did not retain the stock order");
            }
            config.tap(160, 81);
            if (!new String(config.labels(), StandardCharsets.UTF_8).startsWith("@this\0")) {
                throw new AssertionError("The global variable description did not open");
            }
            config.tap(160, 215);
            config.tap(160, 215);
            config.tap(160, 215);
            if (!Vars.state.isPaused()) throw new AssertionError("Returning to the editor did not restore pause");
            config.tap(160, 215);
            if (!Vars.state.isPlaying() || !processor.code.equals(program)) {
                throw new AssertionError("Closing the inspector changed the running program or left it paused");
            }
            System.out.println("UPSTREAM_PROCESSOR_VARIABLES_REFERENCE number=2.5 globals=stock pause=ok source=unchanged");
        } finally {
            Vars.net = net;
            Vars.state.set(state);
        }
    }

    private static void checkProgramActions(UpstreamBuildingConfig config, LogicBuild processor) {
        var net = Vars.net;
        var state = Vars.state.getState();
        String program = LAssembler.write(LAssembler.read("set result 7\nend\n", false));
        try {
            Vars.net = new Net(null);
            Vars.state.set(State.playing);
            processor.configured(null, UpstreamProcessorConfiguration.encode(processor, program));
            processor.executor.runOnce();
            if (processor.executor.counter.numval == 0) throw new AssertionError("The fixture did not run");
            var links = processor.links.copy();

            config.open(processor);
            config.tap(160, 156);
            config.tap(160, 131);
            config.tap(160, 81);
            if (config.isOpen() || processor.executor.counter.numval != 0 || !processor.code.equals(program)) {
                throw new AssertionError("Restart did not reset the original executor with unchanged source");
            }

            config.open(processor);
            config.tap(160, 156);
            config.tap(160, 131);
            config.tap(160, 56);
            config.tap(160, 131);
            config.tap(160, 215);
            config.tap(160, 215);
            if (!processor.code.equals(program)) throw new AssertionError("Cancel changed the original source");

            config.tap(160, 156);
            config.tap(160, 131);
            config.tap(160, 56);
            config.tap(160, 106);
            if (!processor.code.equals(program) || !config.isOpen()) {
                throw new AssertionError("Clearing sent a configuration before leaving the editor");
            }
            config.tap(160, 215);
            if (config.isOpen() || !processor.code.isEmpty() || processor.executor.instructions.length != 0
                    || processor.links.size != links.size || processor.links.first().x != links.first().x
                    || processor.links.first().y != links.first().y) {
                throw new AssertionError("Leaving the editor did not apply the cleared program with original links");
            }
            System.out.println("UPSTREAM_PROCESSOR_ACTIONS_REFERENCE restart=stock clear=stock cancel=preserved links=unchanged");
        } finally {
            Vars.net = net;
            Vars.state.set(state);
        }
    }

    private static void checkInstructionEditing() {
        var model = new UpstreamLogicStatements("jump 2 always x false\nset color 5\nend\n", false, false);
        int end = -1;
        for (int i = 0; i < model.paletteSize(); i++) {
            var row = model.paletteEntry(i);
            if (row.privileged() || row.hidden() || row.category() == LCategory.unit) {
                throw new AssertionError("Stock permission filter leaked a restricted instruction");
            }
            if (row.statementKey().equals("end")) end = i;
        }
        String localized = new PrintFlushStatement().localizedName();
        model.searchPalette(localized);
        if (model.paletteSize() != 1 || !(model.paletteEntry(0) instanceof PrintFlushStatement)) {
            throw new AssertionError("The localized stock name did not select Print Flush");
        }
        model.searchPalette("");
        if (end < 0 || !model.insert(0, end) || ((JumpStatement)model.get(1)).destIndex != 3) {
            throw new AssertionError("Inserting before a jump changed its target");
        }
        if (!model.duplicate(1) || ((JumpStatement)model.get(1)).destIndex != 4
            || ((JumpStatement)model.get(2)).destIndex != 4) {
            throw new AssertionError("The copied jump did not retain the original target");
        }
        model.move(4, 0);
        if (((JumpStatement)model.get(2)).destIndex != 0 || ((JumpStatement)model.get(3)).destIndex != 0) {
            throw new AssertionError("Moving a target left a stale jump address");
        }
        model.remove(0);
        if (((JumpStatement)model.get(1)).destIndex != -1 || ((JumpStatement)model.get(2)).destIndex != -1) {
            throw new AssertionError("Removing a target left an active jump");
        }
        if (!model.replace(1, "set color 7") || !model.source().contains("set color 7\n")) {
            throw new AssertionError("The stock assembler did not serialize the edited statement");
        }
    }
}
