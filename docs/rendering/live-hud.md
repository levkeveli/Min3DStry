# Live ARM11 status HUD

Status: **Emulator-tested** on Azahar `2126.2` New and Original 3DS profiles.

## Scope

The live upstream renderer draws variable stock status rows above the campaign
objective panel:

- the pinned wave row: `wave.cap` (`[accent]Wave {0}/{1}`) when a win wave is
  pending, otherwise the `wave` string (`[accent]Wave {0}`);
- the pinned `wave.enemy`/`wave.enemies` string only when enemies remain;
- the stock `wave.enemycore`/`wave.enemycores` row when waves are off and
  attack mode is active;
- the pinned `wave.waiting`/`wave.waveInProgress`/`waiting` string when wave
  rules are active, using the stock `HudFragment` timer formatting;
- the pinned `sector.curcapture` row (`Sector Captured`) when wave rules are
off and a campaign sector is active;
- timed stock `sector.capture.current`, `wave.guardianwarn` and `coreattack`
  notification rows;
- the local unit's stock `stat.health`/`stat.ammo` values;
- the original copper item glyph and the local core's copper count;
- the local core's non-zero item list as stock item icons with counts, wrapped
  into up to three columns clear of the minimap;
- a stock-style pause overlay with `paused`, the campaign planet/sector and
  first objective when available. A sector with a tech tree gets Resume
  (`back`), Research, Load Game, Save Game, Settings and Quit; otherwise the
  menu is Resume/Save/Quit. Load reloads the active campaign slot only (there
  is no save picker) and resets HUD caches; saved-state equality is not
  asserted yet. Settings toggles the stock `setting.coreitems`,
  `setting.minimap`, `setting.showweather`, `setting.showperformance` and
  `setting.position` displays. With `position` on, the player's tile
  coordinates are drawn under the minimap. The stock quit confirmation is
  included, and tapping X opens/closes and freezes simulation;
- the stock guardian bar (`state.teams.bosses`) above the bottom edge: one
  boss emoji per guardian (six at most, then `+`), the localized `guardian`
  text and a total-health fill, shown only while wave rules are active;
- a fullscreen minimap view on `R` outside build overlays. During schematic
  placement, `R` rotates the preview. In command mode it toggles order queuing.
  The view shows the same stock sampled texture over a dark
  backdrop, scaled from 240 px to 960 px with circle-pad/d-pad panning and
  X/Y zoom (1x to 4x), closed with `R` or `B`;
- a live minimap rendered from a 64x64 sample at 56 px in the top-right
  corner, using the stock `MinimapRenderer` color path (`Block.minimapColor`,
  floor/overlay fallback through `MapIO.colorFor`, darkness and liquid/shadow
  edge tints), with the local player marked at the nearest sampled cell and
  living non-fogged units drawn as their team-colored blips; a dark inset frame
  surrounds the map, refreshed every 60 frames.

The status rows use the v160.8 font and inline item glyph pipeline shared with
the objective HUD. Static rows share one stock-style dark panel and are drawn
without per-row backgrounds; a temporary notification keeps its own panel.
Rows are rebuilt only when the rendered status text changes, then submitted
through `drawObjectivePlain`/`drawObjective` before the objective rows.

