import java.util.ArrayList;
import java.util.Locale;

import arc.files.Fi;
import arc.func.Boolc;
import arc.func.Boolp;
import arc.func.Cons;
import arc.func.Floatc;
import arc.func.Floatp;
import arc.func.Intc;
import arc.func.Intp;
import arc.func.Prov;
import arc.graphics.Color;
import arc.struct.Seq;
import arc.util.serialization.JsonReader;
import arc.util.serialization.JsonWriter;
import mindustry.Vars;
import mindustry.audio.MusicContainer;
import mindustry.content.Items;
import mindustry.content.Planets;
import mindustry.ctype.ContentType;
import mindustry.editor.Arm11MapEditor;
import mindustry.game.Rules;
import mindustry.game.Team;
import mindustry.io.JsonIO;
import mindustry.type.ItemStack;
import mindustry.type.Weather;
import mindustry.type.Weather.WeatherEntry;

/** Bottom-screen controls for the stock CustomRulesDialog model. */
final class UpstreamNativeEditorRules {
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private static final int pageSize = 6;
    private static final Boolp available = () -> true;
    private enum Section { INDEX, WAVES, BUILDING, UNITS, COMBAT, ENVIRONMENT, TEAMS, PLAYER_TEAM, ENEMY_TEAM,
        TEAM_RULES, BANNED_BLOCKS, BANNED_UNITS, LOADOUT, WEATHER, WEATHER_ENTRY, WEATHER_ADD, PLANET, SEARCH, EDIT }
    private static final Section[] searchable = {
        Section.WAVES, Section.BUILDING, Section.UNITS, Section.COMBAT, Section.ENVIRONMENT, Section.TEAMS
    };
    private record Row(String label, Boolp condition, Runnable action) {}

    private final Arm11MapEditor editor;
    private final Runnable edited;
    private final Fi clipboard;
    private final UpstreamNativeTextEntry keyboard = new UpstreamNativeTextEntry();
    private final ArrayList<Row> rows = new ArrayList<>();
    private Rules draft;
    private Section section, searchedSection;
    private Team team;
    private WeatherEntry weatherEntry;
    private String baseline, title, notice, query, prompt;
    private Runnable confirmed;
    private int focus, searchFocus;
    private boolean changed, confirmFocus;

    UpstreamNativeEditorRules(Arm11MapEditor editor, Runnable edited) {
        this(editor, edited, new Fi("/3ds/min3dstry/rules-clipboard.json"));
    }

    UpstreamNativeEditorRules(Arm11MapEditor editor, Runnable edited, Fi clipboard) {
        this.editor = editor;
        this.edited = edited;
        this.clipboard = clipboard;
    }

    boolean open() {
        return draft != null;
    }

    boolean show() {
        try {
            String stored = editor.tags.get("rules");
            draft = stored == null ? Vars.state.rules.copy() : JsonIO.read(Rules.class, stored);
            baseline = JsonIO.write(draft);
            changed = false;
            confirmed = null;
            notice = "";
            query = "";
            searchedSection = null;
            show(Section.INDEX, 0);
            System.out.println("UPSTREAM_NATIVE_EDITOR_RULES_OPEN");
            return true;
        } catch (RuntimeException invalid) {
            close();
            return false;
        }
    }

    private void close() {
        draft = null;
        baseline = null;
        rows.clear();
        confirmed = null;
    }

    private void apply() {
        String serialized = JsonIO.write(draft);
        if (changed && !baseline.equals(serialized)) {
            // SaveVersion writes the live Rules even when the Map already has a rules tag.
            Vars.state.rules = draft;
            editor.tags.put("rules", serialized);
            edited.run();
            System.out.println("UPSTREAM_NATIVE_EDITOR_RULES_APPLIED fog=" + draft.fog + " waveTeam=" + draft.waveTeam.name);
        }
        close();
    }

    private void show(Section next, int position) {
        section = next;
        rows.clear();
        title = title(next);
        populate(next);
        focus = Math.min(position, rows.size() - 1);
    }

