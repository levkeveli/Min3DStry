#include "m3ds_terrain_renderer.h"

#include <3ds.h>
#include <citro2d.h>
#include <errno.h>
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

// Enable with sdmc:/3ds/min3dstry/frame-perf.txt. Log in windows to limit overhead.
static bool perf_enabled;
static bool perf_checked;
static struct {
    unsigned frames, misses, loads, recycles;
    unsigned long min_linear_free;
    unsigned long long bytes, frame, terrain, bottom, begin_wait, recycle_wait, atlas_load;
    u64 start, terrain_start, bottom_start;
    int left, bottom_tile, first_left, first_bottom;
} perf;

static unsigned long long perf_us(unsigned long long ticks) {
    return ticks * 1000000ULL / SYSCLOCK_ARM11;
}

static void perf_report(void) {
    char record[384];
    int length = snprintf(record, sizeof(record),
        "UPSTREAM_FRAME_PERF frames=%u from=%d,%d to=%d,%d frame_us=%llu terrain_us=%llu "
        "bottom_us=%llu begin_wait_us=%llu recycle_wait_us=%llu atlas_load_us=%llu misses=%u loads=%u "
        "asset_bytes=%llu recycles=%u min_linear_free=%lu\n",
        perf.frames, perf.first_left, perf.first_bottom, perf.left, perf.bottom_tile,
        perf_us(perf.frame), perf_us(perf.terrain), perf_us(perf.bottom),
        perf_us(perf.begin_wait), perf_us(perf.recycle_wait), perf_us(perf.atlas_load), perf.misses, perf.loads,
        perf.bytes, perf.recycles, perf.min_linear_free);
    if (length > 0 && length < (int)sizeof(record)) svcOutputDebugString(record, length);
    memset(&perf, 0, sizeof(perf));
}

typedef struct {
    int page;
    int left, top, width, height;
    size_t index;
} ArcAtlasRegion;

#include "terrain_layout.h"
#ifdef M3DS_CAMPAIGN_SKYBOX
#include "m3ds_campaign_skybox.h"
#endif
#ifdef M3DS_CAMPAIGN_PLANETS
#include "m3ds_planet_mesh.h"
#endif
#ifdef M3DS_CAMPAIGN_PLANET_MARKERS
#include "m3ds_planet_markers.h"
#endif
#ifdef M3DS_STOCK_FONT
#include "m3ds_stock_text.h"

/* Each label is laid out and drawn synchronously by the renderer. */
static M3DS_StockText stock_text;
#endif
#ifdef M3DS_WORLD_ATLAS
#include "m3ds_quad_clip.h"
#include "m3ds_quad_shbin.h"
#include "m3ds_world_fragment.h"
#include "m3ds_unit_build.h"
#include "world_atlas_layout.h"

// Retain at most 3 MiB of RGBA8 atlas backing in the default build.
#ifndef M3DS_WORLD_ATLAS_SLOTS
#define M3DS_WORLD_ATLAS_SLOTS 48
#endif
_Static_assert(M3DS_WORLD_ATLAS_SLOTS > 0, "The world atlas cache needs at least one slot");
static struct {
    C2D_SpriteSheet sheet;
    C3D_Tex map_tile;
    int page, x, y;
    uint32_t frame;
} world_textures[M3DS_WORLD_ATLAS_SLOTS];
enum { first_map_page = 1000 };
_Static_assert(sizeof(world_atlas_sizes) / sizeof(world_atlas_sizes[0]) <= first_map_page,
    "Packaged and embedded atlas page IDs overlap");
typedef struct MapAtlasPage {
    struct MapAtlasPage *next;
    int32_t page, width, height;
    uint32_t pixels[];
} MapAtlasPage;
static MapAtlasPage *map_atlas;
typedef struct {
    C3D_Tex textures[2];
    uint32_t pass;
} UnitBuildTextures;
static UnitBuildTextures unit_build_textures[4];
static uint32_t world_pass;
enum { canvas_texture_size = 32, display_texture_limit = 512, canvas_texture_slots = 16 };
static struct {
    C3D_Tex tex;
    int32_t id, revision;
    uint32_t pass;
} canvas_textures[canvas_texture_slots];
static bool reported_split;
static bool reported_recycle;
static DVLB_s *quad_shader;
static shaderProgram_s quad_program;
static C3D_AttrInfo quad_attributes;
static int quad_projection_uniform;
#endif

static bool romfs_ready;
static bool gpu_ready;
static bool renderer_ready;
static bool frame_open;
static C2D_SpriteSheet sheet;
static C2D_SpriteSheet weather_noise[3];
static C3D_RenderTarget *target;
static C3D_RenderTarget *palette;
static C3D_RenderTarget *world_target;
static bool linked_world, linked_bottom;
// Citro2D allocates one shared 2048-object buffer for the frame. Leave room for the UI and glyphs.
enum { world_geometry_limit = 1536 };
static unsigned world_geometry;
static C2D_TextBuf palette_buffer;
enum { palette_label_count = 16 };
static C2D_Text palette_labels[palette_label_count];
#ifdef M3DS_STOCK_FONT
enum { menu_label_glyphs = 64 };
static char palette_utf8[palette_label_count][4 * menu_label_glyphs + 1];
#endif
static C2D_TextBuf catalog_buffer;
enum { item_catalog, block_catalog, unit_catalog, command_catalog, stance_catalog, schematic_catalog, catalog_count };
static const char *const catalog_names[] = { "item", "block", "unit", "command", "stance", "schematic" };
static struct {
    C2D_SpriteSheet sheet;
    int32_t id, catalog;
    bool requested;
} menu_icons[12];

// Shared by the two linked screens. Keep sheets alive until renderer shutdown.
enum { resource_icon_slots = 128, resource_icon_reserve = 256 * 1024 };
static C2D_SpriteSheet resource_icons[resource_icon_slots];
static bool resource_icon_requested[resource_icon_slots];
static float world_left, world_bottom, scale, screen_left, screen_bottom;
static int clip_left, clip_top, clip_right, clip_bottom;
static int32_t draws;
static int32_t world_blend = -1;
static u32 world_fade;
typedef struct {
    C3D_Tex texture;
    Tex3DS_SubTexture subtexture;
    bool ready;
} MinimapTexture;

static MinimapTexture minimap_textures[2];
static uint8_t minimap_pixels[128 * 128 * 4] __attribute__((aligned(8)));

// Spread the low three coordinate bits into alternating Morton bits.
static const uint8_t raster_morton[8] = {0, 1, 4, 5, 16, 17, 20, 21};

static unsigned raster_texel(unsigned x, unsigned y, unsigned row_width) {
    unsigned tile_row = (y & ~7u) * row_width;
    unsigned tile_column = (x & ~7u) << 3;
    return tile_row + tile_column + (raster_morton[y & 7u] << 1) + raster_morton[x & 7u];
}

void m3ds_terrain_minimap_upload(const uint8_t *pixels, int32_t width, int32_t height, int32_t fullscreen) {
    if (!pixels || width < 8 || height < 8 || width > 128 || height > 128
            || (width & (width - 1)) || (height & (height - 1))) return;
    MinimapTexture *map = &minimap_textures[fullscreen != 0];
    if (!map->ready || width != map->subtexture.width || height != map->subtexture.height) {
        if (map->ready) C3D_TexDelete(&map->texture);
        map->ready = false;
        if (!C3D_TexInit(&map->texture, (u16)width, (u16)height, GPU_RGBA8)) return;
        C3D_TexSetFilter(&map->texture, GPU_NEAREST, GPU_NEAREST);
        C3D_TexSetWrap(&map->texture, GPU_CLAMP_TO_EDGE, GPU_CLAMP_TO_EDGE);
        map->subtexture = (Tex3DS_SubTexture){
            .width = (u16)width, .height = (u16)height,
            .left = 0.0f, .top = 1.0f, .right = 1.0f, .bottom = 0.0f
        };
        map->ready = true;
    }
    // PICA200 stores ABGR texels in Morton order within each 8-by-8 tile.
    // The source starts at world Y=0, which belongs at the bottom of the map.
    for (int y = 0; y < height; y++) {
        for (int x = 0; x < width; x++) {
            const uint8_t *rgba = pixels + ((height - 1 - y) * width + x) * 4;
            uint8_t *abgr = minimap_pixels + raster_texel(x, y, width) * 4;
            abgr[0] = rgba[3];
            abgr[1] = rgba[2];
            abgr[2] = rgba[1];
            abgr[3] = rgba[0];
        }
    }
    C3D_TexUpload(&map->texture, minimap_pixels);
}

void m3ds_terrain_minimap_draw(float x, float y, float width, float height, int32_t fullscreen) {
    MinimapTexture *map = &minimap_textures[fullscreen != 0];
    if (!map->ready || !target || width <= 0.0f || height <= 0.0f) return;
    const bool bottom_map = fullscreen && linked_bottom;
    C2D_SceneBegin(bottom_map ? palette : target);
    if (fullscreen) C2D_Flush();
    C3D_DepthTest(false, GPU_ALWAYS, GPU_WRITE_COLOR);
    if (bottom_map) {
        C3D_SetScissor(GPU_SCISSOR_NORMAL, 24, 0, 216, 320);
        x *= 0.8f;
        y = 24.0f + y * 0.8f;
        width *= 0.8f;
        height *= 0.8f;
    } else {
        C3D_SetScissor(GPU_SCISSOR_DISABLE, 0, 0, 0, 0);
    }
    C2D_SetTintMode(C2D_TintMult);
    if (fullscreen) {
        // Match MinimapFragment's black backdrop outside the world rectangle.
        C2D_DrawRectSolid(0, 0, 0.25f, bottom_map ? 320 : 400, 240, C2D_Color32(0, 0, 0, 255));
    } else {
        C2D_DrawRectSolid(x - 2.0f, y - 2.0f, 0.25f, width + 4.0f, height + 4.0f,
            C2D_Color32(24, 27, 32, 235));
        C2D_DrawRectSolid(x - 1.0f, y - 1.0f, 0.27f, width + 2.0f, height + 2.0f,
            C2D_Color32(95, 105, 122, 255));
    }
    C2D_ImageTint tint;
    C2D_PlainImageTint(&tint, C2D_Color32(255, 255, 255, 255), 1.0f);
    C2D_Image image = {&map->texture, &map->subtexture};
    C2D_DrawImageAt(image, x, y, 0.3f, &tint,
        width / map->subtexture.width, height / map->subtexture.height);
}

int32_t m3ds_terrain_mount_assets(void) {
    if (!romfs_ready) romfs_ready = R_SUCCEEDED(romfsInit());
    return romfs_ready;
}

int32_t m3ds_terrain_system_language(void) {
    u8 language = CFG_LANGUAGE_EN;
    if (R_SUCCEEDED(cfguInit())) {
        if (R_FAILED(CFGU_GetSystemLanguage(&language))) language = CFG_LANGUAGE_EN;
        cfguExit();
    }
    return language;
}

int32_t m3ds_terrain_load_stock_font(int32_t japanese) {
#ifdef M3DS_STOCK_FONT
    return m3ds_stock_text_open(japanese != 0);
#else
    (void)japanese;
    return 0;
#endif
}

int32_t m3ds_terrain_initialize(void) {
    if (sheet) return 1;
    m3ds_terrain_mount_assets();
    if (!romfs_ready) return -1;
    gpu_ready = C3D_Init(C3D_DEFAULT_CMDBUF_SIZE);
    if (!gpu_ready) return -2;
    renderer_ready = C2D_Init(2048);
    if (!renderer_ready) return -3;
    C2D_Prepare();
    target = C2D_CreateScreenTarget(GFX_TOP, GFX_LEFT);
    sheet = C2D_SpriteSheetLoad("romfs:/terrain.t3x");
    if (!target) return -4;
    if (!sheet) return -5;
    size_t count = sizeof(terrain_regions) / sizeof(terrain_regions[0]);
    if (C2D_SpriteSheetCount(sheet) != count) return -6;
    for (size_t i = 0; i < count; i++) {
        const ArcAtlasRegion *region = &terrain_regions[i];
        C2D_Image image = C2D_SpriteSheetGetImage(sheet, region->index);
        if (!image.tex || !image.subtex || image.subtex->width != region->width
                || image.subtex->height != region->height) {
            return -(int32_t)(100 + i);
        }
        C3D_TexSetFilter(image.tex, GPU_NEAREST, GPU_NEAREST);
    }
    return 1;
}

static void begin_world_scene(void) {
    C2D_SceneBegin(world_target);
    // Both screen framebuffers store logical X along their rotated Y axes.
    C3D_SetScissor(GPU_SCISSOR_NORMAL, 240 - clip_bottom, clip_left, 240 - clip_top, clip_right);
    C3D_DepthTest(false, GPU_ALWAYS, GPU_WRITE_COLOR);
    C2D_SetTintMode(C2D_TintMult);
}

static int32_t begin_frame(int32_t perf_left, int32_t perf_bottom) {
    if (!sheet) {
        int32_t status = m3ds_terrain_initialize();
        if (status < 0) return status;
    }
    draws = 0;
    world_geometry = 0;
    if (!perf_checked) {
        FILE *flag = fopen("sdmc:/3ds/min3dstry/frame-perf.txt", "rb");
        perf_enabled = flag != NULL;
        if (flag) fclose(flag);
        perf_checked = true;
    }
    if (perf_enabled) perf.start = svcGetSystemTick();
    frame_open = C3D_FrameBegin(C3D_FRAME_SYNCDRAW);
    if (!frame_open) return -7;
    if (perf_enabled) {
        perf.begin_wait += svcGetSystemTick() - perf.start;
        perf.left = perf_left;
        perf.bottom_tile = perf_bottom;
        if (!perf.frames) {
            perf.first_left = perf_left;
            perf.first_bottom = perf_bottom;
        }
        perf.bottom_start = 0;
    }
#ifdef M3DS_STOCK_FONT
    m3ds_stock_text_begin();
#endif
#ifdef M3DS_WORLD_ATLAS
    world_pass++;
#endif
    C2D_TargetClear(target, C2D_Color32(24, 27, 32, 255));
    world_target = target;
    begin_world_scene();
    if (perf_enabled) perf.terrain_start = svcGetSystemTick();
    return 1;
}

int32_t m3ds_terrain_begin(int32_t left, int32_t bottom, int32_t width, int32_t height,
                           int32_t tile_size) {
    linked_world = linked_bottom = false;
    world_left = (left - 0.5f) * tile_size;
    world_bottom = (bottom - 0.5f) * tile_size;
    float world_width = width * tile_size;
    float world_height = height * tile_size;
    scale = fminf(400.0f / world_width, 240.0f / world_height);
    screen_left = 0.5f * (400.0f - world_width * scale);
    screen_bottom = 0.5f * (240.0f + world_height * scale);
    clip_left = (int)lroundf(fmaxf(0.0f, screen_left));
    clip_top = (int)lroundf(fmaxf(0.0f, 240.0f - screen_bottom));
    clip_right = 400 - clip_left;
    clip_bottom = 240 - clip_top;
    return begin_frame(left, bottom);
}

int32_t m3ds_terrain_begin_linked(float left, float bottom, float width, float height, int32_t tile_size) {
    if (width <= 0 || height <= 0 || tile_size <= 0) return -8;
    linked_world = true;
    linked_bottom = false;
    world_left = left;
    world_bottom = bottom;
    screen_left = 0.0f;
    screen_bottom = 240.0f;
    scale = 400.0f / width;
    clip_left = clip_top = 0;
    clip_right = 400;
    clip_bottom = 240;
    // Round telemetry to tile coordinates. Rendering retains the fractional camera origin.
    return begin_frame((int32_t)floorf(left / tile_size + 0.5f),
        (int32_t)floorf(bottom / tile_size + 0.5f));
}

int32_t m3ds_terrain_linked_bottom(void) {
    if (!linked_world || !frame_open || linked_bottom) return 0;
    if (!palette) palette = C2D_CreateScreenTarget(GFX_BOTTOM, GFX_LEFT);
    if (!palette) return 0;
    // Citro2D flushes pending draws here but keeps the current frame's geometry buffers.
    C2D_Flush();
    if (perf_enabled) perf.bottom_start = svcGetSystemTick();
    C2D_TargetClear(palette, C2D_Color32(21, 25, 29, 255));
    world_target = palette;
    screen_bottom = 216.0f;
    scale *= 0.8f;
    clip_top = 24;
    clip_right = 320;
    clip_bottom = 216;
    linked_bottom = true;
    begin_world_scene();
    return 1;
}

