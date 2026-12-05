#include "m3ds_hid.h"

#include <stddef.h>

static M3dsHidFrame current;
static int32_t last_touch = -1;
static aptHookCookie focus_hook;
static bool focus_hook_installed, focus_interrupted;
static u32 focus_epoch, held_before_focus;
static bool wait_for_pad, wait_for_stick;

static void on_focus_event(APT_HookType event, void *param) {
    (void)param;
    if (event == APTHOOK_ONSUSPEND || event == APTHOOK_ONSLEEP) focus_interrupted = true;
}

static circlePosition fresh_stick(circlePosition axes, bool *waiting, int deadzone) {
    if (!*waiting) return axes;
    // Allow changes within the native neutral zone without accepting a held direction.
    *waiting = axes.dx * axes.dx + axes.dy * axes.dy > deadzone * deadzone;
    return (circlePosition){0, 0};
}

const M3dsHidFrame *m3ds_hid_sample(void) {
    current = (M3dsHidFrame){.touch = -1};
    if (!focus_hook_installed) {
        aptHook(&focus_hook, on_focus_event, NULL);
        focus_hook_installed = true;
    }
    if (!aptMainLoop()) {
        last_touch = -1;
        return NULL;
    }

    hidScanInput();
    current.held = hidKeysHeld();
    current.pressed = hidKeysDown();
    current.released = hidKeysUp();
    hidCircleRead(&current.pad);
    hidCstickRead(&current.stick);
    if (focus_interrupted) {
        focus_interrupted = false;
        focus_epoch++;
        held_before_focus = current.held;
        wait_for_pad = wait_for_stick = true;
        last_touch = -1;
        current.held = current.pressed = current.released = 0;
        static const char event[] = "UPSTREAM_NATIVE_HID_FOCUS_RESET\n";
        svcOutputDebugString(event, sizeof(event) - 1);
    } else {
        current.pressed &= ~held_before_focus;
        current.released &= ~held_before_focus;
        held_before_focus &= current.held;
        current.held &= ~held_before_focus;
    }
    current.pad = fresh_stick(current.pad, &wait_for_pad, 20);
    current.stick = fresh_stick(current.stick, &wait_for_stick, 15);
    if (current.held & KEY_TOUCH) {
        touchPosition touch;
        hidTouchRead(&touch);
        last_touch = (int32_t)touch.px | ((int32_t)touch.py << 16);
    }
    if ((current.held | current.released) & KEY_TOUCH) current.touch = last_touch;
    if (!(current.held & KEY_TOUCH)) last_touch = -1;
    return &current;
}

int32_t m3ds_hid_poll(void) {
    return m3ds_hid_sample() == NULL ? -1 : (int32_t)current.held;
}

int32_t m3ds_hid_held(void) {
    return (int32_t)current.held;
}

int32_t m3ds_hid_pressed(void) {
    return (int32_t)current.pressed;
}

int32_t m3ds_hid_released(void) {
    return (int32_t)current.released;
}

int32_t m3ds_hid_focus_epoch(void) {
    return (int32_t)focus_epoch;
}

uint8_t m3ds_hid_pack_axis(int value) {
    if (value > 127) value = 127;
    if (value < -127) value = -127;
    return (uint8_t)value;
}

int32_t m3ds_hid_axes(void) {
    return (int32_t)((u32)m3ds_hid_pack_axis(current.pad.dx) |
        ((u32)m3ds_hid_pack_axis(current.pad.dy) << 8) |
        ((u32)m3ds_hid_pack_axis(current.stick.dx) << 16) |
        ((u32)m3ds_hid_pack_axis(current.stick.dy) << 24));
}

int32_t m3ds_hid_touch(void) {
    return current.touch;
}

circlePosition m3ds_hid_legacy_movement(const M3dsHidFrame *frame) {
    const u32 keys = frame->held;
    if (!(keys & (KEY_DLEFT | KEY_DRIGHT | KEY_DUP | KEY_DDOWN))) return frame->pad;
    return (circlePosition){
        .dx = 127 * ((int)((keys & KEY_DRIGHT) != 0) - (int)((keys & KEY_DLEFT) != 0)),
        .dy = 127 * ((int)((keys & KEY_DUP) != 0) - (int)((keys & KEY_DDOWN) != 0))
    };
}
