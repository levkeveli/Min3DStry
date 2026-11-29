import arc.files.Fi;
import arc.math.geom.Point2;
import mindustry.Vars;
import mindustry.world.blocks.distribution.Conveyor.ConveyorBuild;

/** Opt-in capture of the original cargo arrays for conveyors inside the rendered viewport. */
final class UpstreamConveyorTrace {
    private final int[] locations;

    private UpstreamConveyorTrace(int[] locations) {
        this.locations = locations;
    }

    static UpstreamConveyorTrace open(Fi input) {
        if (!input.exists()) return null;
        try {
            if (input.length() > 160) {
                throw new IllegalArgumentException("Conveyor trace list exceeds 160 bytes");
            }
            String[] pairs = input.readString("UTF-8").trim().split(" ");
            if (pairs.length > 8) throw new IllegalArgumentException("Conveyor trace supports at most eight tiles");
            int[] locations = new int[pairs.length];
            for (int i = 0; i < pairs.length; i++) {
                String pair = pairs[i];
                int comma = pair.indexOf(',');
                if (comma <= 0 || comma == pair.length() - 1) {
                    throw new IllegalArgumentException("Expected x,y in conveyor trace, found: " + pair);
                }
                int x = Integer.parseInt(pair.substring(0, comma));
                int y = Integer.parseInt(pair.substring(comma + 1));
                if (x < 0 || y < 0 || x > 9999 || y > 9999) {
                    throw new IllegalArgumentException("Conveyor trace coordinates out of range: " + pair);
                }
                locations[i] = Point2.pack(x, y);
            }
            System.out.println("UPSTREAM_CONVEYOR_TRACE_READY tiles=" + locations.length);
            return new UpstreamConveyorTrace(locations);
        } catch (IllegalArgumentException invalid) {
            System.out.println("UPSTREAM_CONVEYOR_TRACE_INVALID " + invalid.getMessage());
            return null;
        }
    }

    void record(UpstreamTerrainDrawProbe.Viewport viewport, long frame) {
        for (int location : locations) {
            var build = Vars.world.build(location);
            if (!(build instanceof ConveyorBuild belt) || !viewport.contains(belt)) continue;
            int x = belt.tileX(), y = belt.tileY();
            if (belt.len == 0) {
                System.out.println("UPSTREAM_CONVEYOR_TRACE frame=" + frame + " tile=" + x + "," + y + " empty=true");
            }
            for (int i = 0; i < belt.len; i++) {
                var item = belt.ids[i];
                if (item != null) {
                    System.out.println("UPSTREAM_CONVEYOR_TRACE frame=" + frame + " tile=" + x + "," + y
                        + " cargo=" + item.name + " progress=" + Math.round(1000f * belt.ys[i]));
                }
            }
        }
    }
}