int32_t m3ds_terrain_linear_free_bytes(void) {
    return (int32_t)linearSpaceFree();
}

void m3ds_terrain_finish_terrain(void) {
    if (perf_enabled && frame_open && !linked_bottom) perf.terrain += svcGetSystemTick() - perf.terrain_start;
}

#ifdef M3DS_WORLD_ATLAS
static bool recycle_world_pass(void) {
    u64 start = perf_enabled ? svcGetSystemTick() : 0;
    // Submit finished draws to the same render target without displaying a partial frame.
    const u32 transfer_flags = target->transferFlags;
    const u32 bottom_flags = linked_bottom ? palette->transferFlags : 0;
    C3D_RenderTargetDetachOutput(target);
    if (linked_bottom) C3D_RenderTargetDetachOutput(palette);
    C3D_FrameEnd(0);
    // A linked frame is presented once. Internal submissions need a queue wait, not another vblank.
    frame_open = C3D_FrameBegin(linked_world ? 0 : C3D_FRAME_SYNCDRAW);
    C3D_RenderTargetSetOutput(target, GFX_TOP, GFX_LEFT, transfer_flags);
    if (linked_bottom) C3D_RenderTargetSetOutput(palette, GFX_BOTTOM, GFX_LEFT, bottom_flags);
    if (perf_enabled) {
        perf.recycles++;
        perf.recycle_wait += svcGetSystemTick() - start;
    }
    if (!frame_open) {
        // Both outputs are attached again. Keep the last complete image and resume on the next frame.
        static bool reported;
        if (!reported) {
            static const char record[] = "UPSTREAM_WORLD_ATLAS_RECYCLE_FAILED\n";
            svcOutputDebugString(record, sizeof(record) - 1);
            reported = true;
        }
        return false;
    }

    // FrameBegin waited for the previous command queue. Clear Citro2D's saved texture
    // pointer before freeing any sheet, then continue without clearing the framebuffer.
    C2D_Prepare();
    begin_world_scene();
    world_pass++;
    world_geometry = 0;
    if (!reported_recycle) {
        static const char record[] = "UPSTREAM_WORLD_ATLAS_RECYCLE\n";
        svcOutputDebugString(record, sizeof(record) - 1);
        reported_recycle = true;
    }
    return true;
}

static bool reserve_geometry(unsigned objects) {
    if (!frame_open) return false;
    if (!linked_world) return true;
    u32 command_words, used_words;
    GPUCMD_GetBuffer(NULL, &command_words, &used_words);
    // State changes and immediate quads can fill the command buffer before the vertex buffer.
    // Leave room for the pending Citro2D batch, the next draw and the frame-end commands.
    bool commands_full = used_words >= command_words - command_words / 4;
    if (commands_full || world_geometry + objects > world_geometry_limit) {
        if (!recycle_world_pass()) return false;
        static bool reported_commands, reported_geometry;
        if (commands_full && !reported_commands) {
            static const char record[] = "UPSTREAM_LINKED_WORLD_COMMANDS buffer=retired\n";
            svcOutputDebugString(record, sizeof(record) - 1);
            reported_commands = true;
        }
        if (!commands_full && !reported_geometry) {
            static const char record[] = "UPSTREAM_LINKED_WORLD_BATCH buffer=retired\n";
            svcOutputDebugString(record, sizeof(record) - 1);
            reported_geometry = true;
        }
    }
    world_geometry += objects;
    return true;
}

static void report_atlas_failure(const char *stage, int page, int x, int y, int error) {
    char record[120];
    int length = snprintf(record, sizeof(record),
        "UPSTREAM_WORLD_ATLAS_ERROR stage=%s page=%d tile=%d,%d error=%d linear=%lu\n",
        stage, page, x, y, error, (unsigned long)linearSpaceFree());
    if (length > 0 && length < (int)sizeof(record)) svcOutputDebugString(record, length);
}

static MapAtlasPage *map_page(int page) {
    for (MapAtlasPage *entry = map_atlas; entry; entry = entry->next) {
        if (entry->page == page) return entry;
    }
    return NULL;
}

static bool world_page_size(int page, int *width, int *height) {
    if (page >= 0 && (size_t)page < sizeof(world_atlas_sizes) / sizeof(world_atlas_sizes[0])) {
        *width = world_atlas_sizes[page][0];
        *height = world_atlas_sizes[page][1];
        return true;
    }
    MapAtlasPage *entry = page >= first_map_page ? map_page(page) : NULL;
    if (!entry) return false;
    *width = entry->width;
    *height = entry->height;
    return true;
}

static C3D_Tex *world_texture(size_t slot) {
    if (world_textures[slot].sheet) return C2D_SpriteSheetGetImage(world_textures[slot].sheet, 0).tex;
    return world_textures[slot].map_tile.data ? &world_textures[slot].map_tile : NULL;
}

static void release_world_texture(size_t slot) {
    if (world_textures[slot].sheet) {
        C2D_SpriteSheetFree(world_textures[slot].sheet);
    } else if (world_textures[slot].map_tile.data) {
        C3D_TexDelete(&world_textures[slot].map_tile);
    }
    memset(&world_textures[slot], 0, sizeof(world_textures[slot]));
}

static bool upload_map_tile(C3D_Tex *texture, const MapAtlasPage *entry, int x, int y) {
    const int side = WORLD_ATLAS_TILE;
    if (!C3D_TexInit(texture, side, side, GPU_RGBA8)) return false;
    const int left = x * side, top = y * side;
    uint32_t *tiled = texture->data;
    for (int row = 0; row < side; row++) {
        int src_y = top + row < entry->height ? top + row : entry->height - 1;
        const uint32_t *source = entry->pixels + src_y * entry->width;
        for (int col = 0; col < side; col++) {
            int src_x = left + col < entry->width ? left + col : entry->width - 1;
            tiled[raster_texel(col, row, side)] = __builtin_bswap32(source[src_x]);
        }
    }
    C3D_TexFlush(texture);
    return true;
}

static C3D_Tex *get_world_texture(int page, int x, int y) {
    int vacant = -1;
    int victim = -1;
    for (size_t i = 0; i < sizeof(world_textures) / sizeof(world_textures[0]); i++) {
        if (!world_textures[i].sheet && !world_textures[i].map_tile.data) {
            if (vacant < 0) vacant = (int)i;
            continue;
        }
        if (world_textures[i].page == page && world_textures[i].x == x && world_textures[i].y == y) {
            world_textures[i].frame = world_pass;
            return world_texture(i);
        }
        if (world_textures[i].frame != world_pass
                && (victim < 0 || world_textures[i].frame < world_textures[victim].frame)) {
            victim = (int)i;
        }
    }
    if (perf_enabled) perf.misses++;
    // Leave room for the catalog icons, one maximum-size logic display,
    // and the 512×512 stock glyph atlas when it uses linear memory.
    const size_t texture_bytes = WORLD_ATLAS_TILE * WORLD_ATLAS_TILE * 4;
    const size_t menu_rows = sizeof(menu_icons) / sizeof(menu_icons[0]);
    const size_t reserve = texture_bytes * menu_rows
        + (display_texture_limit * display_texture_limit + 512 * 512) * 4 + resource_icon_reserve;
    if (vacant >= 0 && linearSpaceFree() >= texture_bytes + reserve) {
        victim = vacant;
    } else if (victim < 0) {
        // Slots fill in order. A populated slot zero can be overwritten after the fence.
        if (!world_textures[0].sheet && !world_textures[0].map_tile.data) {
            report_atlas_failure("budget", page, x, y, 0);
            return NULL;
        }
        if (!recycle_world_pass()) {
            report_atlas_failure("recycle", page, x, y, 0);
            return NULL;
        }
        victim = 0;
    }
    release_world_texture(victim);
    u64 load_started = perf_enabled ? svcGetSystemTick() : 0;
    if (page >= first_map_page) {
        MapAtlasPage *entry = map_page(page);
        if (!entry || !upload_map_tile(&world_textures[victim].map_tile, entry, x, y)) {
            report_atlas_failure("embedded", page, x, y, 0);
            return NULL;
        }
        if (perf_enabled) perf.loads++;
    } else {
        char path[48];
        snprintf(path, sizeof(path), "romfs:/world-atlas/%d-%d-%d.t3x", page, x, y);
        FILE *file = fopen(path, "rb");
        if (!file) {
            report_atlas_failure("open", page, x, y, errno);
            return NULL;
        }
        setvbuf(file, NULL, _IOFBF, 64 * 1024);
        C2D_SpriteSheet sheet = C2D_SpriteSheetLoadFromHandle(file);
        if (perf_enabled && sheet) {
            perf.loads++;
            long consumed = ftell(file);
            if (consumed > 0) perf.bytes += (unsigned long)consumed;
        }
        fclose(file);
        if (!sheet) {
            report_atlas_failure("import", page, x, y, 0);
            return NULL;
        }
        world_textures[victim].sheet = sheet;
    }
    if (perf_enabled) perf.atlas_load += svcGetSystemTick() - load_started;
    world_textures[victim].page = page;
    world_textures[victim].x = x;
    world_textures[victim].y = y;
    world_textures[victim].frame = world_pass;
    C3D_Tex *texture = world_texture(victim);
    C3D_TexSetFilter(texture, GPU_NEAREST, GPU_NEAREST);
    // A pixel center exactly on an internal atlas edge can sample coordinate 1.
    // Clamp to the adjacent texel instead of introducing a transparent border.
    C3D_TexSetWrap(texture, GPU_CLAMP_TO_EDGE, GPU_CLAMP_TO_EDGE);
    return texture;
}

static void release_map_atlas(void) {
    for (size_t i = 0; i < sizeof(world_textures) / sizeof(world_textures[0]); i++) {
        if (world_textures[i].map_tile.data) release_world_texture(i);
    }
    while (map_atlas) {
        MapAtlasPage *next = map_atlas->next;
        free(map_atlas);
        map_atlas = next;
    }
}

static int32_t draw_world_region(int page, int left, int top, int w, int h,
                                 const C2D_DrawParams *whole, const C2D_ImageTint *tint) {
    int width, height;
    if (!world_page_size(page, &width, &height) || left < 0 || top < 0
            || w > width - left || h > height - top) return 0;

    const int tile = WORLD_ATLAS_TILE;
    const int right = left + w, bottom = top + h;
    const float step_x = whole->pos.w / w, step_y = whole->pos.h / h;
    int fragments = 0;
    for (int y = top; y < bottom;) {
        int tile_y = y / tile, row_end = (tile_y + 1) * tile;
        if (row_end > bottom) row_end = bottom;
        for (int x = left; x < right;) {
            int tile_x = x / tile, col_end = (tile_x + 1) * tile;
            if (col_end > right) col_end = right;
            if (!reserve_geometry(1)) return 0;
            C3D_Tex *texture = get_world_texture(page, tile_x, tile_y);
            if (!texture) return 0;
            Tex3DS_SubTexture sub = {
                .width = col_end - x, .height = row_end - y,
                .left = (float)(x - tile_x * tile) / tile, .right = (float)(col_end - tile_x * tile) / tile,
                .top = 1.0f - (float)(y - tile_y * tile) / tile,
                .bottom = 1.0f - (float)(row_end - tile_y * tile) / tile,
            };
            C2D_DrawParams piece = *whole;
            piece.pos.w = sub.width * step_x;
            piece.pos.h = sub.height * step_y;
            // Retain the original pivot for positive and mirrored fragments.
            piece.center.x = m3ds_world_fragment_center(whole->center.x, x, col_end, left, right, step_x);
            piece.center.y = m3ds_world_fragment_center(whole->center.y, y, row_end, top, bottom, step_y);
            if (!C2D_DrawImage((C2D_Image){texture, &sub}, &piece, tint)) {
                report_atlas_failure("draw", page, tile_x, tile_y, 0);
                return 0;
            }
            fragments++;
            x = col_end;
        }
        y = row_end;
    }
    if (!reported_split && fragments > 1) {
        char record[112];
        int length = snprintf(record, sizeof(record), "UPSTREAM_WORLD_ATLAS page=%d rect=%d,%d+%dx%d fragments=%d\n",
            page, left, top, w, h, fragments);
        if (length > 0 && length < (int)sizeof(record)) svcOutputDebugString(record, length);
        reported_split = true;
    }
    draws += fragments;
    return 1;
}
#endif

int32_t m3ds_terrain_add_map_page(int32_t width, int32_t height, const uint8_t *rgba) {
#ifdef M3DS_WORLD_ATLAS
    if (!rgba || width < 1 || height < 1 || width > 4096 || height > 4096) return 0;
    size_t pixel_bytes = (size_t)width * height * sizeof(uint32_t);
    MapAtlasPage *entry = malloc(sizeof(*entry) + pixel_bytes);
    if (!entry) return 0;
    entry->next = map_atlas;
    entry->page = map_atlas ? map_atlas->page + 1 : first_map_page;
    entry->width = width;
    entry->height = height;
    memcpy(entry->pixels, rgba, pixel_bytes);
    map_atlas = entry;
    return entry->page;
#else
    (void)width; (void)height; (void)rgba;
    return 0;
#endif
}

void m3ds_terrain_clear_map_pages(void) {
#ifdef M3DS_WORLD_ATLAS
    if (!map_atlas) return;
    if (frame_open) {
        // Retire queued draws before freeing any atlas tiles sampled by the GPU.
        recycle_world_pass();
    } else if (gpu_ready && C3D_FrameBegin(0)) {
        C3D_FrameEnd(0);
    }
    release_map_atlas();
#endif
}

static void set_world_blend(int32_t mode) {
    if (world_blend == mode) return;
    C2D_Flush();
    GPU_BLENDFACTOR source = mode == 2 ? GPU_ONE : GPU_SRC_ALPHA;
    GPU_BLENDFACTOR dest = mode == 2 ? GPU_ZERO : mode == 1 ? GPU_ONE : GPU_ONE_MINUS_SRC_ALPHA;
    C3D_AlphaBlend(GPU_BLEND_ADD, GPU_BLEND_ADD, source, dest, GPU_ONE,
        mode == 2 ? GPU_ZERO : GPU_ONE_MINUS_SRC_ALPHA);
    world_blend = mode;
}

static void set_world_mix(u32 tint, u32 mix_color) {
    // Arc computes tint * mix(texture.rgb, mix.rgb, mix.a), with texture alpha unchanged by mixing.
    // Citro2D fades after tinting, so tint the fade endpoint as well as the texture.
    u32 fade = mix_color & 0xff000000u;
    if (fade) {
        for (int shift = 0; shift < 24; shift += 8) {
            u32 a = (tint >> shift) & 255;
            u32 b = (mix_color >> shift) & 255;
            fade |= ((a * b + 127) / 255) << shift;
        }
    }
    if (fade == world_fade) return;
    C2D_Flush();
    C2D_Fade(fade);
    world_fade = fade;
}

#ifdef M3DS_WORLD_ATLAS
static UnitBuildTextures *unit_build_texture(unsigned width, unsigned height) {
    size_t slot = 0;
    for (; slot < sizeof(unit_build_textures) / sizeof(unit_build_textures[0]); ++slot) {
        if (unit_build_textures[slot].pass != world_pass) break;
    }
    if (slot == sizeof(unit_build_textures) / sizeof(unit_build_textures[0])) {
        // Submit queued sprite vertices and wait for their textures to become free.
        C2D_Flush();
        if (!recycle_world_pass()) return NULL;
        slot = 0;
    }
    UnitBuildTextures *result = &unit_build_textures[slot];
    for (int stripe = 0; stripe < 2; ++stripe) {
        C3D_Tex *texture = &result->textures[stripe];
        if (texture->data && (texture->width != width || texture->height != height)) {
            C3D_TexDelete(texture);
            memset(texture, 0, sizeof(*texture));
        }
        if (!texture->data && !C3D_TexInit(texture, width, height, GPU_RGBA8)) return NULL;
        C3D_TexSetFilter(texture, GPU_NEAREST, GPU_NEAREST);
        C3D_TexSetWrap(texture, GPU_CLAMP_TO_EDGE, GPU_CLAMP_TO_EDGE);
    }
    return result;
}

