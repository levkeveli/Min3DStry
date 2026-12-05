import arc.Core;
import arc.files.Fi;
import arc.math.Mathf;
import arc.util.Strings;
import java.util.List;
import mindustry.io.SaveIO;

/** Session-local stock save list. Selection never loads a file before confirmation. */
final class UpstreamNativeSaveSlots {
    record Load(Fi file, boolean picked, int saveCount) {}

    private static final int a = 1, back = 2 | (1 << 3);
    private static final int right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private static final int pageSize = 6, rowTop = 54, rowHeight = 26;
    private List<UpstreamCustomGameSaves.Slot> saves = List.of();
    private boolean open, campaign, confirming, confirmFocus;
    private int selected;
    private String notice = "";

    void show(Fi directory, Fi current, boolean campaign) {
        this.campaign = campaign;
        if (campaign) {
            saves = valid(current) ? List.of(new UpstreamCustomGameSaves.Slot(current,
                "Reload current sector", 0)) : List.of();
        } else {
            saves = current == null ? UpstreamCustomGameSaves.discoverForTitle(directory)
                : UpstreamCustomGameSaves.discoverForTitle(directory, current);
        }
        selected = 0;
        notice = "";
        confirming = confirmFocus = false;
        open = true;
        System.out.println("UPSTREAM_NATIVE_LOAD open=true campaign=" + campaign + " slots=" + saves.size());
    }

    private boolean valid(Fi file) {
        if (file == null) return false;
        if (!campaign) return UpstreamCustomGameSaves.read(file, file.nameWithoutExtension()) != null;
        Fi readable = UpstreamCampaignSave.readableFile(file);
        return readable.exists() && !readable.isDirectory() && SaveIO.isSaveValid(readable);
    }

    boolean open() {
        return open;
    }

    void close() {
        open = confirming = false;
        saves = List.of();
    }

    Load input(int pressed, int touch) {
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        boolean cancelButton = (pressed & back) != 0;
        if (confirming) {
            if ((pressed & left) != 0) confirmFocus = false;
            if ((pressed & right) != 0) confirmFocus = true;
            boolean tapped = touch >= 0 && y >= 110 && y < 150;
            if (cancelButton || tapped || (pressed & a) != 0) {
                confirming = false;
                if (cancelButton || (tapped ? x < 160 : !confirmFocus)) {
                    System.out.println("UPSTREAM_NATIVE_LOAD confirm=cancelled");
                    return null;
                }
                var file = saves.get(selected).file();
                if (valid(file)) {
                    System.out.println("UPSTREAM_NATIVE_LOAD confirm=accepted");
                    return new Load(file, !campaign, campaign ? 0 : saves.size());
                }
                notice = "Save is unavailable";
            }
            return null;
        }

        if (cancelButton || (footer && x >= 80 && x < 240)) {
            close();
            return null;
        }
        if (saves.isEmpty()) return null;
        var page = page();
        int pageStep = ((pressed & right) != 0 || (footer && x >= 240) ? 1 : 0)
            - ((pressed & left) != 0 || (footer && x < 80) ? 1 : 0);
        if (pageStep != 0) {
            int next = Mathf.clamp(page.first() / pageSize + pageStep, 0, (saves.size() - 1) / pageSize);
            if (next * pageSize != page.first()) selected = next * pageSize;
            return null;
        }
        int step = ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0);
        selected = Mathf.clamp(selected + step, 0, saves.size() - 1);
        int offset = y - rowTop;
        int row = page.first() + offset / rowHeight;
        boolean tapped = touch >= 0 && x >= 8 && x < 312 && offset >= 0
            && offset % rowHeight < 24 && row < page.end();
        if (tapped) selected = row;
        if (tapped || (pressed & a) != 0) {
            confirming = true;
            System.out.println("UPSTREAM_NATIVE_LOAD confirm=pending");
            confirmFocus = false;
            notice = "";
        }
        return null;
    }

    private UpstreamSavePicker.Page page() {
        return UpstreamSavePicker.page(saves.size(), selected, pageSize);
    }

    List<String> labels() {
        if (saves.isEmpty()) return List.of(Core.bundle.get("save.none", "No saves"));
        var page = page();
        return saves.subList(page.first(), page.end()).stream()
            .map(slot -> Strings.stripColors(slot.title())).toList();
    }

    void draw(UpstreamTerrainRenderProbe target) {
        var page = page();
        String prompt = campaign ? "Reload sector and discard changes?" : "Load save and discard changes?";
        target.linkedSession(labels(), Core.bundle.get("loadgame"), notice,
            saves.isEmpty() ? -1 : selected - page.first(), page.previous(), page.next(), confirming ? prompt : "",
            confirmFocus, saves.isEmpty() ? 0 : -1);
    }
}
