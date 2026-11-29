import arc.Core;
import arc.Events;
import arc.assets.AssetManager;
import arc.files.Fi;
import arc.graphics.Color;
import arc.graphics.PixmapIO;
import arc.graphics.g2d.Draw;
import arc.graphics.gl.FrameBuffer;
import arc.util.ScreenUtils;
import mindustry.Vars;
import mindustry.core.Renderer;
import mindustry.desktop.DesktopLauncher;
import mindustry.game.EventType.ClientCreateEvent;
import mindustry.game.EventType.ClientLoadEvent;
import mindustry.io.SaveIO;

/** Captures the actual pinned stock Desktop renderer's background pass at fixed map camera positions. */
public final class VerifyStockMapBackgroundDesktop {
    private static final int WIDTH = 320, HEIGHT = 240;
    private static boolean passed;

    public static void main(String[] args) {
        Events.on(ClientCreateEvent.class, event -> Core.settings.defaults("communityservers", false));
        Events.on(ClientLoadEvent.class, event -> Core.app.post(() -> {
            try {
                capture(args);
                passed = true;
            } catch (Exception failure) {
                failure.printStackTrace();
            } finally {
                Core.app.exit();
            }
        }));
        DesktopLauncher.main(new String[0]);
        if (!passed) System.exit(1);
    }

    private static void capture(String[] args) throws Exception {
        Vars.state.rules = SaveIO.getMeta(new Fi(args[0])).rules;
        String name = Vars.state.rules.backgroundTexture;
        if (name != null) {
            var fixture = new Fi(args[1]);
            var stockResolver = Core.assets.getFileHandleResolver();
            // Map the fixture's handheld pathname to the identical desktop file.
            Core.assets = new AssetManager(path -> name.equals(path) ? fixture : stockResolver.resolve(path), true);
        }
        Vars.universe.updateGlobal();
        var drawBackground = Renderer.class.getDeclaredMethod("drawBackground");
        drawBackground.setAccessible(true);
        var frame = new FrameBuffer(WIDTH, HEIGHT);
        try {
            for (int i = 2; i < args.length; i += 3) {
                int left = Integer.parseInt(args[i]), bottom = Integer.parseInt(args[i + 1]);
                Core.camera.position.set((left + 7.5f) * Vars.tilesize, (bottom + 5.5f) * Vars.tilesize);
                Core.camera.resize(16 * Vars.tilesize, 12 * Vars.tilesize);
                frame.begin(Color.black);
                try {
                    Draw.sort(false);
                    Draw.reset();
                    Draw.proj(Core.camera);
                    drawBackground.invoke(Vars.renderer);
                    Draw.flush();
                    var pixels = ScreenUtils.getFrameBufferPixmap(0, 0, WIDTH, HEIGHT, true);
                    try {
                        PixmapIO.writePng(new Fi(args[i + 2]), pixels);
                    } finally {
                        pixels.dispose();
                    }
                } finally {
                    frame.end();
                }
                System.out.println("STOCK_PC_MAP_BACKGROUND left=" + left + " bottom=" + bottom);
            }
        } finally {
            frame.dispose();
        }
    }
}