    private String title(Section view) {
        return switch (view) {
            case INDEX -> "Map rules";
            case WAVES -> "Waves";
            case BUILDING -> "Building and core";
            case UNITS -> "Units";
            case COMBAT -> "Combat";
            case ENVIRONMENT -> "Environment";
            case TEAMS -> "Map teams";
            case PLAYER_TEAM -> "Player team";
            case ENEMY_TEAM -> "Enemy team";
            case TEAM_RULES -> team.localized() + " / Rules";
            case BANNED_BLOCKS -> draft.blockWhitelist ? "Allowed blocks" : "Banned blocks";
            case BANNED_UNITS -> draft.unitWhitelist ? "Allowed units" : "Banned units";
            case LOADOUT -> "Starting items";
            case WEATHER -> "Weather";
            case WEATHER_ENTRY -> weatherEntry.weather.localizedName + " / Weather";
            case WEATHER_ADD -> "Add weather";
            case PLANET -> "Planet rules";
            case SEARCH -> "Find a rule";
            case EDIT -> "Edit map rules";
        };
    }

    private void populate(Section next) {
        switch (next) {
            case INDEX -> {
                row("Apply rules", this::apply);
                row("Waves", () -> show(Section.WAVES, 0));
                row("Building and core", () -> show(Section.BUILDING, 0));
                row("Units", () -> show(Section.UNITS, 0));
                row("Combat", () -> show(Section.COMBAT, 0));
                row("Environment", () -> show(Section.ENVIRONMENT, 0));
                row("Teams", () -> show(Section.TEAMS, 0));
                row("Search rules", () -> show(Section.SEARCH, 0));
                row("Import, export and reset", () -> show(Section.EDIT, 0));
            }
            case WAVES -> waves();
            case BUILDING -> building();
            case UNITS -> units();
            case COMBAT -> combat();
            case ENVIRONMENT -> environment();
            case TEAMS -> teams();
            case PLAYER_TEAM, ENEMY_TEAM -> chooseTeam();
            case TEAM_RULES -> teamRules(draft.teams.get(team));
            case BANNED_BLOCKS -> bannedBlocks();
            case BANNED_UNITS -> bannedUnits();
            case LOADOUT -> loadout();
            case WEATHER -> weather();
            case WEATHER_ENTRY -> weatherEntry();
            case WEATHER_ADD -> weatherChoices();
            case PLANET -> planets();
            case SEARCH -> search();
            case EDIT -> edit();
        }
    }

    private void edit() {
        row("Import rules JSON", this::importRules);
        row("Export rules JSON", () -> {
            if (clipboard.exists()) ask("Overwrite rules clipboard?", this::exportRules);
            else exportRules();
        });
        row("Reset all map rules",
            () -> ask("Reset rules, waves, objectives?", () -> replaceRules(new Rules())));
    }

    private void importRules() {
        try {
            if (!clipboard.exists() || clipboard.isDirectory() || clipboard.length() > 4L * 1024 * 1024) {
                throw new IllegalArgumentException();
            }
            String text = clipboard.readString("UTF-8").strip();
            if (!text.startsWith("{")) throw new IllegalArgumentException();
            Rules imported = JsonIO.read(Rules.class, text);
            // Match CustomRulesDialog: these two fields belong to the destination map.
            imported.spawns = draft.spawns;
            imported.objectives = draft.objectives;
            ask("Replace staged map rules?", () -> replaceRules(imported));
        } catch (RuntimeException invalid) {
            notice = "Could not read rules clipboard";
        }
    }

    private void exportRules() {
        try {
            Rules exported = draft.copy();
            exported.spawns = new Seq<>();
            clipboard.writeString(JsonIO.write(exported), false, "UTF-8");
            notice = "Wrote rules-clipboard.json";
            System.out.println("UPSTREAM_NATIVE_EDITOR_RULE_CLIPBOARD action=export");
        } catch (RuntimeException failure) {
            notice = "Could not write rules clipboard";
        }
    }

    private void replaceRules(Rules replacement) {
        draft = replacement;
        changed = true;
        show(Section.EDIT, focus);
    }

    private void ask(String message, Runnable action) {
        prompt = message;
        confirmed = action;
        confirmFocus = false;
    }

