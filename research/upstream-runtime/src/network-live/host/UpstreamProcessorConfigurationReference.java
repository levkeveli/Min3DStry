import arc.Core;
import arc.files.Fi;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.core.GameState.State;
import mindustry.gen.Player;
import mindustry.logic.LAssembler;
import mindustry.logic.LCategory;
import mindustry.logic.LStatements.JumpStatement;
import mindustry.net.Net;
import mindustry.world.Tile;
import mindustry.world.blocks.logic.CanvasBlock.CanvasBuild;
import mindustry.world.blocks.logic.LogicBlock;
import mindustry.world.blocks.logic.LogicBlock.LogicBuild;

/** Runs inside the unmodified v160.8 Java server. */
public final class UpstreamProcessorConfigurationReference {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected a stock map");
        var session = UpstreamSinglePlayerSession.create(new Fi(args[0]).parent(), "en");
        session.start(new Fi(args[0]), null, "stock-processor");
        System.out.println(run());
    }

    public static String run() throws Exception {
        var team = Vars.state.rules.defaultTeam;
        var processorTile = floor(60, 60);
        var canvasTile = floor(62, 60);
        var worldTile = floor(64, 60);
        processorTile.setBlock(Blocks.microProcessor, team);
        canvasTile.setBlock(Blocks.canvas, team);
        worldTile.setBlock(Blocks.worldProcessor, team);
        var processor = (LogicBuild)processorTile.build;
        var canvas = (CanvasBuild)canvasTile.build;
        var worldProcessor = (LogicBuild)worldTile.build;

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
        String boundary = "#" + "\u01F8".repeat((maxSource - 2) / 2) + "\n";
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
        checkProcessorPalette(processor, worldProcessor);
        return "UPSTREAM_PROCESSOR_EDIT_REFERENCE source=exact links=preserved canvas=5 limits=checked instructions=stock palette=ok";
    }

    private static int stockLimit(String field) throws ReflectiveOperationException {
        var limit = LogicBlock.class.getDeclaredField(field);
        limit.setAccessible(true);
        return limit.getInt(null);
    }

    private static Tile floor(int x, int y) {
        Tile tile = Vars.world.tile(x, y);
        tile.setBlock(Blocks.air);
        tile.setFloor(Blocks.snow.asFloor());
        tile.setOverlay(Blocks.air);
        return tile;
    }

    /** The stock @editor.worldprocessors.editname action configures a privileged tag. */
    private static void checkProcessorName(LogicBuild processor, Fi clipboard) throws Exception {
        boolean editing = Vars.state.rules.allowEditWorldProcessors;
        try {
            Vars.state.rules.allowEditWorldProcessors = true;
            processor.tag = "fixture";
            var config = new UpstreamBuildingConfig();
            config.editProcessorsWith(original -> original + "!", clipboard);
            config.open(processor);
            config.tap(160, 156);
            config.tap(160, 131);
            config.tap(160, 106);
            if (!"fixture!".equals(processor.tag)) {
                throw new AssertionError("The stock name action did not configure the world-processor tag");
            }
            System.out.println("UPSTREAM_PROCESSOR_NAME_REFERENCE tag=fixture! privileged=true");
        } finally {
            Vars.state.rules.allowEditWorldProcessors = editing;
        }
    }

    private static void checkProcessorPalette(LogicBuild processor, LogicBuild worldProcessor) throws Exception {
        var previousPlayer = Vars.player;
        var clipboard = Files.createTempFile("min3ds-processor-palette-", ".mlog");
        try {
            Vars.player = Player.create();
            Vars.player.team(processor.team);
            var config = new UpstreamBuildingConfig();
            config.editProcessorsWith(original -> original, new Fi(clipboard.toFile()));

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
            checkVariables(config, processor);
            checkProgramActions(config, processor);
            checkProcessorName(worldProcessor, new Fi(clipboard.toFile()));
        } finally {
            Vars.player = previousPlayer;
            Files.deleteIfExists(clipboard);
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

            // The confirmation rows follow the wrapped stock prompt, then OK and Cancel.
            int descriptionRows = UpstreamLogicVariables.wrapRows(Core.bundle.get("logic.clear.confirm")).size;
            int ok = 56 + descriptionRows * UpstreamBuildMenu.ROW_HEIGHT;
            int cancel = ok + UpstreamBuildMenu.ROW_HEIGHT;

            config.open(processor);
            config.tap(160, 156);
            config.tap(160, 131);
            config.tap(160, 56);
            config.tap(160, cancel);
            if (!processor.code.equals(program) || !config.isOpen()) {
                throw new AssertionError("Cancel changed the original source");
            }

            config.tap(160, 56);
            config.tap(160, ok);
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
