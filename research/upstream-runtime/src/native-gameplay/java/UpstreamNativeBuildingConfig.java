import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import arc.graphics.Color;
import arc.struct.Seq;
import arc.util.Strings;
import mindustry.Vars;
import mindustry.ai.UnitCommand;
import mindustry.ctype.UnlockableContent;
import mindustry.entities.Units;
import mindustry.gen.Building;
import mindustry.type.Item;
import mindustry.type.Liquid;
import mindustry.type.Sector;
import mindustry.world.Block;
import mindustry.world.blocks.campaign.LaunchPad;
import mindustry.world.blocks.campaign.LaunchPad.LaunchPadBuild;
import mindustry.world.blocks.defense.TargetDummy;
import mindustry.world.blocks.defense.TargetDummy.TargetDummyBuild;
import mindustry.world.blocks.logic.CanvasBlock;
import mindustry.world.blocks.power.LightBlock;
import mindustry.world.blocks.power.LightBlock.LightBuild;
import mindustry.world.blocks.units.Reconstructor;
import mindustry.world.blocks.logic.MessageBlock;
import mindustry.world.blocks.logic.MessageBlock.MessageBuild;
import mindustry.world.blocks.logic.SwitchBlock.SwitchBuild;
import mindustry.world.blocks.payloads.Constructor;
import mindustry.world.blocks.payloads.PayloadRouter;
import mindustry.world.blocks.payloads.PayloadSource;
import mindustry.world.blocks.units.Reconstructor.ReconstructorBuild;
import mindustry.world.blocks.units.UnitFactory;
import mindustry.world.blocks.units.UnitFactory.UnitFactoryBuild;

/** A staged editor for stock configuration values, with a separate Apply action. */
final class UpstreamNativeBuildingConfig {
    private static final int pageSize = 3;
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;

    private record Choice(String label, Object value) {}

    // Field order matches TargetDummyBuild.config() in the pinned v160.8 source.
    private enum DummyField {
        ENEMY_TEAM("Enemy team"), FLYING("Flying"), ARMOR("Armor"),
        RESET("Reset time"), SIZE("Hit size");

        private final String label;

        DummyField(String label) {
            this.label = label;
        }

        String value(int[] configuration) {
            int value = configuration[ordinal()];
            return switch (this) {
                case ENEMY_TEAM, FLYING -> value == 1 ? "On" : "Off";
                case ARMOR -> Integer.toString(value);
                case RESET -> Strings.autoFixed(value / 60f, 2);
                case SIZE -> Float.toString(Float.intBitsToFloat(value) / Vars.tilesize);
            };
        }

        String unit() {
            return switch (this) {
                case RESET -> " seconds";
                case SIZE -> " blocks";
                default -> "";
            };
        }

        int parse(String text) {
            if (this == ARMOR) {
                int armor = Integer.parseInt(text);
                if (armor >= 0 && armor < 100_000) return armor;
            } else {
                float amount = Float.parseFloat(text);
                if (this == RESET && Float.isFinite(amount) && Strings.canParsePositiveFloat(text)) {
                    return (int)(amount * 60f);
                }
                // Stock TargetDummy.maxDummySize is 30 blocks.
                if (this == SIZE && amount >= 0.1f && amount <= 30f) {
                    return Float.floatToIntBits(amount * Vars.tilesize);
                }
            }
            throw new NumberFormatException();
        }
    }

    private Building target;
    private Sector launchSource;
    private List<Choice> choices = List.of();
    private Object original, pending;
    private UnitCommand originalFactoryCommand;
    private int page, focus;
    private boolean dirty, confirmDiscard, discardFocused;
    private String notice;

    boolean open() {
        return target != null;
    }

    void close() {
        target = null;
    }