static bool shade_unit_build_textures(UnitBuildTextures *result, int page, int left, int top, int width,
                                      int height, float progress, const float accent[4]) {
    const int right = left + width, bottom = top + height;
    const int tile = WORLD_ATLAS_TILE;
    for (int y = top; y < bottom;) {
        const int tile_y = y / tile;
        const int row_end = (tile_y + 1) * tile < bottom ? (tile_y + 1) * tile : bottom;
        for (int x = left; x < right;) {
            const int tile_x = x / tile;
            const int column_end = (tile_x + 1) * tile < right ? (tile_x + 1) * tile : right;
            C3D_Tex *atlas = get_world_texture(page, tile_x, tile_y);
            if (!atlas) return false;
            const uint8_t *input = atlas->data;
            for (int src_x = x; src_x < column_end; ++src_x) {
                for (int src_y = y; src_y < row_end; ++src_y) {
                    const unsigned offset_in = m3ds_unit_build_texel_offset(src_x % tile, src_y % tile, tile);
                    const unsigned offset_out = m3ds_unit_build_texel_offset(src_x - left, src_y - top,
                        result->textures[0].width);
                    for (int stripe = 0; stripe < 2; ++stripe) {
                        m3ds_shade_unit_build_pixel((uint8_t *)result->textures[stripe].data + offset_out,
                            input + offset_in, progress, accent, stripe);
                    }
                }
            }
            x = column_end;
        }
        y = row_end;
    }
    for (int stripe = 0; stripe < 2; ++stripe) C3D_TexFlush(&result->textures[stripe]);
    return true;
}
#endif

int32_t m3ds_terrain_draw_unit_build(int32_t page, int32_t left, int32_t top, int32_t width, int32_t height,
                                     float x, float y, float draw_width, float draw_height, float rotation,
                                     float progress, float r, float g, float b, float alpha, float phase,
                                     int32_t vertex_color) {
#ifdef M3DS_WORLD_ATLAS
    int page_width, page_height;
    if (!frame_open || width <= 0 || height <= 0
            || width > M3DS_UNIT_BUILD_TEXTURE_LIMIT || height > M3DS_UNIT_BUILD_TEXTURE_LIMIT
            || !world_page_size(page, &page_width, &page_height)
            || left < 0 || top < 0 || width > page_width - left || height > page_height - top) return 0;
    if (!reserve_geometry(8)) return 0;
    unsigned texture_width = 8, texture_height = 8;
    while (texture_width < (unsigned)width) texture_width *= 2;
    while (texture_height < (unsigned)height) texture_height *= 2;
    UnitBuildTextures *textures = unit_build_texture(texture_width, texture_height);
    const float accent[] = { alpha, b, g, r };
    if (!textures || !shade_unit_build_textures(textures, page, left, top, width, height, progress, accent)) {
        return 0;
    }
    textures->pass = world_pass;
    const C2D_DrawParams whole = {
        .pos = { screen_left + (x - world_left) * scale, screen_bottom - (y - world_bottom) * scale,
                 draw_width * scale, draw_height * scale },
        .center = { draw_width * scale / 2.0f, draw_height * scale / 2.0f },
        .depth = 0.5f,
        .angle = rotation * (-3.14159265358979323846f / 180.0f),
    };
    C2D_ImageTint tint;
    C2D_PlainImageTint(&tint, (u32)vertex_color, 1.0f);
    set_world_blend(0);
    set_world_mix(0, 0);
    float edges[6];
    int count = m3ds_unit_build_edges(phase, edges);
    for (int i = 0; i + 1 < count; ++i) {
        const float from = edges[i], to = edges[i + 1];
        const int stripe = fabsf(sinf(from + to + phase)) <= 0.9f;
        const Tex3DS_SubTexture region = {
            .width = width, .height = height,
            .left = from * width / texture_width, .right = to * width / texture_width,
            .top = 1.0f, .bottom = 1.0f - (float)height / texture_height
        };
        const M3dsUnitBuildSlice slice = m3ds_unit_build_slice(whole.center.x, whole.pos.w, from, to);
        C2D_DrawParams part = whole;
        part.center.x = slice.pivot_x;
        part.pos.w = slice.width;
        if (!C2D_DrawImage((C2D_Image){ &textures->textures[stripe], &region }, &part, &tint)) return 0;
        draws++;
    }
    static bool reported;
    if (!reported && progress > 0.0f && alpha > 0.0f) {
        static const char record[] = "UPSTREAM_UNIT_BUILD_SHADER source=unitbuild.frag\n";
        svcOutputDebugString(record, sizeof(record) - 1);
        reported = true;
    }
    return 1;
#else
    return 0;
#endif
}

static C2D_DrawParams sprite_params(float x, float y, float origin_x, float origin_y,
                                    float draw_width, float draw_height, float rotation) {
    return (C2D_DrawParams){
        .pos = { screen_left + (x + origin_x - world_left) * scale,
                 screen_bottom - (y + origin_y - world_bottom) * scale,
                 draw_width * scale, draw_height * scale },
        .center = { (origin_x - fminf(0.0f, draw_width)) * scale,
                    (fmaxf(0.0f, draw_height) - origin_y) * scale },
        .depth = 0.5f,
        .angle = rotation * (-3.14159265358979323846f / 180.0f),
    };
}

int32_t m3ds_terrain_draw(int32_t page, int32_t left, int32_t top, int32_t width, int32_t height,
                          float x, float y, float origin_x, float origin_y, float draw_width,
                          float draw_height, float rotation, int32_t color, int32_t mix_color, int32_t blend_mode) {
    if (!frame_open || width <= 0 || height <= 0) return 0;
    set_world_blend(blend_mode);
    set_world_mix((u32)color, (u32)mix_color);
    C2D_DrawParams params = sprite_params(x, y, origin_x, origin_y, draw_width, draw_height, rotation);
    C2D_ImageTint tint;
    C2D_PlainImageTint(&tint, (u32)color, 1.0f);
    size_t count = sizeof(terrain_regions) / sizeof(terrain_regions[0]);
    for (size_t i = 0; i < count; i++) {
        const ArcAtlasRegion *region = &terrain_regions[i];
        int offset_x = left - region->left;
        int offset_y = top - region->top;
        if (page != region->page || offset_x < 0 || offset_y < 0
                || width > region->width - offset_x || height > region->height - offset_y) {
            continue;
        }
#ifdef M3DS_WORLD_ATLAS
        if (!reserve_geometry(1)) return 0;
#endif
        C2D_Image image = C2D_SpriteSheetGetImage(sheet, region->index);
        const Tex3DS_SubTexture *parent = image.subtex;
        Tex3DS_SubTexture subtexture = {.width = width, .height = height};
        if (Tex3DS_SubTextureRotated(parent)) {
            // tex3ds rotates the packed rectangle counter-clockwise. In this
            // representation source X advances V and source Y advances U.
            float dv = (parent->right - parent->left) / region->width;
            float du = (parent->bottom - parent->top) / region->height;
            subtexture.left = parent->left + offset_x * dv;
            subtexture.right = parent->left + (offset_x + width) * dv;
            subtexture.top = parent->top + offset_y * du;
            subtexture.bottom = parent->top + (offset_y + height) * du;
        } else {
            // Arc counts rows down from the top. GPU V increases from the bottom.
            float du = (parent->right - parent->left) / region->width;
            float dv = (parent->bottom - parent->top) / region->height;
            subtexture.left = parent->left + offset_x * du;
            subtexture.right = parent->left + (offset_x + width) * du;
            subtexture.top = parent->top + offset_y * dv;
            subtexture.bottom = parent->top + (offset_y + height) * dv;
        }
        image.subtex = &subtexture;
        if (!C2D_DrawImage(image, &params, &tint)) return 0;
        draws++;
        return 1;
    }
#ifdef M3DS_WORLD_ATLAS
    return draw_world_region(page, left, top, width, height, &params, &tint);
#else
    return 0;
#endif
}

#ifdef M3DS_WORLD_ATLAS
static int texture_dimension(int size) {
    int dimension = 8;
    while (dimension < size) dimension *= 2;
    return dimension;
}

static C3D_Tex *upload_raster(int32_t id, int32_t revision, int width, int height, const uint32_t *pixels) {
    int victim = -1;
    for (int i = 0; i < canvas_texture_slots; i++) {
        if (canvas_textures[i].id == id && canvas_textures[i].revision == revision) {
            canvas_textures[i].pass = world_pass;
            return &canvas_textures[i].tex;
        }
        if (canvas_textures[i].pass != world_pass
                && (victim < 0 || canvas_textures[i].pass < canvas_textures[victim].pass)) victim = i;
    }
    if (victim < 0) {
        // Wait before writing pixels that a queued draw can still sample.
        if (!recycle_world_pass()) return NULL;
        victim = 0;
    }
    C3D_Tex *tex = &canvas_textures[victim].tex;
    int tex_width = id > 0 ? canvas_texture_size : texture_dimension(width);
    int tex_height = id > 0 ? canvas_texture_size : texture_dimension(height);
    if (tex->data && (tex->width != tex_width || tex->height != tex_height)) {
        C3D_TexDelete(tex);
        memset(tex, 0, sizeof(*tex));
        canvas_textures[victim].id = 0;
    }
    if (!tex->data) {
        // The CPU writes these pixels below, so allocate linear memory first;
        // VRAM is not CPU-writable on hardware.
        if (!C3D_TexInit(tex, tex_width, tex_height, GPU_RGBA8)
                && !C3D_TexInitVRAM(tex, tex_width, tex_height, GPU_RGBA8)) return NULL;
        C3D_TexSetFilter(tex, GPU_NEAREST, GPU_NEAREST);
        C3D_TexSetWrap(tex, GPU_CLAMP_TO_EDGE, GPU_CLAMP_TO_EDGE);
    }
    uint32_t *tiled = tex->data;
    for (int y = 0; y < tex_height; y++) {
        const uint32_t *row = pixels + (y < height ? y : height - 1) * width;
        for (int x = 0; x < tex_width; x++) {
            tiled[raster_texel(x, y, tex_width)] = row[x < width ? x : width - 1];
        }
    }
    C3D_TexFlush(tex);
    canvas_textures[victim].id = id;
    canvas_textures[victim].revision = revision;
    canvas_textures[victim].pass = world_pass;
    return tex;
}
#endif

int32_t m3ds_terrain_draw_canvas(int32_t id, int32_t revision, int32_t width, int32_t height,
                                const uint32_t *pixels, float x, float y, float origin_x, float origin_y,
                                float draw_width, float draw_height, float rotation,
                                int32_t color, int32_t mix_color, int32_t blend_mode) {
#ifdef M3DS_WORLD_ATLAS
    if (!frame_open || id == 0 || width < 1 || width > canvas_texture_size
            || height < 1 || height > canvas_texture_size) return 0;
    if (!reserve_geometry(1)) return 0;
    C3D_Tex *tex = upload_raster(id, revision, width, height, pixels);
    if (!tex) return 0;
    set_world_blend(blend_mode);
    set_world_mix((u32)color, (u32)mix_color);
    Tex3DS_SubTexture region = {
        .width = width, .height = height, .left = 0, .top = 1,
        .right = (float)width / canvas_texture_size, .bottom = 1 - (float)height / canvas_texture_size,
    };
    C2D_DrawParams params = sprite_params(x, y, origin_x, origin_y, draw_width, draw_height, rotation);
    C2D_ImageTint tint;
    C2D_PlainImageTint(&tint, (u32)color, 1.0f);
    if (!C2D_DrawImage((C2D_Image){tex, &region}, &params, &tint)) return 0;
    draws++;
    return 1;
#else
    (void)id; (void)revision; (void)width; (void)height; (void)pixels; (void)x; (void)y;
    (void)origin_x; (void)origin_y; (void)draw_width; (void)draw_height; (void)rotation;
    (void)color; (void)mix_color; (void)blend_mode;
    return 0;
#endif
}

int32_t m3ds_terrain_draw_solid_quad(const float *vertices, int32_t offset, int32_t blend_mode) {
    if (!frame_open) return 0;
#ifdef M3DS_WORLD_ATLAS
    if (!reserve_geometry(2)) return 0;
#endif
    set_world_blend(blend_mode);
    set_world_mix(0, 0);
    float x[4], y[4];
    u32 color[4];
    for (int i = 0; i < 4; i++) {
        // Arc's SpriteBatch vertex is x, y, packed color, u, v, packed mix color.
        const float *vertex = vertices + offset + i * 6;
        x[i] = screen_left + (vertex[0] - world_left) * scale;
        y[i] = screen_bottom - (vertex[1] - world_bottom) * scale;
        memcpy(&color[i], &vertex[2], sizeof(color[i]));
        color[i] |= (u32)((color[i] >> 24) * (255.0f / 254.0f)) << 24;
    }
    // Match the original SpriteBatch's (0,1,2) and (2,3,0) triangles.
    if (!C2D_DrawTriangle(x[0], y[0], color[0], x[1], y[1], color[1], x[2], y[2], color[2], 0.5f)
            || !C2D_DrawTriangle(x[2], y[2], color[2], x[3], y[3], color[3], x[0], y[0], color[0], 0.5f)) {
        return 0;
    }
    draws++;
    return 1;
}

int32_t m3ds_terrain_draw_weather_noise(int32_t index, float x, float y, float width, float height,
                                       float u, float v, float u2, float v2,
                                       int32_t tint, int32_t mix, int32_t blend_mode) {
    static const char *const paths[] = {"romfs:/weather/noiseAlpha.t3x", "romfs:/weather/fog.t3x",
                                        "romfs:/weather/clouds.t3x"};
    static const unsigned sizes[] = {128, 256, 256};
    if (!frame_open || (uint32_t)index >= sizeof(weather_noise) / sizeof(weather_noise[0])) return 0;
#ifdef M3DS_WORLD_ATLAS
    if (!reserve_geometry(1)) return 0;
#endif
    if (!weather_noise[index]) {
        C2D_SpriteSheet loaded = C2D_SpriteSheetLoad(paths[index]);
        if (!loaded) return 0;
        C3D_Tex *texture = C2D_SpriteSheetGetImage(loaded, 0).tex;
        if (!texture || texture->width != sizes[index] || texture->height != sizes[index]) {
            C2D_SpriteSheetFree(loaded);
            return 0;
        }
        C3D_TexSetWrap(texture, GPU_REPEAT, GPU_REPEAT);
        C3D_TexSetFilter(texture, GPU_LINEAR, GPU_LINEAR);
        weather_noise[index] = loaded;
        static const char *const names[] = {
            "UPSTREAM_WEATHER_TEXTURE name=noiseAlpha\n",
            "UPSTREAM_WEATHER_TEXTURE name=fog\n",
            "UPSTREAM_WEATHER_TEXTURE name=clouds\n",
        };
        svcOutputDebugString(names[index], strlen(names[index]));
    }
    C2D_Image image = C2D_SpriteSheetGetImage(weather_noise[index], 0);
    const Tex3DS_SubTexture region = {
        .width = sizes[index], .height = sizes[index],
        .left = u, .right = u2, .top = 1.0f - v, .bottom = 1.0f - v2,
    };
    // Citro2D flips the UVs when the original Arc quad has negative height.
    C2D_DrawParams params = {
        .pos = {screen_left + (fminf(x, x + width) - world_left) * scale,
                screen_bottom - (fmaxf(y, y + height) - world_bottom) * scale,
                width * scale, height * scale},
        .depth = 0.5f,
    };
    image.subtex = &region;
    set_world_blend(blend_mode);
    set_world_mix((u32)tint, (u32)mix);
    C2D_ImageTint colors;
    C2D_PlainImageTint(&colors, tint, 1.0f);
    if (!C2D_DrawImage(image, &params, &colors)) return 0;
    draws++;
    return 1;
}

#ifdef M3DS_WORLD_ATLAS
static bool initialize_quad_shader(void) {
    if (quad_shader) return true;
    quad_shader = DVLB_ParseFile((u32 *)m3ds_quad_shbin, m3ds_quad_shbin_size);
    if (!quad_shader) return false;
    shaderProgramInit(&quad_program);
    shaderProgramSetVsh(&quad_program, &quad_shader->DVLE[0]);
    quad_projection_uniform = shaderInstanceGetUniformLocation(quad_program.vertexShader, "projection");
    AttrInfo_Init(&quad_attributes);
    AttrInfo_AddLoader(&quad_attributes, 0, GPU_FLOAT, 4);
    AttrInfo_AddLoader(&quad_attributes, 1, GPU_FLOAT, 2);
    AttrInfo_AddLoader(&quad_attributes, 2, GPU_FLOAT, 4);
    return true;
}

