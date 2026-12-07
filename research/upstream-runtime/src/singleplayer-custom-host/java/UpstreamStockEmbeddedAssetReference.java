import arc.Core;
import arc.files.Fi;
import arc.graphics.Pixmap;
import arc.graphics.PixmapIO;
import arc.graphics.Texture;
import arc.graphics.g2d.TextureAtlas;
import arc.graphics.g2d.TextureAtlas.AtlasRegion;
import arc.struct.Seq;
import arc.util.I18NBundle;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;
import mindustry.Vars;
import mindustry.game.Gamemode;
import mindustry.io.MapIO;
import mindustry.mod.DataAssetCache;
import mindustry.mod.DataImagePacker;
import mindustry.mod.data.ImageAsset;
import port.render.NativeMapAtlas;

public final class UpstreamStockEmbeddedAssetReference {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected the stock fixture directory");
        var fixture = new Fi(args[0]);
        var profile = fixture.child("profile");
        if (profile.exists()) throw new IllegalArgumentException("Expected a fresh fixture profile");
        var expected = fixture.child("expected.png").readBytes();
        String key = DataAssetCache.encodeHash(MessageDigest.getInstance("SHA-256").digest(expected));
        Core.bundle = I18NBundle.createBundle(fixture.child("stock"), Locale.ENGLISH);
        String stockWave = Core.bundle.get("stats.wave");
        var session = UpstreamSinglePlayerSession.create(profile, "en");
        var baseAtlas = new TextureAtlas();
        var stockRegion = new AtlasRegion(new TestPage(new Pixmap(1, 1)), 0, 0, 1, 1);
        baseAtlas.getRegionMap().put("error", stockRegion);
        baseAtlas.setErrorRegion("error");
        baseAtlas.getRegionMap().put("dp-fixture", stockRegion);
        Core.atlas = baseAtlas;
        NativeMapAtlas.install(() -> {}, TestPage::new, () -> {});
        try {
            var map = MapIO.createMap(fixture.child("embedded.msav"), false);
            session.startCustomGame(map, Gamemode.sandbox);
            verifyAsset(key, expected);
            verifyMapLocale();
            verifyRegion(expected, stockRegion);
            var save = fixture.child("roundtrip.msav");
            session.save(save);
            Vars.assetCache = new UpstreamAssetCache(profile.child("assetCache"));
            if (!session.start(null, save, "stock-embedded-asset")) {
                throw new AssertionError("Cannot reopen the stock-format offline save");
            }
            verifyAsset(key, expected);
            verifyMapLocale();
            verifyRegion(expected, stockRegion);
            session.startCustomGame(MapIO.createMap(fixture.child("glacier.msav"), false), Gamemode.sandbox);
            verifyStockLocale(stockWave);
            if (baseAtlas.find("dp-fixture") != stockRegion || !baseAtlas.getTextures().isEmpty()) {
                throw new AssertionError("Switching to a stock map retained the embedded atlas");
            }
            verifyWideImage(profile.child("wide-fixture.png"), stockRegion);
            session.start(null, save, "stock-embedded-map-locale");
            verifyMapLocale();
            verifyRegion(expected, stockRegion);
        } finally {
            session.shutdown();
            Vars.state.data.unload();
            NativeMapAtlas.uninstall();
        }
        verifyStockLocale(stockWave);
        System.out.println("UPSTREAM_EMBEDDED_MAP_ASSET bytes=" + expected.length + " stock=embedded disk=verified reload=ok");
        System.out.println("UPSTREAM_OFFLINE_MAP_LOCALE imported=ok resumed=ok switched=restored exit=restored");
        System.out.println("UPSTREAM_MAP_SPRITE page=packed original=restored clear=verified");
    }

    private static void verifyWideImage(Fi png, AtlasRegion stockRegion) throws IOException {
        var pixels = new Pixmap(256, 128);
        try {
            pixels.fill(0x165ab8ff);
            PixmapIO.writePng(png, pixels);
        } finally {
            pixels.dispose();
        }
        var image = new ImageAsset();
        image.readOverride("fixture.png", png);
        var packer = new DataImagePacker();
        try {
            packer.pack(Seq.with(image));
            verifyRegion(png.readBytes(), stockRegion);
        } finally {
            packer.unload();
        }
        System.out.println("UPSTREAM_MAP_SPRITE_PADDING size=256x128 packed=ok");
    }

    private static final class TestPage extends Texture {
        final int[] rgba;

        TestPage(Pixmap source) {
            width = source.width;
            height = source.height;
            rgba = new int[width * height];
            source.pixels.asIntBuffer().get(rgba);
        }
    }

    private static void verifyRegion(byte[] expected, AtlasRegion stockRegion) {
        AtlasRegion packed = Core.atlas.find("dp-fixture");
        if (packed == stockRegion || !(packed.texture instanceof TestPage page)) {
            throw new AssertionError("Embedded sprite was not published with its stock dp- name");
        }
        var source = new Pixmap(expected);
        try {
            if (packed.width != source.width || packed.height != source.height) {
                throw new AssertionError("Embedded sprite dimensions changed during packing");
            }
            int matchingOpaquePixels = 0;
            for (int y = 0; y < source.height; y++) {
                for (int x = 0; x < source.width; x++) {
                    int expectedRgba = source.get(x, y);
                    int actual = page.rgba[(packed.getY() + y) * page.width + packed.getX() + x];
                    if ((expectedRgba & 255) == 255 && actual == expectedRgba) matchingOpaquePixels++;
                }
            }
            if (matchingOpaquePixels == 0) {
                throw new AssertionError("No opaque source pixels reached the embedded atlas");
            }
        } finally {
            source.dispose();
        }
    }

    private static void verifyAsset(String key, byte[] expected) {
        var images = Vars.state.data.getImages();
        if (!"Glacier".equals(Vars.state.map.name()) || images.size != 1
                || !images.first().path.equals("fixture.png") || !key.equals(images.first().stringHash)
                || !images.first().isCached() || !Arrays.equals(images.first().getCacheFileNoNull().readBytes(), expected)) {
            throw new AssertionError("Stock image path, key or bytes changed");
        }
    }

    private static void verifyMapLocale() {
        if (!"Embedded Glacier wave".equals(Core.bundle.get("stats.wave"))
                || !"Glacier".equals(Core.bundle.get("fixture.map"))) {
            throw new AssertionError("Offline map locale was not loaded from the original asset");
        }
    }

    private static void verifyStockLocale(String originalWave) {
        if (!originalWave.equals(Core.bundle.get("stats.wave")) || Core.bundle.has("fixture.map")) {
            throw new AssertionError("Offline map locale was not cleared");
        }
    }
}