    static String unavailable(Building building) {
        if (building == null || !building.isValid()) return "No visible building";
        if (Vars.player == null || Vars.player.dead()) return "No active unit";
        if (!Units.canInteract(Vars.player, building)) return "Cannot configure this team's building";
        if (building instanceof LaunchPadBuild && (Vars.net.client() || !Vars.state.isCampaign())) {
            return "Available to the campaign host";
        }
        if (!building.block.configurable || !building.shouldShowConfigure(Vars.player)
            || building.shouldHideConfigure(Vars.player)) return "Building is not configurable here";
        return supportsForm(building.block) ? null : "Configuration form unavailable";
    }

    static boolean supportsForm(Block block) {
        return block instanceof MessageBlock || block instanceof UnitFactory || block instanceof Reconstructor
            || block instanceof Constructor || block instanceof PayloadRouter || block instanceof PayloadSource
            || block instanceof LaunchPad || block instanceof LightBlock || block instanceof TargetDummy || block instanceof CanvasBlock || block.configurations.containsKey(Item.class)
            || block.configurations.containsKey(Liquid.class) || block.configurations.containsKey(Boolean.class);
    }

    void show(Building building) {
        if (unavailable(building) != null) return;
        target = building;
        launchSource = building instanceof LaunchPadBuild ? Vars.state.rules.sector : null;
        choices = choices(building, launchSource);
        original = current(building);
        originalFactoryCommand = building instanceof UnitFactoryBuild factory ? factory.command : null;
        pending = original;
        dirty = confirmDiscard = discardFocused = false;
        notice = launchSource != null && choices.isEmpty() ? "No bases on this planet" : "";
        page = 0;
        for (int i = 0; i < choices.size(); i++) {
            if (Objects.equals(choices.get(i).value(), original)) {
                page = i / pageSize;
                break;
            }
        }
        focus = 1;
        System.out.println("UPSTREAM_NATIVE_CONFIG_OPEN x=" + building.tileX() + " y=" + building.tileY());
    }

    private Object current(Building building) {
        return launchSource == null ? building.config() : launchSource.info.destination;
    }

    private static List<Choice> choices(Building building, Sector launchSource) {
        List<Choice> rows = new ArrayList<>();
        var block = building.block;
        if (launchSource != null) {
            for (Sector sector : launchSource.planet.sectors) {
                if (sector.hasBase()) rows.add(new Choice(Strings.stripColors(sector.name()), sector));
            }
        } else if (building instanceof MessageBuild) {
            rows.add(new Choice("Edit text", null));
        } else if (building instanceof LightBuild) {
            rows.add(new Choice("Edit color", null));
        } else if (building instanceof TargetDummyBuild) {
            for (var field : DummyField.values()) rows.add(new Choice(field.label, field));
        } else if (building instanceof UnitFactoryBuild factory) {
            var plans = ((UnitFactory)block).plans;
            rows.add(new Choice("No production", -1));
            for (int i = 0; i < plans.size; i++) {
                var unit = plans.get(i).unit;
                if (unit.unlockedNow() && !unit.isBanned() && UpstreamItemChoices.accepts(unit)) {
                    rows.add(new Choice(unit.localizedName, i));
                }
            }
            if (factory.canSetCommand()) {
                addCommands(rows, factory.unit().commands);
                rows.add(new Choice("Reset output command", null));
            }
        } else if (building instanceof ReconstructorBuild reconstructor) {
            var unit = reconstructor.unit();
            addCommands(rows, unit == null ? Vars.content.unitCommands() : unit.commands);
            rows.add(new Choice("Reset output command", null));
        } else if (block.configurations.containsKey(Boolean.class)) {
            rows.add(new Choice("On", true));
            rows.add(new Choice("Off", false));
        } else {
            if (block.configurations.containsKey(void.class)) rows.add(new Choice("Clear selection", null));
            var entries = new Seq<UnlockableContent>();
            block.getPlanConfigs(entries);
            for (var item : entries) {
                if (UpstreamItemChoices.accepts(item)) rows.add(new Choice(item.localizedName, item));
            }
        }
        return rows;
    }

