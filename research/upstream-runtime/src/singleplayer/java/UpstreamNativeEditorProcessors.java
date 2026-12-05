import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import arc.Core;
import arc.files.Fi;
import arc.util.Strings;
import mindustry.Vars;
import mindustry.ctype.UnlockableContent;
import mindustry.editor.Arm11MapEditor;
import mindustry.gen.Iconc;
import mindustry.world.blocks.logic.LogicBlock;
import mindustry.world.blocks.logic.LogicBlock.LogicBuild;

/** Lower-screen adaptation of the stock map editor's World Processors list. */
final class UpstreamNativeEditorProcessors {
    private enum Page { LIST, ACTIONS, ICONS }

    private record Choice(String label, char value, int kind, int id) {}

    private static final int a = 1, backButton = 2 | 8, right = 1 << 4, left = 1 << 5;
    private static final int up = 1 << 6, down = 1 << 7;
    private static final int pageSize = 6, rowTop = 54, rowHeight = 26;
    private static final List<String> actions = List.of("Rename", "Choose icon", "Delete", "Edit program");

    private final Arm11MapEditor editor;
    private final UpstreamNativeTextEntry.Editor keyboard;
    private final Runnable changed;
    private final UpstreamNativeLogicEditor logic;
    private List<LogicBuild> processors = List.of();
    private List<Choice> icons = List.of();
    private LogicBuild selected;
    private Page page;
    private int focus, listFocus;
    private String query = "", notice = "";
    private boolean confirming, confirmFocus;

    UpstreamNativeEditorProcessors(Arm11MapEditor editor, Fi clipboard, UpstreamNativeTextEntry.Editor keyboard,
                                   Runnable changed) {
        this.editor = editor;
        this.keyboard = keyboard;
        this.changed = changed;
        logic = new UpstreamNativeLogicEditor(clipboard, keyboard, editor::hasWorldProcessor, changed);
    }

    boolean open() {
        return page != null;
    }

    void show() {
        query = "";
        showList(0);
    }

    private void showList(int row) {
        processors = editor.worldProcessors(query);
        selected = null;
        page = Page.LIST;
        focus = Math.min(row, count() - 1);
        notice = processors.isEmpty() ? "No matching world processors" : "";
        confirming = false;
    }

    private int count() {
        return switch (page) {
            case LIST -> processors.size() + 2;
            case ACTIONS -> actions.size();
            case ICONS -> icons.size();
        };
    }

