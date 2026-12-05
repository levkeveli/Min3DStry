#pragma once
#include <stdbool.h>
#include <stdint.h>
typedef uint32_t u32;
typedef struct { int16_t dx, dy; } circlePosition;
typedef struct { uint16_t px, py; } touchPosition;
typedef enum { APTHOOK_ONSUSPEND, APTHOOK_ONRESTORE, APTHOOK_ONSLEEP, APTHOOK_ONWAKEUP } APT_HookType;
typedef struct { int placeholder; } aptHookCookie;
typedef void (*aptHookFn)(APT_HookType, void *);
enum {
    KEY_A = 1, KEY_B = 2, KEY_SELECT = 4, KEY_DRIGHT = 16, KEY_DLEFT = 32,
    KEY_DUP = 64, KEY_DDOWN = 128, KEY_R = 256, KEY_TOUCH = 1 << 20
};
void aptHook(aptHookCookie *, aptHookFn, void *);
bool aptMainLoop(void);
void hidScanInput(void);
u32 hidKeysHeld(void);
u32 hidKeysDown(void);
u32 hidKeysUp(void);
void hidCircleRead(circlePosition *);
void hidCstickRead(circlePosition *);
void hidTouchRead(touchPosition *);
void svcOutputDebugString(const char *, int);
