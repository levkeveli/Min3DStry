import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import arc.files.Fi;
import arc.graphics.Pixmap;
import arc.graphics.PixmapIO;
import arc.graphics.Pixmaps;
import arc.struct.Seq;
import arc.util.Strings;
import arc.util.serialization.Jval;
import mindustry.ctype.ContentType;
import mindustry.mod.DataPatcher;
import mindustry.mod.data.ContentAsset;
import mindustry.mod.data.DataAsset;
import mindustry.mod.data.DataAssetType;
import mindustry.mod.data.ImageAsset;
import mindustry.mod.data.PatchAsset;

/** Transfers the directory layout used by the stock editor's Assets ZIP. */
final class UpstreamEditorAssetArchive {
    record Imported(Seq<DataAsset> assets, int skipped) {}
    @FunctionalInterface
    private interface Writer {
        void write(Fi destination) throws IOException;
    }

    private record Entry(DataAssetType type, ContentType content, String path) {
        String name() {
            return Strings.getFileNameWithoutExtension(path);
        }

        String fullPath() {
            return type.folder + "/" + (content == null ? "" : content.folderName + "/") + path;
        }
    }

    static Imported read(Fi file, Seq<DataAsset> existing) throws IOException {
        return read(file, existing, false);
    }

    static Imported readSprites(Fi file, Seq<DataAsset> existing) throws IOException {
        return read(file, existing.select(asset -> asset instanceof ImageAsset image && !image.isGenerated()), true);
    }

    private static Imported read(Fi file, Seq<DataAsset> existing, boolean spritesOnly) throws IOException {
        var imported = new Seq<DataAsset>();
        int skipped = 0;
        byte[] buffer = new byte[8192];
        try (var zip = new ZipInputStream(file.read(8192))) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; zip.closeEntry()) {
                if (entry.isDirectory()) continue;
                Entry target = spritesOnly ? spriteEntry(entry.getName()) : entry(entry.getName());
                if (target == null || duplicate(existing, target, spritesOnly) || duplicate(imported, target, spritesOnly)) {
                    skipped++;
                    continue;
                }
                var output = new ByteArrayOutputStream();
                for (int count; (count = zip.read(buffer)) != -1;) output.write(buffer, 0, count);
                try {
                    byte[] bytes = output.toByteArray();
                    imported.add(readAsset(target.type, target.content, target.path, spritesOnly ? prepareSprite(bytes) : bytes));
                } catch (IOException | RuntimeException invalid) {
                    skipped++;
                }
            }
        }
        return new Imported(imported, skipped);
    }

    private static boolean duplicate(Seq<DataAsset> assets, Entry entry, boolean spritesOnly) {
        return assets.contains(asset -> asset.getType() == entry.type
            && (spritesOnly ? asset.name.equalsIgnoreCase(entry.name()) || asset.path.equalsIgnoreCase(entry.path)
                : asset.name.equals(entry.name()) || asset.getFullPath().equals(entry.fullPath())));
    }

    private static Entry spriteEntry(String path) {
        if (path.startsWith("/") || path.indexOf('\\') >= 0 || path.indexOf(':') >= 0
            || !DataAsset.validPath(path) || !path.toLowerCase(Locale.ROOT).endsWith(".png")
            || path.length() - 4 <= path.lastIndexOf('/') + 1) return null;
        return new Entry(DataAssetType.image, null, path.substring(0, path.length() - 4) + ".png");
    }

    private static byte[] prepareSprite(byte[] bytes) throws IOException {
        var pixmap = new Pixmap(bytes);
        try {
            if (pixmap.width >= DataPatcher.maxImageSize || pixmap.height >= DataPatcher.maxImageSize) {
                throw new IllegalArgumentException("Sprite exceeds the stock editor size limit");
            }
            Pixmaps.bleed(pixmap);
            return PixmapIO.writePngBytes(pixmap);
        } finally {
            pixmap.dispose();
        }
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

    static DataAsset readAsset(DataAssetType type, ContentType content, String path, byte[] bytes) {
        if (type == DataAssetType.content) {
            return new ContentAsset(path, content, new String(bytes, StandardCharsets.UTF_8));
        }
        if (type == DataAssetType.patch) {
            String text = new String(bytes, StandardCharsets.UTF_8);
            if (!Jval.read(text).isObject()) throw new IllegalArgumentException("Expected a patch object");
            var patch = new PatchAsset(text);
            patch.setPath(path);
            return patch;
        }
        DataAsset asset = type.create();
        asset.setPath(path);
        asset.updateData(bytes);
        return asset;
    }

    static void write(Fi file, Seq<DataAsset> assets, boolean replace) throws IOException {
        publish(file, replace, temporary -> writeArchive(temporary, assets, false));
    }

    static void writeSprites(Fi file, Seq<DataAsset> assets, boolean replace) throws IOException {
        publish(file, replace, temporary -> writeArchive(temporary, assets, true));
    }

    static void writeAsset(Fi file, DataAsset asset, boolean replace) throws IOException {
        publish(file, replace, temporary -> {
            try (var output = temporary.write(false, 8192)) {
                writeBytes(asset, output, new byte[8192]);
            }
        });
    }

    private static void publish(Fi file, boolean replace, Writer writer) throws IOException {
        File destination = file.file();
        File temporary = File.createTempFile("map-assets-", ".tmp", destination.getParentFile());
        try {
            writer.write(new Fi(temporary));
            if (!replace && destination.exists()) throw new IOException("Asset export already exists");
            if (temporary.renameTo(destination)) return;
            if (!replace || !destination.exists()) throw new IOException("Could not publish asset export");

            // FAT may require moving the existing file aside before publishing.
            File backup = File.createTempFile("map-assets-backup-", ".tmp", destination.getParentFile());
            if (!backup.delete() || !destination.renameTo(backup)) throw new IOException("Could not back up asset export");
            if (temporary.renameTo(destination)) {
                backup.delete();
            } else if (backup.renameTo(destination)) {
                throw new IOException("Could not replace asset export");
            } else {
                throw new IOException("Could not restore asset export from " + backup.getName());
            }
        } finally {
            temporary.delete();
        }
    }

    private static void writeArchive(Fi file, Seq<DataAsset> assets, boolean spritesOnly) throws IOException {
        byte[] buffer = new byte[8192];
        try (var zip = new ZipOutputStream(file.write(false, 8192))) {
            for (DataAsset asset : assets) {
                if (spritesOnly && (!(asset instanceof ImageAsset) || !asset.isCached())) continue;
                zip.putNextEntry(new ZipEntry(spritesOnly ? spriteZipPath(asset) : asset.getFullPath()));
                writeBytes(asset, zip, buffer);
                zip.closeEntry();
            }
        }
    }

    private static String spriteZipPath(DataAsset asset) {
        return asset.path.toLowerCase(Locale.ROOT).endsWith(".png") ? asset.path : asset.path + ".png";
    }

    private static void writeBytes(DataAsset asset, java.io.OutputStream output, byte[] buffer) throws IOException {
        if (asset.isAlwaysEmbedded()) {
            output.write(asset.getData());
            return;
        }
        Fi cached = asset.getCacheFile();
        if (cached == null || !cached.exists()) throw new IOException("Missing map asset: " + asset.getFullPath());
        try (var input = cached.read(8192)) {
            for (int count; (count = input.read(buffer)) != -1;) output.write(buffer, 0, count);
        }
    }
}
