import mindustry.type.ItemSeq;
import mindustry.type.Sector;

/** Runs the stock launch sequence until the offline campaign can safely change worlds. */
final class UpstreamAcceleratorFlight {
    final UpstreamNativeAcceleratorMenu.Request request;
    final ItemSeq cargo;
    private float elapsed;

    private UpstreamAcceleratorFlight(UpstreamNativeAcceleratorMenu.Request request, ItemSeq cargo) {
        this.request = request;
        this.cargo = cargo;
    }

    static UpstreamAcceleratorFlight start(UpstreamNativeAcceleratorMenu.Request request) {
        var source = request.source();
        if (!request.available(UpstreamNativeInspectMenu.visibleBuilding(source.tile))) return null;
        var cargo = source.consumeLaunchResources();
        if (cargo == null) return null;
        source.beginHandheldLaunch();
        return new UpstreamAcceleratorFlight(request, cargo);
    }

    boolean tick() {
        request.source().updateHandheldLaunch(++elapsed);
        return elapsed >= request.source().launchDuration() - 6f;
    }

    Sector destination() {
        return request.destination();
    }
}
