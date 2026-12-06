# Architecture

**Min3DStry is a 1:1 port of upstream Mindustry (v8 build `160.8`) to New Nintendo 3DS/2DS — not a custom clone or demake.** Target ARM11 homebrew on New Nintendo 3DS/2DS, adapting real pinned upstream Mindustry/Arc source code and content while keeping 3DS services behind platform interfaces. Upstream code may be modified where needed for ARM11/TeaVM compatibility, 3DS memory/performance budgets, and 3DS platform adapters as long as the game stays technically original Mindustry v160.8 (including `.msav` compatibility and cross-platform Java PC multiplayer). The [upstream port plan](upstream-port.md) defines the reference release and 1:1 compatibility requirements.

## Upstream v160.8 ARM11 Bring-Up

The [native controls and dual-screen UI specification](ui/native-controls-and-ui.md)
defines the playable handheld's product controls and layout. The standalone
and unified ARM11 entry points share native HID sampling in
`research/upstream-runtime/arm11/m3ds_hid.c`. Existing screens still use
their legacy packed input adapters while the new screen and camera routing
is being implemented. The raw binding exposes the physical button masks,
separate analog axes, and stylus position on press, drag and release.

The unified playable build opens the linked layout on a fresh SD card.
The standalone verification harness can opt into the linked layout with
`/3ds/min3dstry/native-view.txt`. Replays of the legacy controls explicitly
stage `/3ds/min3dstry/legacy-view.txt` on their virtual SD card.
The 1× baseline is 20 by 12 tiles,
retaining the former top-screen scale of 20 pixels per tile. 0.25× spans 80 by
48 tiles at that same camera centre. Citro2D/Citro3D draw both views from that
projection at their native viewport sizes.
The renderer submits bounded Citro2D batches inside a linked frame so both
views can finish low-zoom terrain drawing before display.
SELECT+L/R and the bottom zoom
buttons use one settings-backed magnification. The linked layout supports following
the player, entering Free camera with the C-stick, restoring Follow, and
moving the world cursor with the D-pad or a viewport tap, offline and on a
stock Java server. The cursor
uses the previous drawn snapshot so it can pick one tile at 0.25×. The
screen input router handles Follow and zoom hit regions before world-tile
picking. The lower world pass shares the frame's Citro2D budget because
flushing a scene does not reset the geometry buffer.
An earlier revision passed the offline and stock Java New 3DS Azahar
replays. Exact-revision emulator and physical performance evidence is
tracked in [the linked-camera PR](https://github.com/levkeveli/Min3DStry/pull/906).
Existing panels still use their legacy layout during this change.
SELECT opens a separate map in the bottom viewport. L/R and SELECT+L/R
zoom that map independently. D-pad or stylus selects its location, and
View centres the linked camera at that location in Free mode.

The staged layout also has persistent STATUS, WORLD and BUILD tabs. ZL/ZR
cycle the tabs, and the stylus can select the 24-pixel header. STATUS pages
the original mission and HUD information, separately shows carried items
and payloads, and reads the allied core inventory. BUILD uses original
catalogue entries and sprites. Choosing a recipe opens the WORLD footprint
preview. Explicit placement runs the stock build-plan validation and queue
path in both offline and live games.

The World Tools panel exposes single, line, diagonal, area and removal
drafts. Their tile-space endpoints survive tab and overlay transitions.
Stylus release retains a draft. The Place or Remove action runs the original
validation before it adds plans. Line geometry uses v160.8 Placement helpers;
the native route passes the selected block into the original A* pathfinder.

Plan Queue pages the controlled unit's real pending plans and operates on
their identities. Cancel last affects pending plans from the last confirmed
World stroke, including Rebuild. Cancel all requires confirmation. While a
builder is paused, snapshots still carry its pending queue and send a false
building flag so the stock server keeps the plans and stops construction. The stock server fixture in tools/verify_stock_paused_queue.py checks the same queue before pause, during pause, and after resume. Rebuild area reads the team's recorded destroyed buildings and
preserves their block, rotation and configuration.

START opens the native bottom session panel. Offline play pauses only when
the rules permit it, and the panel releases only the pause it acquired.
Hosted games and stock Java multiplayer continue running. The panel uses
existing session actions for saves, loading, research, settings and quitting.
The live panel also exposes the stock chat composer, a paged player list and
confirmed disconnect. Session submenus are being migrated to the bottom
layout separately.

STATUS and World/Pilot use the stock weapon and boost controls. The C-stick
aims independently of Circle Pad movement, L boosts supported units, and R
fires. Pilot also captures a valid world contact and aims through the drawn
bottom projection until release. UI touches and changes of context keep that
contact from firing. Stock multiplayer snapshots carry pointer, fire and
boost state. See the [New 3DS Pilot replay](ui/native-pilot-evidence.md).

Camera is reachable from the primary World Tools page by touch or button.
It shows the active magnification and follow mode, offers both zoom steps,
resets to 1×, and follows the player or centres on the allied core. Centring
enters Free at the current zoom. These actions preserve world draft tiles.

- [Upstream source runtime & resource probes](../research/upstream-runtime/README.md): Pinned Mindustry v160.8 + Arc `7445105cd2` compiled with TeaVM C (`-Os` default with dead-string pruning in `arm11/prepare.py`, callsite compaction in `arm11/compact_callsites.py`, and `arm11/build.sh`) against `libctru` adapters and verified across JVM, host C, and Azahar `2126.2` Old/New 3DS modes.
- [Offline single-player Ground Zero](gameplay/offline-singleplayer.md): Standalone ARM11 vertical slice (`singleplayer` / `singleplayer-sim`) combining `UpstreamSinglePlayerSession`, `UpstreamSinglePlayerApp`, `m3ds_input` HID/touch input, `groundZero.msav` loading, copper mining, block construction/deconstruction, wave spawning, and `.msav` Virtual SD save/reload (`44.44` MiB Old 3DS static subtotal; physical hardware and `>= 24 FPS` optimization pending `#43`).
- Live PC `v160.8` multiplayer, touch UI & stock HUD: `network-render` connects over Wi-Fi/sockets to unmodified Java PC `v160.8` servers with full world-atlas rendering, touch catalog/config/mining ([touch-build-palette.md](gameplay/touch-build-palette.md)), combat/waves ([live-combat.md](gameplay/live-combat.md)), and stock font status/objective HUD ([live-hud.md](rendering/live-hud.md)).
- [Combined offline and stock-server build](../research/upstream-runtime/README.md#combined-offline-and-stock-server-build): The experimental `unified` entry point uses the same ARM11 ROM for either mode. An integrated build completed a campaign progression and save scenario and a stock Java server session on each Azahar profile. Its 66.49 MiB offline configured subtotal exceeds the Original 3DS 64 MiB application budget. New 3DS is the sole emulator and physical acceptance target, including sustained 24 FPS within its application-memory budget. Physical cross-play remains open.
- Campaign progression & save verification: ARM11 probes verify sector metadata, slot discovery, tech-tree/research state, planet grid state, and `Saves.load` discovery/launch ([campaign-progression.md](porting/campaign-progression.md), [campaign-verification.md](porting/campaign-verification.md)).
- [Embedded TeaVM save loader](porting/embed-loader.md): `./dev.sh loader` transpiles the pinned `SaveIO` producer and packs `build/teavm-loader/libm3dsloader.a`; `./dev.sh build` generates it when missing (or when `M3DS_REBUILD_LOADER=1`) and passes `TEAVM_LOADER_DIR` to make. Tooling inputs are `UPSTREAM_MINDUSTRY` (absolute pinned checkout), `MINDUSTRY_SERVER_JAR` (defaults to `<parent>/server-release.jar`), `ARC_CHECKOUT` (defaults to `<parent>/Arc`) and `GRADLE_BIN` (defaults to the checkout `gradlew`, then `gradle`). Generation requires a devkitARM environment (`DEVKITARM`/`DEVKITPRO`, sourced from `/opt/devkitpro/3dsvars.sh` when available); the Docker build only links an archive that a native devkitARM environment already produced. CI asserts the strong loader symbol wins over the weak stub in `build/min3dstry.elf`.

## 3DS Platform & Hardware Test Harnesses (NOT the Game)

> **Note for agents:** The native C prototypes below validate 3DS GPU rendering, audio, hardware detection, host testing, and tooling. **Do NOT expand them into a bespoke simplified Mindustry clone**; full gameplay, content, and simulation come from upstream Mindustry v160.8.

- [Citro2D bounded rendering prototype](rendering/citro2d-prototype.md) (`M3dsRenderBackend` + `M3dsBoundedScene` with clamped zoom, bounded effects, and a lighting fallback; host-tested, 3DS-built via `./dev.sh build`, and emulator-tested in Azahar `2126.2` via `./dev.sh emu-test`; physical hardware verification pending).
- [Top-screen minimap prototype](rendering/minimap.md) (`m3ds_minimap_render`, host-tested and visible in Azahar screenshots; upstream HUD/menu parity pending).
- [Pause-menu HUD prototype](ui/pause-menu.md) (`M3dsPauseMenu` Resume/Reset Camera/Quit state machine, top-screen dim/panel pause overlay, bottom-screen text HUD and Select/D-pad/A integration; host-tested and emulator-tested on both models, upstream menu art pending).
- [Bottom-screen touch controls](ui/touch-controls.md) (`M3dsTouchAction` hit regions and tappable pause rows map touch to the existing pan/zoom/menu paths; host-tested and emulator-booted, graphical button art and touch injection pending).
- [Hardware detection profile](hardware/detection.md) (`M3dsHardwareProfile` + `libctru` probe, host-tested, 3DS-built, and emulator-tested in Azahar `2126.2` and hardware-verified on New 3DS XL).
- [Memory budget](hardware/memory-budget.md) (`M3dsMemoryBudget` bounded arena derived from the detected application-memory region, host-tested and Azahar-tested; the upstream TeaVM heap budget remains separate).
- [Deterministic worker scheduling](hardware/worker-scheduling.md) (`M3dsWorkerPool` fixed-chunk jobs with serial fallback, host-tested and Azahar-tested for checksum determinism; the simulation tick remains single-threaded and physical timing is pending).
- [Gameplay parity harness](testing/parity-harness.md) (`M3dsParityState` + canonical scenario `starter_copper_defense_v1`, matching the fixture on host `-O0`/`-O2`, Azahar Old/New 3DS ARM11, and a physical New 3DS XL).
- [Hardware deployment & log streaming](hardware/deployment-and-logs.md) (`./dev.sh device` / `tools/device_deploy.py`, including `benchmark-report` checking `[MIN3DSTRY] MEM`, `[MIN3DSTRY] BENCH`, and `UPSTREAM_MEMORY` against `O3DS` 64 MiB / `N3DS` 124 MiB budgets; host-tested for SD staging and log tooling, hardware-tested for Wi-Fi deployment and log streaming on a New 3DS XL).
- [Physical verification runbook](hardware/verification-runbook.md) + `./dev.sh device evidence`: turns a captured `[MIN3DSTRY]` log into checked Markdown/JSON evidence (model/app-memory profile, loader/tile/save hashes, simulation parity, worker checksum, frame drops, memory budget, ROM SHA-256); host-tested, pending a physical run for HWT-06.
- [NDSP audio mixer prototype](audio/ndsp-mixer.md) (`M3dsAudioMixer` + `libctru` NDSP backend, host-tested via mock backend, 3DS-built via `./dev.sh build`, and missing-`dspfirm.cdc` fallback verified in Azahar `2126.2`; physical hardware playback with DSP firmware pending). [Upstream audio asset conversion](audio/asset-conversion.md) provides a pinned PCM16/provenance slice and a bounded [audio registry](../include/audio/audio_registry.h), [music-assets.md](audio/music-assets.md) (`tools/stage_music_assets.py`) stages all 16 pinned `.ogg` soundtrack tracks, and [music-streaming.md](audio/music-streaming.md) adds a double-buffered Tremor (`libvorbisidec`) NDSP streamer; the live client routes stock weather loop requests and fades through `SoundControl`. [The live weather replay](audio/ndsp-mixer.md#live-multiplayer-weather) exercises that route in Azahar’s no-DSP mode. [Audio events](../include/audio/audio_events.h) map nine logical audio IDs to mixer playback in the platform test harness.
- [Upstream v160.8 network framing & handshake](net/upstream-protocol.md) (`mindustry_net` Issue #31 wire-exact framing/handshake shim & test oracle paired with the reusable `libctru` `socInit` socket adapter `net_3ds.c`, host unit-tested, live-verified against unmodified `server-release.jar` v160.8, and 3DS-built via `./dev.sh build`; full `#44` TeaVM `NetClient` wiring and on-console Wi-Fi session pending).

Track toolchain builds, emulator boot, physical hardware boot, gameplay parity and upstream multiplayer independently. Record hardware model, build SHA and test scenario alongside measurements. Audit upstream and dependency licenses before importing code or assets.

## Portability research

The Java-to-native evaluation (issue #1) compares JVM hosting, ahead-of-time Java, transpilers and native reimplementation against the documented 3DS limits, and includes a reproducible host/ARM11 proof of concept. See [Java-to-native feasibility](research/java-to-native.md) for the recommendation, memory and cycle budgets, determinism/networking analysis and license audit. Its evidence is host-tested and cross-compiled only; it makes no emulator or hardware claim.