    private void search() {
        var matches = new ArrayList<Row>();
        if (!query.isEmpty()) {
            for (Section source : searchable) {
                rows.clear();
                populate(source);
                addMatches(matches, title(source), source, null);
            }
            for (Team candidate : Team.baseTeams) {
                rows.clear();
                // Only the field names are needed here. Do not create overrides in the map draft.
                teamRules(new Rules.TeamRule(candidate));
                addMatches(matches, candidate.localized(), Section.TEAM_RULES, candidate);
            }
        }
        rows.clear();
        row(query.isEmpty() ? "Search rules" : "Search  " + query, () ->
            keyboard.request("Find a rule", query, 80, false, entered -> {
                query = entered.trim().replaceAll(" +", " ");
                show(Section.SEARCH, 0);
                if (!query.isEmpty() && rows.size() == 1) notice = "No matching rules";
            }));
        rows.addAll(matches);
    }

    private void addMatches(ArrayList<Row> matches, String category, Section source, Team candidate) {
        String normalized = query.toLowerCase(Locale.ROOT);
        for (int index = 0; index < rows.size(); index++) {
            String label = rows.get(index).label();
            int value = label.indexOf("  ");
            if (value >= 0) label = label.substring(0, value);
            String name = label + " / " + category;
            if (!name.toLowerCase(Locale.ROOT).contains(normalized)) continue;
            int field = index;
            matches.add(new Row(name, available, () -> {
                searchedSection = source;
                searchFocus = focus;
                if (candidate != null) team = candidate;
                show(source, field);
            }));
        }
    }

    private void row(String name, Runnable action) {
        rows.add(new Row(name, available, action));
    }

    private void check(String name, Boolp value, Boolc change) {
        check(name, value, change, available);
    }

    private void check(String name, Boolp value, Boolc change, Boolp condition) {
        rows.add(new Row(name + (value.get() ? "  On" : "  Off"), condition, () -> {
            change.get(!value.get());
            changed = true;
            show(section, focus);
        }));
    }

    private void number(String name, Floatp value, Floatc change) {
        number(name, value, change, 0, Float.MAX_VALUE, available);
    }

    private void number(String name, Floatp value, Floatc change, float min, float max, Boolp condition) {
        String current = Float.toString(value.get());
        rows.add(new Row(name + "  " + current, condition, () -> keyboard.request(name, current, 32, false, entered -> {
            try {
                float updated = Float.parseFloat(entered.trim());
                if (!Float.isFinite(updated) || updated < min || updated > max) throw new NumberFormatException();
                if (updated != value.get()) {
                    change.get(updated);
                    changed = true;
                }
                notice = "";
                show(section, focus);
            } catch (NumberFormatException invalid) {
                notice = "Invalid " + name;
            }
        })));
    }

    private void integer(String name, Intp value, Intc change, int min, int max, Boolp condition) {
        String current = Integer.toString(value.get());
        rows.add(new Row(name + "  " + current, condition, () -> keyboard.request(name, current, 12, false, entered -> {
            try {
                int updated = Integer.parseInt(entered.trim());
                if (updated < min || updated > max) throw new NumberFormatException();
                if (updated != value.get()) {
                    change.get(updated);
                    changed = true;
                }
                notice = "";
                show(section, focus);
            } catch (NumberFormatException invalid) {
                notice = "Invalid " + name;
            }
        })));
    }

    private void music(String name, Prov<Seq<MusicContainer>> value, Cons<Seq<MusicContainer>> change) {
        var tracks = value.get();
        var initial = new StringBuilder();
        if (tracks != null) {
            for (var track : tracks) {
                if (!initial.isEmpty()) initial.append(", ");
                initial.append(JsonWriter.OutputType.minimal.quoteValue(track.name));
            }
        }
        String current = initial.toString();
        String label = name + (tracks == null ? "  Default" : "  " + tracks.size + " custom");
        rows.add(new Row(label, () -> !draft.disableMusic, () ->
            keyboard.request(name, current, Math.max(2048, current.length()), false, entered -> {
                if (entered.equals(current)) return;
                try {
                    Seq<MusicContainer> updated = entered.isBlank() ? null
                        : Seq.map(new JsonReader().parse("[" + entered + "]").asStringArray(), MusicContainer::new);
                    change.get(updated);
                    changed = true;
                    show(section, focus);
                } catch (RuntimeException invalid) {
                    notice = "Enter track names separated by commas";
                }
            })));
    }

