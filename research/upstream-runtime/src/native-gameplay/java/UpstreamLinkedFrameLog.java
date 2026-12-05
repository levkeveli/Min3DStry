import arc.files.Fi;

/** Persists complete cadence records for retail consoles without a debugger. */
final class UpstreamLinkedFrameLog {
    static final String fileName = "linked-frame-perf.log";
    private final Fi flag, output;
    private boolean enabled;
    private String notice = "";

    UpstreamLinkedFrameLog(Fi directory) {
        flag = directory.child("linked-frame-perf.txt");
        output = directory.child(fileName);
        enabled = flag.exists() && !flag.isDirectory();
    }

    boolean enabled() { return enabled; }
    String notice() { return notice; }

    void toggle() {
        try {
            if (flag.isDirectory()) {
                notice = "Frame cadence flag is a directory";
                return;
            }
            if (enabled) {
                if (flag.exists() && !flag.delete()) {
                    notice = "Could not remove cadence flag";
                    return;
                }
            } else {
                if (output.isDirectory()) {
                    notice = "Frame cadence log is a directory";
                    return;
                }
                if (!flag.exists()) flag.writeString("", false, "UTF-8");
            }
            enabled = !enabled;
            notice = "";
            System.out.println("UPSTREAM_LINKED_PERF_OPTION enabled=" + enabled);
        } catch (RuntimeException failure) {
            notice = "SD storage unavailable";
        }
    }

    void append(String record) {
        if (!enabled) return;
        System.out.println(record);
        try {
            output.writeString(record + "\n", true, "UTF-8");
        } catch (RuntimeException failure) {
            enabled = false;
            notice = "Could not write the frame cadence log";
            System.out.println("UPSTREAM_LINKED_PERF_WRITE_ERROR");
        }
    }
}