    private static void addCommands(List<Choice> rows, Iterable<UnitCommand> commands) {
        for (var command : commands) rows.add(new Choice(command.localized(), command));
    }

    void input(int pressed, int touch, Building visible, UpstreamNativeTextEntry.Editor editText) {
        int x = touch & 0xffff, y = touch >>> 16;
        if (confirmDiscard) {
            if ((pressed & b) != 0) {
                confirmDiscard = false;
                return;
            }
            if ((pressed & left) != 0) discardFocused = false;
            if ((pressed & right) != 0) discardFocused = true;
            boolean choice = touch >= 0 && y >= 110 && y < 150;
            if (choice) discardFocused = x >= 160;
            if (choice || (pressed & a) != 0) {
                confirmDiscard = false;
                if (discardFocused) target = null;
            }
            return;
        }

        boolean footer = touch >= 0 && y >= 216;
        if ((pressed & b) != 0 || (footer && x >= 80 && x < 240)) {
            cancel();
            return;
        }
        int direction = ((pressed & right) != 0 || (footer && x >= 240) ? 1 : 0)
            - ((pressed & left) != 0 || (footer && x < 80) ? 1 : 0);
        if (direction != 0) {
            page = Math.max(0, Math.min(page + direction, Math.max(0, choices.size() - 1) / pageSize));
            focus = 1;
            return;
        }
        int rows = visibleChoices(), apply = rows + 1, cancel = rows + 2;
        int step = ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0);
        focus = 1 + Math.floorMod(focus + step - 1, cancel);
        int row = (y - 54) / 26;
        boolean rowTouch = touch >= 0 && x >= 8 && x < 312 && row >= 1 && row <= cancel && y < 54 + row * 26 + 24;
        if (rowTouch) focus = row;
        if (!rowTouch && (pressed & a) == 0) return;
        if (focus == cancel) {
            cancel();
        } else if (focus == apply) {
            apply(visible);
        } else if (target instanceof MessageBuild message) {
            int limit = ((MessageBlock)message.block).maxTextLength;
            editText.request("Message", (String)pending, limit, true, edited -> {
                if (target == visible && edited.length() <= limit) stage(edited);
            });
        } else if (target instanceof LightBuild) {
            editText.request("Light color  /  RRGGBB or RRGGBBAA", colorHex(), 9, false, edited -> {
                if (target != visible) return;
                String hex = edited.trim();
                if (hex.startsWith("#")) hex = hex.substring(1);
                if (!validColor(hex)) notice = "Enter a valid RGB or RGBA hex color";
                else stage(Color.valueOf(hex).rgba());
            });
        } else if (target instanceof TargetDummyBuild) {
            editDummyField((DummyField)choices.get(page * pageSize + focus - 1).value(), visible, editText);
        } else {
            stage(choices.get(page * pageSize + focus - 1).value());
        }
    }

    private void editDummyField(DummyField field, Building visible, UpstreamNativeTextEntry.Editor editText) {
        int[] values = ((int[])pending).clone();
        int index = field.ordinal();
        if (field == DummyField.ENEMY_TEAM || field == DummyField.FLYING) {
            values[index] = 1 - values[index];
            stage(values);
            return;
        }
        String initial = field.value(values);
        editText.request(field.label + field.unit(), initial, 32, false, edited -> {
            if (target != visible || edited.equals(initial)) return;
            try {
                values[index] = field.parse(edited);
                stage(values);
            } catch (NumberFormatException invalid) {
                notice = "Invalid " + field.label.toLowerCase(java.util.Locale.ROOT);
            }
        });
    }

    private void cancel() {
        if (dirty) {
            confirmDiscard = true;
            discardFocused = false;
        } else {
            target = null;
        }
    }

    private void stage(Object value) {
        pending = value;
        Object before = editingFactoryCommand() ? originalFactoryCommand : original;
        dirty = !Objects.deepEquals(pending, before);
        notice = "";
    }

    private boolean editingFactoryCommand() {
        return target instanceof UnitFactoryBuild && (pending == null || pending instanceof UnitCommand);
    }

    private void apply(Building visible) {
        if (!dirty) return;
        if (target != visible || unavailable(visible) != null) {
            notice = "Building is no longer available";
            return;
        }
        if (launchSource != null && launchSource != Vars.state.rules.sector) {
            notice = "Campaign sector changed. Cancel and reopen.";
            return;
        }
        if (!Objects.deepEquals(original, current(target))
            || editingFactoryCommand() && ((UnitFactoryBuild)target).command != originalFactoryCommand) {
            notice = "Configuration changed. Cancel and reopen.";
            return;
        }
        if (!(target instanceof MessageBuild) && !(target instanceof LightBuild) && !(target instanceof TargetDummyBuild)
            && choices(target, launchSource).stream().noneMatch(choice -> Objects.equals(pending, choice.value()))) {
            notice = "Selection is no longer available";
            return;
        }
        if (launchSource != null) {
            var previous = launchSource.info.destination;
            var destination = (Sector)pending;
            launchSource.info.destination = destination;
            if (previous != null) previous.info.refreshImportRates(launchSource.planet);
            launchSource.saveInfo();
            System.out.println("UPSTREAM_NATIVE_LAUNCH_DESTINATION planet=" + launchSource.planet.name
                + " from=" + launchSource.id + " to=" + destination.id);
        } else if (target instanceof SwitchBuild) target.configTapped();
        else target.configure(pending);
        System.out.println("UPSTREAM_NATIVE_CONFIG_APPLY x=" + target.tileX() + " y=" + target.tileY());
        target = null;
    }

    private int visibleChoices() {
        return Math.min(pageSize, choices.size() - page * pageSize);
    }

    void draw(UpstreamTerrainRenderProbe renderer) {
        int count = visibleChoices();
        List<String> rows = new ArrayList<>();
        rows.add(pendingLabel());
        for (int i = 0; i < count; i++) {
            var choice = choices.get(page * pageSize + i);
            rows.add(choice.value() instanceof DummyField field
                ? choice.label() + "  " + field.value((int[])pending) + field.unit() : choice.label());
        }
        rows.add("Apply");
        rows.add("Cancel");
        int enabled = dirty ? -1 : ~(1 << (count + 1));
        renderer.linkedSession(rows, "Configure  /  " + target.block.localizedName, notice, focus, page > 0,
            (page + 1) * pageSize < choices.size(), confirmDiscard ? "Discard configuration edits?" : "",
            discardFocused, enabled);
    }

    private static boolean validColor(String hex) {
        if (hex.length() != 6 && hex.length() != 8) return false;
        for (int i = 0; i < hex.length(); i++) {
            char c = hex.charAt(i);
            if ((c < '0' || c > '9') && (c < 'a' || c > 'f') && (c < 'A' || c > 'F')) return false;
        }
        return true;
    }

    private String colorHex() {
        return new Color().set((Integer)pending).toString();
    }

    private String pendingLabel() {
        if (target instanceof TargetDummyBuild) return dirty ? "Pending edits" : "Current settings";
        if (target instanceof LightBuild) return (dirty ? "Pending  /  #" : "Current  /  #") + colorHex();
        if (launchSource != null && pending == null) return "Current  /  No destination";
        if (target instanceof MessageBuild) {
            String message = (String)pending;
            return (dirty ? "Pending  /  " : "Current  /  ")
                + (message.isEmpty() ? "Empty message" : message.replace('\n', ' '));
        }
        for (var choice : choices) {
            if (Objects.equals(choice.value(), pending)) {
                return (dirty ? "Pending  /  " : "Current  /  ") + choice.label();
            }
        }
        return dirty ? "Pending selection" : "Current selection unavailable";
    }
}
