import arc.Core;
import arc.Events;
import arc.assets.AssetManager;
import arc.files.Fi;
import arc.graphics.Blending;
import arc.graphics.Pixmap;
import arc.graphics.PixmapIO;
import arc.graphics.g3d.Camera3D;
import arc.math.geom.Vec3;
import java.nio.file.Files;
import mindustry.Vars;
import mindustry.content.Planets;
import mindustry.core.ContentLoader;
import mindustry.core.GameState;
import mindustry.game.EventType.WorldLoadEvent;
import mindustry.graphics.g3d.PlanetParams;

/** Verifies the v160.8 background rules at the terrain backend boundary. */
public final class UpstreamMapBackgroundReference {
    public static void main(String[] args) throws Exception {
        Fi dir = new Fi(Files.createTempDirectory("m3ds-background-jvm").toFile());
        try {
            Core.assets = new AssetManager(dir::child, false);
            Vars.headless = true;
            Vars.content = new ContentLoader();
            Vars.content.createBaseContent();
            Vars.state = new GameState();
            verifyDrawOrder(dir);
            verifyPlanetCamera();
        } finally {
            dir.deleteDirectory();
        }
        System.out.println("UPSTREAM_MAP_BACKGROUND_REFERENCE repeats=ok pan=ok fallback=ok skybox=ok planetCamera=ok");
    }

    private static void verifyDrawOrder(Fi dir) {
        Pixmap pixels = new Pixmap(3, 2);
        try {
            pixels.set(2, 1, 0x32bc7dff);
            PixmapIO.writePng(dir.child("texture.png"), pixels);
        } finally {
            pixels.dispose();
        }

        var target = new Capture();
        var background = new UpstreamMapBackground();
        var rules = Vars.state.rules;
        rules.backgroundTexture = "texture.png";
        rules.backgroundScl = 2.5f;
        rules.backgroundSpeed = 80f;
        rules.backgroundOffsetX = 0.125f;
        rules.backgroundOffsetY = 0.25f;
        background.draw(target, 0, 0, 16, 12);
        target.uv(0.875f, -0.3f, 3.375f, 1.575f);
        background.draw(target, 4, 2, 16, 12);
        target.uv(0.275f, -0.5f, 2.775f, 1.375f);
        if (target.uploads != 1) throw new AssertionError("Camera pan reuploaded the texture");

        Events.fire(new WorldLoadEvent());
        background.draw(target, 4, 2, 16, 12);
        if (target.uploads != 2) throw new AssertionError("World load did not refresh the texture");

        rules.planetBackground = new PlanetParams();
        rules.planetBackground.drawSkybox = false;
        background.draw(target, 0, 0, 16, 12);
        if (!target.order.toString().endsWith("TP")) throw new AssertionError("Planet must overlay the PNG");

        rules.backgroundTexture = "missing.png";
        background.draw(target, 0, 0, 16, 12);
        if (!target.order.toString().equals("TTTTP")) throw new AssertionError("Missing PNG must exit the pass");

        rules.planetBackground.drawSkybox = true;
        background.draw(target, 0, 0, 16, 12);
        if (!target.order.toString().equals("TTTTPP")) throw new AssertionError("Skybox must take precedence");
    }

    private static void verifyPlanetCamera() {
        var params = new PlanetParams();
        params.planet = Planets.serpulo;
        params.planet.position.set(12f, 0f, -9f);
        params.camPos.set(0f, 0f, 4f);
        params.otherCamPos = new Vec3(4f, 0f, -1f);
        params.otherCamAlpha = 0.25f;
        params.zoom = 1.5f;
        var camera = new Camera3D();
        UpstreamMapPlanetBackground.configureCamera(params, camera, new Vec3());
        float radius = params.planet.radius + params.planet.camRadius;
        var expected = new Vec3(6f, 0f, -3f + radius * 5f);
        var direction = new Vec3(params.planet.position).sub(expected).nor();
        if (camera.width != camera.height || !camera.position.epsilonEquals(expected, 0.00001f)
                || !camera.direction.epsilonEquals(direction, 0.00001f)) {
            throw new AssertionError("Square stock camera differed: " + camera.position + " " + camera.direction);
        }
    }

    private static final class Capture implements UpstreamTerrainDrawProbe.TerrainTarget {
        final StringBuilder order = new StringBuilder();
        final float[] actual = new float[4];
        int uploads;

        void uv(float... expected) {
            for (int i = 0; i < expected.length; i++) {
                if (Math.abs(actual[i] - expected[i]) > 0.00001f) {
                    throw new AssertionError("Background UV at " + i + ": expected " + expected[i] + ", read " + actual[i]);
                }
            }
        }

        @Override
        public boolean setMapBackground(Pixmap pixmap) {
            if (pixmap == null) return false;
            if (pixmap.width != 3 || pixmap.height != 2 || pixmap.get(2, 1) != 0x32bc7dff) {
                throw new AssertionError("PNG upload changed the original dimensions or pixel data");
            }
            uploads++;
            return true;
        }

        @Override
        public void drawMapBackground(float u, float v, float u2, float v2) {
            order.append('T');
            actual[0] = u;
            actual[1] = v;
            actual[2] = u2;
            actual[3] = v2;
        }

        @Override
        public void drawPlanetBackground(PlanetParams params, int worldGeneration) {
            order.append('P');
        }

        @Override public void begin(int left, int bottom, int width, int height) {}
        @Override public void end() {}
        @Override public void drawSolidQuad(float[] vertices, int offset, Blending blending) {}
        @Override
        public void draw(int page, int left, int top, int width, int height, float x, float y, float originX,
                float originY, float drawWidth, float drawHeight, float rotation, int color, int mixColor, Blending blending) {}
    }
}
