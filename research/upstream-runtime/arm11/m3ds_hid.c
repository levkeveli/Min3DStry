#include "m3ds_hid.h"

static M3dsHidFrame current;
static int32_t last_touch = -1;

const M3dsHidFrame *m3ds_hid_sample(void) {
    current = (M3dsHidFrame){.touch = -1};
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
