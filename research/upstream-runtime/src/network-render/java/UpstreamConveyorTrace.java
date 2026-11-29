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
        if (!input.exists() || input.length() > 160) return null;
        String text = input.readString("UTF-8").trim();
        if (!text.matches("[0-9]{1,4},[0-9]{1,4}(?:\\s+[0-9]{1,4},[0-9]{1,4}){0,7}")) return null;
        String[] pairs = text.split("\\s+");
        int[] locations = new int[pairs.length];
        for (int i = 0; i < pairs.length; i++) {
            String[] xy = pairs[i].split(",");
            locations[i] = Point2.pack(Integer.parseInt(xy[0]), Integer.parseInt(xy[1]));
        }
        return new UpstreamConveyorTrace(locations);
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
