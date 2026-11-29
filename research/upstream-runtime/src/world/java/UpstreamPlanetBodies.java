import arc.files.Fi;
import arc.graphics.g3d.Camera3D;
import arc.math.geom.Mat3D;
import arc.math.geom.Vec3;
import arc.struct.Seq;
import arc.util.Time;
import java.io.DataInputStream;
import java.io.IOException;
import mindustry.content.Planets;
import mindustry.type.Planet;

/** Draws the pinned visible planet hierarchy for the campaign and map backgrounds. */
final class UpstreamPlanetBodies {
    @FunctionalInterface
    interface BodyDrawer {
        boolean draw(int asset, float[] matrix, float[] lighting);
    }

    @FunctionalInterface
    interface AtmosphereDrawer {
        boolean draw(int asset, Planet planet, Camera3D camera);
    }

    final Seq<Planet> bodies = new Seq<>();
    private final Planet star;
    private final Mat3D projection = new Mat3D(), transform = new Mat3D();
    private final Vec3 light = new Vec3(), eye = new Vec3();
    private final float[] lighting = new float[9];
    private final long openedAt = System.nanoTime();
    private final float initialTicks = Time.globalTime;
    private float[] serpuloClouds, erekirClouds;

    UpstreamPlanetBodies(Planet star) {
        this.star = star;
        collect(star);
    }

    private void collect(Planet planet) {
        if (!planet.visible()) return;
        bodies.add(planet);
        for (Planet child : planet.children) collect(child);
    }


    void loadClouds(Fi assets) throws IOException {
        serpuloClouds = readCloudSpeeds(assets.child("serpulo.m3pc"));
        erekirClouds = readCloudSpeeds(assets.child("erekir.m3pc"));
    }

    static float[] readCloudSpeeds(Fi asset) throws IOException {
        if (!asset.exists()) throw new IOException("Missing stock cloud manifest: " + asset.name());
        try (var stream = new DataInputStream(asset.read())) {
            if (stream.readInt() != 0x4d335043 || stream.readInt() != 1 || stream.readInt() != 2) {
                throw new IOException("Invalid stock cloud manifest: " + asset.name());
            }
            float[] speeds = {stream.readFloat(), stream.readFloat()};
            if (stream.read() != -1 || !Float.isFinite(speeds[0]) || !Float.isFinite(speeds[1])) {
                throw new IOException("Invalid stock cloud speeds: " + asset.name());
            }
            return speeds;
        }
    }

    boolean drawBodies(Camera3D camera, BodyDrawer draw, AtmosphereDrawer atmosphere) {
        for (Planet planet : bodies) {
            if (!camera.frustum.containsSphere(planet.position, planet.clipRadius)) continue;
            if (!drawMesh(camera, draw, planet, meshIndex(planet), planet.getTransform(transform), planet.getRotation())) {
                return false;
            }
        }
        float ticks = initialTicks + (System.nanoTime() - openedAt) * (60f / 1_000_000_000f);
        for (Planet planet : bodies) {
            if (planet == Planets.serpulo && !drawClouds(camera, draw, planet, 6, serpuloClouds, ticks)) return false;
            if (planet == Planets.erekir && !drawClouds(camera, draw, planet, 8, erekirClouds, ticks)) return false;
            if (planet == Planets.serpulo || planet == Planets.erekir) {
                if (!atmosphere.draw(meshIndex(planet), planet, camera)) return false;
            }
        }
        return true;
    }

    private boolean drawClouds(Camera3D camera, BodyDrawer draw, Planet planet, int first, float[] speeds, float ticks) {
        if (!camera.frustum.containsSphere(planet.position, planet.clipRadius)) return true;
        for (int i = 0; i < speeds.length; i++) {
            float rotation = planet.getRotation() + ticks * speeds[i] / 40f;
            transform.setToTranslation(planet.position).rotate(Vec3.Y, rotation);
            if (!drawMesh(camera, draw, planet, first + i, transform, rotation)) return false;
        }
        return true;
    }

    private boolean drawMesh(Camera3D camera, BodyDrawer draw, Planet planet, int index, Mat3D model, float rotation) {
        projection.set(camera.combined).mul(model);
        light.set(star.position).sub(planet.position).rotate(Vec3.Y, rotation).nor();
        eye.set(camera.position).sub(planet.position).rotate(Vec3.Y, rotation);
        lighting[0] = light.x;
        lighting[1] = light.y;
        lighting[2] = light.z;
        lighting[3] = star.lightColor.r;
        lighting[4] = star.lightColor.g;
        lighting[5] = star.lightColor.b;
        lighting[6] = eye.x;
        lighting[7] = eye.y;
        lighting[8] = eye.z;
        return draw.draw(index, projection.val, lighting);
    }

    static int meshIndex(Planet planet) {
        return switch (planet.name) {
            case "serpulo" -> 0;
            case "erekir" -> 1;
            case "sun" -> 2;
            case "gier" -> 3;
            case "notva" -> 4;
            case "verilus" -> 5;
            default -> throw new IllegalArgumentException("Missing stock campaign mesh for " + planet.name);
        };
    }
}