static void draw_quad_piece(C3D_Tex *texture, const M3DS_QuadVertex *polygon, int count,
                            int x, int y, uint32_t mix, const C3D_Mtx *projection) {
    C2D_Flush();
    C3D_BindProgram(&quad_program);
    C3D_SetAttrInfo(&quad_attributes);
    C3D_FVUnifMtx4x4(GPU_VERTEX_SHADER, quad_projection_uniform, projection);
    C3D_TexBind(0, texture);

    // Pinned Arc mixes RGB by mix alpha and keeps the sampled texture alpha.
    for (int i = 0; i < 6; i++) C3D_TexEnvInit(C3D_GetTexEnv(i));
    C3D_TexEnv *env = C3D_GetTexEnv(0);
    C3D_TexEnvSrc(env, C3D_Both, GPU_TEXTURE0, GPU_CONSTANT, GPU_CONSTANT);
    C3D_TexEnvOpRgb(env, GPU_TEVOP_RGB_SRC_COLOR, GPU_TEVOP_RGB_SRC_COLOR, GPU_TEVOP_RGB_ONE_MINUS_SRC_ALPHA);
    C3D_TexEnvOpAlpha(env, GPU_TEVOP_A_SRC_ALPHA, GPU_TEVOP_A_SRC_ALPHA, GPU_TEVOP_A_SRC_ALPHA);
    C3D_TexEnvFunc(env, C3D_RGB, GPU_INTERPOLATE);
    C3D_TexEnvFunc(env, C3D_Alpha, GPU_REPLACE);
    C3D_TexEnvColor(env, mix);
    env = C3D_GetTexEnv(1);
    C3D_TexEnvSrc(env, C3D_Both, GPU_PREVIOUS, GPU_PRIMARY_COLOR, GPU_PRIMARY_COLOR);
    C3D_TexEnvFunc(env, C3D_Both, GPU_MODULATE);

    C3D_ImmDrawBegin(GPU_TRIANGLES);
    for (int i = 1; i + 1 < count; i++) {
        const int indices[] = {0, i, i + 1};
        for (int corner = 0; corner < 3; corner++) {
            M3DS_QuadVertex v = polygon[indices[corner]];
            C3D_ImmSendAttrib(v.x, v.y, 0.5f, 1.0f);
            C3D_ImmSendAttrib((v.u - x) / texture->width, 1.0f - (v.v - y) / texture->height, 0, 0);
            C3D_ImmSendAttrib(v.color[0], v.color[1], v.color[2], v.color[3]);
        }
    }
    C3D_ImmDrawEnd();
    C2D_Prepare();
    begin_world_scene();
}

static int32_t skip_unsupported_quad(void) {
    static bool reported;
    if (!reported) {
        static const char message[] = "UPSTREAM_TEXTURED_QUAD skipped=unsupported_atlas_or_mix\n";
        svcOutputDebugString(message, sizeof(message) - 1);
        reported = true;
    }
    return 1;
}

// Convert Arc's normalized UVs to source texels for atlas clipping and Canvas sampling.
// Return zero for unsupported mix attributes and minus one for non-finite geometry.
static int read_quad_vertices(const float *vertices, int source_width, int source_height,
                              M3DS_QuadVertex *corners, uint32_t *packed_mix, bool clamp_uv) {
    float max_u = nextafterf(source_width, 0);
    float max_v = nextafterf(source_height, 0);
    uint32_t mix;
    memcpy(&mix, vertices + 5, sizeof(mix));
    for (int i = 0; i < 4; i++) {
        const float *v = vertices + i * 6;
        uint32_t color, corner_mix;
        memcpy(&color, v + 2, sizeof(color));
        memcpy(&corner_mix, v + 5, sizeof(corner_mix));
        if (mix != corner_mix) return 0;
        if (!isfinite(v[0]) || !isfinite(v[1]) || !isfinite(v[3]) || !isfinite(v[4])) return -1;
        float u = v[3] * source_width, t = v[4] * source_height;
        corners[i] = (M3DS_QuadVertex){
            .x = screen_left + (v[0] - world_left) * scale,
            .y = screen_bottom - (v[1] - world_bottom) * scale,
            .u = clamp_uv ? fminf(fmaxf(u, 0), max_u) : u,
            .v = clamp_uv ? fminf(fmaxf(t, 0), max_v) : t,
            .color = {(color & 255) / 255.0f, ((color >> 8) & 255) / 255.0f,
                      ((color >> 16) & 255) / 255.0f, m3ds_quad_alpha(color) / 254.0f},
        };
    }
    *packed_mix = m3ds_quad_expand_alpha(mix);
    return 1;
}
#endif

int32_t m3ds_terrain_draw_textured_quad(int32_t page, int32_t width, int32_t height,
                                      const float *vertices, int32_t offset, int32_t blend_mode) {
#ifdef M3DS_WORLD_ATLAS
    if (!frame_open) return 0;
    int page_width, page_height;
    if (!world_page_size(page, &page_width, &page_height) || width != page_width || height != page_height) {
        return skip_unsupported_quad();
    }
    M3DS_QuadVertex corners[4];
    uint32_t mix;
    int status = read_quad_vertices(vertices + offset, width, height, corners, &mix, true);
    if (status < 0) return 1;
    if (status == 0) return skip_unsupported_quad();
    if (!initialize_quad_shader()) return 0;
    // The screen framebuffer stores the screen axes in reverse order.
    C3D_Mtx projection;
    Mtx_OrthoTilt(&projection, 0, world_target->frameBuf.height, world_target->frameBuf.width, 0, 1, -1, true);
    static const int triangles[2][3] = {{0, 1, 2}, {2, 3, 0}};
    int pieces = 0;
    for (int i = 0; i < 2; i++) {
        M3DS_QuadVertex tri[3] = {corners[triangles[i][0]], corners[triangles[i][1]], corners[triangles[i][2]]};
        int left = (int)fminf(tri[0].u, fminf(tri[1].u, tri[2].u)) / WORLD_ATLAS_TILE;
        int top = (int)fminf(tri[0].v, fminf(tri[1].v, tri[2].v)) / WORLD_ATLAS_TILE;
        int right = (int)fmaxf(tri[0].u, fmaxf(tri[1].u, tri[2].u)) / WORLD_ATLAS_TILE;
        int bottom = (int)fmaxf(tri[0].v, fmaxf(tri[1].v, tri[2].v)) / WORLD_ATLAS_TILE;
        for (int tile_y = top; tile_y <= bottom; tile_y++) {
            for (int tile_x = left; tile_x <= right; tile_x++) {
                int x = tile_x * WORLD_ATLAS_TILE, y = tile_y * WORLD_ATLAS_TILE;
                M3DS_QuadVertex polygon[M3DS_QUAD_MAX_VERTICES];
                int count = m3ds_quad_clip_triangle(tri, polygon, x, y, x + WORLD_ATLAS_TILE, y + WORLD_ATLAS_TILE);
                if (count < 3) continue;
                if (!reserve_geometry(1)) return 0;
                C3D_Tex *atlas = get_world_texture(page, tile_x, tile_y);
                if (!atlas) return 0;
                set_world_blend(blend_mode);
                set_world_mix(0, 0);
                draw_quad_piece(atlas, polygon, count, x, y, mix, &projection);
                pieces++;
            }
        }
    }
    static bool reported;
    if (pieces && !reported) {
        static const char message[] = "UPSTREAM_TEXTURED_QUAD source=arc gpu=citro3d\n";
        svcOutputDebugString(message, sizeof(message) - 1);
        reported = true;
    }
    draws += pieces;
    return 1;
#else
    (void)page; (void)width; (void)height; (void)vertices; (void)offset; (void)blend_mode;
    return 0;
#endif
}

int32_t m3ds_terrain_draw_canvas_quad(int32_t id, int32_t revision, int32_t width, int32_t height,
                                     const uint32_t *pixels, const float *vertices, int32_t offset, int32_t blend_mode) {
#ifdef M3DS_WORLD_ATLAS
    if (!frame_open || id == 0 || width < 1 || width > canvas_texture_size
            || height < 1 || height > canvas_texture_size || !initialize_quad_shader()) return 0;
    M3DS_QuadVertex corners[4];
    uint32_t mix;
    int status = read_quad_vertices(vertices + offset, width, height, corners, &mix, true);
    if (status < 0) return 1;
    if (status == 0) return skip_unsupported_quad();
    if (!reserve_geometry(1)) return 0;
    C3D_Tex *tex = upload_raster(id, revision, width, height, pixels);
    if (!tex) return 0;
    set_world_blend(blend_mode);
    set_world_mix(0, 0);
    C3D_Mtx projection;
    Mtx_OrthoTilt(&projection, 0, world_target->frameBuf.height, world_target->frameBuf.width, 0, 1, -1, true);
    // Submit the source texels against the padded Citro3D texture dimensions.
    draw_quad_piece(tex, corners, 4, 0, 0, mix, &projection);
    static bool reported;
    if (!reported) {
        static const char message[] = "UPSTREAM_CANVAS_QUAD source=arc gpu=citro3d\n";
        svcOutputDebugString(message, sizeof(message) - 1);
        reported = true;
    }
    draws++;
    return 1;
#else
    (void)id; (void)revision; (void)width; (void)height; (void)pixels;
    (void)vertices; (void)offset; (void)blend_mode;
    return 0;
#endif
}

int32_t m3ds_terrain_draw_logic_display(int32_t id, int32_t revision, int32_t width, int32_t height,
                                       const uint32_t *pixels, const float *vertices, int32_t offset, int32_t blend_mode) {
#ifdef M3DS_WORLD_ATLAS
    if (!frame_open || id >= 0 || width < 1 || width > display_texture_limit
            || height < 1 || height > display_texture_limit || !initialize_quad_shader()) return 0;
    M3DS_QuadVertex corners[4];
    uint32_t mix;
    int status = read_quad_vertices(vertices + offset, width, height, corners, &mix, false);
    if (status < 0) return 1;
    if (status == 0) return skip_unsupported_quad();
    if (!reserve_geometry(1)) return 0;
    C3D_Tex *tex = upload_raster(id, revision, width, height, pixels);
    if (!tex) return 0;
    set_world_blend(blend_mode);
    set_world_mix(0, 0);
    C3D_Mtx projection;
    Mtx_OrthoTilt(&projection, 0, world_target->frameBuf.height, world_target->frameBuf.width, 0, 1, -1, true);
    draw_quad_piece(tex, corners, 4, 0, 0, mix, &projection);
    draws++;
    return 1;
#else
    (void)id; (void)revision; (void)width; (void)height; (void)pixels;
    (void)vertices; (void)offset; (void)blend_mode;
    return 0;
#endif
}

int32_t m3ds_terrain_end(void) {
    if (!frame_open) return 0;
    if (perf_enabled && perf.bottom_start) perf.bottom += svcGetSystemTick() - perf.bottom_start;
    if (linked_bottom) {
        // Re-mark the complete top image for display after any bottom atlas recycle.
        C2D_Flush();
        C3D_FrameDrawOn(target);
    }
    C3D_FrameEnd(0);
    frame_open = false;
    if (perf_enabled) {
        perf.frame += svcGetSystemTick() - perf.start;
        unsigned long linear_free = linearSpaceFree();
        if (!perf.frames || linear_free < perf.min_linear_free) perf.min_linear_free = linear_free;
        if (++perf.frames == 16) perf_report();
    }
    return draws;
}

int32_t m3ds_terrain_campaign_planet_available(void) {
#ifdef M3DS_CAMPAIGN_PLANETS
    return 1;
#else
    return 0;
#endif
}

int32_t m3ds_terrain_draw_campaign_planet(int32_t planet, const float *matrix, const float *lighting,
    const float *overlay, int32_t vertices, int32_t sector_vertices, const int32_t *surface, int32_t faces) {
#ifdef M3DS_CAMPAIGN_PLANETS
    if (!frame_open) return 0;
    C2D_Flush();
    int32_t drawn = m3ds_planet_draw(planet, matrix, lighting, overlay, vertices, sector_vertices, surface, faces);
    C2D_Prepare();
    begin_world_scene();
    return drawn;
#else
    (void)planet;
    (void)matrix;
    (void)lighting;
    (void)overlay;
    (void)vertices;
    (void)sector_vertices;
    (void)surface;
    (void)faces;
    return 0;
#endif
}

void m3ds_terrain_draw_campaign_markers(int32_t planet, const float *matrix,
    const int32_t *ids, const float *planes, int32_t markers) {
#ifdef M3DS_CAMPAIGN_PLANETS
    if (!frame_open || markers <= 0) return;
    C2D_Flush();
    m3ds_planet_draw_sector_markers(planet, matrix, ids, planes, markers);
    C2D_Prepare();
    begin_world_scene();
#else
    (void)planet;
    (void)matrix;
    (void)ids;
    (void)planes;
    (void)markers;
#endif
}

#ifdef M3DS_CAMPAIGN_SKYBOX
enum { skybox_texture_width = 512, skybox_texture_height = 256 };
static C3D_Tex skybox_texture;
static float skybox_camera[7];
static bool skybox_valid;
static bool skybox_reported;

static void release_campaign_skybox(void) {
    if (skybox_texture.data) C3D_TexDelete(&skybox_texture);
    memset(&skybox_texture, 0, sizeof(skybox_texture));
    skybox_valid = false;
    skybox_reported = false;
}

static bool update_campaign_skybox(const float *camera) {
    uint8_t *rgb = malloc(M3DS_SKYBOX_WIDTH * M3DS_SKYBOX_HEIGHT * 3);
    if (!rgb) return false;
    bool ok = m3ds_skybox_render("romfs:/cubemaps/stars", camera, rgb);
    if (ok && !skybox_texture.data) {
        ok = C3D_TexInit(&skybox_texture, skybox_texture_width, skybox_texture_height, GPU_RGBA8);
        if (ok) {
            C3D_TexSetFilter(&skybox_texture, GPU_NEAREST, GPU_NEAREST);
            C3D_TexSetWrap(&skybox_texture, GPU_CLAMP_TO_EDGE, GPU_CLAMP_TO_EDGE);
        }
    }
    if (ok) {
        for (unsigned y = 0; y < M3DS_SKYBOX_HEIGHT; y++) {
            for (unsigned x = 0; x < M3DS_SKYBOX_WIDTH; x++) {
                const uint8_t *pixel = rgb + (y * M3DS_SKYBOX_WIDTH + x) * 3;
                uint8_t *abgr = (uint8_t *)skybox_texture.data + raster_texel(x, y, skybox_texture_width) * 4;
                abgr[0] = 255;
                abgr[1] = pixel[2];
                abgr[2] = pixel[1];
                abgr[3] = pixel[0];
            }
        }
        C3D_TexFlush(&skybox_texture);
        memcpy(skybox_camera, camera, sizeof(skybox_camera));
        skybox_valid = true;
    }
    free(rgb);
    return ok;
}
#endif

int32_t m3ds_terrain_draw_campaign_skybox(const float *camera) {
#ifdef M3DS_CAMPAIGN_SKYBOX
    if (!frame_open) return 0;
    if ((!skybox_valid || memcmp(skybox_camera, camera, sizeof(skybox_camera)))
            && !update_campaign_skybox(camera)) return 0;
    static const Tex3DS_SubTexture bounds = {
        .width = M3DS_SKYBOX_WIDTH, .height = M3DS_SKYBOX_HEIGHT,
        .left = 0, .top = 1, .right = (float)M3DS_SKYBOX_WIDTH / skybox_texture_width,
        .bottom = 1 - (float)M3DS_SKYBOX_HEIGHT / skybox_texture_height
    };
    bool ok = C2D_DrawImageAt((C2D_Image){&skybox_texture, &bounds}, 0, 0, 0, NULL, 1, 1);
    if (ok && !skybox_reported) {
        skybox_reported = true;
        static const char record[] = "UPSTREAM_CAMPAIGN_SKYBOX_DRAW width=400 height=240\n";
        svcOutputDebugString(record, sizeof(record) - 1);
    }
    return ok;
#else
    (void)camera;
    return 0;
#endif
}

int32_t m3ds_terrain_draw_campaign_atmosphere(int32_t planet, const float *matrix,
    const float *camera, const float *parameters) {
#ifdef M3DS_CAMPAIGN_PLANETS
    if (!frame_open) return 0;
    C2D_Flush();
    int32_t drawn = m3ds_planet_draw_atmosphere(planet, matrix, camera, parameters);
    C2D_Prepare();
    begin_world_scene();
    return drawn;
#else
    (void)planet;
    (void)matrix;
    (void)camera;
    (void)parameters;
    return 0;
#endif
}

int32_t m3ds_terrain_draw_campaign_orbits(const float *matrix, const float *vertices, int32_t count) {
#ifdef M3DS_CAMPAIGN_PLANETS
    if (!frame_open) return 0;
    C2D_Flush();
    int32_t drawn = m3ds_planet_draw_orbits(matrix, vertices, count);
    C2D_Prepare();
    begin_world_scene();
    return drawn;
#else
    (void)matrix;
    (void)vertices;
    (void)count;
    return 0;
#endif
}

