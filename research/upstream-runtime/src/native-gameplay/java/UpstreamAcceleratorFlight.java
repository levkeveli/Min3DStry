import arc.Core;
import arc.math.Interp;
import arc.math.Mathf;
import mindustry.type.ItemSeq;
import mindustry.type.Sector;
import mindustry.world.blocks.campaign.Accelerator;
import port.input.LinkedWorldCamera.View;
import port.render.UpstreamEffectGate;
import port.render.WeatherNoiseTexture;

/** Runs the stock launch sequence until the offline campaign can safely change worlds. */
final class UpstreamAcceleratorFlight {
    final UpstreamNativeAcceleratorMenu.Request request;
    final ItemSeq cargo;
    private final boolean ownsEffects;
    private final WeatherNoiseTexture clouds = WeatherNoiseTexture.load("clouds");
    private float elapsed;

    private UpstreamAcceleratorFlight(UpstreamNativeAcceleratorMenu.Request request, ItemSeq cargo,
                                      boolean ownsEffects) {
        this.request = request;
        this.cargo = cargo;
        this.ownsEffects = ownsEffects;
    }

    static UpstreamAcceleratorFlight start(UpstreamNativeAcceleratorMenu.Request request) {
        var source = request.source();
        if (!request.available(UpstreamNativeInspectMenu.visibleBuilding(source.tile))) return null;
        var cargo = source.consumeLaunchResources();
        if (cargo == null) return null;
        boolean ownsEffects = Core.camera != null && Core.atlas != null && !UpstreamEffectGate.enabled();
        if (ownsEffects) UpstreamEffectGate.enable();
        try {
            source.beginHandheldLaunch();
            return new UpstreamAcceleratorFlight(request, cargo, ownsEffects);
        } catch (RuntimeException | Error failure) {
            if (ownsEffects) UpstreamEffectGate.disable();
            throw failure;
        }
    }

    boolean tick() {
        var source = request.source();
        source.updateHandheldLaunch(++elapsed);
        float chargeDuration = ((Accelerator)source.block).chargeDuration;
        if (elapsed == Math.round(chargeDuration * 0.8f)) System.out.println("UPSTREAM_ACCELERATOR_CHARGE");
        if (elapsed == Math.round(chargeDuration) + 8) System.out.println("UPSTREAM_ACCELERATOR_LIFTOFF");
        return elapsed >= source.launchDuration() - 6f;
    }

    View view(View world, float worldZoom) {
        var source = request.source();
        float projection = worldZoom / magnification();
        float width = world.width() * projection, height = world.height() * projection;
        return new View(source.x - width / 2f, source.y - height / 2f, width, height, world.tileSize());
    }

    void draw() {
        request.source().drawHandheldLaunch(elapsed, magnification());
    }

    void drawClouds() {
        request.source().drawHandheldLaunchClouds(clouds, elapsed, magnification());
    }

    float fade() {
        // The stock Scene image begins to fade in 30 ticks before the end of the launch.
        float remaining = request.source().launchDuration() - elapsed;
        return Interp.pow2In.apply(Mathf.clamp(1f - remaining / 30f));
    }

    void close() {
        request.source().endLaunch();
        if (ownsEffects) UpstreamEffectGate.disable();
    }

    private float magnification() {
        // Keep the temporary launch camera within the linked renderer's supported visible span.
        return Math.max(0.25f, request.source().handheldLaunchZoom(elapsed));
    }

    Sector destination() {
        return request.destination();
    }
}
