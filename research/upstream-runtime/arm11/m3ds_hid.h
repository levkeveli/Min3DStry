#pragma once

#include <3ds.h>
#include <stdint.h>

typedef struct {
    u32 held;
    u32 pressed;
    u32 released;
    circlePosition pad;
    circlePosition stick;
    int32_t touch;
} M3dsHidFrame;

const M3dsHidFrame *m3ds_hid_sample(void);
int32_t m3ds_hid_poll(void);
int32_t m3ds_hid_held(void);
int32_t m3ds_hid_pressed(void);
int32_t m3ds_hid_released(void);
int32_t m3ds_hid_focus_epoch(void);
int32_t m3ds_hid_axes(void);
int32_t m3ds_hid_touch(void);

uint8_t m3ds_hid_pack_axis(int value);
circlePosition m3ds_hid_legacy_movement(const M3dsHidFrame *frame);