    void input(int pressed, int touch) {
        if (logic.open()) {
            logic.input(pressed, touch, selected);
            return;
        }
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        if ((pressed & backButton) != 0 || footer && x >= 80 && x < 240) {
            if (confirming) confirming = false;
            else switch (page) {
                case ICONS -> showActions(1);
                case ACTIONS -> showList(listFocus);
                case LIST -> page = null;
            }
            return;
        }
        if (confirming) {
            confirmDelete(pressed, touch, x, y);
            return;
        }
        int first = focus / pageSize * pageSize;
        int pageStep = ((pressed & right) != 0 || footer && x >= 240 ? 1 : 0)
            - ((pressed & left) != 0 || footer && x < 80 ? 1 : 0);
        if (pageStep != 0) {
            int lastPage = (count() - 1) / pageSize;
            focus = Math.max(0, Math.min(lastPage, first / pageSize + pageStep)) * pageSize;
            return;
        }
        int step = ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0);
        focus = Math.floorMod(focus + step, count());
        int row = (y - rowTop) / rowHeight;
        boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= rowTop && row < pageSize
            && first + row < count() && y < rowTop + row * rowHeight + 24;
        if (hit) focus = first + row;
        if (hit || (pressed & a) != 0) activate();
    }

    private void activate() {
        if (page == Page.LIST) {
            chooseListRow();
            return;
        }
        if (!editor.hasWorldProcessor(selected)) {
            showList(listFocus);
            notice = "World processor is no longer available";
            return;
        }
        if (page == Page.ICONS) {
            char icon = icons.get(focus).value();
            if (selected.iconTag != icon) {
                selected.iconTag = icon;
                changed.run();
                System.out.println("UPSTREAM_EDITOR_WORLD_PROCESSOR_ICON code=" + (int)icon);
            }
            showActions(1);
            return;
        }
        switch (focus) {
            case 0 -> rename();
            case 1 -> chooseIcon();
            case 2 -> {
                confirming = true;
                confirmFocus = false;
            }
            case 3 -> logic.show(selected);
        }
    }

    private void chooseListRow() {
        switch (focus) {
            case 0 -> keyboard.request("Search world processors", query, LogicBlock.maxNameLength, false, text -> {
                query = text;
                showList(0);
            });
            case 1 -> {
                if (editor.addWorldProcessor() == null) {
                    notice = "No room for a world processor";
                } else {
                    changed.run();
                    showList(1);
                }
            }
            default -> {
                listFocus = focus;
                selected = processors.get(focus - 2);
                showActions(0);
            }
        }
    }

    private void showActions(int row) {
        page = Page.ACTIONS;
        focus = row;
        notice = processorLabel(selected);
    }

    private void rename() {
        var processor = selected;
        String original = processor.tag;
        keyboard.request("World processor name", original == null ? "" : original, LogicBlock.maxNameLength, false,
            value -> {
                if (!editor.hasWorldProcessor(processor)) {
                    showList(listFocus);
                    notice = "World processor is no longer available";
                } else if (!Objects.equals(value, original)) {
                    processor.tag = value;
                    changed.run();
                    showActions(0);
                }
            });
    }

    private void chooseIcon() {
        if (icons.isEmpty()) {
            var available = new ArrayList<Choice>();
            available.add(new Choice(Core.bundle.get("none"), (char)0, -1, -1));
            for (var name : Vars.accessibleIcons) {
                int code = Iconc.codes.get(name, 0);
                if (code != 0) available.add(new Choice(name, (char)code, UpstreamCampaignMarkers.GLYPH, code));
            }
            for (var type : Vars.defaultContentIcons) {
                for (UnlockableContent content : Vars.content.getBy(type).<UnlockableContent>as()) {
                    if (!content.isHidden()) {
                        available.add(new Choice(Strings.stripColors(content.localizedName), (char)content.emojiChar(),
                            type.ordinal(), content.id));
                    }
                }
            }
            icons = available;
        }
        page = Page.ICONS;
        System.out.println("UPSTREAM_EDITOR_WORLD_PROCESSOR_ICONS open=true");
        focus = 0;
        for (int i = 0; i < icons.size(); i++) {
            if (icons.get(i).value() == selected.iconTag) {
                focus = i;
                break;
            }
        }
        notice = "";
    }

    private void confirmDelete(int pressed, int touch, int x, int y) {
        if ((pressed & left) != 0) confirmFocus = false;
        if ((pressed & right) != 0) confirmFocus = true;
        boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= 110 && y < 150;
        if (!hit && (pressed & a) == 0) return;
        if (hit) confirmFocus = x >= 160;
        confirming = false;
        if (!confirmFocus) return;
        boolean removed = editor.removeWorldProcessor(selected);
        if (removed) changed.run();
        showList(listFocus);
        if (!removed) notice = "World processor is no longer available";
    }

    void draw(UpstreamTerrainRenderProbe target) {
        if (logic.open()) {
            logic.draw(target, selected);
            return;
        }
        int first = focus / pageSize * pageSize;
        var rows = new ArrayList<String>();
        for (int row = first; row < Math.min(first + pageSize, count()); row++) {
            rows.add(switch (page) {
                case ACTIONS -> actions.get(row);
                case ICONS -> icons.get(row).label();
                case LIST -> switch (row) {
                    case 0 -> query.isEmpty() ? "Search" : "Search  " + query;
                    case 1 -> "Add world processor";
                    default -> processorLabel(processors.get(row - 2));
                };
            });
        }
        String heading = page == Page.ICONS ? "World processor icon" : "World processors";
        if (page == Page.ICONS) {
            int[] visibleIcons = new int[rows.size() * 2];
            for (int row = 0; row < rows.size(); row++) {
                var entry = icons.get(first + row);
                visibleIcons[row * 2] = entry.kind();
                visibleIcons[row * 2 + 1] = entry.id();
            }
            target.linkedSessionIcons(rows, heading, focus - first, first != 0, first + pageSize < count(), visibleIcons);
            return;
        }
        target.linkedSession(rows, heading, notice, focus - first, first != 0, first + pageSize < count(),
            confirming ? "Delete world processor?" : "", confirmFocus);
    }

    private static String processorLabel(LogicBuild processor) {
        String label = processor.tag == null || processor.tag.isBlank() ? "<no name>" : Strings.stripColors(processor.tag);
        return label + "  [" + processor.tileX() + ", " + processor.tileY() + "]";
    }
}
