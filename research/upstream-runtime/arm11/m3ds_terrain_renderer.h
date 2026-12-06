#pragma once

#include <stdint.h>

int32_t m3ds_terrain_initialize(void);
int32_t m3ds_terrain_add_map_page(int32_t width, int32_t height, const uint8_t *rgba);
void m3ds_terrain_clear_map_pages(void);
int32_t m3ds_terrain_mount_assets(void);
int32_t m3ds_terrain_system_language(void);
int32_t m3ds_terrain_build_labels(const char *labels);
int32_t m3ds_terrain_load_stock_font(int32_t japanese);
int32_t m3ds_terrain_begin(int32_t left, int32_t bottom, int32_t width, int32_t height,
                           int32_t tile_size);
int32_t m3ds_terrain_draw(int32_t page, int32_t left, int32_t top, int32_t width, int32_t height,
                          float x, float y, float origin_x, float origin_y, float draw_width,
                          float draw_height, float rotation, int32_t color, int32_t mix_color, int32_t blend_mode);
int32_t m3ds_terrain_draw_solid_quad(const float *vertices, int32_t offset, int32_t blend_mode);
int32_t m3ds_terrain_draw_textured_quad(int32_t page, int32_t width, int32_t height,
                                      const float *vertices, int32_t offset, int32_t blend_mode);
int32_t m3ds_terrain_draw_unit_build(int32_t page, int32_t left, int32_t top, int32_t width, int32_t height,
                                     float x, float y, float draw_width, float draw_height, float rotation,
                                     float progress, float r, float g, float b, float alpha, float phase,
                                     int32_t vertex_color);
int32_t m3ds_terrain_draw_canvas(int32_t id, int32_t revision, int32_t width, int32_t height,
                                const uint32_t *pixels, float x, float y, float origin_x, float origin_y,
                                float draw_width, float draw_height, float rotation,
                                int32_t color, int32_t mix_color, int32_t blend_mode);
int32_t m3ds_terrain_draw_canvas_quad(int32_t id, int32_t revision, int32_t width, int32_t height,
                                     const uint32_t *pixels, const float *vertices, int32_t offset, int32_t blend_mode);
int32_t m3ds_terrain_draw_logic_display(int32_t id, int32_t revision, int32_t width, int32_t height,
                                       const uint32_t *pixels, const float *vertices, int32_t offset, int32_t blend_mode);
int32_t m3ds_terrain_draw_weather_noise(int32_t index, float x, float y, float width, float height,
                                       float u, float v, float u2, float v2,
                                       int32_t tint, int32_t mix, int32_t blend_mode);
int32_t m3ds_terrain_linear_free_bytes(void);
void m3ds_terrain_finish_terrain(void);
int32_t m3ds_terrain_end(void);
int32_t m3ds_terrain_begin_linked(float left, float bottom, float width, float height, int32_t tile_size);
int32_t m3ds_terrain_linked_bottom(void);
void m3ds_terrain_linked_world_controls(float zoom, int32_t follow, float cursor_x, float cursor_y, int32_t tile_size, int32_t show_camera);
void m3ds_terrain_linked_target_footer(const char *notice, const char *action, int32_t available,
                                        int32_t command_menu);
void m3ds_terrain_linked_map_controls(float map_x, float map_y, const float *pings, int32_t count, int32_t can_ping, int32_t editor_overview);
void m3ds_terrain_linked_editor_footer(const char *caption);
void m3ds_terrain_linked_keyboard(const char *labels, int32_t selected, int32_t fits);
void m3ds_terrain_linked_canvas_editor(const uint32_t *pixels, int32_t size, const uint32_t *palette,
    int32_t color_count, int32_t x, int32_t y, int32_t color, int32_t tool, int32_t grid, int32_t dirty, const char *title);
void m3ds_terrain_linked_tabs(int32_t selected);
void m3ds_terrain_linked_binding_hint(const char *hint, int32_t top);
void m3ds_terrain_linked_schematic_footer(const char *title, int32_t count);
void m3ds_terrain_linked_world_footer(int32_t tool, int32_t staged, int32_t count, int32_t tools,
                                      int32_t has_recipe, int32_t focus, int32_t zoom_hint, int32_t second_page, int32_t copy_allowed);
void m3ds_terrain_linked_draft(const int32_t *quads, int32_t count);
void m3ds_terrain_linked_resource_grid(const int32_t *values, int32_t count, const char *heading, float zoom,
                                      const char *action);
void m3ds_terrain_linked_construction_resources(const int32_t *values, int32_t count);
void m3ds_terrain_linked_status_tab(const char *rows, int32_t count, int32_t page, int32_t pages,
                                    int32_t selected, float zoom, const char *details, const char *more);
void m3ds_terrain_linked_alert(const char *message, int32_t show_text);
void m3ds_terrain_linked_plan_queue(const char *rows, int32_t count, const char *title, const char *notice,
                                   int32_t row_focus, int32_t action_focus, int32_t paused, int32_t builder,
                                   int32_t confirming, int32_t confirm_focused);