    private void waves() {
        Boolp enabled = () -> draft.waves;
        Boolp timed = () -> draft.waves && draft.waveTimer;
        check("Waves", enabled, value -> draft.waves = value);
        check("Allow sending waves", () -> draft.waveSending, value -> draft.waveSending = value, enabled);
        check("Wave timer", () -> draft.waveTimer, value -> draft.waveTimer = value, enabled);
        check("Wait for enemies", () -> draft.waitEnemies, value -> draft.waitEnemies = value, timed);
        check("Random wave AI", () -> draft.randomWaveAI, value -> draft.randomWaveAI = value, enabled);
        check("Spawn at enemy cores", () -> draft.wavesSpawnAtCores, value -> draft.wavesSpawnAtCores = value, enabled);
        check("Air units use spawns", () -> draft.airUseSpawns, value -> draft.airUseSpawns = value, enabled);
        integer("Victory wave", () -> draft.winWave, value -> draft.winWave = value, 0, Integer.MAX_VALUE, enabled);
        number("Wave interval (seconds)", () -> draft.waveSpacing / 60f, value -> draft.waveSpacing = value * 60f,
            1, Float.MAX_VALUE / 60f, timed);
        number("Initial delay (seconds)", () -> draft.initialWaveSpacing / 60f,
            value -> draft.initialWaveSpacing = value * 60f, 0, Float.MAX_VALUE / 60f, timed);
        number("Drop zone radius (tiles)", () -> draft.dropZoneRadius / Vars.tilesize,
            value -> draft.dropZoneRadius = value * Vars.tilesize, 0, Float.MAX_VALUE / Vars.tilesize, enabled);
    }

    private void building() {
        check("Infinite resources", () -> draft.infiniteResources, value -> draft.infiniteResources = value);
        check("Build and configure cores", () -> draft.coreBuildAndConfig, value -> draft.coreBuildAndConfig = value);
        check("Only deposit into cores", () -> draft.onlyDepositCore, value -> draft.onlyDepositCore = value);
        check("Core unloaders", () -> draft.allowCoreUnloaders, value -> draft.allowCoreUnloaders = value);
        check("Repair derelict blocks", () -> draft.derelictRepair, value -> draft.derelictRepair = value);
        check("Reactor explosions", () -> draft.reactorExplosions, value -> draft.reactorExplosions = value);
        check("Allow schematics", () -> draft.schematicsAllowed, value -> draft.schematicsAllowed = value);
        check("Core incinerates overflow", () -> draft.coreIncinerates, value -> draft.coreIncinerates = value);
        check("Edit world processors", () -> draft.allowEditWorldProcessors, value -> draft.allowEditWorldProcessors = value);
        check("Disable world processors", () -> draft.disableWorldProcessors, value -> draft.disableWorldProcessors = value);
        number("Build cost", () -> draft.buildCostMultiplier, value -> draft.buildCostMultiplier = value,
            0, Float.MAX_VALUE, () -> !draft.infiniteResources);
        number("Build speed", () -> draft.buildSpeedMultiplier, value -> draft.buildSpeedMultiplier = value,
            0.001f, 50, available);
        number("Deconstruction refund", () -> draft.deconstructRefundMultiplier,
            value -> draft.deconstructRefundMultiplier = value, 0, 1, () -> !draft.infiniteResources);
        number("Block health", () -> draft.blockHealthMultiplier, value -> draft.blockHealthMultiplier = value);
        number("Block damage", () -> draft.blockDamageMultiplier, value -> draft.blockDamageMultiplier = value);
        check("Clean up dead teams", () -> draft.cleanupDeadTeams, value -> draft.cleanupDeadTeams = value, () -> draft.pvp);
        check("Hide banned blocks", () -> draft.hideBannedBlocks, value -> draft.hideBannedBlocks = value);
        check("Block list is a whitelist", () -> draft.blockWhitelist, value -> draft.blockWhitelist = value);
        row("Edit block list", () -> show(Section.BANNED_BLOCKS, 0));
        row("Starting items", () -> show(Section.LOADOUT, 0));
    }

