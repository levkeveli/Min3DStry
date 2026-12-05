import java.util.ArrayList;

import arc.func.Boolc;
import arc.func.Boolp;
import arc.func.Floatc;
import arc.func.Floatp;
import mindustry.Vars;
import mindustry.editor.Arm11MapEditor;
import mindustry.game.Rules;
import mindustry.io.JsonIO;

/** Bottom-screen controls for the stock CustomRulesDialog model. */
final class UpstreamNativeEditorRules {
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private static final int pageSize = 6;
    private static final Boolp available = () -> true;
    private enum Section { INDEX, WAVES, BUILDING, UNITS, COMBAT, ENVIRONMENT }
    private record Row(String label, Boolp condition, Runnable action) {}

    private final Arm11MapEditor editor;
    private final Runnable edited;
    private final UpstreamNativeTextEntry keyboard = new UpstreamNativeTextEntry();
    private final ArrayList<Row> rows = new ArrayList<>();
    private Rules draft;
    private Section section;
    private String baseline, title, notice;
    private int focus;
    private boolean discard, discardFocused;

    UpstreamNativeEditorRules(Arm11MapEditor editor, Runnable edited) {
        this.editor = editor;
        this.edited = edited;
    }

    boolean open() {
        return draft != null;
    }

    boolean show() {
        try {
            String stored = editor.tags.get("rules");
            draft = stored == null ? Vars.state.rules.copy() : JsonIO.read(Rules.class, stored);
            baseline = JsonIO.write(draft);
            discard = discardFocused = false;
            notice = "";
            show(Section.INDEX, 0);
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
        discard = false;
    }

    private void apply() {
        String serialized = JsonIO.write(draft);
        if (!baseline.equals(serialized)) {
            // SaveVersion writes the live Rules even when the Map already has a rules tag.
            Vars.state.rules = draft;
            editor.tags.put("rules", serialized);
            edited.run();
        }
        close();
    }

    private void show(Section next, int position) {
        section = next;
        rows.clear();
        title = switch (next) {
            case INDEX -> "Map rules";
            case WAVES -> "Waves";
            case BUILDING -> "Building and core";
            case UNITS -> "Units";
            case COMBAT -> "Combat";
            case ENVIRONMENT -> "Environment";
        };
        switch (next) {
            case INDEX -> {
                row("Apply rules", this::apply);
                row("Waves", () -> show(Section.WAVES, 0));
                row("Building and core", () -> show(Section.BUILDING, 0));
                row("Units", () -> show(Section.UNITS, 0));
                row("Combat", () -> show(Section.COMBAT, 0));
                row("Environment", () -> show(Section.ENVIRONMENT, 0));
            }
            case WAVES -> waves();
            case BUILDING -> building();
            case UNITS -> units();
            case COMBAT -> combat();
            case ENVIRONMENT -> environment();
        }
        focus = Math.min(position, rows.size() - 1);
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
                if (updated != value.get()) change.get(updated);
                notice = "";
                show(section, focus);
            } catch (NumberFormatException invalid) {
                notice = "Invalid " + name;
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
    }

    private void units() {
        check("Unit cap varies by cores", () -> draft.unitCapVariable, value -> draft.unitCapVariable = value);
        check("Unit payloads explode", () -> draft.unitPayloadsExplode, value -> draft.unitPayloadsExplode = value);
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
    }

    void input(int pressed, int touch) {
        if (keyboard.open()) {
            keyboard.input(pressed, touch);
            return;
        }
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        boolean back = (pressed & b) != 0 || footer && x >= 80 && x < 240;
        if (discard) {
            if ((pressed & left) != 0) discardFocused = false;
            if ((pressed & right) != 0) discardFocused = true;
            boolean hit = touch >= 0 && y >= 110 && y < 150;
            if (hit) discardFocused = x >= 160;
            if (back || hit || (pressed & a) != 0) {
                discard = false;
                if (!back && discardFocused) close();
            }
            return;
        }
        if (back) {
            if (section != Section.INDEX) {
                notice = "";
                show(Section.INDEX, section.ordinal());
            } else if (!baseline.equals(JsonIO.write(draft))) {
                discard = true;
                discardFocused = false;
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
            discard ? "Discard map rule edits?" : "", discardFocused, enabled);
    }
}
