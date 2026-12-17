import arc.graphics.g2d.TextureRegion;

/**
 * Native HUD drawing surface used by the variant-B deck. Implemented by the
 * Citro2D terrain probe on the 3DS and by recording mocks in host tests.
 */
public interface UpstreamHudTarget {
    int hudPanel(float x, float y, float width, float height, int color);

    void hudLine(float x1, float y1, float x2, float y2, float thickness, int color);

    void hudLabel(byte[] label, int[] characters, float x, float y, float width, float height);

    int hudSprite(TextureRegion region, int left, int top, int sourceWidth, int sourceHeight,
                  float x, float y, float width, float height, int color);

    float drawObjectiveAt(byte[] label, int[] characters, TextureRegion icon, float x, float y);
}
