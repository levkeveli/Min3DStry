# Variant C Dual-Screen UI & HUD ("Tactical Slate & Amber")

Variant C implements a cohesive **Tactical Slate & Amber** dual-screen interface across the real pinned Mindustry v160.8 unified ARM11 runtime (`UpstreamSinglePlayerApp` offline gameplay + menus, and `UpstreamRenderedNetworkProbe` / `UpstreamLiveNetworkProbe` live multiplayer sessions).

## Design Principles

- **Readable top HUD (`400x240`)**: Keeps world geometry edge-to-edge (`20x12` base tile span at `1.0x`) with bordered semi-opaque slate cards (`BG_HUD`) and amber accents:
  - Top-left compact Status Card: active wave / countdown / win-wave cap, wave enemy alert count, smooth unit HP bar + numeric readout, unit ammo bar, optional FPS badge, and non-blocking `Notification` alert pill.
  - Dynamic Objectives & Building Inspection Stack: objective rows with stock item/block icons (`m3ds_ui_atlas_sprite`) plus base building bars (health, power, items, liquids, heat/crafter progress, assembler output).
  - Top-right Core Resource Grid: multi-column live core item chips (switching automatically to 3 columns above 8 items) beside the aligned `(338, 6, 56x56)` live minimap and optional `(tileX, tileY)` position badge.
  - Bottom Boss Bar (280x22) and Dual-Screen Pause / Live Session Modal Overlays.
- **Touch-friendly bottom Command Deck (`320x240`)**:
  - **Top Action Strip (`y=2..37`)**: 2 recent block shortcuts (`65px` wide), `BUILD` palette toggle (`63px`), Rotate, Deconstruct/Cancel, and `||` Pause/Menu.
  - **Left & Right Tool Docks (`35px` wide each)**: Mine, Config, Take/Deposit Item, Unit Command (with Attack/Move/Queue mode switching), Control Block/Unit, Schematics, and Fullscreen Minimap (`Map`).
  - **Center Tactical World Grid (`240x144` at `(40, 42)`, matching 5:3 aspect)**: Uploads a live `80x48` tactical world overview texture (`m3ds_ui_tactical_upload`) showing terrain/floor, player/enemy buildings, and unit markers alongside a crisp tile grid, green/red/cyan placement footprint preview, and direct tap-to-place / drag command selection.
  - **2-Row Footer (`y=188..239`)**: Row 1 displays block resource costs (copper/lead/etc. sufficiency) or active tile/cursor coordinates; Row 2 provides `Cam Follow / Free` toggle, discrete Zoom controls (`Z-`, `0.25x / 0.5x / 1.0x / 2.0x`, `Z+`), `Wave` (offline) / `Chat` (live), and `Save` (offline) / `Place`.
- **Visual 4x2 Build Selection Grid (`VariantCDeck.drawBuildSelectionGrid`)**:
  - Category strip (`Turret`, `Drill`, `Belt`, `Liquid`, `Power`, `Wall`, `Craft`, `Unit`, `Effect`, `Logic`) selectable via touch, `<` / `>` arrows, or `L` / `R`.
  - `4x2` large touch cards (`76x64`) rendering native `romfs:/catalog/block-*.t3x` icons (`get_catalog_icon` 20-slot LRU cache in `m3ds_terrain_renderer.c`) with amber selection highlight and resource cost detail strip below.
- **Dual-Screen Title, Campaign, Custom Game, Save Picker, & Stock Settings (`VariantCMenu`)**:
  - Top screen displays the stock `logo` atlas sprite (`VariantCTheme.logoRegion`) on Title, contextual details, and active row highlight over a slate tactical blueprint grid; bottom screen renders large touchable cards (`304px` wide) plus footer action pills (`A OK`, `B Back`, mode/globe/slider controls).
- **Full Physical & Touch Accessibility**:
  - D-Pad moves player unit when idle, or steps world build cursor / navigates the `4x2` Build Grid cleanly when active (`VariantCDeck.usesDpad`, reading Circle Pad via `Arm11HidInput.axes()` for movement so D-pad cursor never drags the unit).
  - C-Stick pans free-camera (`Free` mode, toggle back via `Cam` pill).
  - `SELECT + L/R` steps discrete zoom (`0.25x`, `0.5x`, `1.0x`, `2.0x` with automatic Nitro/Citro2D batch auto-flush at 1,400 draws inside `m3ds_terrain_renderer.c` to stay within `C2D_Init(2048)`); plain `SELECT` saves offline `.msav`.
  - Tap feedback (`VariantCTheme.playClick()` -> `Sounds.click`).

## Implementation Files