void m3ds_terrain_release_campaign_planet(void) {
#ifdef M3DS_CAMPAIGN_PLANETS
    if (gpu_ready && C3D_FrameBegin(C3D_FRAME_SYNCDRAW)) C3D_FrameEnd(0);
    m3ds_planet_release();
#ifdef M3DS_CAMPAIGN_SKYBOX
    release_campaign_skybox();
#endif
#endif
}

int32_t m3ds_terrain_palette_active(void) {
    return palette != NULL;
}

#ifdef M3DS_STOCK_FONT
static bool draw_stock_menu_label(const char *text, float x, float y, float system_scale,
                                  float max_width, u32 color) {
    static int32_t characters[menu_label_glyphs * M3DS_STOCK_TEXT_FIELDS];
    int32_t count = 0;
    while (*text) {
        if (count == menu_label_glyphs) return false;
        uint32_t codepoint;
        ssize_t bytes = decode_utf8(&codepoint, (const uint8_t *)text);
        if (bytes <= 0) return false;
        int32_t *glyph = characters + count * M3DS_STOCK_TEXT_FIELDS;
        glyph[0] = codepoint;
        glyph[1] = color;
        glyph[2] = -1;
        ++count;
        text += bytes;
    }
    if (!m3ds_stock_text_layout(&stock_text, characters, count, false)) return false;
    // Match the line height of the existing 30 px system-font labels.
    float fit = fminf(system_scale * 30.0f / stock_text.height, max_width / fmaxf(1.0f, stock_text.width));
    m3ds_stock_text_draw(&stock_text, x - stock_text.width * fit * 0.5f, y, fit, fit, 0, NULL);
    return true;
}
#endif

static bool draw_palette_label(int index, float x, float y, float label_scale, float max_width, u32 color) {
#ifdef M3DS_STOCK_FONT
    if (draw_stock_menu_label(palette_utf8[index], x, y, label_scale, max_width, color)) {
        static unsigned reported;
        if (!(reported & (1u << index))) {
            reported |= 1u << index;
            char message[80];
            int length = snprintf(message, sizeof(message), "UPSTREAM_MENU_FONT source=v160.8 palette=%d\n", index);
            if (length > 0 && length < (int)sizeof(message)) svcOutputDebugString(message, length);
        }
        return true;
    }
#else
    (void)max_width;
#endif
    C2D_DrawText(&palette_labels[index], C2D_WithColor | C2D_AlignCenter,
        x, y, 0.5f, label_scale, label_scale, color);
    return false;
}

int32_t m3ds_terrain_build_labels(const char *labels) {
    if (!palette_buffer) palette_buffer = C2D_TextBufNew(256);
    if (!catalog_buffer) catalog_buffer = C2D_TextBufNew(512);
    if (!palette_buffer || !catalog_buffer) return 0;
    if (!palette) {
        // Allocate both screen outputs before the world cache uses the linear heap.
        gfxSetScreenFormat(GFX_BOTTOM, GSP_BGR8_OES);
        gfxSetDoubleBuffering(GFX_BOTTOM, true);
        palette = C2D_CreateScreenTarget(GFX_BOTTOM, GFX_LEFT);
        if (!palette) return 0;
    }
    C2D_TextBufClear(palette_buffer);
    for (size_t i = 0; i < sizeof(palette_labels) / sizeof(palette_labels[0]); i++) {
        size_t length = strlen(labels) + 1;
        C2D_TextParse(&palette_labels[i], palette_buffer, labels);
        C2D_TextOptimize(&palette_labels[i]);
#ifdef M3DS_STOCK_FONT
        if (length <= sizeof(palette_utf8[i])) memcpy(palette_utf8[i], labels, length);
        else palette_utf8[i][0] = '\0';
#endif
        labels += length;
    }
    return 1;
}

int32_t m3ds_terrain_build_overlay(int32_t column, int32_t row, int32_t block, int32_t rotation,
                                  int32_t removing, int32_t tile_size, int32_t rotatable, int32_t catalog_open,
                                  int32_t configuring, int32_t selecting_mine, int32_t inventory_action,
                                  int32_t command_mode, int32_t selecting_control, int32_t placing_schematic) {
    if (!frame_open || !palette) return 0;
    set_world_blend(0);
    set_world_mix(0, 0);
    u32 accent = removing ? C2D_Color32(241, 117, 97, 255) : C2D_Color32(250, 213, 107, 255);
    bool cursor = column >= 0 && column < 16 && row >= 0 && row < 12;
    if (cursor) {
        float size = tile_size * scale;
        float x = screen_left + column * size;
        float y = screen_bottom - (row + 1) * size;
        C2D_DrawRectSolid(x, y, 0.5f, size, 2, accent);
        C2D_DrawRectSolid(x, y + size - 2, 0.5f, size, 2, accent);
        C2D_DrawRectSolid(x, y, 0.5f, 2, size, accent);
        C2D_DrawRectSolid(x + size - 2, y, 0.5f, 2, size, accent);
        if (rotatable && !removing && !selecting_mine && inventory_action == 0 && command_mode == 0
                && !selecting_control && !placing_schematic) {
            static const int dx[] = {1, 0, -1, 0}, dy[] = {0, -1, 0, 1};
            float cx = x + size / 2, cy = y + size / 2;
            C2D_DrawLine(cx, cy, accent, cx + dx[rotation] * 6, cy + dy[rotation] * 6, accent, 2, 0.5f);
        }
    }
    if (perf_enabled) perf.bottom_start = svcGetSystemTick();
    C2D_TargetClear(palette, C2D_Color32(24, 27, 32, 255));
    C2D_SceneBegin(palette);
    C3D_DepthTest(false, GPU_ALWAYS, GPU_WRITE_COLOR);
    if (catalog_open) return 1;
    C2D_DrawRectSolid(2, 48, 0.5f, 26, 31, C2D_Color32(45, 52, 64, 255));
    draw_palette_label(command_mode == 0 ? 4 : 11, 15, 57, 0.34f, 24,
        block < 0 && !removing ? accent : C2D_Color32(239, 241, 247, 255));
    C2D_DrawRectSolid(292, 48, 0.5f, 26, 31, C2D_Color32(45, 52, 64, 255));
    draw_palette_label(5, 305, 57, 0.30f, 24,
        configuring ? accent : C2D_Color32(239, 241, 247, 255));
    C2D_DrawRectSolid(292, 80, 0.5f, 26, 31, C2D_Color32(45, 52, 64, 255));
    draw_palette_label(7, 305, 89, 0.30f, 24,
        selecting_mine ? accent : C2D_Color32(239, 241, 247, 255));
    C2D_DrawRectSolid(2, 80, 0.5f, 26, 31, C2D_Color32(45, 52, 64, 255));
    draw_palette_label(command_mode == 0 ? 8 : 12, 15, 89, 0.30f, 24,
        inventory_action == 1 ? accent : C2D_Color32(239, 241, 247, 255));
    C2D_DrawRectSolid(2, 112, 0.5f, 26, 31, C2D_Color32(45, 52, 64, 255));
    draw_palette_label(9, 15, 121, 0.30f, 24,
        inventory_action == 2 ? accent : C2D_Color32(239, 241, 247, 255));
    C2D_DrawRectSolid(292, 112, 0.5f, 26, 31, C2D_Color32(45, 52, 64, 255));
    u32 command_color = C2D_Color32(239, 241, 247, 255);
    if (command_mode == 1) command_color = accent;
    if (command_mode == 2) command_color = C2D_Color32(241, 117, 97, 255);
    draw_palette_label(10, 305, 121, 0.30f, 24, command_color);
    C2D_DrawRectSolid(292, 144, 0.5f, 26, 31, C2D_Color32(45, 52, 64, 255));
    draw_palette_label(13, 305, 153, 0.30f, 24,
        selecting_control ? accent : C2D_Color32(239, 241, 247, 255));
    if (selecting_control) {
        C2D_DrawRectSolid(292, 176, 0.5f, 26, 31, C2D_Color32(45, 52, 64, 255));
        draw_palette_label(14, 305, 185, 0.30f, 24, C2D_Color32(239, 241, 247, 255));
    }
    if (command_mode == 0 && !selecting_control) {
        C2D_DrawRectSolid(2, 144, 0.5f, 26, 31, C2D_Color32(45, 52, 64, 255));
        draw_palette_label(15, 15, 153, 0.30f, 24,
            placing_schematic ? accent : C2D_Color32(239, 241, 247, 255));
    }
    for (int i = 0; i < 4; i++) {
        bool active = !selecting_mine && inventory_action == 0 && command_mode == 0 && !selecting_control && !placing_schematic
            && (removing ? i == 3 : i == block);
        C2D_DrawRectSolid(i * 80 + 2, 4, 0.5f, 76, 39,
            active ? C2D_Color32(85, 71, 52, 255) : C2D_Color32(45, 52, 64, 255));
        draw_palette_label(i, i * 80 + 40, 16, 0.42f, 72,
            active ? accent : C2D_Color32(239, 241, 247, 255));
    }
    for (int x = 0; x <= 16; x++) {
        C2D_DrawRectSolid(32 + x * 16, 48, 0.5f, 1, 192, C2D_Color32(65, 74, 88, 255));
    }
    for (int y = 0; y < 12; y++) {
        C2D_DrawRectSolid(32, 48 + y * 16, 0.5f, 256, 1, C2D_Color32(65, 74, 88, 255));
    }
    if (cursor) {
        C2D_DrawRectSolid(33 + column * 16, 49 + (11 - row) * 16, 0.5f, 15, 15, accent);
    }
    return 1;
}

#ifdef M3DS_STOCK_FONT
static void draw_label_art(const int32_t *glyph, float x, float y, float width, float height);
#endif

static float draw_stock_panel(const char *label, const int32_t *characters, int32_t count,
                                 int32_t page, int32_t left, int32_t top,
                                 int32_t width, int32_t height, float x, float y,
                                 int32_t *stock_font, bool chat, bool panel, float box_width, float box_height,
                                 int32_t message_kind, float opacity) {
    *stock_font = 0;
    const float failed = chat ? -1.0f : 240.0f;
    if (!frame_open || !catalog_buffer) return failed;
    bool has_icon = page >= 0 && width > 0 && height > 0;
    float inset = has_icon ? 32.0f : 6.0f;
    float max_width = box_width > 0.0f ? box_width : (chat ? 314.0f : 230.0f);
    float font_scale, text_width, text_height;
    bool using_stock = false;
#ifdef M3DS_STOCK_FONT
    using_stock = m3ds_stock_text_layout(&stock_text, characters, count, false);
    if (using_stock) {
        font_scale = fminf(chat ? 0.64f : 0.73f, (max_width - inset) / fmaxf(1.0f, stock_text.width));
        text_width = stock_text.width * font_scale;
        text_height = stock_text.height * font_scale;
    }
#else
    (void)characters;
    (void)count;
#endif
    C2D_Text text;
    if (!using_stock) {
        C2D_TextBufClear(catalog_buffer);
        if (!C2D_TextParse(&text, catalog_buffer, label)) return failed;
        C2D_TextOptimize(&text);
        font_scale = fminf(chat ? 0.37f : 0.44f, (max_width - inset) / fmaxf(1.0f, text.width));
        C2D_TextGetDimensions(&text, font_scale, font_scale, &text_width, &text_height);
    }
    float padding = chat ? 3.0f : message_kind == 1 ? 8.0f : 5.0f;
    float panel_height = fmaxf(has_icon ? 32.0f : 0.0f, text_height + padding * 2.0f);
    if (message_kind != 0) {
        x = (400.0f - inset - text_width - 6.0f) * 0.5f;
        if (message_kind == 1) y = (240.0f - panel_height) * 0.5f;
        // The notification slides into and out of the top of the viewport.
        if (message_kind == 3) y -= (1.0f - opacity) * panel_height;
    }
    if (chat) {
        y -= panel_height;
        if (y < 72.0f) return failed;
    } else if (y + (box_height > 0.0f ? box_height : panel_height) > screen_bottom - 4.0f) {
        return failed;
    }
    const float next = chat ? y - 2.0f : y + panel_height + 3.0f;

    set_world_blend(0);
    set_world_mix(0, 0);
    float alpha = message_kind == 3 ? 1.0f : opacity;
    u32 panel_color = message_kind == 1 || message_kind == 2
        ? C2D_Color32(0, 0, 0, (u8)(140.0f * alpha)) : C2D_Color32(24, 27, 32, 224);
    if (panel && !C2D_DrawRectSolid(x, y, 0.5f, inset + text_width + 6.0f, panel_height, panel_color)) {
        return failed;
    }
    draws++;
    if (has_icon) {
        float icon_scale = 20.0f / fmaxf((float)width, (float)height);
        float icon_width = width * icon_scale, icon_height = height * icon_scale;
        float icon_x = x + 6.0f + (20.0f - icon_width) * 0.5f;
        float icon_y = y + (panel_height + icon_height) * 0.5f;
        if (!m3ds_terrain_draw(page, left, top, width, height,
                world_left + (icon_x - screen_left) / scale, world_bottom + (screen_bottom - icon_y) / scale,
                0.0f, 0.0f, icon_width / scale, icon_height / scale, 0.0f, -1, 0, 0)) {
            return failed;
        }
    }
    float text_x = x + (box_width > 0.0f && message_kind == 0 ? (box_width - text_width) * 0.5f : inset);
    float text_y = y + (box_height > 0.0f ? (box_height - text_height) * 0.5f : padding);
#ifdef M3DS_STOCK_FONT
    if (using_stock) {
        m3ds_stock_text_draw(&stock_text, text_x, text_y, font_scale, font_scale,
            message_kind == 0 ? -1 : 0, draw_label_art);
        *stock_font = 1;
        return next;
    }
#endif
    C2D_DrawText(&text, C2D_WithColor, text_x, text_y, 0.5f, font_scale, font_scale,
        C2D_Color32(239, 241, 247, (u8)(255.0f * alpha)));
    return next;
}

int32_t m3ds_terrain_draw_world_message(const char *label, const int32_t *characters, int32_t count,
                                        int32_t kind, float opacity) {
    int32_t stock_font;
    draw_stock_panel(label, characters, count, -1, 0, 0, 0, 0, 0.0f, kind == 2 ? 10.0f : 0.0f,
        &stock_font, false, true, 300.0f, 0.0f, kind, opacity);
    return stock_font;
}

float m3ds_terrain_draw_objective(const char *label, const int32_t *characters, int32_t count,
                                 int32_t page, int32_t left, int32_t top,
                                 int32_t width, int32_t height, float y, int32_t *stock_font) {
    return draw_stock_panel(label, characters, count, page, left, top, width, height,
        screen_left + 4.0f, y, stock_font, false, true, 0.0f, 0.0f, 0, 1.0f);
}

float m3ds_terrain_draw_objective_at(const char *label, const int32_t *characters, int32_t count,
                                    int32_t page, int32_t left, int32_t top,
                                    int32_t width, int32_t height, float x, float y,
                                    int32_t *stock_font) {
    return draw_stock_panel(label, characters, count, page, left, top, width, height,
        x, y, stock_font, false, true, 0.0f, 0.0f, 0, 1.0f);
}

float m3ds_terrain_draw_objective_plain(const char *label, const int32_t *characters, int32_t count,
                                        int32_t page, int32_t left, int32_t top,
                                        int32_t width, int32_t height, float y,
                                        int32_t *stock_font) {
    return draw_stock_panel(label, characters, count, page, left, top, width, height,
        screen_left + 4.0f, y, stock_font, false, false, 0.0f, 0.0f, 0, 1.0f);
}

void m3ds_terrain_draw_hud_label(const char *label, const int32_t *characters, int32_t count,
    float x, float y, float width, float height) {
    int32_t stock_font;
    draw_stock_panel(label, characters, count, -1, 0, 0, 0, 0, screen_left + x, y,
        &stock_font, false, false, width, height, 0, 1.0f);
}

int32_t m3ds_terrain_draw_hud_sprite(int32_t page, int32_t left, int32_t top,
        int32_t width, int32_t height, float x, float y, float draw_width, float draw_height, int32_t color) {
    if (!frame_open || draw_width <= 0.0f || draw_height <= 0.0f) return 0;
    return m3ds_terrain_draw(page, left, top, width, height,
        world_left + x / scale, world_bottom + (screen_bottom - y - draw_height) / scale,
        0.0f, 0.0f, draw_width / scale, draw_height / scale, 0.0f, color, 0, 0);
}