    private void units() {
        check("Unit cap varies by cores", () -> draft.unitCapVariable, value -> draft.unitCapVariable = value);
        check("Unit payloads explode", () -> draft.unitPayloadsExplode, value -> draft.unitPayloadsExplode = value);
        integer("Unit cap", () -> draft.unitCap, value -> draft.unitCap = value, -999, 999, available);
        number("Factory delay (seconds)", () -> draft.unitFactoryActivationDelay / 60f,
            value -> draft.unitFactoryActivationDelay = value * 60f, 0, Float.MAX_VALUE / 60f, available);
        number("Unit damage", () -> draft.unitDamageMultiplier, value -> draft.unitDamageMultiplier = value);
        number("Unit crash damage", () -> draft.unitCrashDamageMultiplier, value -> draft.unitCrashDamageMultiplier = value);
        number("Unit mining speed", () -> draft.unitMineSpeedMultiplier, value -> draft.unitMineSpeedMultiplier = value);
        number("Unit build speed", () -> draft.unitBuildSpeedMultiplier, value -> draft.unitBuildSpeedMultiplier = value,
            0, 50, available);
        number("Unit cost", () -> draft.unitCostMultiplier, value -> draft.unitCostMultiplier = value);
        check("Logic unit control", () -> draft.logicUnitControl, value -> draft.logicUnitControl = value);
        check("Logic building", () -> draft.logicUnitBuild, value -> draft.logicUnitBuild = value, () -> draft.logicUnitControl);
        check("Logic deconstruction", () -> draft.logicUnitDeconstruct, value -> draft.logicUnitDeconstruct = value,
            () -> draft.logicUnitControl);
        check("Unit list is a whitelist", () -> draft.unitWhitelist, value -> draft.unitWhitelist = value);
        row("Edit unit list", () -> show(Section.BANNED_UNITS, 0));
    }

    private void combat() {
        check("Attack mode", () -> draft.attackMode, value -> draft.attackMode = value);
        check("Core capture", () -> draft.coreCapture, value -> draft.coreCapture = value);
        check("Check placement range", () -> draft.placeRangeCheck, value -> draft.placeRangeCheck = value);
        check("Polygon core protection", () -> draft.polygonCoreProtection, value -> draft.polygonCoreProtection = value);
        number("Enemy core radius (tiles)", () -> Math.min(draft.enemyCoreBuildRadius / Vars.tilesize, 200),
            value -> draft.enemyCoreBuildRadius = value * Vars.tilesize,
            0, Float.MAX_VALUE / Vars.tilesize, () -> !draft.polygonCoreProtection);
        check("Disable pausing", () -> draft.pauseDisabled, value -> draft.pauseDisabled = value);
        check("Explosion damage", () -> draft.damageExplosions, value -> draft.damageExplosions = value);
        check("Fire", () -> draft.fire, value -> draft.fire = value);
    }

