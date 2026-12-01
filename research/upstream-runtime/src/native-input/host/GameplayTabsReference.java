import port.input.GameplayTabs;

import static port.input.GameplayTabs.*;

public final class GameplayTabsReference {
    public static void main(String[] args) {
        require(STATUS.navigate(ZL, -1) == BUILD && STATUS.navigate(ZR, -1) == WORLD);
        require(WORLD.navigate(ZL, -1) == STATUS && WORLD.navigate(ZR, -1) == BUILD);
        require(BUILD.navigate(ZL, -1) == WORLD && BUILD.navigate(ZR, -1) == STATUS);
        require(WORLD.navigate(ZL | ZR, -1) == WORLD);
        for (var tab : GameplayTabs.values()) {
            require(tab.navigate(0, touch(0, 23)) == STATUS);
            require(tab.navigate(0, touch(106, 23)) == STATUS);
            require(tab.navigate(0, touch(107, 23)) == WORLD);
            require(tab.navigate(0, touch(213, 23)) == WORLD);
            require(tab.navigate(0, touch(214, 23)) == BUILD);
            require(tab.navigate(0, touch(319, 23)) == BUILD);
            require(tab.navigate(0, touch(319, 24)) == tab);
            require(tab.navigate(0, touch(320, 23)) == tab);
        }
        System.out.println("UPSTREAM_NATIVE_TABS shoulders=wrap touch=bounded order=stock-spec");
    }

    private static int touch(int x, int y) {
        return x | (y << 16);
    }

    private static void require(boolean condition) {
        if (!condition) throw new AssertionError("Native tab navigation did not match the spec");
    }
}
