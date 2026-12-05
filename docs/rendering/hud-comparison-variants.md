# HUD comparison variants A/B/C

Status: **Experimental** comparison branches; not merged. Each variant is an
independent, complete UI/HUD redesign of the playable pinned v160.8 unified
ROM (offline Ground Zero and the stock v160.8 server join), built on `main`.
The three-way comparison exists for visual selection only; every variant must
preserve gameplay, actions, controls accessibility, `.msav` saves and the stock
network protocol.

| Variant | Branch | Draft PR | Approach |
| --- | --- | --- | --- |
| A | `codex/native-gameplay-tabs` (Satixfied) | #908 | Native bottom-screen STATUS / WORLD / BUILD tabs with the stock data and the linked camera; world stays on top. |
| B | `t3/variant-b-hud-redesign` (this branch) | "HUD comparison B" | "Signal deck": readable command deck on the **top** screen (status strip, unit card with health/ammo bars, framed status column, core-item card, boss bar, centered menu/pause cards) and a restyled, framed **bottom** touch deck with the same palette. |
| C | `t3/variant-c-hud-redesign` | (separate draft PR) | Independent third approach. |

## Variant B: the "signal deck"

Distinctive visual approach: a near-black instrument theme with one amber
accent (stock `Pal.accent` `250,213,107`) used for every selected/active state,
red (`241,117,97`) for removal and quit confirmation, thin `65,74,88` frames
around every card, and an amber top edge on each card. All text uses the stock
v160.8 font and all icons are the stock item/block sprites already packaged in
the ROM; no new assets are introduced.

Top screen (400x240, world stays fully visible underneath):

- full-width status strip (`y 0..26`): wave/timer left, urgent notification or
  first objective center, sector/map right;
- unit card (`4,30 132x60`): unit name, health bar, ammo bar, numeric stats;
- framed status column (`x=8`, below the unit card): the stock
  `HudFragment`-ordered status rows (wave, enemies, timer, health/ammo,
  copper) with their stock icons;
- core-item card (`264,68`): stock core block name plus item icons with counts
  in two columns;
- guardian bar (`60,212 280x22`): framed, red health fill;
- menus (title, pause, settings, pickers): one centered framed card with an
  amber header edge and an amber marker on the selected row.

Bottom screen (320x240, touch deck): the proven hit geometry is kept (asserted
by the pixel probes in `tools/verify_upstream_live_net.py`), so all existing
touch mappings and tests stay valid. The deck is restyled in
`research/upstream-runtime/arm11/m3ds_terrain_renderer.c` (`deck_button`):
every shortcut, rail, catalog-row and help button gets a 1px frame, active
controls get an amber top edge, the selected catalog row gets an amber marker,
shortcut targets grow from 39 to 43 px tall, and the world-touch grid gets
amber corner ticks. All targets stay >= 24 px.

Implementation files:

- `research/upstream-runtime/src/network-render/java/UpstreamHudDeck.java` —
  the deck renderer plus pure color/layout helpers (shared by the offline app
  and the live network probe, so both playable paths match);
- `research/upstream-runtime/src/terrain/java/UpstreamHudTarget.java` — the
  native HUD surface interface implemented by the Citro2D probe and by host
  mocks;
- `research/upstream-runtime/src/singleplayer/java/UpstreamSinglePlayerApp.java`
  and `research/upstream-runtime/src/network-render/java/UpstreamRenderedNetworkProbe.java`
  — draw calls switched to the deck (all existing `UPSTREAM_*` telemetry lines
  are unchanged);
- `research/upstream-runtime/arm11/m3ds_terrain_renderer.c` — bottom deck
  restyle (`deck_button`, grid corner ticks);
- `research/upstream-runtime/src/network-render/host/UpstreamHudDeckReference.java`
  — JVM host test (`gradle -Pprobe=unified runHudDeckJvm`) asserting color
  packing, layout invariants and the draw-call sequence of every deck
  component against a recording mock;
- `tools/verify_hud_variant_b.py` — Azahar New 3DS capture of the comparison
  scenes plus RPC frame timings.

## Evidence

Captured on Azahar `2126.2` New 3DS mode (`is_new_3ds=true`, AppImage
SHA-256 `af037f8b775198f636b14bcfe63fb401b02246ebfefe1025bb905ce042556960`)
with the unified ROM built from this branch at head `8a0ca69f`:

- tested ROM: `build/variant-b-arm11/upstream-probe.3dsx` in worktree
  `/home/levy/.t3/worktrees/3ds-mindustry/t3-22378926-e95c3ea6fb349ea2`
- ROM SHA-256: `1ee714e339d33e5c48752cdb6c8eb9250d4b35158e5fd1f0405d4bcac7ec1212`

