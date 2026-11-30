import arc.Core;
import arc.Settings;
import arc.files.Fi;
import arc.mock.MockApplication;
import arc.mock.MockFiles;
import arc.struct.Seq;
import arc.util.I18NBundle;
import mindustry.Vars;
import mindustry.content.Items;
import mindustry.core.ContentLoader;
import mindustry.core.FileTree;
import mindustry.core.GameState;
import mindustry.core.Platform;
import mindustry.core.Version;
import mindustry.core.World;
import mindustry.ctype.Content;
import mindustry.ctype.ContentType;
import mindustry.ctype.MappableContent;
import mindustry.graphics.CacheLayer;
import mindustry.mod.Mods;
import mindustry.type.Item;
import mindustry.type.ItemStack;
import mindustry.type.Liquid;
import mindustry.world.blocks.production.GenericCrafter;
import mindustry.world.consumers.ConsumeItems;

/** Compares the registry created by the original local declarative mod loader. */
public final class UpstreamLocalModContentProbe {
    public static void main(String[] args) {
        var directory = new Fi(args.length == 0 ? "/3ds/min3dstry/mod-content-probe" : args[0]);
        try {
            verify(directory);
        } catch (RuntimeException | AssertionError | LinkageError error) {
            System.out.println("UPSTREAM_MOD_CONTENT_ERROR " + error);
            throw error;
        }
    }

    private static void verify(Fi directory) {
        Core.app = new MockApplication();
        Core.files = new MockFiles();
        Core.bundle = I18NBundle.createEmptyBundle();
        Core.settings = new Settings();
        Core.settings.setDataDirectory(directory);
        Core.settings.setAutosave(false);
        Core.settings.load();
        Vars.headless = true;
        Vars.skipModCode = true;
        Vars.platform = new Platform() {};
        Vars.tree = new FileTree();
        Vars.modDirectory = directory.child("mods");
        Vars.state = new GameState();
        Vars.world = new World();
        Vars.content = new ContentLoader();
        Vars.mods = new Mods();
        Version.number = 8;
        Version.build = 160;
        Version.revision = 8;

        Vars.mods.load();
        CacheLayer.init();
        Vars.content.createBaseContent();
        var original = new Seq<Seq<Content>>();
        for (var type : ContentType.all) original.add(Vars.content.<Content>getBy(type).copy());
        Vars.content.createModContent();
        Vars.content.init();
        long stockIds = 0xcbf29ce484222325L;
        for (var type : ContentType.all) {
            var entries = original.get(type.ordinal());
            for (int id = 0; id < entries.size; id++) {
                var entry = entries.get(id);
                if (entry.id != id || Vars.content.getByID(type, id) != entry) {
                    throw new AssertionError("Stock ID changed: " + type + " " + id);
                }
                stockIds = (stockIds ^ type.ordinal()) * 0x100000001b3L;
                stockIds = (stockIds ^ id) * 0x100000001b3L;
                if (entry instanceof MappableContent named) {
                    stockIds = (stockIds ^ named.name.hashCode()) * 0x100000001b3L;
                }
            }
        }
        System.out.println("UPSTREAM_MOD_CONTENT_STOCK_IDS unchanged=true hash=" + Long.toHexString(stockIds));

        if (Vars.mods.getMods().isEmpty()) {
            for (var type : ContentType.all) {
                for (Content entry : Vars.content.<Content>getBy(type)) {
                    if (entry.isModded()) throw new AssertionError("Unexpected mod content: " + entry);
                }
            }
            System.out.println("UPSTREAM_MOD_CONTENT_DONE empty=true");
            return;
        }

        Item ore = Vars.content.getByName(ContentType.item, "fixture-core-ore");
        Item alloy = Vars.content.getByName(ContentType.item, "fixture-addon-alloy");
        Liquid solvent = Vars.content.getByName(ContentType.liquid, "fixture-core-solvent");
        GenericCrafter crafter = Vars.content.getByName(ContentType.block, "fixture-addon-refiner");
        if (ore == null || alloy == null || solvent == null || crafter == null || ore.hardness != 3
                || ore.flammability != 0.25f || alloy.cost != 1.75f || solvent.viscosity != 0.42f) {
            throw new AssertionError("The installed mod registry is missing content or declared fields");
        }
        ConsumeItems input = crafter.findConsumer(consumer -> consumer instanceof ConsumeItems);
        if (crafter.size != 2 || crafter.craftTime != 45f || input == null || input.items.length != 2
                || input.items[0].item != Items.copper || input.items[0].amount != 2
                || input.items[1].item != ore || input.items[1].amount != 3
                || crafter.outputItem == null || crafter.outputItem.item != alloy || crafter.outputItem.amount != 4
                || crafter.outputLiquid == null || crafter.outputLiquid.liquid != solvent
                || crafter.outputLiquid.amount != 0.15f || crafter.requirements.length != 1
                || crafter.requirements[0].item != Items.copper || crafter.requirements[0].amount != 8) {
            throw new AssertionError("The stock block did not resolve the declared resource references");
        }
        if (Vars.content.getByName(ContentType.item, "disabled-fixture-ignored") != null
                || Vars.content.getByName(ContentType.item, "missing-dependency-ignored") != null) {
            throw new AssertionError("An inactive package registered content");
        }
        var broken = Vars.mods.getMod("broken-fixture");
        if (broken == null || broken.erroredContent.size != 1
                || !broken.erroredContent.first().minfo.sourceFile.name().equals("invalid.json")) {
            throw new AssertionError("Expected one stock parser error for invalid.json");
        }
        for (var mod : Vars.mods.getMods()) {
            if (mod != broken && mod.hasContentErrors()) {
                throw new AssertionError("Valid fixture failed to load: " + mod.name);
            }
        }
        System.out.println("UPSTREAM_MOD_CONTENT_ITEM " + ore.name + " id=" + ore.id
            + " hardness=" + ore.hardness + " flammability=" + ore.flammability);
        System.out.println("UPSTREAM_MOD_CONTENT_ITEM " + alloy.name + " id=" + alloy.id + " cost=" + alloy.cost);
        System.out.println("UPSTREAM_MOD_CONTENT_LIQUID " + solvent.name + " id=" + solvent.id
            + " viscosity=" + solvent.viscosity);
        System.out.println("UPSTREAM_MOD_CONTENT_CRAFTER " + crafter.name + " id=" + crafter.id
            + " size=" + crafter.size + " craftTime=" + crafter.craftTime
            + " consumes=" + item(input.items[0]) + "," + item(input.items[1])
            + " output=" + item(crafter.outputItem) + "," + crafter.outputLiquid.liquid.name + "/"
            + crafter.outputLiquid.amount + " requires=" + item(crafter.requirements[0]));
        System.out.println("UPSTREAM_MOD_CONTENT_DONE inactive=skipped invalid=rejected");
    }

    private static String item(ItemStack stack) {
        return stack.item.name + "/" + stack.amount;
    }
}
