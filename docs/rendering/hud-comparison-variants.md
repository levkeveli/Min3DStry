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

Captured on Azahar `2126.2` New 3DS mode (`is_new_3ds=true`) with the unified
ROM built from this branch. Screenshots are 400x480 dual-screen PNGs under
[evidence/hud-variant-b/](evidence/hud-variant-b/); per-scene RPC perf stats
and frame timings are in
[evidence/hud-variant-b/hud-variant-b-report.json](evidence/hud-variant-b/hud-variant-b-report.json).

| Scene | Screenshot |
| --- | --- |
| Title | [new3ds-title.png](evidence/hud-variant-b/new3ds-title.png) |
| Ground Zero idle | [new3ds-ground-zero-idle.png](evidence/hud-variant-b/new3ds-ground-zero-idle.png) |
| Build catalog (selection) | [new3ds-build-catalog.png](evidence/hud-variant-b/new3ds-build-catalog.png) |
| Build selected | [new3ds-build-selected.png](evidence/hud-variant-b/new3ds-build-selected.png) |
| Pause menu | [new3ds-pause.png](evidence/hud-variant-b/new3ds-pause.png) |
| Stock server join (v160.8 `server-release.jar`, Glacier) | [new3ds-server-join.png](evidence/hud-variant-b/new3ds-server-join.png) |

Exact commands, the tested ROM path and SHA-256, frame timings and the
unverified cases are listed in the PR body of the "HUD comparison B" draft PR.
Emulator FPS is not hardware FPS; the physical New 3DS 24 FPS target remains
tracked separately in [docs/hardware-test-queue.md](../hardware-test-queue.md).