Screenshots are 400x480 dual-screen PNGs under
[evidence/hud-variant-b/](evidence/hud-variant-b/); per-scene RPC perf stats
and frame timings are in
[evidence/hud-variant-b/hud-variant-b-report.json](evidence/hud-variant-b/hud-variant-b-report.json),
with the raw `UPSTREAM_*` telemetry in
[evidence/hud-variant-b/new3ds-frame-timings.log](evidence/hud-variant-b/new3ds-frame-timings.log).

| Scene | Screenshot | Azahar `game_fps` (avg) | frame ms (avg) |
| --- | --- | --- | --- |
| Title | [new3ds-title.png](evidence/hud-variant-b/new3ds-title.png) | 59.453 (56.63..62.28) | 16.82 |
| Ground Zero idle | [new3ds-ground-zero-idle.png](evidence/hud-variant-b/new3ds-ground-zero-idle.png) | 8.877 (8.52..9.59) | 112.66 |
| Build catalog open | [new3ds-build-catalog.png](evidence/hud-variant-b/new3ds-build-catalog.png) | sampled in report | — |
| Build selected | [new3ds-build-selected.png](evidence/hud-variant-b/new3ds-build-selected.png) | sampled in report | — |
| Pause menu | [new3ds-pause.png](evidence/hud-variant-b/new3ds-pause.png) | sampled in report | — |
| Stock v160.8 server join (Glacier) | [new3ds-server-join.png](evidence/hud-variant-b/new3ds-server-join.png) | 5.052 | 197.93 |

Exact commands (run from the repo root of the branch worktree):

```bash
# TeaVM C generation + JVM host tests for the unified probe
GRADLE_BIN=~/.gradle/wrapper/dists/gradle-9.3.1-bin/*/gradle-9.3.1/bin/gradle
"$GRADLE_BIN" -p research/upstream-runtime --no-daemon --console=plain \
  -PupstreamCheckout=/mnt/levyrdisk/min3ds-actions-arm11/upstream-cache/Mindustry-v160.8 \
  -PreferenceJar=/mnt/levyrdisk/min3ds-actions-arm11/upstream-cache/server-release-v160.8.jar \
  -ParcCheckout=/mnt/levyrdisk/min3ds-actions-arm11/upstream-cache/Arc-7445105c \
  -Pprobe=unified runHudDeckJvm generateC

# ARM11 ROM (devkitARM docker image pinned by sha256 in CI)
docker run --rm -u "$(id -u):$(id -g)" -v "$PWD:/work" -w /work \
  -e M3DS_RELAX_POINTER_TYPES=1 devkitpro/devkitarm:latest \
  bash research/upstream-runtime/arm11/build.sh \
    research/upstream-runtime/build/generated/teavm/c \
    build/variant-b-arm11 --unified build/smoke-assets
sha256sum build/variant-b-arm11/upstream-probe.3dsx

# Scene captures + frame timings (New 3DS Azahar 2126.2, RPC perf stats)
AZAHAR_BIN=$PWD/build/azahar-extract/squashfs-root/AppRun \
XDG_CONFIG_HOME=$PWD/build/azahar-config XDG_DATA_HOME=$PWD/build/azahar-data \
xvfb-run -a python3 tools/verify_hud_variant_b.py \
  --rom build/variant-b-arm11/upstream-probe.3dsx \
  --server /mnt/levyrdisk/min3ds-actions-arm11/upstream-cache/server-release-v160.8.jar \
  --output-dir build/hud-variant-b --timeout 240

# Gameplay / save / protocol regression on the same ROM
xvfb-run -a python3 tools/verify_upstream_singleplayer.py --rom build/variant-b-arm11/upstream-probe.3dsx \
  --output-dir build/variant-b-sp --verify-database --model new3ds   # PASS
xvfb-run -a python3 tools/verify_upstream_live_net.py --rom build/variant-b-arm11/upstream-probe.3dsx \
  --server /mnt/levyrdisk/min3ds-actions-arm11/upstream-cache/server-release-v160.8.jar \
  --azahar "$AZAHAR_BIN" --controls --controls-replay --unified-boot --model new3ds  # PASS

./dev.sh test   # PASS (host + bootstrap checks)
```

Verification status: `./dev.sh test` passes; `runHudDeckJvm` prints
`UPSTREAM_HUD_DECK_VARIANT_B ok ...`; the offline Ground Zero slice
(movement, mining, conveyor build, pause/resume, wave, `.msav` save and
reload) passes on this ROM, and the stock v160.8 server join with scripted
D-pad/Circle-Pad controls, `runwave` and START disconnect passes
(`UPSTREAM_LIVE_CONTROLS_STATE wave=2`). All six comparison scenes were
captured in New 3DS Azahar mode.

**Not verified:** physical New 3DS frame times and the 24 FPS hardware
target (emulator `game_fps` above is not hardware FPS and this host is
shared; the hardware queue in
[docs/hardware-test-queue.md](../hardware-test-queue.md) remains the
authoritative target), physical touch feel of the restyled deck, audio
listening, and the variant-A/variant-C visual comparison itself (separate
branches/PRs).