int32_t m3ds_terrain_draw_hud_panel(float x, float y, float width, float height, int32_t color) {
    if (!frame_open) return 0;
    set_world_blend(0);
    set_world_mix(0, 0);
    return C2D_DrawRectSolid(x, y, 0.5f, width, height, (u32)color) ? 1 : 0;
}

void m3ds_terrain_draw_hud_line(float x1, float y1, float x2, float y2, float thickness, int32_t color) {
    if (!frame_open || (x1 == x2 && y1 == y2)) return;
    set_world_blend(0);
    set_world_mix(0, 0);
    C2D_DrawLine(x1, y1, (u32)color, x2, y2, (u32)color, thickness, 0.5f);
}

float m3ds_terrain_draw_chat_line(const char *label, const int32_t *characters, int32_t count, float bottom) {
    int32_t stock_font;
    return draw_stock_panel(label, characters, count, -1, 0, 0, 0, 0,
        screen_left + 4.0f, bottom, &stock_font, true, true, 0.0f, 0.0f, 0, 1.0f);
}

#ifdef M3DS_STOCK_FONT
static void draw_label_art(const int32_t *glyph, float x, float y, float width, float height) {
    int drawn = m3ds_terrain_draw(glyph[2], glyph[3], glyph[4], glyph[5], glyph[6],
        world_left + (x - screen_left) / scale, world_bottom + (screen_bottom - y - height) / scale,
        0.0f, 0.0f, width / scale, height / scale, 0.0f, glyph[1], 0, 0);
    static uint32_t reported[2048];
    uint32_t code = glyph[0];
    if (drawn && code < 65536 && !(reported[code / 32] & (1u << (code % 32)))) {
        reported[code / 32] |= 1u << (code % 32);
        char message[64];
        int length = snprintf(message, sizeof(message), "UPSTREAM_WORLD_INLINE_GLYPH code=%lu\n", (unsigned long)code);
        if (length > 0 && length < (int)sizeof(message)) svcOutputDebugString(message, length);
    }
}
#endif

int32_t m3ds_terrain_draw_world_label(const char *label, const int32_t *characters, int32_t count,
                                     float x, float y, int32_t flags, float size,
                                     int32_t horizontal, int32_t vertical, int32_t lines) {
    if (!frame_open || !catalog_buffer || !(size > 0.0f) || !isfinite(size)) return 0;
    const float screen_right = 400.0f - screen_left;
    const float screen_top = 240.0f - screen_bottom;
    float width, height, scale_x, scale_y;
    bool outline = (flags & 2) != 0;
    bool using_stock = false;
#ifdef M3DS_STOCK_FONT
    using_stock = m3ds_stock_text_layout(&stock_text, characters, count, outline);
    if (using_stock) {
        scale_y = 0.25f * size * scale;
        scale_x = fminf(scale_y, (screen_right - screen_left - 8.0f) / fmaxf(1.0f, stock_text.width));
        width = stock_text.width * scale_x;
        height = stock_text.height * scale_y;
    }
#else
    (void)characters;
    (void)count;
#endif
    C2D_Text text;
    if (!using_stock) {
        C2D_TextBufClear(catalog_buffer);
        const char *end = C2D_TextParse(&text, catalog_buffer, label);
        if (!end || *end != '\0') return 0;
        // The fallback system font is 30 px, while the stock UI font is 18 px.
        scale_y = 0.25f * (18.0f / 30.0f) * size * scale;
        scale_x = fminf(scale_y, (screen_right - screen_left - 8.0f) / fmaxf(1.0f, text.width));
        C2D_TextGetDimensions(&text, scale_x, scale_y, &width, &height);
        C2D_TextOptimize(&text);
    }
    float sx = screen_left + (x - world_left) * scale;
    float sy = screen_bottom - (y - world_bottom) * scale;
    bool anchor_visible = sx >= screen_left && sx <= screen_right;
    bool background = (flags & 1) != 0;
    float border = background ? scale : 0.0f;
    sx -= width * 0.5f * (1 + horizontal) + border * horizontal;
    sy -= height * 0.5f * (1 + vertical) + border * 1.5f * vertical;
    if (anchor_visible) {
        // A world marker near an edge can still show its whole prompt while the anchor is in view.
        sx = fmaxf(screen_left + 4.0f, fminf(sx, screen_right - 4.0f - width));
    }
    if (sx + width < screen_left || sx > screen_right || sy + height < screen_top || sy > screen_bottom) return 0;

    set_world_blend(0);
    set_world_mix(0, 0);
    if (background) {
        C2D_DrawRectSolid(sx - border, sy - 1.5f * border, 0.5f, width + 2.0f * border,
            height + 3.0f * border, C2D_Color32(0, 0, 0, 77));
    }
#ifdef M3DS_STOCK_FONT
    if (using_stock) {
        m3ds_stock_text_draw(&stock_text, sx, sy, scale_x, scale_y, lines, draw_label_art);
        return 2;
    }
#endif
    u32 align = lines < 0 ? C2D_AlignLeft : lines > 0 ? C2D_AlignRight : C2D_AlignCenter;
    sx += width * 0.5f * (1 + lines);
    if (outline) {
        C2D_DrawText(&text, C2D_WithColor | align, sx + 0.75f, sy + 1.0f, 0.5f, scale_x, scale_y,
            C2D_Color32(45, 45, 45, 255));
    }
    C2D_DrawText(&text, C2D_WithColor | align, sx, sy, 0.5f, scale_x, scale_y, C2D_Color32(255, 255, 255, 255));
    return 1;
}

static bool catalog_label(const char *text, float x, float y, float scale, float max_width, u32 color) {
#ifdef M3DS_STOCK_FONT
    if (draw_stock_menu_label(text, x, y, scale, max_width, color)) return true;
#else
    (void)max_width;
#endif
    C2D_Text label;
    C2D_TextParse(&label, catalog_buffer, text);
    C2D_TextOptimize(&label);
    C2D_DrawText(&label, C2D_WithColor | C2D_AlignCenter, x, y, 0.5f, scale, scale, color);
    return false;
}

void m3ds_terrain_linked_world_controls(float zoom, int32_t follow, float cursor_x, float cursor_y, int32_t tile_size, int32_t show_camera) {
    if (!linked_bottom || !frame_open || !catalog_buffer) return;
    set_world_blend(0);
    set_world_mix(0, 0);
    C2D_TextBufClear(catalog_buffer);
    const u32 edge = C2D_Color32(71, 81, 90, 255);
    const u32 control = C2D_Color32(38, 45, 52, 255);
    const u32 text = C2D_Color32(233, 236, 238, 255);
    const u32 accent = C2D_Color32(208, 170, 101, 255);
    const float cursor_span = fmaxf(tile_size * scale, 5.0f);
    const float cursor_left = screen_left + (cursor_x - world_left) * scale - cursor_span / 2;
    const float cursor_top = screen_bottom - (cursor_y - world_bottom) * scale - cursor_span / 2;
    C2D_DrawRectSolid(cursor_left, cursor_top, 0.5f, cursor_span, 1, accent);
    C2D_DrawRectSolid(cursor_left, cursor_top + cursor_span - 1, 0.5f, cursor_span, 1, accent);
    C2D_DrawRectSolid(cursor_left, cursor_top, 0.5f, 1, cursor_span, accent);
    C2D_DrawRectSolid(cursor_left + cursor_span - 1, cursor_top, 0.5f, 1, cursor_span, accent);
    if (!show_camera) return;
    C2D_DrawRectSolid(0, 192, 0.5f, 80, 24, edge);
    C2D_DrawRectSolid(1, 193, 0.5f, 78, 22, follow ? accent : control);
    catalog_label("Follow", 40, 198, 0.43f, 75, follow ? C2D_Color32(22, 26, 30, 255) : text);
    C2D_DrawRectSolid(232, 192, 0.5f, 88, 24, edge);
    C2D_DrawRectSolid(233, 193, 0.5f, 22, 22, control);
    C2D_DrawRectSolid(256, 193, 0.5f, 40, 22, control);
    C2D_DrawRectSolid(297, 193, 0.5f, 22, 22, control);
    char factor[12];
    snprintf(factor, sizeof(factor), "%gx", (double)zoom);
    catalog_label("-", 244, 198, 0.43f, 20, text);
    catalog_label(factor, 276, 198, 0.43f, 38, text);
    catalog_label("+", 308, 198, 0.43f, 20, text);
}

void m3ds_terrain_linked_map_controls(float map_x, float map_y, const float *pings, int32_t count, int32_t can_ping, int32_t editor_overview) {
    if (!linked_bottom || !frame_open || !catalog_buffer) return;
    set_world_blend(0);
    set_world_mix(0, 0);
    const u32 accent = C2D_Color32(208, 170, 101, 255);
    const float x = map_x * 0.8f, y = 24 + map_y * 0.8f;
    C2D_DrawLine(x - 4, y, accent, x + 4, y, accent, 1, 0.5f);
    C2D_DrawLine(x, y - 4, accent, x, y + 4, accent, 1, 0.5f);
    const u32 marker = C2D_Color32(146, 210, 180, 255);
    for (int32_t i = 0; i < count; i++) {
        const float px = pings[i * 2] * 0.8f, py = 24 + pings[i * 2 + 1] * 0.8f;
        if (px < 0 || px >= 320 || py < 24 || py >= 216) continue;
        C2D_DrawTriangle(px - 4, py - 5, marker, px + 4, py - 5, marker, px, py + 2, marker, 0.5f);
    }
    C2D_Flush();
    C3D_SetScissor(GPU_SCISSOR_DISABLE, 0, 0, 0, 0);
    C2D_TextBufClear(catalog_buffer);
    const u32 control = C2D_Color32(38, 45, 52, 255);
    const u32 text = C2D_Color32(233, 236, 238, 255);
    C2D_DrawRectSolid(0, 216, 0.5f, 79, 24, control);
    C2D_DrawRectSolid(240, 216, 0.5f, 79, 24, control);
    catalog_label("View", 40, 222, 0.43f, 75, text);
    catalog_label("Back", 280, 222, 0.43f, 75, text);
    if (editor_overview) {
        catalog_label("Editor overview", 160, 6, 0.43f, 190, text);
    } else {
        C2D_DrawRectSolid(80, 216, 0.5f, 79, 24, control);
        C2D_DrawRectSolid(160, 216, 0.5f, 79, 24, control);
        catalog_label("Ping", 120, 222, 0.43f, 75, can_ping ? text : C2D_Color32(170, 180, 188, 255));
        catalog_label("Options", 200, 222, 0.43f, 75, text);
        catalog_label("Map", 160, 6, 0.43f, 100, text);
    }
}

static bool draw_catalog_icon(C2D_SpriteSheet sheet, float x, float y, float size) {
    if (!sheet) return false;
    C2D_Image image = C2D_SpriteSheetGetImage(sheet, 0);
    C3D_TexSetFilter(image.tex, GPU_NEAREST, GPU_NEAREST);
    float icon_scale = fminf(size / image.subtex->width, size / image.subtex->height);
    return C2D_DrawImageAt(image, x - image.subtex->width * icon_scale / 2,
        y - image.subtex->height * icon_scale / 2, 0.5f, NULL, icon_scale, icon_scale);
}

static bool draw_menu_icon_at(int row, int32_t id, int32_t catalog, float x, float y, float size) {
    if (id < 0) return false;
    if (!menu_icons[row].requested || menu_icons[row].id != id || menu_icons[row].catalog != catalog) {
        // FrameBegin completed the previous frame before any row texture can be replaced.
        if (menu_icons[row].sheet) C2D_SpriteSheetFree(menu_icons[row].sheet);
        menu_icons[row].id = id;
        menu_icons[row].catalog = catalog;
        menu_icons[row].requested = true;
        char path[48];
        snprintf(path, sizeof(path), "romfs:/catalog/%s-%ld.t3x", catalog_names[catalog], (long)id);
        menu_icons[row].sheet = C2D_SpriteSheetLoad(path);
    }
    return draw_catalog_icon(menu_icons[row].sheet, x, y, size);
}

static void draw_resource_icon(int32_t id, float x, float y, float size) {
    if (id < 0 || id >= resource_icon_slots) return;
    if (!resource_icon_requested[id]) {
        char path[48];
        snprintf(path, sizeof(path), "romfs:/catalog/item-%ld.t3x", (long)id);
        resource_icons[id] = C2D_SpriteSheetLoad(path);
        resource_icon_requested[id] = true;
    }
    draw_catalog_icon(resource_icons[id], x, y, size);
}

static bool draw_menu_icon(int row, int32_t id, int32_t catalog, float y) {
    return draw_menu_icon_at(row, id, catalog, 27, y + 11.5f, 20);
}

static bool linked_pane(void) {
    if (!linked_bottom || !frame_open || !catalog_buffer) return false;
    C2D_Flush();
    C3D_SetScissor(GPU_SCISSOR_DISABLE, 0, 0, 0, 0);
    set_world_blend(0);
    set_world_mix(0, 0);
    C2D_TextBufClear(catalog_buffer);
    return true;
}

static void linked_cell(float x, float y, float w, float h, const char *label, bool selected, bool enabled) {
    const u32 edge = C2D_Color32(71, 81, 90, 255);
    const u32 fill = selected ? C2D_Color32(208, 170, 101, 255) : C2D_Color32(38, 45, 52, 255);
    const u32 text = selected ? C2D_Color32(22, 26, 30, 255)
        : enabled ? C2D_Color32(233, 236, 238, 255) : C2D_Color32(170, 180, 188, 255);
    // Bottom-only menus can finish a frame with no terrain submissions.
    if (!C2D_DrawRectSolid(x, y, 0.5f, w, h, edge)) return;
    draws++;
    if (!C2D_DrawRectSolid(x + 1, y + 1, 0.5f, w - 2, h - 2, fill)) return;
    draws++;
    if (label) catalog_label(label, x + w / 2, y + (h - 13) / 2, 0.43f, w - 6, text);
}

static u32 canvas_color(uint32_t rgba) {
    return C2D_Color32((rgba >> 24) & 255, (rgba >> 16) & 255, (rgba >> 8) & 255, rgba & 255);
}

void m3ds_terrain_linked_canvas_editor(const uint32_t *pixels, int32_t size, const uint32_t *palette,
    int32_t color_count, int32_t x, int32_t y, int32_t color, int32_t tool, int32_t grid, int32_t dirty, const char *title) {
    if (!linked_pane() || size <= 0 || size > 24 || color_count > 16) return;
    const float cell = 144.0f / size;
    const u32 accent = C2D_Color32(208, 170, 101, 255);
    const u32 outline = C2D_Color32(22, 26, 30, 255);
    linked_cell(8, 27, 304, 24, title, false, true);
    for (int row = 0; row < size; row++) {
        for (int col = 0; col < size; col++) {
            C2D_DrawRectSolid(8 + col * cell, 54 + row * cell, 0.5f, cell, cell,
                canvas_color(pixels[row * size + col]));
        }
    }
    if (grid) {
        const u32 line = C2D_Color32(20, 22, 27, 120);
        for (int i = 0; i <= size; i++) {
            C2D_DrawRectSolid(8 + i * cell, 54, 0.5f, 1, 145, line);
            C2D_DrawRectSolid(8, 54 + i * cell, 0.5f, 145, 1, line);
        }
    }
    float cx = 8 + x * cell, cy = 54 + y * cell;
    C2D_DrawRectSolid(cx, cy, 0.5f, cell, 1, accent);
    C2D_DrawRectSolid(cx, cy + cell - 1, 0.5f, cell, 1, accent);
    C2D_DrawRectSolid(cx, cy, 0.5f, 1, cell, accent);
    C2D_DrawRectSolid(cx + cell - 1, cy, 0.5f, 1, cell, accent);

    for (int i = 0; i < color_count; i++) {
        float px = 168 + (i % 4) * 36, py = 54 + (i / 4) * 18;
        C2D_DrawRectSolid(px, py, 0.5f, 36, 18, i == color ? accent : outline);
        C2D_DrawRectSolid(px + 2, py + 2, 0.5f, 32, 14, canvas_color(palette[i]));
    }
    linked_cell(168, 134, 144, 24, grid ? "Grid On (X)" : "Grid Off (X)", false, true);
    const char *tool_labels[] = {"Pencil", "Fill", "Pick"};
    for (int i = 0; i < 3; i++) linked_cell(168 + 48 * i, 164, 48, 24, tool_labels[i], tool == i, true);
    linked_cell(168, 189, 144, 21, "L/R Color    Y Tool", false, true);
    linked_cell(0, 216, 80, 24, "Import (ZL)", false, true);
    linked_cell(80, 216, 80, 24, "Export (ZR)", false, true);
    linked_cell(160, 216, 80, 24, "Back (B)", false, true);
    linked_cell(240, 216, 80, 24, "Apply (START)", dirty != 0, true);
    draws++;
}