    private void environment() {
        check("Fog of war", () -> draft.fog, value -> draft.fog = value);
        check("Lighting", () -> draft.lighting, value -> draft.lighting = value);
        number("Solar output", () -> draft.solarMultiplier, value -> draft.solarMultiplier = value);
        check("Unit lights", () -> draft.unitLight, value -> draft.unitLight = value);
        check("Always play music", () -> draft.alwaysPlayMusic, value -> draft.alwaysPlayMusic = value,
            () -> !draft.disableMusic);
        check("Disable music", () -> draft.disableMusic, value -> draft.disableMusic = value);
        check("Limit map area", () -> draft.limitMapArea, value -> draft.limitMapArea = value);
        Boolp bounded = () -> draft.limitMapArea;
        integer("Area X", () -> draft.limitX, value -> draft.limitX = value, 0, 10000, bounded);
        integer("Area Y", () -> draft.limitY, value -> draft.limitY = value, 0, 10000, bounded);
        integer("Area width", () -> draft.limitWidth, value -> draft.limitWidth = value, 0, 10000, bounded);
        integer("Area height", () -> draft.limitHeight, value -> draft.limitHeight = value, 0, 10000, bounded);
        row("Weather", () -> show(Section.WEATHER, 0));
        row("Planet  " + draft.planet.localizedName, () -> show(Section.PLANET, 0));
        row("Ambient light  " + draft.ambientLight, () ->
            keyboard.request("Ambient RGBA (hex)", draft.ambientLight.toString(), 8, false, entered -> {
                if (!entered.matches("[0-9a-fA-F]{6}(?:[0-9a-fA-F]{2})?")) {
                    notice = "Enter six or eight hex digits";
                    return;
                }
                Color color = Color.valueOf(entered);
                if (!color.equals(draft.ambientLight)) {
                    draft.ambientLight.set(color);
                    changed = true;
                }
                show(Section.ENVIRONMENT, focus);
            }));
        music("Ambient music tracks", () -> draft.ambientMusic, value -> draft.ambientMusic = value);
        music("Dark music tracks", () -> draft.darkMusic, value -> draft.darkMusic = value);
    }

    private void teams() {
        row("Player team  " + draft.defaultTeam.localized(), () -> show(Section.PLAYER_TEAM, 0));
        row("Enemy team  " + draft.waveTeam.localized(), () -> show(Section.ENEMY_TEAM, 0));
        for (Team choice : Team.baseTeams) row(choice.localized() + " rules", () -> {
            team = choice;
            show(Section.TEAM_RULES, 0);
        });
    }

    private void chooseTeam() {
        boolean player = section == Section.PLAYER_TEAM;
        for (Team choice : Team.baseTeams) {
            Team current = player ? draft.defaultTeam : draft.waveTeam;
            row(choice.localized() + (choice == current ? "  Selected" : ""), () -> {
                if (choice != current) {
                    if (player) draft.defaultTeam = choice;
                    else draft.waveTeam = choice;
                    changed = true;
                }
                show(Section.TEAMS, player ? 0 : 1);
            });
        }
    }

    private void teamRules(Rules.TeamRule options) {
        number("Block health", () -> options.blockHealthMultiplier, value -> options.blockHealthMultiplier = value);
        number("Block damage", () -> options.blockDamageMultiplier, value -> options.blockDamageMultiplier = value);
        check("RTS AI", () -> options.rtsAi, value -> options.rtsAi = value, () -> team != draft.defaultTeam);
        integer("Minimum RTS squad", () -> options.rtsMinSquad, value -> options.rtsMinSquad = value,
            0, 100, () -> options.rtsAi);
        integer("Maximum RTS squad", () -> options.rtsMaxSquad, value -> options.rtsMaxSquad = value,
            1, 1000, () -> options.rtsAi);
        number("Minimum RTS attack weight", () -> options.rtsMinWeight, value -> options.rtsMinWeight = value,
            0, Float.MAX_VALUE, () -> options.rtsAi);
        Boolp buildAi = () -> draft.env != Planets.erekir.defaultEnv && !draft.pvp;
        check("Build AI", () -> options.buildAi, value -> options.buildAi = value,
            () -> team != draft.defaultTeam && buildAi.get());
        number("Build AI tier", () -> options.buildAiTier, value -> options.buildAiTier = value, 0, 1,
            () -> options.buildAi && buildAi.get());
        check("Protect cores", () -> options.protectCores, value -> options.protectCores = value);
        number("Extra core radius (tiles)", () -> Math.min(options.extraCoreBuildRadius / Vars.tilesize, 200),
            value -> options.extraCoreBuildRadius = value * Vars.tilesize, 0, Float.MAX_VALUE / Vars.tilesize,
            () -> !draft.polygonCoreProtection && options.protectCores);
        check("Check placement", () -> options.checkPlacement, value -> options.checkPlacement = value);
        check("Infinite resources", () -> options.infiniteResources, value -> options.infiniteResources = value);
        check("Fill items", () -> options.fillItems, value -> options.fillItems = value);
        number("Build speed", () -> options.buildSpeedMultiplier, value -> options.buildSpeedMultiplier = value,
            0.001f, 50, available);
        number("Unit factory delay (seconds)", () -> options.unitFactoryActivationDelay / 60f,
            value -> options.unitFactoryActivationDelay = value * 60,
            0, Float.MAX_VALUE / 60f, available);
        number("Unit damage", () -> options.unitDamageMultiplier, value -> options.unitDamageMultiplier = value);
        number("Unit crash damage", () -> options.unitCrashDamageMultiplier, value -> options.unitCrashDamageMultiplier = value);
        number("Unit mining speed", () -> options.unitMineSpeedMultiplier, value -> options.unitMineSpeedMultiplier = value);
        number("Unit build speed", () -> options.unitBuildSpeedMultiplier, value -> options.unitBuildSpeedMultiplier = value,
            0.001f, 50, available);
        number("Unit cost", () -> options.unitCostMultiplier, value -> options.unitCostMultiplier = value);
        number("Unit health", () -> options.unitHealthMultiplier, value -> options.unitHealthMultiplier = value);
    }

