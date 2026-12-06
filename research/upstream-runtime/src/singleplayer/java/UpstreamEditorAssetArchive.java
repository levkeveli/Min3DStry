import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import arc.files.Fi;
import arc.struct.Seq;
import arc.util.Strings;
import arc.util.serialization.Jval;
import mindustry.ctype.ContentType;
import mindustry.mod.data.ContentAsset;
import mindustry.mod.data.DataAsset;
import mindustry.mod.data.DataAssetType;
import mindustry.mod.data.PatchAsset;

/** Transfers the directory layout used by the stock editor's Assets ZIP. */
final class UpstreamEditorAssetArchive {
    record Imported(Seq<DataAsset> assets, int skipped) {}

    private record Entry(DataAssetType type, ContentType content, String path) {
        String name() {
            return Strings.getFileNameWithoutExtension(path);
        }

        String fullPath() {
            return type.folder + "/" + (content == null ? "" : content.folderName + "/") + path;
        }
    }

    static Imported read(Fi file, Seq<DataAsset> existing) throws IOException {
        var imported = new Seq<DataAsset>();
        int skipped = 0;
        byte[] buffer = new byte[8192];
        try (var zip = new ZipInputStream(file.read(8192))) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; zip.closeEntry()) {
                if (entry.isDirectory()) continue;
                Entry target = entry(entry.getName());
                if (target == null || duplicate(existing, target) || duplicate(imported, target)) {
                    skipped++;
                    continue;
                }
                var output = new ByteArrayOutputStream();
                for (int count; (count = zip.read(buffer)) != -1;) output.write(buffer, 0, count);
                try {
                    imported.add(readAsset(target, output.toByteArray()));
                } catch (RuntimeException invalid) {
                    skipped++;
                }
            }
        }
        return new Imported(imported, skipped);
    }

    private static boolean duplicate(Seq<DataAsset> assets, Entry entry) {
        return assets.contains(asset -> asset.getType() == entry.type
            && (asset.name.equals(entry.name()) || asset.getFullPath().equals(entry.fullPath())));
    }

    private static Entry entry(String name) {
        if (name.indexOf('\\') >= 0 || !DataAsset.validPath(name)) return null;
        int split = name.indexOf('/');
        if (split <= 0 || split == name.length() - 1) return null;
        String folder = name.substring(0, split);
        String path = name.substring(split + 1);
        if (path.startsWith("/")) return null;
        int dot = path.lastIndexOf('.');
        if (dot <= path.lastIndexOf('/')) return null;
        String extension = path.substring(dot + 1).toLowerCase(Locale.ROOT);
        for (var type : DataAssetType.all) {
            if (!type.folder.equals(folder) || !type.extensions.contains(extension)) {
                continue;
            }
            if (type != DataAssetType.content) return new Entry(type, null, path);
            int kind = path.indexOf('/');
            if (kind <= 0 || kind == path.length() - 1) return null;
            String category = path.substring(0, kind);
            for (ContentType content : ContentAsset.loadableContent) {
                if (content.folderName.equals(category)) return new Entry(type, content, path.substring(kind + 1));
            }
            return null;
        }
        return null;
    }

    private static DataAsset readAsset(Entry entry, byte[] bytes) {
        if (entry.type == DataAssetType.content) {
            return new ContentAsset(entry.path, entry.content, new String(bytes, StandardCharsets.UTF_8));
        }
        if (entry.type == DataAssetType.patch) {
            String text = new String(bytes, StandardCharsets.UTF_8);
            if (!Jval.read(text).isObject()) throw new IllegalArgumentException("Expected a patch object");
            var patch = new PatchAsset(text);
            patch.setPath(entry.path);
            return patch;
        }
        DataAsset asset = entry.type.create();
        asset.setPath(entry.path);
        asset.updateData(bytes);
        return asset;
    }

    static void write(Fi file, Seq<DataAsset> assets, boolean replace) throws IOException {
        File destination = file.file();
        File temporary = File.createTempFile("map-assets-", ".tmp", destination.getParentFile());
        try {
            writeArchive(new Fi(temporary), assets);
            if (!replace && destination.exists()) throw new IOException("Asset ZIP already exists");
            if (temporary.renameTo(destination)) return;
            if (!replace || !destination.exists()) throw new IOException("Could not publish asset ZIP");

            // FAT may require moving the existing file aside before publishing.
            File backup = File.createTempFile("map-assets-backup-", ".tmp", destination.getParentFile());
            if (!backup.delete() || !destination.renameTo(backup)) throw new IOException("Could not back up asset ZIP");
            if (temporary.renameTo(destination)) {
                backup.delete();
            } else if (backup.renameTo(destination)) {
                throw new IOException("Could not replace asset ZIP");
            } else {
                throw new IOException("Could not restore asset ZIP from " + backup.getName());
            }
        } finally {
            temporary.delete();
        }
    }

    private static void writeArchive(Fi file, Seq<DataAsset> assets) throws IOException {
        byte[] buffer = new byte[8192];
        try (var zip = new ZipOutputStream(file.write(false, 8192))) {
            for (DataAsset asset : assets) {
                Fi cached = asset.isAlwaysEmbedded() ? null : asset.getCacheFile();
                if (!asset.isAlwaysEmbedded() && (cached == null || !cached.exists())) {
                    throw new IOException("Missing map asset: " + asset.getFullPath());
                }
                zip.putNextEntry(new ZipEntry(asset.getFullPath()));
                if (asset.isAlwaysEmbedded()) {
                    zip.write(asset.getData());
                } else try (var input = cached.read(8192)) {
                    for (int count; (count = input.read(buffer)) != -1;) zip.write(buffer, 0, count);
                }
                zip.closeEntry();
            }
        }
    }
}
