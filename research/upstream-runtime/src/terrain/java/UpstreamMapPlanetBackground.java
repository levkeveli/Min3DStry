import arc.files.Fi;
import arc.graphics.g3d.Camera3D;
import arc.math.geom.Vec3;
import java.io.IOException;
import mindustry.Vars;
import mindustry.graphics.g3d.PlanetParams;
import mindustry.graphics.g3d.PlanetRenderer;

/** Adapts Renderer.drawBackground's square planet pass to the ARM11 campaign renderer. */
final class UpstreamMapPlanetBackground {
    private static final int VIEW_SIZE = 400;

    private final UpstreamTerrainRenderProbe target;
    private final Camera3D camera = new Camera3D();
    private final Vec3 offset = new Vec3();
    private PlanetParams lastParams;
    private int lastWorld = -1;
    private boolean ready;

    UpstreamMapPlanetBackground(UpstreamTerrainRenderProbe target) {
        this.target = target;
    }

    void draw(PlanetParams params, int worldGeneration) {
        if (params != lastParams || worldGeneration != lastWorld) {
            lastParams = params;
            lastWorld = worldGeneration;
            ready = capture(params);
        }
        if (ready) target.drawPlanetBackgroundImage();
    }

    private boolean capture(PlanetParams params) {
        if (params.planet == null || params.planet.solarSystem == null || !target.campaignPlanetAvailable()) return false;
        if (Vars.universe != null) Vars.universe.updateGlobal();
        configureCamera(params, camera, offset);
        var scene = new UpstreamPlanetBodies(params.planet.solarSystem);
        try {
            scene.loadClouds(new Fi("/romfs/planet-meshes"));
        } catch (IOException missingAssets) {
            System.out.println("UPSTREAM_PLANET_BACKGROUND assets=" + missingAssets.getMessage());
            return false;
        }
        if (!target.beginPlanetBackground()) return false;

        boolean complete = false;
        try {
            complete = (!params.drawSkybox || target.drawCampaignSkybox(camera))
                && scene.drawBodies(camera, target::drawCampaignBody,
                    (index, planet, view) -> target.drawCampaignAtmosphere(index, planet, view, true));
            return complete;
        } finally {
            target.endPlanetBackground(complete);
        }
    }

    static void configureCamera(PlanetParams params, Camera3D camera, Vec3 offset) {
        camera.resize(VIEW_SIZE, VIEW_SIZE);
        camera.up.set(Vec3.Y);
        camera.fov = 60f;
        camera.far = 150f;
        float radius = params.planet.radius + params.planet.camRadius;
        offset.set(params.camPos).setLength(radius * PlanetRenderer.camLength + (params.zoom - 1f) * radius * 2);
        camera.position.set(params.planet.position);
        if (params.otherCamPos != null) {
            camera.position.set(params.otherCamPos).lerp(params.planet.position, params.otherCamAlpha);
        }
        camera.position.add(offset);
        camera.lookAt(params.planet.position);
        camera.update();
    }
}