void m3ds_terrain_linked_editor_footer(const char *caption) {
    if (!linked_pane()) return;
    linked_cell(0, 0, 248, 24, caption, false, true);
    linked_cell(248, 0, 72, 24, "Reset 1x", false, true);
    linked_cell(0, 216, 108, 24, "Apply tool", false, true);
    linked_cell(108, 216, 108, 24, "Tools (ZL)", false, true);
    linked_cell(216, 216, 104, 24, "Editor menu", false, true);
}

void m3ds_terrain_linked_keyboard(const char *labels, int32_t selected, int32_t fits) {
    if (linked_bottom) {
        if (!linked_pane()) return;
    } else {
        if (!frame_open || !palette || !catalog_buffer) return;
        C2D_Flush();
        C2D_SceneBegin(palette);
        C3D_DepthTest(false, GPU_ALWAYS, GPU_WRITE_COLOR);
        C3D_SetScissor(GPU_SCISSOR_DISABLE, 0, 0, 0, 0);
        set_world_blend(0);
        set_world_mix(0, 0);
        C2D_TextBufClear(catalog_buffer);
    }
    C2D_DrawRectSolid(0, 0, 0.5f, 320, 240, C2D_Color32(24, 27, 32, 255));
    linked_cell(8, 5, 304, 22, labels, false, true);
    labels += strlen(labels) + 1;
    linked_cell(8, 30, 304, 29, labels, false, fits != 0);
    labels += strlen(labels) + 1;
    for (int i = 0; i < 48; i++) {
        bool footer = i >= 40;
        int x = footer ? (i - 40) * 40 : (i % 10) * 32;
        int y = footer ? 208 : 64 + (i / 10) * 36;
        bool enabled = *labels && (i != 46 || fits);
        linked_cell(x, y, footer ? 40 : 32, footer ? 32 : 36, labels, enabled && i == selected, enabled);
        labels += strlen(labels) + 1;
    }
}

void m3ds_terrain_linked_tabs(int32_t selected) {
    if (!linked_pane()) return;
    static const char *const labels[] = {"STATUS", "WORLD", "BUILD"};
    for (int i = 0; i < 3; i++) {
        linked_cell(i * 107, 0, i == 2 ? 106 : 107, 24, labels[i], i == selected, selected >= 0);
    }
}

void m3ds_terrain_linked_binding_hint(const char *hint, int32_t top) {
    if (!linked_pane()) return;
    float width = top == 201 ? 244.0f : 304.0f;
    C2D_DrawRectSolid(8, top, 0.5f, width, 13, C2D_Color32(21, 25, 29, 230));
    catalog_label(hint, 8 + width / 2, top + 1, 0.39f, width - 6, C2D_Color32(233, 236, 238, 255));
}

void m3ds_terrain_linked_draft(const int32_t *quads, int32_t count) {
    if (!linked_bottom || !frame_open) return;
    set_world_blend(0);
    set_world_mix(0, 0);
    const u32 invalid = C2D_Color32(243, 171, 155, 115);
    const u32 valid = C2D_Color32(146, 210, 180, 110);
    const u32 remove = C2D_Color32(243, 171, 155, 230);
    for (int32_t i = 0; i < count; i++, quads += 4) {
        const float size = quads[2] * scale;
        const float x = screen_left + (quads[0] - world_left) * scale;
        const float y = screen_bottom - (quads[1] - world_bottom) * scale;
        if (quads[3] == 2) {
            C2D_DrawRectSolid(x - size / 3, y - 1, 0.5f, size * 2 / 3, 2, remove);
        } else {
            C2D_DrawRectSolid(x - size / 2, y - size / 2, 0.5f, size, size, quads[3] == 1 ? valid : invalid);
        }
    }
}

void m3ds_terrain_linked_target_footer(const char *notice, const char *action, int32_t available,
                                        int32_t command_menu) {
    if (!linked_pane()) return;
    linked_cell(0, 192, 320, 24, notice, false, true);
    if (command_menu) {
        linked_cell(0, 216, 128, 24, action, false, available);
        linked_cell(128, 216, 112, 24, "Command menu", false, true);
        linked_cell(240, 216, 80, 24, "Back", false, true);
    } else {
        linked_cell(0, 216, 160, 24, action, false, available);
        linked_cell(160, 216, 160, 24, "Cancel", false, true);
    }
}

void m3ds_terrain_linked_schematic_footer(const char *title, int32_t count) {
    if (!linked_pane()) return;
    linked_cell(0, 192, 320, 24, title, false, true);
    linked_cell(0, 216, 64, 24, "Rotate left", false, true);
    linked_cell(64, 216, 64, 24, "Rotate right", false, true);
    linked_cell(128, 216, 64, 24, "Tools", false, true);
    char place[24];
    snprintf(place, sizeof(place), "Place %ld", (long)count);
    linked_cell(192, 216, 64, 24, count > 0 ? place : "Blocked", false, count > 0);
    linked_cell(256, 216, 64, 24, "Back", false, true);
}

void m3ds_terrain_linked_world_footer(int32_t tool, int32_t staged, int32_t count, int32_t tools,
                                      int32_t has_recipe, int32_t focus, int32_t zoom_hint, int32_t second_page, int32_t copy_allowed) {
    if (!linked_pane()) return;
    static const char *const tool_labels[] = {"Inspect", "Place last", "Remove", "Copy area",
        "Command", "Pilot", "Camera", "Plan queue"};
    static const char *const extra_labels[] = {"Place line", "Diagonal route", "Place area", "Schematics",
        "Rebuild area", "Inspect here"};
    if (tools) {
        const char *heading = "World Tools";
        if (!has_recipe && (second_page ? focus < 3 : focus == 1)) heading = "Choose a recipe in Build";
        if (!second_page && focus == 3 && !copy_allowed) heading = "Copy disabled by game rules";
        catalog_label(heading, 160, 32, 0.45f, 294, C2D_Color32(233, 236, 238, 255));
        const char *const *labels = second_page ? extra_labels : tool_labels;
        for (int i = 0; i < (second_page ? 6 : 8); i++) {
            bool available = (has_recipe || !(second_page ? i < 3 : i == 1))
                && (copy_allowed || second_page || i != 3);
            linked_cell(i % 2 * 160, 52 + i / 2 * 40, 160, 40, labels[i], i == focus, available);
        }
        linked_cell(0, 216, 320, 24, second_page ? "Previous tools" : "More tools", false, true);
        return;
    }
    if (tool == 7) {
        if (zoom_hint) linked_cell(80, 168, 160, 24, "Lift stylus to zoom", false, true);
        linked_cell(0, 216, 128, 24, "Pilot  L Boost  R Fire", false, true);
        linked_cell(128, 216, 64, 24, "Tools", false, true);
        linked_cell(256, 216, 64, 24, "Inspect", false, true);
        return;
    }
    if (tool == 0) {
        linked_cell(0, 216, 128, 24, "Inspect", false, true);
        linked_cell(128, 216, 64, 24, "Tools", false, true);
        return;
    }
    if (zoom_hint) linked_cell(80, 168, 160, 24, "Lift stylus to zoom", false, true);
    bool removing = tool == 5;
    bool rebuilding = tool == 6;
    if (removing || rebuilding) linked_cell(0, 216, 128, 24, removing ? "Remove area" : "Rebuild area", false, true);
    else {
        linked_cell(0, 216, 64, 24, "Rotate left", false, true);
        linked_cell(64, 216, 64, 24, "Rotate right", false, true);
    }
    linked_cell(128, 216, 64, 24, "Tools", false, true);
    char action[26];
    if (!staged) snprintf(action, sizeof(action), "%s", tool == 1 ? "Stage" : "Set start");
    else if (count == 0) snprintf(action, sizeof(action), "Blocked");
    else snprintf(action, sizeof(action), "%s %ld", removing ? "Remove" : rebuilding ? "Rebuild" : "Place", (long)count);
    linked_cell(192, 216, 64, 24, action, staged && count > 0, !staged || count > 0);
    linked_cell(256, 216, 64, 24, "Back", false, true);
}

static void linked_page_footer(int32_t page, int32_t pages, const char *mode, float zoom) {
    linked_cell(0, 216, 80, 24, "Previous", false, page > 1);
    linked_cell(80, 216, 108, 24, mode, false, mode != NULL);
    char factor[32];
    snprintf(factor, sizeof(factor), "%gx", (double)zoom);
    linked_cell(188, 216, 52, 24, factor, false, true);
    linked_cell(240, 216, 80, 24, "Next", false, page < pages);
}

static void resource_count_label(char *buffer, size_t capacity, int32_t count) {
    if (count == -2) snprintf(buffer, capacity, "Free");
    else if (count < 0) snprintf(buffer, capacity, "-");
    else snprintf(buffer, capacity, "%ld", (long)count);
}

void m3ds_terrain_linked_resource_grid(const int32_t *values, int32_t count, const char *heading, float zoom,
                                      const char *action) {
    if (!linked_pane()) return;
    linked_cell(8, 26, 304, 24, heading, false, true);
    if (count > 0) {
        const int columns = count <= 24 ? 6 : (count + 3) / 4;
        const float width = 304.0f / columns, height = 40.0f;
        const u32 text = C2D_Color32(233, 236, 238, 255);
        for (int i = 0; i < count; i++) {
            float x = 8 + (i % columns) * width, y = 53 + (i / columns) * height;
            linked_cell(x, y, width - 2, height - 2, NULL, false, true);
            draw_resource_icon(values[i * 2], x + width / 2 - 1, y + height * 0.32f,
                fminf(22.0f, height * 0.55f));
            char amount[16];
            resource_count_label(amount, sizeof(amount), values[i * 2 + 1]);
            catalog_label(amount, x + width / 2 - 1, y + height * 0.60f, 0.42f, width - 6, text);
        }
    }
    linked_cell(80, 216, 108, 24, action, false, true);
    char factor[24];
    snprintf(factor, sizeof(factor), "%gx", (double)zoom);
    linked_cell(188, 216, 52, 24, factor, false, true);
}

void m3ds_terrain_linked_construction_resources(const int32_t *values, int32_t count) {
    if (!linked_world || linked_bottom || !frame_open || !catalog_buffer || count <= 0) return;
    C2D_Flush();
    C3D_SetScissor(GPU_SCISSOR_DISABLE, 0, 0, 0, 0);
    set_world_blend(0);
    set_world_mix(0, 0);
    C2D_TextBufClear(catalog_buffer);
    const int columns = count < 5 ? count : 5;
    const int rows = (count + columns - 1) / columns;
    const float top = 235.0f - rows * 25.0f;
    for (int i = 0; i < count; i++) {
        float x = 4 + (i % columns) * 72, y = top + (i / columns) * 25;
        linked_cell(x, y, 70, 23, NULL, false, true);
        draw_resource_icon(values[i * 2], x + 11, y + 11.5f, 17);
        char amount[16];
        resource_count_label(amount, sizeof(amount), values[i * 2 + 1]);
        catalog_label(amount, x + 44, y + 6, 0.42f, 47, C2D_Color32(233, 236, 238, 255));
    }
}

void m3ds_terrain_linked_status_tab(const char *rows, int32_t count, int32_t page,
                                    int32_t pages, int32_t selected, float zoom,
                                    const char *details, const char *more) {
    if (!linked_pane()) return;
    char heading[36];
    snprintf(heading, sizeof(heading), "Overview  %ld/%ld", (long)page, (long)pages);
    linked_cell(8, 28, 104, 24, heading, false, true);
    linked_cell(112, 28, 100, 24, details, false, true);
    linked_cell(212, 28, 100, 24, more, false, true);
    for (int32_t i = 0; i < count; i++) {
        linked_cell(8, 54 + i * 26, 304, 24, rows, i == selected, true);
        rows += strlen(rows) + 1;
    }
    linked_page_footer(page, pages, "Resources", zoom);
}

void m3ds_terrain_linked_alert(const char *message, int32_t show_text) {
    if (!linked_pane()) return;
    const u32 gold = C2D_Color32(243, 174, 87, 255);
    if (show_text) {
        C2D_DrawRectSolid(8, 26, 0.5f, 304, 20, C2D_Color32(27, 26, 32, 226));
        catalog_label(message, 160, 29, 0.43f, 292, gold);
    }
    C2D_DrawRectSolid(0, 24, 0.5f, 320, 2, gold);
}

void m3ds_terrain_linked_plan_queue(const char *rows, int32_t count, const char *title, const char *notice,
                                   int32_t row_focus, int32_t action_focus, int32_t paused, int32_t builder,
                                   int32_t confirming, int32_t confirm_focused) {
    if (!linked_pane()) return;
    if (confirming) {
        linked_cell(8, 62, 304, 30, "Cancel all pending plans?", false, true);
        linked_cell(0, 110, 160, 40, "Keep plans", !confirm_focused, true);
        linked_cell(160, 110, 160, 40, "Cancel all", confirm_focused, true);
        return;
    }
    linked_cell(8, 27, 304, 24, title, false, true);
    for (int32_t i = 0; i < count; i++) {
        linked_cell(8, 54 + 24 * i, 304, 24, rows, i == row_focus, true);
        rows += strlen(rows) + 1;
    }
    catalog_label(notice[0] ? notice : "L/R  Page    Up/Down  Plans    Left/Right  Actions",
        160, 200, 0.43f, 306, C2D_Color32(170, 180, 188, 255));
    const char *actions[] = {paused ? "Resume" : "Pause", "Cancel plan", "Cancel last", "Cancel all", "Back"};
    for (int32_t i = 0; i < 5; i++) {
        bool available = i == 4 || (builder && (i == 0 || count > 0));
        linked_cell(i * 64, 216, 64, 24, actions[i], i == action_focus, available);
    }
}

static void linked_session_rows(const char *rows, int32_t count, int32_t selected, int32_t previous,
                                int32_t next, uint32_t enabled_rows, const int32_t *icons) {
    // Negative kinds are reserved for special sources. -3 selects the stock block catalog.
    enum { editor_catalog_icon = -3 };
    for (int32_t i = 0; i < count; i++) {
        const float y = 54 + 26 * i;
        const bool active = i == selected, enabled = ((enabled_rows >> i) & 1u) != 0;
        const int32_t kind = icons ? icons[i * 2] : 0, id = icons ? icons[i * 2 + 1] : -1;
        bool has_icon = id >= 0 && kind == editor_catalog_icon;
#ifdef M3DS_CAMPAIGN_PLANET_MARKERS
        has_icon = id >= 0;
#endif
        if (has_icon) {
            linked_cell(8, y, 304, 24, NULL, active, enabled);
            if (kind == editor_catalog_icon) {
                if (draw_menu_icon_at(i, id, block_catalog, 24, y + 12, 18)) draws++;
            }
#ifdef M3DS_CAMPAIGN_PLANET_MARKERS
            else if (m3ds_planet_draw_icon_2d(kind, id, 24, y + 12, 18)) draws++;
#endif
            catalog_label(rows, 175, y + 5.5f, 0.43f, 268,
                          active ? C2D_Color32(22, 26, 30, 255) : C2D_Color32(233, 236, 238, 255));
        } else {
            linked_cell(8, y, 304, 24, rows, active, enabled);
        }
        rows += strlen(rows) + 1;
    }
    linked_cell(0, 216, 80, 24, "Previous", false, previous);
    linked_cell(80, 216, 160, 24, "Back", false, true);
    linked_cell(240, 216, 80, 24, "Next", false, next);
}

static void linked_session(const char *rows, int32_t count, const char *title, const char *notice,
                           int32_t selected, int32_t previous, int32_t next,
                           const char *confirmation, int32_t confirm_focused, uint32_t enabled_rows,
                           const int32_t *icons) {
    if (!linked_pane()) return;
    linked_cell(8, 27, 304, 24, notice[0] ? notice : title, false, true);
    if (confirmation[0]) {
        linked_cell(8, 62, 304, 30, confirmation, false, true);
        linked_cell(0, 110, 160, 40, "Back", !confirm_focused, true);
        linked_cell(160, 110, 160, 40, "Confirm", confirm_focused, true);
        return;
    }
    linked_session_rows(rows, count, selected, previous, next, enabled_rows, icons);
}