    private void bannedBlocks() {
        for (var block : Vars.content.blocks()) {
            if (block.canBeBuilt()) check(block.localizedName, () -> draft.bannedBlocks.contains(block), value -> {
                if (value) draft.bannedBlocks.add(block);
                else draft.bannedBlocks.remove(block);
            });
        }
    }

    private void bannedUnits() {
        for (var unit : Vars.content.units()) {
            if (!unit.isHidden()) check(unit.localizedName, () -> draft.bannedUnits.contains(unit), value -> {
                if (value) draft.bannedUnits.add(unit);
                else draft.bannedUnits.remove(unit);
            });
        }
    }

    private void loadout() {
        row("Restore 100 copper", () -> {
            draft.loadout.clear();
            draft.loadout.add(new ItemStack(Items.copper, 100));
            changed = true;
            show(Section.LOADOUT, 0);
        });
        for (var item : Vars.content.items()) {
            var stack = draft.loadout.find(entry -> entry.item == item);
            integer(item.localizedName, () -> stack == null ? 0 : stack.amount, value -> {
                if (stack == null && value > 0) draft.loadout.add(new ItemStack(item, value));
                else if (value == 0) draft.loadout.remove(stack);
                else stack.amount = value;
            }, 0, 999999, available);
        }
    }

    private void weather() {
        row("Add weather", () -> show(Section.WEATHER_ADD, 0));
        for (var entry : draft.weather) {
            if (entry.weather != null) row(entry.weather.localizedName, () -> {
                weatherEntry = entry;
                show(Section.WEATHER_ENTRY, 0);
            });
        }
    }

    private void weatherChoices() {
        for (Weather weather : Vars.content.<Weather>getBy(ContentType.weather)) {
            if (!weather.hidden) row(weather.localizedName, () -> {
                weatherEntry = new WeatherEntry(weather);
                draft.weather.add(weatherEntry);
                changed = true;
                show(Section.WEATHER_ENTRY, 0);
            });
        }
    }

    private void weatherEntry() {
        final float ticksPerMinute = 60f * 60f;
        var entry = weatherEntry;
        Boolp intervals = () -> !entry.always;
        check("Always active", () -> entry.always, value -> entry.always = value);
        number("Minimum duration (min)", () -> entry.minDuration / ticksPerMinute,
            value -> entry.minDuration = value * ticksPerMinute, 0, Float.MAX_VALUE / ticksPerMinute, intervals);
        number("Maximum duration (min)", () -> entry.maxDuration / ticksPerMinute,
            value -> entry.maxDuration = value * ticksPerMinute, 0, Float.MAX_VALUE / ticksPerMinute, intervals);
        number("Minimum frequency (min)", () -> entry.minFrequency / ticksPerMinute,
            value -> entry.minFrequency = value * ticksPerMinute, 0, Float.MAX_VALUE / ticksPerMinute, intervals);
        number("Maximum frequency (min)", () -> entry.maxFrequency / ticksPerMinute,
            value -> entry.maxFrequency = value * ticksPerMinute, 0, Float.MAX_VALUE / ticksPerMinute, intervals);
        row("Remove this weather", () -> {
            draft.weather.remove(entry);
            changed = true;
            show(Section.WEATHER, 0);
        });
    }

