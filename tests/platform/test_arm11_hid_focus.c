#include "m3ds_hid.h"
#include <assert.h>
#include <stdio.h>
#include <string.h>

static aptHookFn hook;
static int pending_event = -1, reset_count;
static bool apt_running = true;
static M3dsHidFrame input;

void aptHook(aptHookCookie *cookie, aptHookFn fn, void *context) {
    assert(cookie && !context && !hook);
    hook = fn;
}
bool aptMainLoop(void) {
    if (pending_event >= 0) hook((APT_HookType)pending_event, NULL);
    pending_event = -1;
    return apt_running;
}
void hidScanInput(void) {}
u32 hidKeysHeld(void) { return input.held; }
u32 hidKeysDown(void) { return input.pressed; }
u32 hidKeysUp(void) { return input.released; }
void hidCircleRead(circlePosition *pad) { *pad = input.pad; }
void hidCstickRead(circlePosition *stick) { *stick = input.stick; }
void hidTouchRead(touchPosition *touch) { *touch = (touchPosition){43, 120}; }
void svcOutputDebugString(const char *message, int length) {
    assert(length == (int)strlen(message) && strstr(message, "UPSTREAM_NATIVE_HID_FOCUS_RESET"));
    reset_count++;
}

int main(void) {
    u32 old = KEY_A | KEY_SELECT | KEY_R | KEY_TOUCH;
    input = (M3dsHidFrame){.held = old, .pressed = old, .pad = {30, 0}, .stick = {0, 42}};
    assert(m3ds_hid_poll() == (int32_t)old);
    assert(m3ds_hid_touch() == (43 | (120 << 16)));
    assert(m3ds_hid_focus_epoch() == 0);

    pending_event = APTHOOK_ONSUSPEND;
    input.pressed = KEY_B;
    input.held |= KEY_B;
    assert(m3ds_hid_poll() == 0);
    assert(!m3ds_hid_pressed() && !m3ds_hid_released() && !m3ds_hid_axes() && m3ds_hid_touch() == -1);
    assert(m3ds_hid_focus_epoch() == 1);

    input.held = KEY_A | KEY_TOUCH;
    input.pressed = 0;
    input.released = KEY_SELECT | KEY_R | KEY_B;
    input.pad = (circlePosition){0, 19}; // Within the movement dead zone after wake.
    assert(m3ds_hid_poll() == 0);
    assert(!m3ds_hid_released() && !m3ds_hid_axes());
    input.pad = (circlePosition){0, 50};
    input.held = KEY_R;
    input.pressed = KEY_R;
    input.released = KEY_A | KEY_TOUCH;
    assert(m3ds_hid_poll() == KEY_R);
    assert(m3ds_hid_pressed() == KEY_R && !m3ds_hid_released() && m3ds_hid_touch() == -1);
    assert(m3ds_hid_axes() == 50 << 8);

    input.held |= KEY_TOUCH;
    input.pressed = KEY_TOUCH;
    input.released = 0;
    input.stick = (circlePosition){0, 14}; // Within even the smallest C-stick pan dead zone.
    assert(m3ds_hid_poll() == (KEY_TOUCH | KEY_R));
    assert(m3ds_hid_touch() == (43 | (120 << 16)));
    input.stick = (circlePosition){-30, 0};
    m3ds_hid_poll();
    assert((int8_t)(m3ds_hid_axes() >> 16) == -30);

    pending_event = APTHOOK_ONSLEEP;
    assert(m3ds_hid_poll() == 0 && m3ds_hid_focus_epoch() == 2 && reset_count == 2);
    apt_running = false;
    assert(m3ds_hid_poll() == -1 && m3ds_hid_touch() == -1);
    puts("HID focus: suspend and sleep, key release, fresh touch, independent stick neutral, exit");
}
