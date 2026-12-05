public final class UpstreamLinkedFramePacingReference {
    public static void main(String[] args) {
        var sampler = new UpstreamLinkedFramePacing();
        long now = 100;
        require(sampler.frame(1f, "offline", now, 900) == null, "First completed frame starts the clock");
        for (int i = 0; i < 65; i++) {
            now += 16_000_000L;
            require(sampler.frame(1f, "offline", now, 900) == null, "Partial baseline window");
        }
        now += 45_000_000L;
        require(sampler.frame(0.25f, "offline", now, 800) == null, "Zoom starts a separate window");
        for (int i = 0; i < 119; i++) {
            now += i < 113 ? 20_000_000L : 50_000_000L;
            require(sampler.frame(0.25f, "offline", now, i == 50 ? 320 : 800) == null, "Incomplete quarter-zoom window");
        }
        now += 80_000_000L;
        var window = sampler.frame(0.25f, "offline", now, 720);
        require(window != null && window.elapsedNanos() == 2_640_000_000L && window.fpsMilli() == 45454
            && window.p95Nanos() == 50_000_000L && window.maxNanos() == 80_000_000L && window.minLinearBytes() == 320,
            "Wall-clock pace, tail intervals and linear memory");

        require(sampler.frame(0.25f, "client", now + 25_000_000L, 600) == null, "Session mode starts a separate window");
        sampler.reset();
        require(sampler.frame(0.25f, "client", now + 2_000_000_000L, 700) == null,
            "Modal exit discards the interrupted baseline");
        System.out.println("UPSTREAM_LINKED_FRAME_PACING windows=zoom-specific clock=wall p95=ok memory=ok");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
