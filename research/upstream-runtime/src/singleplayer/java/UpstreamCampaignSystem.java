import arc.files.Fi;
import arc.graphics.g3d.Camera3D;
import arc.math.Angles;
import arc.math.Mathf;
import arc.math.geom.Vec3;
import arc.struct.FloatSeq;
import arc.struct.Seq;
import java.io.IOException;
import mindustry.Vars;
import mindustry.graphics.Pal;
import mindustry.type.Planet;
import mindustry.type.Sector;

/** Draws the stock visible hierarchy in a campaign overview sized for the top screen. */
final class UpstreamCampaignSystem {
    private static final int WIDTH = 400, HEIGHT = 240;

    final Camera3D camera = new Camera3D();
    final Seq<Planet> bodies, selectable = new Seq<>();
    private final UpstreamPlanetBodies scene;
    final FloatSeq orbits = new FloatSeq();
    private final Planet star;
    private final Vec3 view = new Vec3(0.15f, 0.85f, 0.5f).nor();
    private final Vec3 selectedPoint = new Vec3();
    private final Vec3 before = new Vec3(), after = new Vec3();
    private final Vec3 beforeOffset = new Vec3(), afterOffset = new Vec3();
    private final UpstreamCampaignStroke stroke = new UpstreamCampaignStroke();
    private float zoom = 1f;
    private int selection;

    UpstreamCampaignSystem(Planet current) {
        star = current.solarSystem;
        scene = new UpstreamPlanetBodies(star);
        bodies = scene.bodies;
        // The normal campaign look mode in the pinned PlanetDialog.
        for (Planet body : bodies) {
            if (!body.removed && (body.alwaysUnlocked && body.isLandable()
                    || body.sectors.contains(Sector::hasBase))) selectable.add(body);
        }
        selection = Math.max(0, selectable.indexOf(current, true));
        camera.resize(WIDTH, HEIGHT);
        camera.fov = 60f;
        camera.near = Math.max(0.1f, star.totalRadius * 0.2f);
        camera.far = Math.max(150f, star.totalRadius * 5f);
    }

    void loadClouds(Fi assets) throws IOException {
        scene.loadClouds(assets);
    }

    boolean drawBodies(UpstreamPlanetBodies.BodyDrawer draw, UpstreamPlanetBodies.AtmosphereDrawer atmosphere) {
        return scene.drawBodies(camera, draw, atmosphere);
    }

    Planet selected() { return selectable.get(selection); }

    Vec3 selectedPoint() {
        return camera.project(selectedPoint.set(selected().position), 0, 0, WIDTH, HEIGHT);
    }

    void select(int direction) {
        selection = Math.floorMod(selection + direction, selectable.size);
    }

    void zoom(float ratio) {
        zoom = Mathf.clamp(zoom * ratio, 0.65f, 1.4f);
    }

    void update() {
        Vars.universe.updateGlobal();
        camera.position.set(view).scl(star.totalRadius * 2.6f * zoom).add(star.position);
        camera.up.set(Vec3.Y);
        camera.lookAt(star.position);
        camera.update();
    }

    void pick(float x, float y) {
        var ray = camera.getPickRay(x, HEIGHT - y, 0, 0, WIDTH, HEIGHT);
        float nearest = Float.POSITIVE_INFINITY;
        for (int i = 0; i < selectable.size; i++) {
            Planet planet = selectable.get(i);
            Vec3 hit = planet.intersect(ray, planet.radius);
            if (hit != null && ray.origin.dst2(hit) < nearest) {
                nearest = ray.origin.dst2(hit);
                selection = i;
            }
        }
    }

    void updateOrbits() {
        orbits.clear();
        stroke.project(camera.combined);
        for (Planet planet : bodies) {
            if (planet.parent == null || !planet.drawOrbit) continue;
            Vec3 center = planet.parent.position;
            float radius = planet.orbitRadius;
            int points = (int)(radius * 10);
            before.set(center).add(radius, 0, 0);
            for (int i = 1; i <= points; i++) {
                float angle = (float)i / points * 360f;
                after.set(center).add(Angles.trnsx(angle, radius), 0, Angles.trnsy(angle, radius));
                if (stroke.measure(before, after) >= 0.001f) {
                    stroke.offset(beforeOffset, stroke.w(before));
                    stroke.offset(afterOffset, stroke.w(after));
                    vertex(before, beforeOffset, 1);
                    vertex(before, beforeOffset, -1);
                    vertex(after, afterOffset, 1);
                    vertex(after, afterOffset, 1);
                    vertex(before, beforeOffset, -1);
                    vertex(after, afterOffset, -1);
                }
                before.set(after);
            }
        }
    }

    private void vertex(Vec3 point, Vec3 offset, int side) {
        orbits.add(point.x + offset.x * side, point.y + offset.y * side, point.z + offset.z * side, Pal.gray.r);
        orbits.add(Pal.gray.g, Pal.gray.b, 1f);
    }

}
