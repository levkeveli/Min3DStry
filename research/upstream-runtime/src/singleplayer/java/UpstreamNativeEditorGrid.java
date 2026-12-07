import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Lines;
import mindustry.graphics.Pal;
import port.input.LinkedWorldCamera;

/** The editor's tile grid and map guides, clipped to the lower world view. */
final class UpstreamNativeEditorGrid {
    private UpstreamNativeEditorGrid() {}

    static void draw(LinkedWorldCamera.View view, int mapWidth, int mapHeight) {
        float tile = view.tileSize();
        float edge = -tile / 2f;
        float mapRight = edge + mapWidth * tile, mapTop = edge + mapHeight * tile;
        float left = Math.max(edge, view.left()), right = Math.min(mapRight, view.left() + view.width());
        float bottom = Math.max(edge, view.bottom()), top = Math.min(mapTop, view.bottom() + view.height());
        if (left >= right || bottom >= top) return;

        float pixel = view.width() / LinkedWorldCamera.BOTTOM_WIDTH;
        Draw.color(Color.gray);
        Draw.alpha(0.48f);
        // Leave coverage on either side of an integer pixel boundary.
        Lines.stroke(pixel * 1.25f);
        int firstColumn = (int)Math.ceil((left - edge) / tile);
        int firstRow = (int)Math.ceil((bottom - edge) / tile);
        for (float x = edge + firstColumn * tile; x <= right; x += tile) Lines.line(x, bottom, x, top, false);
        for (float y = edge + firstRow * tile; y <= top; y += tile) Lines.line(left, y, right, y, false);

        for (int quarter = 1; quarter < 4; quarter++) {
            boolean centre = quarter == 2;
            Draw.color(centre ? Pal.accent : Pal.bulletYellowBack);
            Draw.alpha(0.8f);
            Lines.stroke(pixel * (centre ? 1.4f : 1f));
            float x = edge + (mapRight - edge) * quarter / 4f;
            float y = edge + (mapTop - edge) * quarter / 4f;
            if (x >= left && x <= right) Lines.line(x, bottom, x, top, false);
            if (y >= bottom && y <= top) Lines.line(left, y, right, y, false);
        }
        Draw.flush();
        Draw.reset();
    }
}
