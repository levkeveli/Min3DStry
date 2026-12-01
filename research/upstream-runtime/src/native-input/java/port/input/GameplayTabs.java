package port.input;

/** Main gameplay tabs and their shared touch/button hit testing. */
public enum GameplayTabs {
    STATUS, WORLD, BUILD;

    private static final GameplayTabs[] order = values();
    public static final int ZL = 1 << 14, ZR = 1 << 15;

    public GameplayTabs navigate(int pressed, int packedTouch) {
        if (packedTouch >= 0 && (packedTouch >>> 16) < 24) {
            int x = packedTouch & 0xffff;
            if (x < 320) return order[x < 107 ? 0 : x < 214 ? 1 : 2];
        }
        return switch (pressed & (ZL | ZR)) {
            case ZL -> order[(ordinal() + 2) % 3];
            case ZR -> order[(ordinal() + 1) % 3];
            default -> this;
        };
    }
}