void m3ds_terrain_linked_session_icons(const char *rows, int32_t count, const char *title, const char *notice,
                                       int32_t selected, int32_t previous, int32_t next, const int32_t *icons);
void m3ds_terrain_linked_session(const char *rows, int32_t count, const char *title, const char *notice,
                                 int32_t selected, int32_t previous, int32_t next,
                                 const char *confirmation, int32_t confirm_focused, uint32_t enabled_rows);
void m3ds_terrain_linked_asset_preview(int32_t id, int32_t width, int32_t height, const uint32_t *pixels);
void m3ds_terrain_linked_database(const char *rows, int32_t count, const char *heading, int32_t selected,
                                  int32_t previous, int32_t next, uint32_t enabled_rows, int32_t browser);
void m3ds_terrain_linked_settings_slider(const char *label, const char *display, int32_t amount, int32_t range);
void m3ds_terrain_linked_campaign_defeat(const char *title, const char *loss, const char *proceed);
void m3ds_terrain_linked_research(const char *rows, int32_t count, const char *title, int32_t selected,
                                  int32_t previous, int32_t next, int32_t tree, int32_t switchable,
                                  int32_t research);
void m3ds_terrain_linked_build_tab(const int32_t *ids, int32_t focus, const char *category, const char *name,
                                   const char *requirements, int32_t page, int32_t pages, float zoom,
                                   int32_t category_focus, int32_t footer_focus, int32_t favourites);
void m3ds_terrain_minimap_upload(const uint8_t *pixels, int32_t width, int32_t height, int32_t fullscreen);
void m3ds_terrain_minimap_draw(float x, float y, float width, float height, int32_t fullscreen);
int32_t m3ds_terrain_build_overlay(int32_t column, int32_t row, int32_t block, int32_t rotation,
                                  int32_t removing, int32_t tile_size, int32_t rotatable, int32_t catalog_open,
                                  int32_t configuring, int32_t selecting_mine, int32_t inventory_action,
                                  int32_t command_mode, int32_t selecting_control, int32_t placing_schematic);
float m3ds_terrain_draw_chat_line(const char *label, const int32_t *characters, int32_t count, float bottom);
float m3ds_terrain_draw_objective_plain(const char *label, const int32_t *characters, int32_t count,
                                        int32_t page, int32_t left, int32_t top,
                                        int32_t width, int32_t height, float y,
                                        int32_t *stock_font);
int32_t m3ds_terrain_draw_world_message(const char *label, const int32_t *characters, int32_t count,
                                        int32_t kind, float opacity);
void m3ds_terrain_draw_hud_label(const char *label, const int32_t *characters, int32_t count,
    float x, float y, float width, float height);
int32_t m3ds_terrain_draw_hud_sprite(int32_t page, int32_t left, int32_t top,
    int32_t width, int32_t height, float x, float y, float draw_width, float draw_height, int32_t color);
int32_t m3ds_terrain_draw_hud_panel(float x, float y, float width, float height, int32_t color);
void m3ds_terrain_draw_hud_line(float x1, float y1, float x2, float y2, float thickness, int32_t color);
float m3ds_terrain_draw_objective_at(const char *label, const int32_t *characters, int32_t count,
                                     int32_t page, int32_t left, int32_t top,
                                     int32_t width, int32_t height, float x, float y,
                                     int32_t *stock_font);
int32_t m3ds_terrain_draw_chat_keyboard(const char *labels);
void m3ds_terrain_draw_menu_help(const char *labels, int32_t count);
int32_t m3ds_terrain_schematic_prompt(char *text, int32_t capacity, const char *hint, int32_t confirm);
int32_t m3ds_terrain_build_catalog(const char *labels, const int32_t *icons, int32_t active_rows,
                                    int32_t previous, int32_t next, int32_t catalog);
float m3ds_terrain_draw_objective(const char *label, const int32_t *characters, int32_t count,
                                 int32_t page, int32_t left, int32_t top,
                                 int32_t width, int32_t height, float y, int32_t *stock_font);
int32_t m3ds_terrain_draw_world_label(const char *label, const int32_t *characters, int32_t count,
                                     float x, float y, int32_t flags, float size,
                                     int32_t horizontal, int32_t vertical, int32_t lines);
int32_t m3ds_terrain_campaign_planet_available(void);
int32_t m3ds_terrain_draw_campaign_planet(int32_t planet, const float *matrix, const float *lighting,
    const float *overlay, int32_t vertices, int32_t sector_vertices, const int32_t *surface, int32_t faces);
void m3ds_terrain_draw_campaign_markers(int32_t planet, const float *matrix, const int32_t *ids,
    const float *planes, int32_t markers);
void m3ds_terrain_release_campaign_planet(void);
int32_t m3ds_terrain_draw_campaign_skybox(const float *camera);
int32_t m3ds_terrain_draw_campaign_atmosphere(int32_t planet, const float *matrix,
    const float *camera, const float *parameters);
int32_t m3ds_terrain_draw_campaign_orbits(const float *matrix, const float *vertices, int32_t count);
int32_t m3ds_terrain_palette_active(void);
void m3ds_terrain_fini(void);