- Native C / Citro2D renderer & HID:
  - [`m3ds_terrain_renderer.h`](../../research/upstream-runtime/arm11/m3ds_terrain_renderer.h) & [`m3ds_terrain_renderer.c`](../../research/upstream-runtime/arm11/m3ds_terrain_renderer.c)
  - [`m3ds_stock_text.c`](../../research/upstream-runtime/arm11/m3ds_stock_text.c)
  - [`m3ds_hid.h`](../../research/upstream-runtime/arm11/m3ds_hid.h) & [`m3ds_hid.c`](../../research/upstream-runtime/arm11/m3ds_hid.c)
- Variant C UI / HUD & runtime integration:
  - [`VariantCTheme.java`](../../research/upstream-runtime/src/network-render/java/VariantCTheme.java)
  - [`VariantCHud.java`](../../research/upstream-runtime/src/network-render/java/VariantCHud.java)
  - [`VariantCMenu.java`](../../research/upstream-runtime/src/network-render/java/VariantCMenu.java)
  - [`VariantCDeck.java`](../../research/upstream-runtime/src/network-render/java/VariantCDeck.java)
  - [`UpstreamSinglePlayerApp.java`](../../research/upstream-runtime/src/singleplayer/java/UpstreamSinglePlayerApp.java)
  - [`UpstreamRenderedNetworkProbe.java`](../../research/upstream-runtime/src/network-render/java/UpstreamRenderedNetworkProbe.java)
  - [`UpstreamLiveNetworkProbe.java`](../../research/upstream-runtime/src/network-live/java/UpstreamLiveNetworkProbe.java)
  - [`UpstreamTerrainDrawProbe.java`](../../research/upstream-runtime/src/world/java/UpstreamTerrainDrawProbe.java) & [`UpstreamTerrainRenderProbe.java`](../../research/upstream-runtime/src/terrain/java/UpstreamTerrainRenderProbe.java)
  - [`UpstreamBuildMenu.java`](../../research/upstream-runtime/src/network-live/java/UpstreamBuildMenu.java), [`UpstreamLiveBuildControls.java`](../../research/upstream-runtime/src/network-live/java/UpstreamLiveBuildControls.java), [`UpstreamChatInput.java`](../../research/upstream-runtime/src/network-live/java/UpstreamChatInput.java), [`Arm11HidInput.java`](../../research/upstream-runtime/src/native-input/java/port/input/Arm11HidInput.java)
- Verification:
  - [`tools/verify_hud_variant_c.py`](../../tools/verify_hud_variant_c.py)
  - [`tests/tools/test_verify_hud_variant_c.py`](../../tests/tools/test_verify_hud_variant_c.py)

## Emulator Verification (Azahar New 3DS)

Tested ROM: `build/variant-c-arm11/upstream-probe.3dsx` (SHA-256: `382ed87484eca4a7d7c4e62d151b6482c7bea7df1713f09f9e588f67ed6f1fe6`, 297 MiB unified build).
Memory budget reported by ARM11 runtime: `appHeap=75,075,584` B (71.6 MiB), `linearHeap=9,437,184` B (9.0 MiB), `stack=524,288` B.

| View | Screenshot | Azahar RPC `game_fps` | `UPSTREAM_FRAME_PERF` (`frame_ms` / `terrain_ms` / `bottom_ms`) |
| --- | --- | --- | --- |
| Title | `build/variant-c-azahar/title-new3ds.png` | 59.20 FPS | 11.65–12.99 ms / 0.00 ms / 0.57–1.32 ms |
| Ground Zero idle (`1.0x`) | `build/variant-c-azahar/ground-zero-idle-new3ds.png` | 18.76 FPS | 51.11–51.23 ms / 17.70–17.72 ms / 23.62 ms |
| Build Selection (`4x2`) | `build/variant-c-azahar/build-selection-new3ds.png` | 13.70 FPS | 57.32–57.34 ms / 17.72 ms / 28.25 ms |
| Ground Zero Zoom (`0.25x`) | `build/variant-c-azahar/ground-zero-zoom025-new3ds.png` | 49.45 (RPC window across split passes) | 411.02 ms / 217.10 ms / 24.69 ms (transition window w/ cold atlas loads; 49.19 ms upon return to `1.0x`) |
| Pause Overlay & Deck | `build/variant-c-azahar/pause-new3ds.png` | 17.15 FPS | 49.79–49.80 ms / 17.89 ms / 22.97 ms |
| Stock Server Join (`Glacier`) | `build/variant-c-azahar/stock-server-join-new3ds.png` | 4.50 FPS (initial join warmup window w/ 138 cold atlas loads) | 220.15 ms / 16.26 ms / 25.92 ms |

Offline save verified (`UPSTREAM_SP_SAVED` `/3ds/min3dstry/singleplayer-save.msav`, 18,183 bytes). Physical New Nintendo 3DS/2DS hardware timing and sustained post-warmup multiplayer steady-state FPS remain unverified in this run.
