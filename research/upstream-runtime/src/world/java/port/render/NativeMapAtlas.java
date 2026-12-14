package port.render;

import arc.Core;
import arc.graphics.Pixmap;
import arc.graphics.Texture;
import arc.graphics.g2d.PixmapPacker;
import arc.graphics.g2d.TextureAtlas;
import arc.graphics.g2d.TextureAtlas.AtlasRegion;
import arc.scene.style.Drawable;
import arc.struct.ObjectMap;

import java.util.function.Function;

/** Supplies ARM11 backing textures to the stock data image packer. */
public final class NativeMapAtlas {
    private static Runnable prepareAtlas;
    private static Function<Pixmap, Texture> uploadPage;
    private static Runnable clearPages;
    private static TextureAtlas baseAtlas;
    private static final ObjectMap<String, AtlasRegion> previousRegions = new ObjectMap<>();
    private static final ObjectMap<String, Drawable> previousDrawables = new ObjectMap<>();

    private NativeMapAtlas() {}

    public static void install(Runnable prepare, Function<Pixmap, Texture> upload, Runnable clear) {
        prepareAtlas = prepare;
        uploadPage = upload;
        clearPages = clear;
    }

    public static boolean active() {
        return uploadPage != null;
    }

    public static void prepare() {
        prepareAtlas.run();
    }

    public static void backPages(PixmapPacker packer) {
        for (var page : packer.getPages()) {
            if (page.addedRects.isEmpty()) continue;
            page.texture = uploadPage.apply(page.getPixmap());
            page.setDirty(false);
        }
    }

    public static AtlasRegion environmentPage(PixmapPacker.Page page) {
        var pixmap = page.getPixmap();
        return new AtlasRegion(uploadPage.apply(pixmap), 0, 0, pixmap.width, pixmap.height);
    }

    public static void beforePublish(TextureAtlas patchAtlas) {
        baseAtlas = Core.atlas;
        for (var region : patchAtlas.getRegions()) {
            previousRegions.put(region.name, baseAtlas.getRegionMap().get(region.name));
            previousDrawables.put(region.name, baseAtlas.getDrawables().remove(region.name));
        }
    }

    public static void clear() {
        if (baseAtlas != null) {
            for (var entry : previousRegions) {
                if (entry.value == null) baseAtlas.getRegionMap().remove(entry.key);
                else baseAtlas.getRegionMap().put(entry.key, entry.value);
                Drawable old = previousDrawables.get(entry.key);
                if (old == null) baseAtlas.getDrawables().remove(entry.key);
                else baseAtlas.getDrawables().put(entry.key, old);
            }
            previousRegions.clear();
            previousDrawables.clear();
            baseAtlas = null;
        }
        clearPages.run();
    }

    public static void uninstall() {
        if (!active()) return;
        clear();
        prepareAtlas = null;
        uploadPage = null;
        clearPages = null;
    }
}
