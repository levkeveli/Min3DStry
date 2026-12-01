#include "m3ds_input.h"
#include "m3ds_hid.h"

static int32_t cached_touch = -1;

static int32_t poll(bool legacy_start) {
    cached_touch = -1;
    const M3dsHidFrame *frame = m3ds_hid_sample();
    if (frame == NULL) return -1;
    const u32 keys = frame->held;
    const u32 pressed = frame->pressed;
    if (legacy_start && (pressed & KEY_START)) return -1;
    if (pressed & KEY_TOUCH) cached_touch = frame->touch;

    const circlePosition pad = m3ds_hid_legacy_movement(frame);
    const bool dpad = (keys & (KEY_DLEFT | KEY_DRIGHT | KEY_DUP | KEY_DDOWN)) != 0;
    return (int32_t)m3ds_hid_pack_axis(pad.dx) | ((int32_t)m3ds_hid_pack_axis(pad.dy) << 8) |
           ((int32_t)dpad << 16) | ((int32_t)((pressed & KEY_A) != 0) << 17) |
           ((int32_t)((pressed & KEY_R) != 0) << 18) | ((int32_t)((pressed & KEY_B) != 0) << 19) |
           ((int32_t)((pressed & KEY_X) != 0) << 20) | ((int32_t)((pressed & KEY_Y) != 0) << 21) |
           ((int32_t)((pressed & KEY_SELECT) != 0) << 22) | ((int32_t)((keys & KEY_L) != 0) << 23) |
           ((int32_t)((keys & KEY_R) != 0) << 24) |
           ((int32_t)((keys & KEY_X) != 0) << 25) |
           ((int32_t)((pressed & KEY_CSTICK_UP) != 0) << 26) |
           ((int32_t)((pressed & KEY_CSTICK_DOWN) != 0) << 27) |
           ((int32_t)((keys & KEY_Y) != 0) << 28);
}

int32_t m3ds_input_poll(void) {
    return poll(true);
}

int32_t m3ds_input_session_poll(void) {
    return poll(false);
}

int32_t m3ds_input_touch(void) {
    return cached_touch;
}
