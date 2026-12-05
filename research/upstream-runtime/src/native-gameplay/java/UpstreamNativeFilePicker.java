import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import arc.files.Fi;

/** Focusable SD-card directory browser for native imports and atomic save callbacks. */
final class UpstreamNativeFilePicker {
    @FunctionalInterface
    interface Action {
        void accept(Fi file, boolean replace) throws IOException;
    }

    private record Entry(Fi file, boolean directory) {}

    private static final int rowsPerPage = 6;
    private static final int a = 1, b = 2, right = 1 << 4, left = 1 << 5, up = 1 << 6, down = 1 << 7;
    private final Fi root;
    private final UpstreamNativeTextEntry.Editor editor;
    private final List<Fi> parents = new ArrayList<>();
    private final List<Entry> children = new ArrayList<>();
    private Fi directory, overwrite;
    private Action action;
    private boolean saving, confirmFocused;
    private String extension, suggested, notice;
    private List<String> importExtensions = List.of();
    private int focused;

    UpstreamNativeFilePicker(Fi root, UpstreamNativeTextEntry.Editor editor) {
        this.root = root;
        this.editor = editor;
    }

    boolean open() {
        return action != null;
    }

    void show(Fi start, String extension, String suggested, Action action) {
        show(start, List.of(extension), suggested, action);
    }

    void showImport(Fi start, Action action, String... extensions) {
        show(start, List.of(extensions), null, action);
    }

    private void show(Fi start, List<String> extensions, String suggested, Action action) {
        this.importExtensions = extensions;
        String extension = extensions.get(0);
        this.extension = extension;
        this.suggested = suggested;
        this.action = action;
        saving = suggested != null;
        parents.clear();
        directory = root;
        overwrite = null;
        String rootPath = path(root);
        String prefix = rootPath.endsWith("/") ? rootPath : rootPath + "/";
        String startPath = path(start);
        if (startPath.startsWith(prefix)) {
            for (String name : startPath.substring(prefix.length()).split("/")) {
                if (!validName(name)) break;
                var next = directory.child(name);
                if (!next.isDirectory()) break;
                parents.add(directory);
                directory = next;
            }
        }
        reload();
    }

    private static String path(Fi file) {
        return file.file().getAbsolutePath().replace('\\', '/');
    }

    void close() {
        action = null;
        overwrite = null;
        parents.clear();
        children.clear();
    }

    private void reload() {
        children.clear();
        focused = 0;
        notice = "";
        try {
            String[] names = directory.file().list();
            if (names == null) {
                notice = "Could not read this directory";
                return;
            }
            for (var name : names) {
                var file = directory.child(name);
                boolean folder = file.isDirectory();
                if (folder || importExtensions.stream().anyMatch(file::extEquals)) children.add(new Entry(file, folder));
            }
            children.sort(Comparator.comparing((Entry entry) -> !entry.directory())
                .thenComparing(entry -> entry.file().name().toLowerCase(Locale.ROOT))
                .thenComparing(entry -> entry.file().name()));
        } catch (RuntimeException error) {
            notice = "Could not read this directory";
        }
    }

    void input(int pressed, int touch) {
        int x = touch & 0xffff, y = touch >>> 16;
        boolean footer = touch >= 0 && y >= 216;
        boolean back = (pressed & b) != 0 || (footer && x >= 80 && x < 240);
        if (overwrite != null) {
            if ((pressed & left) != 0) confirmFocused = false;
            if ((pressed & right) != 0) confirmFocused = true;
            boolean hit = touch >= 0 && y >= 110 && y < 150;
            if (hit) confirmFocused = x >= 160;
            if (back || hit || (pressed & a) != 0) {
                var destination = overwrite;
                overwrite = null;
                if (!back && confirmFocused) perform(destination, true);
            }
            return;
        }
        if (back) {
            close();
            return;
        }

        int size = rows();
        if (size == 0) return;
        int page = focused / rowsPerPage;
        int step = ((pressed & right) != 0 || (footer && x >= 240) ? 1 : 0)
            - ((pressed & left) != 0 || (footer && x < 80) ? 1 : 0);
        if (step != 0) {
            focused = Math.max(0, Math.min(page + step, (size - 1) / rowsPerPage)) * rowsPerPage;
            return;
        }
        focused = Math.floorMod(focused + ((pressed & down) != 0 ? 1 : 0) - ((pressed & up) != 0 ? 1 : 0), size);
        int row = (y - 54) / 26, index = page * rowsPerPage + row;
        boolean hit = touch >= 0 && x >= 8 && x < 312 && y >= 54 && row < rowsPerPage && index < size
            && y < 54 + row * 26 + 24;
        if (hit) focused = index;
        if (hit || (pressed & a) != 0) select(focused);
    }

    private int rows() {
        return children.size() + (saving ? 1 : 0) + (parents.isEmpty() ? 0 : 1);
    }

    private void select(int row) {
        if (!parents.isEmpty()) {
            if (row == 0) {
                directory = parents.remove(parents.size() - 1);
                reload();
                return;
            }
            row--;
        }
        if (saving) {
            if (row == 0) {
                editor.request("Save file as", suggested, 120, false, result -> {
                    String name = result.trim();
                    if (!validName(name)) {
                        notice = "Enter a file name without a directory";
                        return;
                    }
                    suggested = name.toLowerCase(Locale.ROOT).endsWith("." + extension) ? name : name + "." + extension;
                    selectFile(directory.child(suggested));
                });
                return;
            }
            row--;
        }
        var child = children.get(row);
        if (child.directory()) {
            parents.add(directory);
            directory = child.file();
            reload();
        } else {
            selectFile(child.file());
        }
    }

    private static boolean validName(String name) {
        if (name.isBlank() || name.equals(".") || name.equals("..") || name.endsWith(".")) return false;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 32 || "/\\:*?\"<>|".indexOf(c) >= 0) return false;
        }
        return true;
    }

    private void selectFile(Fi file) {
        if (file.isDirectory()) {
            notice = "Choose a file name";
        } else if (saving && file.exists()) {
            overwrite = file;
            confirmFocused = false;
        } else {
            perform(file, false);
        }
    }

    private void perform(Fi file, boolean replace) {
        try {
            action.accept(file, replace);
            close();
        } catch (IOException | RuntimeException error) {
            notice = saving ? "Could not write the file" : "Could not read the ." + file.extension() + " file";
        }
    }

    void draw(UpstreamTerrainRenderProbe renderer) {
        int size = rows(), start = focused / rowsPerPage * rowsPerPage;
        List<String> labels = new ArrayList<>();
        for (int i = start; i < Math.min(start + rowsPerPage, size); i++) labels.add(label(i));
        if (size == 0) labels.add("No ." + String.join(" / .", importExtensions) + " files");
        String title = (saving ? "Export  " : "Import  ") + directory.path();
        renderer.linkedSession(labels, title, notice, size == 0 ? -1 : focused - start, start > 0,
            start + rowsPerPage < size, overwrite == null ? "" : "Overwrite " + display(overwrite.name()) + "?",
            confirmFocused, size == 0 ? 0 : -1);
    }

    private String label(int row) {
        if (!parents.isEmpty()) {
            if (row == 0) return "Parent directory";
            row--;
        }
        if (saving) {
            if (row == 0) return "Save as  " + display(suggested);
            row--;
        }
        var item = children.get(row);
        return display(item.file().name()) + (item.directory() ? "/" : "");
    }

    private static String display(String name) {
        if (name.length() <= 33) return name;
        return name.substring(0, 22) + "…" + name.substring(name.length() - 10);
    }
}
