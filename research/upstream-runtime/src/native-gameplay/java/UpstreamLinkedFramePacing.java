import java.util.Arrays;

/** Measures intervals between completed game frames, including simulation and display waits. */
final class UpstreamLinkedFramePacing {
    static final int windowSize = 120;
    private static final int p95Index = (95 * windowSize + 99) / 100 - 1;
    record Window(long elapsedNanos, long p95Nanos, long maxNanos, int minLinearBytes) {
        long fpsMilli() { return windowSize * 1_000_000_000_000L / elapsedNanos; }
    }

    private final long[] intervals = new long[windowSize];
    private long previous, elapsed;
    private int count, minLinearBytes;
    private float zoom;
    private String mode;
    private boolean started;

    void reset() {
        started = false;
        count = 0;
        elapsed = 0;
    }

    Window frame(float zoom, String mode, long now, int linearBytes) {
        if (!started || this.zoom != zoom || !mode.equals(this.mode) || now <= previous) {
            reset();
            this.zoom = zoom;
            this.mode = mode;
            previous = now;
            started = true;
            return null;
        }

        long interval = now - previous;
        previous = now;
        elapsed += interval;
        minLinearBytes = count == 0 ? linearBytes : Math.min(minLinearBytes, linearBytes);
        intervals[count++] = interval;
        if (count != windowSize) return null;

        Arrays.sort(intervals);
        var result = new Window(elapsed, intervals[p95Index], intervals[windowSize - 1], minLinearBytes);
        count = 0;
        elapsed = 0;
        return result;
    }
}