void m3ds_terrain_linked_asset_preview(int32_t id, int32_t width, int32_t height, const uint32_t *pixels) {
#ifdef M3DS_WORLD_ATLAS
    if (!frame_open || !linked_bottom || id <= 0 || width < 1 || width > 128 || height < 1 || height > 128) return;
    if (!reserve_geometry(1)) return;
    // Reserve a cache key range outside the Canvas and Logic Display ID ranges.
    C3D_Tex *texture = upload_raster(-0x40000000 - id, 1, width, height, pixels);
    if (!texture) return;
    Tex3DS_SubTexture region = {
        .width = width, .height = height, .left = 0, .top = 1,
        .right = (float)width / texture_dimension(width), .bottom = 1 - (float)height / texture_dimension(height),
    };
    float fit = fminf(208.0f / width, 100.0f / height);
    C2D_DrawImageAt((C2D_Image){texture, &region}, 160.0f - width * fit / 2, 161.0f - height * fit / 2,
        0.4f, NULL, fit, fit);
#else
    (void)id; (void)width; (void)height; (void)pixels;
#endif
}

void m3ds_terrain_linked_database(const char *rows, int32_t count, const char *heading, int32_t selected,
                                  int32_t previous, int32_t next, uint32_t enabled_rows, int32_t browser) {
    if (!linked_pane()) return;
    if (browser) {
        linked_cell(8, 27, 40, 24, "L <", false, true);
        linked_cell(48, 27, 152, 24, heading, false, true);
        linked_cell(200, 27, 40, 24, "> R", false, true);
        linked_cell(240, 27, 72, 24, "X Search", false, true);
    } else {
        linked_cell(8, 27, 304, 24, heading, false, true);
    }
    linked_session_rows(rows, count, selected, previous, next, enabled_rows, NULL);
}

void m3ds_terrain_linked_session(const char *rows, int32_t count, const char *title, const char *notice,
                                 int32_t selected, int32_t previous, int32_t next,
                                 const char *confirmation, int32_t confirm_focused, uint32_t enabled_rows) {
    linked_session(rows, count, title, notice, selected, previous, next, confirmation, confirm_focused,
                   enabled_rows, NULL);
}

void m3ds_terrain_linked_session_icons(const char *rows, int32_t count, const char *title, const char *notice,
                                       int32_t selected, int32_t previous, int32_t next, const int32_t *icons) {
#ifdef M3DS_CAMPAIGN_PLANET_MARKERS
    // Only the current page stays resident. FrameBegin has completed the previous draw.
    if (frame_open && linked_bottom) m3ds_planet_retain_icons(icons, count);
#endif
    linked_session(rows, count, title, notice, selected, previous, next, "", 0, UINT32_MAX, icons);
}

void m3ds_terrain_linked_settings_slider(const char *label, const char *display, int32_t amount, int32_t range) {
    if (!linked_pane()) return;
    linked_cell(8, 27, 304, 24, label, false, true);
    catalog_label(display, 160, 61, 0.56f, 296, C2D_Color32(233, 236, 238, 255));
    linked_cell(16, 84, 288, 28, NULL, false, true);
    C2D_DrawRectSolid(17, 97, 0.5f, 286, 3, C2D_Color32(71, 81, 90, 255));
    float marker = 17 + 286.0f * amount / range;
    C2D_DrawRectSolid(marker - 3, 90, 0.5f, 6, 16, C2D_Color32(208, 170, 101, 255));
    linked_cell(8, 128, 152, 30, "<  Decrease", false, amount > 0);
    linked_cell(160, 128, 152, 30, "Increase  >", false, amount < range);
    linked_cell(80, 216, 160, 24, "Back", false, true);
}

void m3ds_terrain_linked_campaign_defeat(const char *title, const char *loss, const char *proceed) {
    if (!linked_pane()) return;
    linked_cell(8, 27, 304, 24, title, false, true);
    linked_cell(8, 62, 304, 30, loss, false, true);
    linked_cell(0, 216, 320, 24, proceed, true, true);
}

void m3ds_terrain_linked_research(const char *rows, int32_t count, const char *title, int32_t selected,
                                  int32_t previous, int32_t next, int32_t tree, int32_t switchable,
                                  int32_t research) {
    if (!linked_pane()) return;
    linked_cell(8, 27, tree && switchable ? 208 : 304, 24, title, false, true);
    if (tree && switchable) linked_cell(216, 27, 96, 24, "X Tree", false, true);
    for (int32_t i = 0; i < count; i++) {
        linked_cell(8, 54 + i * 26, 304, 24, rows, i == selected, true);
        rows += strlen(rows) + 1;
    }
    linked_cell(0, 216, 56, 24, "Previous", false, previous);
    linked_cell(56, 216, 96, 24, "Back", false, true);
    linked_cell(152, 216, 112, 24, tree ? "Y Database" : "A Research", false, tree || research);
    linked_cell(264, 216, 56, 24, "Next", false, next);
}

void m3ds_terrain_linked_build_tab(const int32_t *ids, int32_t focus, const char *category, const char *name,
                                   const char *requirements, int32_t page, int32_t pages, float zoom,
                                   int32_t category_focus, int32_t footer_focus, int32_t favourites) {
    if (!linked_pane()) return;
    linked_cell(8, 26, 40, 26, "<", category_focus == 0, !favourites);
    linked_cell(48, 26, 224, 26, category, false, true);
    linked_cell(272, 26, 40, 26, ">", category_focus == 1, !favourites);
    for (int i = 0; i < 12; i++) {
        int x = 8 + 76 * (i % 4), y = 56 + 36 * (i / 4);
        linked_cell(x, y, 73, 33, NULL, i == focus, ids[i] >= 0);
        if (ids[i] >= 0) draw_menu_icon_at(i, ids[i], block_catalog, x + 36.5f, y + 16.5f, 25);
    }
    catalog_label(name, 160, 169, 0.47f, 302, C2D_Color32(233, 236, 238, 255));
    catalog_label(requirements, 160, 188, 0.43f, 302, C2D_Color32(170, 180, 188, 255));
    char factor[24];
    snprintf(factor, sizeof(factor), "%gx", (double)zoom);
    catalog_label(factor, 286, 203, 0.38f, 52, C2D_Color32(170, 180, 188, 255));
    static const int32_t edges[] = {0, 38, 88, 163, 234, 284, 320};
    static const char *const labels[] = {"<", "Blocks", "Schematics", "Favourites", "Details", ">"};
    for (int i = 0; i < 6; i++) {
        bool enabled = i == 0 ? page > 1 : i == 4 ? ids[0] >= 0 : i == 5 ? page < pages : true;
        linked_cell(edges[i], 216, edges[i + 1] - edges[i], 24, labels[i], i == footer_focus && enabled, enabled);
    }
}

static void draw_chat_key(const char *label, float x, float y, float width, u32 color) {
    C2D_DrawRectSolid(x + 2, y + 2, 0.5f, width - 4, 35, C2D_Color32(45, 52, 64, 255));
    catalog_label(label, x + width / 2, y + 10, 0.42f, width - 6, color);
}

int32_t m3ds_terrain_schematic_prompt(char *text, int32_t capacity, const char *hint, int32_t mode) {
    const bool confirm = mode == 1, edit = mode >= 2;
    if (capacity < 2 || !aptMainLoop()) return edit ? -1 : 0;
    SwkbdState keyboard;
    swkbdInit(&keyboard, SWKBD_TYPE_NORMAL, 2, confirm ? 1 : (capacity - 1) / 4);
    swkbdSetFeatures(&keyboard, SWKBD_DEFAULT_QWERTY | SWKBD_DARKEN_TOP_SCREEN
                     | (mode == 3 ? SWKBD_MULTILINE : 0));
    if (mode == 0) swkbdSetValidation(&keyboard, SWKBD_NOTEMPTY_NOTBLANK, 0, 0);
    if (edit) swkbdSetInitialText(&keyboard, text);
    swkbdSetHintText(&keyboard, hint);
    SwkbdButton button = swkbdInputText(&keyboard, text, (size_t)capacity);
    if (button != SWKBD_BUTTON_CONFIRM) return edit ? -1 : 0;
    return confirm ? 1 : (int32_t)strnlen(text, (size_t)capacity);
}

void m3ds_terrain_draw_menu_help(const char *labels, int32_t count) {
    if (!frame_open || !palette || !catalog_buffer) return;
    set_world_blend(0);
    set_world_mix(0, 0);
    C2D_TargetClear(palette, C2D_Color32(24, 27, 32, 255));
    C2D_SceneBegin(palette);
    C3D_DepthTest(false, GPU_ALWAYS, GPU_WRITE_COLOR);
    C2D_TextBufClear(catalog_buffer);
    for (int32_t row = 0; row < count; row++) {
        float top = 60.0f + row * 30.0f;
        C2D_DrawRectSolid(20, top, 0.5f, 280, 26, C2D_Color32(45, 52, 64, 255));
        catalog_label(labels, 160, top + 8, 0.50f, 264, C2D_Color32(239, 241, 247, 255));
        labels += strlen(labels) + 1;
    }
}

int32_t m3ds_terrain_draw_chat_keyboard(const char *labels) {
    if (!frame_open || !palette) return 0;
    if (perf_enabled) perf.bottom_start = svcGetSystemTick();
    set_world_blend(0);
    set_world_mix(0, 0);
    C2D_TargetClear(palette, C2D_Color32(24, 27, 32, 255));
    C2D_SceneBegin(palette);
    C3D_DepthTest(false, GPU_ALWAYS, GPU_WRITE_COLOR);
    C2D_TextBufClear(catalog_buffer);

    const u32 text = C2D_Color32(239, 241, 247, 255);
    const u32 accent = C2D_Color32(250, 213, 107, 255);
    catalog_label(labels, 160, 2, 0.42f, 306, accent);
    labels += strlen(labels) + 1;
    catalog_label(labels, 160, 18, 0.42f, 306, text);
    labels += strlen(labels) + 1;
    for (int i = 0; i < 40; i++) {
        if (*labels && *labels != ' ') draw_chat_key(labels, (i % 10) * 32, 36 + (i / 10) * 39, 32, text);
        labels += strlen(labels) + 1;
    }
    draw_chat_key("Shift", 0, 195, 64, accent);
    draw_chat_key("123 !?", 64, 195, 64, accent);
    draw_chat_key("Space", 128, 195, 128, text);
    draw_chat_key("<-", 256, 195, 64, text);
    return 1;
}

int32_t m3ds_terrain_build_catalog(const char *labels, const int32_t *icons, int32_t active_rows,
                                    int32_t previous, int32_t next, int32_t catalog) {
    if (catalog < 0 || catalog >= catalog_count) return 0;
    const bool categories = catalog == block_catalog;
    const u32 panel = C2D_Color32(45, 52, 64, 255), text = C2D_Color32(239, 241, 247, 255);
    const u32 selected_panel = C2D_Color32(85, 71, 52, 255), accent = C2D_Color32(250, 213, 107, 255);
    C2D_TextBufClear(catalog_buffer);
    bool stock_labels = true;
#ifdef M3DS_STOCK_FONT
    const char *first_row = labels + strlen(labels) + 1;
#endif
    if (categories) {
        C2D_DrawRectSolid(8, 4, 0.5f, 54, 34, panel);
        C2D_DrawRectSolid(258, 4, 0.5f, 54, 34, panel);
        stock_labels &= catalog_label("<", 35, 15, 0.55f, 50, text);
        stock_labels &= catalog_label(">", 285, 15, 0.55f, 50, text);
    }
    const bool schematics = catalog == schematic_catalog;
    stock_labels &= catalog_label(labels, schematics ? 49 : 160, 15, 0.52f,
                                  categories ? 190 : schematics ? 82 : 300, text);
    int32_t visible_icons = 0;
    for (int row = 0; row < 6; row++) {
        labels += strlen(labels) + 1;
        if (!*labels) continue;
        float y = 44 + row * 25;
        bool active = (active_rows & (1 << row)) != 0;
        C2D_DrawRectSolid(8, y, 0.5f, 304, 23, active ? selected_panel : panel);
        if (draw_menu_icon(row, icons[row], catalog, y)) visible_icons++;
        stock_labels &= catalog_label(labels, 177, y + 4, 0.50f, 254, active ? accent : text);
    }
    if (schematics) {
        C2D_DrawRectSolid(96, 4, 0.5f, 48, 34, panel);
        C2D_DrawRectSolid(152, 4, 0.5f, 64, 34, panel);
        C2D_DrawRectSolid(224, 4, 0.5f, 88, 34, panel);
        labels += strlen(labels) + 1;
        stock_labels &= catalog_label(labels, 120, 15, 0.48f, 44, text);
        labels += strlen(labels) + 1;
        stock_labels &= catalog_label(labels, 184, 15, 0.52f, 58, text);
        labels += strlen(labels) + 1;
        stock_labels &= catalog_label(labels, 268, 15, 0.52f, 82, text);
    }
    if (previous) {
        C2D_DrawRectSolid(8, 201, 0.5f, 88, 34, panel);
        stock_labels &= catalog_label("Prev page", 52, 212, 0.45f, 84, text);
    }
    C2D_DrawRectSolid(104, 201, 0.5f, 112, 34, panel);
    stock_labels &= draw_palette_label(6, 160, 212, 0.45f, 84, text);
    if (next) {
        C2D_DrawRectSolid(224, 201, 0.5f, 88, 34, panel);
        stock_labels &= catalog_label("Next page", 268, 212, 0.45f, 84, text);
    }
#ifdef M3DS_STOCK_FONT
    static char reported[catalog_count][4 * menu_label_glyphs + 1];
    if (stock_labels && strcmp(reported[catalog], first_row) != 0) {
        // A stock-rendered row fits the UTF-8 capacity of the logged page identity.
        memcpy(reported[catalog], first_row, strlen(first_row) + 1);
        char record[64];
        int length = snprintf(record, sizeof(record), "UPSTREAM_MENU_FONT source=v160.8 catalog=%s\n",
            catalog_names[catalog]);
        svcOutputDebugString(record, length);
    }
#else
    (void)stock_labels;
#endif
    return visible_icons;
}

void m3ds_terrain_fini(void) {
    if (frame_open) m3ds_terrain_end();
    if (gpu_ready && C3D_FrameBegin(0)) C3D_FrameEnd(0);
#ifdef M3DS_CAMPAIGN_PLANETS
    m3ds_planet_release();
#ifdef M3DS_CAMPAIGN_SKYBOX
    release_campaign_skybox();
#endif
#endif
    for (unsigned i = 0; i < sizeof(minimap_textures) / sizeof(*minimap_textures); i++) {
        MinimapTexture *map = &minimap_textures[i];
        if (map->ready) {
            C3D_TexDelete(&map->texture);
            map->ready = false;
        }
    }
#ifdef M3DS_STOCK_FONT
    m3ds_stock_text_close();
#endif
#ifdef M3DS_WORLD_ATLAS
    if (quad_shader) {
        shaderProgramFree(&quad_program);
        DVLB_Free(quad_shader);
        quad_shader = NULL;
    }
    for (int i = 0; i < canvas_texture_slots; i++) {
        if (canvas_textures[i].tex.data) C3D_TexDelete(&canvas_textures[i].tex);
    }
    release_map_atlas();
    for (size_t i = 0; i < sizeof(world_textures) / sizeof(world_textures[0]); i++) release_world_texture(i);
    for (size_t i = 0; i < sizeof(unit_build_textures) / sizeof(unit_build_textures[0]); ++i) {
        for (int stripe = 0; stripe < 2; ++stripe) {
            C3D_Tex *texture = &unit_build_textures[i].textures[stripe];
            if (texture->data) C3D_TexDelete(texture);
        }
    }
#endif
    for (size_t row = 0; row < sizeof(menu_icons) / sizeof(menu_icons[0]); row++) {
        if (menu_icons[row].sheet) C2D_SpriteSheetFree(menu_icons[row].sheet);
    }
    for (size_t i = 0; i < resource_icon_slots; i++) {
        if (resource_icons[i]) C2D_SpriteSheetFree(resource_icons[i]);
    }
    if (palette_buffer) C2D_TextBufDelete(palette_buffer);
    if (catalog_buffer) C2D_TextBufDelete(catalog_buffer);
    if (palette) C3D_RenderTargetDelete(palette);
    if (sheet) C2D_SpriteSheetFree(sheet);
    for (size_t i = 0; i < sizeof(weather_noise) / sizeof(weather_noise[0]); i++) {
        if (weather_noise[i]) C2D_SpriteSheetFree(weather_noise[i]);
    }
    if (target) C3D_RenderTargetDelete(target);
    if (renderer_ready) C2D_Fini();
    if (gpu_ready) C3D_Fini();
    if (romfs_ready) romfsExit();
}