The regional HUD minimap and full-world view use separate native textures. Opening
the full-world view refreshes its world sample and hides the corner map until
the view closes. The New 3DS replay checks open, zoom, pan and close on a Glacier
save with a stock terrain strip extending beyond the corner map's footprint.
The local replay passed in New 3DS Azahar on the ARM11 ROM from `8fd2f16`,
and the unmodified stock server reopened the resulting save. [#818](https://github.com/levkeveli/Min3DStry/issues/818).

The minimap is a native citro2d texture. TeaVM samples the live world into an
RGBA8 grid using the two tile-color methods extracted at build time from the
pinned v160.8 MinimapRenderer. The host reference compares all 4,096 Glacier
terrain samples and dedicated fog, ore, shadow, and liquid-edge tiles with
the original Java renderer. The ARM11 renderer reverses the
world Y axis as the stock minimap does and converts the pixels to the PICA200's
ABGR byte order and 8-by-8 Morton layout before uploading them through an
aligned buffer. Uploads happen once at startup and every 60 rendered frames. The
texture draw rebinds the top screen because the build palette leaves the bottom
screen selected. The minimap translation unit also compiles without
`M3DS_WORLD_ATLAS`; its static upload buffer is 64 KiB.

The visible region follows the stock `MinimapRenderer.getRegion()`: a 16-tile
base at the stock 4x zoom, clamped to the smaller world side and to the camera
tile position. The host reference compares `UpstreamMinimap.region` and
`sampleRegion` against the desktop `getRegion()` over 13 camera/world-size
combinations and projects the local player marker at the sampled cell:

```text
UPSTREAM_STOCK_MINIMAP_VIEW pixels=4096 regions=13 edges=exact
```

The New 3DS smoke at `9607b4b` shows the minimap in the original Ground
Zero campaign alongside live fog. The stock JVM comparison covers the full
Glacier sample and both building-visibility states. Multiplayer HUD
integration is tracked in #493.
[Grouped run](https://github.com/levkeveli/Min3DStry/actions/runs/46052852198)
· [Offline screenshots and logs](https://github.com/levkeveli/Min3DStry/actions/runs/46052852198/artifacts/15228200432)

## Camera zoom

On New 3DS, the C-Stick up/down changes the live and offline world span:

- `0.5x` zoom-out: `32x24` tiles.
- `1x`: the stock `16x12` span.
- `2x` zoom-in: `8x6` tiles.

The viewport stays centered on the player, and the touch build/command grid
rescales to the current span so cell selection stays aligned. Input consumption,
clamp and span math are host-checked; the **physical draw is pending** the New
3DS acceptance run.

## Dynamic emitter lights

Visible buildings with `emitLight` request the stock light through the shared
light buffer (see [offline-singleplayer](../gameplay/offline-singleplayer.md#world-lighting-and-block-shadows)):
every `Drawf.light` request in the world pass is rasterized with the pinned
`circle-shadow` falloff, mixed with `rules.ambientLight` and composited at
`Layer.light`, so unlit areas darken like the stock shader. `LightBlock` (for
example the Illuminator) uses its configured color, brightness, efficiency and
smoothing time; the stock filtered tile mask applies `blendShadowColor` at
`Layer.block - 1`. Host markers: `UPSTREAM_DYNAMIC_LIGHT emitter=illuminator
additive=ok buffer=ok idle=off warm=on`, `UPSTREAM_LIGHT_PATHS line=ok
textured=ok buffer=ok quads=1 sprites=1 buffers=1`, `UPSTREAM_TILE_SHADOW`. The **physical draw and frame time** are pending the New 3DS
acceptance run.

## Selected building bars

The friendly building under the handheld cursor shows its stock bars below the
status rows in the base `Block.setBars` order (health, power, items, then
liquids), followed by its building-specific stock rows:

- health (`stat.health`, `Pal.health`) for every building;
- power for blocks with `consPower`, using the stock power label/fraction;
- items (`bar.items`) for configurable item blocks;
- the dynamic `addLiquidBar` bar, then each keyed consumer/generator liquid bar,
  using the stock liquid label, fraction and color;
- additional providers from the selected block, including heat, factory
  progress, unit capacity and reactor instability.

Enemy bars stay hidden. The bars reuse the original `bar`/`bar-top` atlas
patches and animate their fill. The JVM reference checks the pinned
`Block.setBars` keys and provider values. The [New 3DS Azahar replay at
`cadf234`](https://github.com/levkeveli/Min3DStry/actions/runs/45731229553/artifacts/15078332109)
selected a Heat Source at full heat and an Air Factory at 50% progress in
both offline and multiplayer Glacier sessions. Stock Java reopened the
offline save and confirmed the values on the live server.

The minimap is a native citro2d texture. TeaVM samples the live world into an
RGBA8 grid. The ARM11 renderer reverses the world Y axis as the stock minimap
does and converts the pixels to the PICA200's ABGR byte order and 8-by-8
Morton layout before uploading them through an aligned buffer. Uploads happen
on the first frame of each world and then every two rendered frames. The
texture draw rebinds the top screen because the build palette leaves the
bottom screen selected.

## Verification

`tools/verify_upstream_live_net.py --combat --controls --terrain-atlas ...`
waits for the renderer marker after the client joins. Both profiles report:

```text
UPSTREAM_STATUS_HUD wave=1 enemies=0 copper=200 rows=5
```

The same runs complete the stock-server combat check and report the packet
and destroy markers documented in [live-combat.md](../gameplay/live-combat.md).

Host row-text coverage (all ten branches, including capture and enemy cores):

```sh
gradle -Pprobe=status-hud runProbeJvm \
  --args=/path/to/romfs/bundles/bundle
```

```text
UPSTREAM_STATUS_ROWS cases=10 ok
UPSTREAM_UNIT_ROWS cases=3 ok
UPSTREAM_NOTIFICATION cases=2 ok
UPSTREAM_GUARDIAN_WARNING cases=2 ok
```

While the wave timer is counting down, the status text changes once per second,
so `UPSTREAM_STATUS_HUD` is also emitted once per second in timer-on runs.

The minimap has an emulator check on both Azahar profiles:

```sh
python tools/verify_minimap_azahar.py --model new3ds
python tools/verify_minimap_azahar.py --model old3ds
```

```text
UPSTREAM_MINIMAP size=64 hash=103bf4ec4480ebb4 cell=34,6
[PASS] minimap model=new3ds distinct=20 cell=(34, 6) marker=white size=400x480 PNG=build/emu-verify/minimap-new3ds.png
[PASS] minimap model=old3ds distinct=20 cell=(34, 6) marker=white size=400x480 PNG=build/emu-verify/minimap-old3ds.png
```

The verifier selects a sector through `campaign-select.txt`, waits for the
singleplayer load and minimap upload markers, captures the frame, and rejects a
flat minimap region (fewer than four distinct sampled colors). It also parses
the reported player cell and requires a white marker pixel at the corresponding
top-screen position, which catches a wrong texture origin or byte order. It
still does not prove per-tile color agreement; the captured terrain pattern
should be inspected as well.

The core item list uses the pinned `CoreItemsDisplay` filter (items with a
positive core count, in content order) and the stock `UI.formatAmount`
suffixes (`k`/`mil`/`b`). `UpstreamCoreItems` is covered by the
status-hud host probe:

```text
UPSTREAM_CORE_ITEM_FORMAT text=12k cases=9 ok
UPSTREAM_CORE_ITEMS rows=2 ok
UPSTREAM_MINIMAP_VIEW cases=5 ok
UPSTREAM_SETTINGS_POSITION ok
UPSTREAM_SAVE_PICKER pages=2 rows=ok select=ok empty=ok
UPSTREAM_PAUSE_MENU cases=24 ok
UPSTREAM_BOSS_BAR cases=4 ok
UPSTREAM_CORE_ATTACK text="< Core is under attack! >" ok
```

The boss bar covers the stock `HudFragment` summary: no bar without bosses or
wave rules, three bosses at `2500/3000` health, and the six-emoji cap with the
`+` marker. Its on-device guardian-wave rendering is **not verified** yet; the
host probe only checks the collected text and health fraction.

The fullscreen view state covers the open/close flag, the 1x..4x zoom clamps,
pan clamping and reset. Its on-device rendering, pan and zoom are **not
verified** yet; the host probe checks the view math only.

The Azahar verifier can seed a deterministic core inventory through
`/3ds/min3dstry/hud-items.txt` and assert that every requested row was drawn:

```sh
python tools/verify_minimap_azahar.py --model new3ds \
  --rom research/upstream-runtime/build/singleplayer-items/upstream-probe.3dsx \
  --items copper=200,lead=75,metaglass=64,graphite=120,sand=300,coal=90,\
titanium=150,thorium=40,scrap=220,silicon=30,plastanium=18,\
phase-fabric=12,surge-alloy=9,spore-pod=25,pyratite=50
```

```text
[PASS] minimap model=new3ds distinct=20 cell=(34, 6) marker=white items=15 drawn=15 columns=3
```

The Original 3DS profile passed the same path with three seeded items
(`items=3 drawn=3 columns=1`). The fixture is removed after the run.

The pause overlay's selection, wrap, save, load, quit-confirmation and cancel
transitions are host-covered. Offline worlds with the stock `pauseDisabled`
rule keep simulating while the menu is open. The overlay uses the localized
Menu title in that case. The Ground Zero host probe checks both the normal
pause and resume behavior and continued simulation with this rule enabled.
The pause transitions were exercised on Azahar 2126.2 New 3DS by replaying a
CTM button movie against the integration build (real X/A/B/d-pad events, not a
fixture). The log recorded `open=true options=6`, two `open=false` cancels, the
research open, both core-items toggles, `save=true`, and `quit=true`. The
captured frames show `> Research` and `> Settings` selected after d-pad moves
and the stock research list (`Research 1 / 14`, `B Back`) after A on Research.
See [HUD batch 2](hud-batch-2.md) and
[pause log](evidence/hud-batch-2-pause-new3ds.log).

Verified on the emulator:

- X opens the pause menu (`UPSTREAM_PAUSE_MENU open=true`) and freezes play.
- D-pad moves the selected row, including wrapping; A on Resume closes and
  resumes.
- In a campaign sector, A on Research opens the stock research screen and B
  returns to play.
- A on Settings opens Display Core Items / Show Minimap / Show Weather /
  Display Performance Metrics / Back; CTM runs toggled all four rows
  (`UPSTREAM_SETTINGS index=0..3`). The core-items and minimap rows changed the
  visible HUD, and the performance row added the `FPS` status row.
- In a non-campaign world, Load opens the stock save list (newest first, seven
  rows per page, `<`/`>` page rows); choosing a row emits `load=true` with
  `picker=saves`, and B returns to the pause menu without leaving it.
- A on Load Game in a campaign sector re-loads the campaign save: `load=true`,
  then a second `UPSTREAM_SP_LOADED source=campaign`.
- A on Save Game emits `UPSTREAM_PAUSE_MENU save=true`.
- A on Quit, then A on the confirmation, emits `quit=true` and exits.
- B or X cancels the menu; the HUD and minimap remain readable behind it.
- A damaged friendly core raises the stock `coreattack` row (batch 1).

Still **not verified** graphically:

- Load Game saved-state equality and the minimap re-upload (the marker is
  one-shot and the second upload is not logged).
- The overlay's first objective line above the options (planet/sector is
  visible).
- Hiding an active weather overlay: the weather setting toggles
  (`index=2 value=false`), but the batch fixture had no weather.
- Depleted used-item retention and the core-marker orientation.

The live fixture exercises the countdown/waiting path with `enemies=0`. The
singular/plural enemy rows, the `wave.waveInProgress` branch, and the `m:ss`
timer path are copied from v160.8 `HudFragment.makeStatusTable()` but are not
separately exercised by this fixture. The `winWave > 1` guard and the
`isWaitingWave()` placement match that method and `Logic.isWaitingWave()`
exactly.

## Limitations

- This is the wave/timer/copper/minimap slice of the stock HUD, not the
  complete HUD.
- The minimap is a 64x64 sample with a dark inset frame, drawn at 56 px and
  expanded by the fullscreen `R` view. Unit icons beyond the local player and
  the full stock minimap panel layout remain open under #40.
- The item list is icon-and-count only, like the stock core display, but not
  its complete panel/theme layout. More than 18 rows fall back to the overflow
  log rather than a scrollable table.
- The pause overlay covers Resume/Save Game/Quit, plus campaign Research and
  active-slot Load. Stock Settings, planet map, save-picker load and multiplayer
  buttons are not ported yet.
- Additional notifications and the full stock layout remain open under #40.
- Physical New 3DS verification remains open with #43.

## Emulator batch 1 (2026-11-23)

Build: integration branch `test/hud-batch-1` at `870907b` (includes #529,
#532, #533, #534, #535 and the #542 draw-order fix; #526/#527 merged).
Device: Azahar 2126.2 New 3DS, sector-serpulo-15, seed `copper=12345,
lead=1234, silicon=30`, batch fixture `move=1, wave=1, core=1`, and a separate
`pause=1` run. Retained artifacts: [gameplay](evidence/hud-batch-1-gameplay-new3ds.png),
[pause](evidence/hud-batch-1-pause-new3ds.png) and
[UPSTREAM log](evidence/hud-batch-1-new3ds.log).

| Task | Result | Evidence |
| --- | --- | --- |
| Pause overlay rendering/context | **PASS** | [pause screenshot](evidence/hud-batch-1-pause-new3ds.png): `< Paused >`, `Serpulo / Ground Zero`, Back/Research/Save Game/Quit; no HUD overlap |
| Pause X/A/B/D-pad transitions | **NOT VERIFIED** | Host state tests only; no button injection in the batch |
| Pause Research screen | **NOT VERIFIED** | Not opened in the batch |
| Core-attack notification | **PASS** | [gameplay screenshot](evidence/hud-batch-1-gameplay-new3ds.png): full `< Core is under attack! >` row |
| Core item amount suffixes | **PASS** | [gameplay screenshot](evidence/hud-batch-1-gameplay-new3ds.png): `12k`, `1.2k`, `30` |
| Depleted used-item retention | **NOT VERIFIED** | Host tracker cases only |
| Minimap unit blips | **PASS** | [gameplay screenshot](evidence/hud-batch-1-gameplay-new3ds.png) red enemy pixel; host `UPSTREAM_MINIMAP_UNITS` |
| Minimap player marker | **PASS** | `UPSTREAM_MINIMAP ... cell=(34, 6)` in [log](evidence/hud-batch-1-new3ds.log); white marker in gameplay screenshot |
| Minimap core marker | **NOT VERIFIED** | Player spawn overlaps the core in the fixture; host check skipped |
| Singleplayer-sim build guard | **PASS** | `-Pprobe=singleplayer-sim compileJava` `BUILD SUCCESSFUL` |
| Item-list/notification draw order | **PASS** | [gameplay screenshot](evidence/hud-batch-1-gameplay-new3ds.png): full notification above items |
| Pause overlay spacing/labels | **PASS** | [pause screenshot](evidence/hud-batch-1-pause-new3ds.png): no literal tags or status-row overlap |

Fixes from the batch: pause-overlay placement/label stripping (#535) and
notification-above-item-list draw order (#542).

### World darkness

The playable world samples the pinned v160.8 `World.getDarkness` values
and the restricted-area clear rectangle from `BlockRenderer`. The
Citro2D texture uses `darkness.frag`'s black output and inverted red
channel as alpha, with a one-texel margin for linear interpolation.
Both session modes submit the texture at the original darkness layer,
after buildings and before the higher world layers and the HUD. The
JVM fixture covers a natural wall, a map edge, contraction and restored
bounds. The grouped New 3DS replay sends the stock server's rules packet
with a restricted area, checks that three exterior pixels become black
while the interior stays unchanged, and checks that reopening the area
restores all six samples before continuing through the controller checks.

The exact `d21ad52` New 3DS run passed the unified build, offline campaign
replays, and stock Java multiplayer replay. The archived frames show the
original Glacier view, the darkened exterior with the active core still
visible, and the original view after the server restores the map area.
The checks also sampled two exposed stock Core Nucleus texels through the
localized HUD. To reproduce the darkness replay with the unified ROM,
invoke the stock multiplayer verifier with `--unified-boot --controls
--controls-replay --world-atlas --join-from-title --locale de --model new3ds
--world-darkness` and provide the ROM, atlas and stock server JAR. The hosted
`stock_tile_shadows` dispatch runs this check alongside the separate
stationary shadow replay. [Screenshots and logs](https://github.com/levkeveli/Min3DStry/actions/runs/46051348802/artifacts/15225957206)

### Tile shadows

The shared viewport renderer samples the pinned BlockRenderer mask after
floor and debris and before cached walls and buildings. The Citro3D texture
uses the upstream shadow value and keeps a one-texel filtering margin around
the viewport. Fog uses each viewing team's discovered building footprint.
When upstream marks an attached prop or building for a custom shadow, the
port calls its original draw method with the packaged atlas.

On `264deee`, an unmodified v160.8 PC server placed and removed a large
copper wall and a natural stone wall. The New 3DS Azahar replay matched the
filtered edge samples and confirmed that both regions returned to their
original color after removal. The archive contains the five captures and
matching stock server and ARM11 logs.
[Replay evidence](https://github.com/levkeveli/Min3DStry/actions/runs/46062758865/artifacts/15230264710)

The build at `60b202b` also passed the pinned JVM reference for enemy
shadow memory per viewing team and for the original arkyic-boulder
shadow variant, tint and order. It compiled the unified devkitARM ROM.
[Build and reference log](https://github.com/levkeveli/Min3DStry/actions/runs/46066212647/job/140733018132)

The integrated `46ffc51` New 3DS multiplayer run repeated both shadow
placement and removal cases. The archived screenshots show the clear
scene, both kinds of shadow, and the restored floor after removal.
[Integrated frames and stock server log](https://github.com/levkeveli/Min3DStry/actions/runs/46318038486/artifacts/15334012919)