    private void planets() {
        for (var planet : Vars.content.planets()) {
            if (planet.accessible && planet.visible && planet.isLandable()) row(planet.localizedName, () -> {
                planet.applyRules(draft, true);
                changed = true;
                show(Section.ENVIRONMENT, 12);
            });
        }
        row("No planet restrictions", () -> {
            draft.attributes.clear();
            draft.env = Vars.defaultEnv;
            draft.planet = Planets.sun;
            changed = true;
            show(Section.ENVIRONMENT, 12);
        });
    }

    void input(int pressed, int touch) {
        if (keyboard.open()) {
            keyboard.input(pressed, touch);
            return;
        }
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        boolean back = (pressed & b) != 0 || footer && x >= 80 && x < 240;
        if (confirmed != null) {
            if ((pressed & left) != 0) confirmFocus = false;
            if ((pressed & right) != 0) confirmFocus = true;
            boolean hit = touch >= 0 && y >= 110 && y < 150;
            if (hit) confirmFocus = x >= 160;
            if (back || hit || (pressed & a) != 0) {
                Runnable action = confirmed;
                confirmed = null;
                if (!back && confirmFocus) action.run();
            }
            return;
        }
        if (back) {
            if (section != Section.INDEX) {
                notice = "";
                if (section == searchedSection) {
                    searchedSection = null;
                    show(Section.SEARCH, searchFocus);
                    return;
                }
                switch (section) {
                    case PLAYER_TEAM, ENEMY_TEAM, TEAM_RULES -> show(Section.TEAMS, 0);
                    case BANNED_BLOCKS -> show(Section.BUILDING, 18);
                    case BANNED_UNITS -> show(Section.UNITS, 13);
                    case LOADOUT -> show(Section.BUILDING, 19);
                    case WEATHER, PLANET -> show(Section.ENVIRONMENT, section == Section.WEATHER ? 11 : 12);
                    case WEATHER_ENTRY, WEATHER_ADD -> show(Section.WEATHER, 0);
                    case SEARCH -> show(Section.INDEX, 7);
                    case EDIT -> show(Section.INDEX, 8);
                    default -> show(Section.INDEX, section.ordinal());
                }
            } else if (changed && !baseline.equals(JsonIO.write(draft))) {
                ask("Discard map rule edits?", this::close);
            } else close();
            return;
        }
        int start = focus / pageSize;
        int step = ((pressed & right) != 0 || footer && x >= 240 ? 1 : 0)
            - ((pressed & left) != 0 || footer && x < 80 ? 1 : 0);
        if (step != 0) {
            focus = Math.max(0, Math.min((rows.size() - 1) / pageSize, start + step)) * pageSize;
            return;
        }
        focus = Math.floorMod(focus + ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0), rows.size());
        int row = (y - 54) / 26;
        int index = start * pageSize + row;
        boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= 54 && row < pageSize && index < rows.size()
            && y < 54 + row * 26 + 24;
        if (hit) focus = index;
        Row selected = rows.get(focus);
        if ((hit || (pressed & a) != 0) && selected.condition().get()) {
            notice = "";
            selected.action().run();
        }
    }

    void draw(UpstreamTerrainRenderProbe target) {
        if (keyboard.open()) {
            target.linkedKeyboard(keyboard.labels(), keyboard.focus(), keyboard.fits());
            return;
        }
        int start = focus / pageSize * pageSize;
        var labels = new ArrayList<String>(pageSize);
        int enabled = 0;
        for (int i = start; i < rows.size() && i < start + pageSize; i++) {
            Row row = rows.get(i);
            labels.add(row.label());
            if (row.condition().get()) enabled |= 1 << (i - start);
        }
        target.linkedSession(labels, title, notice, focus - start, start > 0, start + pageSize < rows.size(),
            confirmed == null ? "" : prompt, confirmFocus, enabled);
    }
}
