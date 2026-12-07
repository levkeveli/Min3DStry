# Physical verification runbook

Status: **procedure**. Queued handoff cards: [hardware-test-queue.md](../hardware-test-queue.md). This page defines how a physical New 3DS run becomes checked evidence.
It does not claim any hardware result by itself; the capability ledger only moves when a captured log
passes [`tools/hw_evidence.py`](../../tools/hw_evidence.py) and is attached to a PR.

Emulator-only validation batches are recorded separately:
[2026-11-23](emulator-batch-2026-11-23.md),
[2026-11-24](emulator-batch-2026-11-24.md) and
[2026-11-24 batch 2](emulator-batch-2026-11-24b.md) (ten tasks each, both
Azahar profiles). These records do not prove physical-hardware behavior.

Captured so far: [Original 3DS XL smoke](evidence/old3ds-xl-a4a9a96.md),
[New 3DS XL sector run](evidence/new3ds-xl-de3e249.md), and
[New 3DS XL combined run](evidence/new3ds-xl-a328c70.md). The `a328c70` run
passed 12/12 over ~10 minutes (132 `BENCH` windows, `fps_min=29.92`,
`fps_max=59.84`, `p95_max=33.50`) and the operator confirmed the scene,
pan/zoom, lighting, pause/resume, HUD and minimap. The five-minute soak and the
New 3DS `factory_demo` FPS target are verified. Still **not verified**: full
campaign gameplay FPS on New 3DS, upstream audio clips/music (the
operator heard the UI tone, but all seven `AUDIO_EVENT`s were `clip=-1`), and
the touch-label layout (the zones respond, but the visible legend is outside
them; issue #364). Physical New 3DS evidence is required for completion.
Previous Original 3DS results are historical evidence.

## What a run can prove

| Evidence in the log | Capability it supports |
| --- | --- |
| `BUILD commit=<sha> dirty=0` | provenance for every row below (exact binary identity) |
| `HW:` tag, clock, L2, application memory, FIRM | `old-new-3ds-probe`, `memory-budget-runtime` |
| `STORAGE_ROUNDTRIP status=ok`, `SAVE_SLOT`, settings | `msav-map-save-compat`, `sd-storage` paths |
| `SECTOR_LOADER`/`SECTOR_ALLOC`/`SECTOR_TILE_STATE`/`SECTOR_PARITY` | embedded upstream `SaveIO` loader, `world-rows-bridge` |
| `PARITY ... hash=0x53a483c7` | `parity-test-harness` |
| `WORKERS ... match=1` | `threading-scheduling` |
| `FRAME ... drop=0` | draw/cull telemetry only; visual correctness and FPS need screenshots and a `BENCH` record |
| `BENCH fps=... p95_ms=...` | `>= 24 FPS` target (HWT-06) |
| `AUDIO backend=ndsp state=ready` | NDSP init and asset load only; audible output needs the HWT-04 listening report |
| Pad/touch interactions you perform | `touch-build-palette`, `hud-menus-minimap` |

Emulator output is **not** hardware evidence. `./dev.sh emu-test` stays the fast pre-flight.

## Playable native controls acceptance

Use the unified ARM11 `upstream-probe.3dsx` from the verified release
revision. Record the artifact URL, full commit SHA, ROM SHA-256 and physical
console model. Use an SD setup with the default launch path. Temporarily
move any `startup.txt`, `server-endpoint.txt`, `legacy-view.txt` and
`native-view.txt` overrides out of `sd:/3ds/min3dstry/`. Launch to the
title and use the normal menus in the
[native controls checklist](../hardware-test-queue.md#native-controls-acceptance).

Deploy the playable ROM over NetLoader or copy it onto the SD card.

```sh
./dev.sh device deploy --rom upstream-probe.3dsx --ip <3DS_IP>
```

Collect the two screen captures, operator observations and the raw SD
cadence log for this run. The [platform harness procedure](#platform-harness-procedure)
uses its own executable, controls and strict log parser.

### Linked gameplay frame cadence

In gameplay, press START, open **Advanced**, and set **Frame cadence**
to **On**.
An empty `sd:/3ds/min3dstry/linked-frame-perf.txt` file enables the same
sampler at startup for automated runs. Complete windows append to
`sd:/3ds/min3dstry/linked-frame-perf.log`. Start with a fresh log for
each test run. Keep `frame-perf.txt` disabled unless the renderer
breakdown is also needed.

Play a stock match in the World tab with continuously moving items, active
turrets and many enemies. Keep both world views visible. Capture a sustained
workload at 1x and 0.25x. `UPSTREAM_LINKED_PERF` reports 120 wall-clock frame
intervals from one zoom and game mode, including simulation and display
waits. `fps_milli` is frames per second times 1,000. `p95_us` and `max_us`
are frame intervals in microseconds. The record also reports minimum free
linear bytes and stock workload counts at the end of the window. The counts
cover the whole map. Record the high-load activity around the measured
camera separately.

Compare the worst sustained window with the 24 FPS target and report p95 and
maximum intervals. Captures from Azahar measure emulator pacing. Only physical
New 3DS and New 3DS XL captures count toward the hardware acceptance target.

Run `python3 tools/linked_performance.py path/to/linked-frame-perf.log` for per-mode
and per-zoom timing and memory summaries from the raw log. Sampled seconds
are the sum of the completed World timing windows. Workload columns are the highest counts
observed at window boundaries. The operator's hardware and workload
record is still needed for acceptance.

To check duration and the worst timing window at both required zooms in one
command, give it the two freshly recorded offline logs.

```sh
python3 tools/linked_performance.py --check-cadence linked-frame-1x.log linked-frame-025x.log
```

The check requires 300 sampled seconds at each zoom and at least 24 FPS in
every completed window. It rejects repeated timing traces copied into
multiple input files. The console model, workload, and continuity of each
run still come from the device and operator record.

For emulator pre-flight, use `tools/verify_native_linked_camera.py --pacing-only`.
The replay checks the timing records at 1× and 0.25× and checks that the
sampler excludes the Map and Status views. Use `--pacing-menu-only` with a fresh output directory to check the menu
toggle and compare the SD log with the emulator debug records. The optional
stock server runs the same pre-flight in live client mode.

### Repeatable high-load fixture

Generate a separate Glacier save with the unmodified v160.8 server.

```sh
python3 tools/prepare_linked_load_fixture.py \
  --server server-release.jar --output hardware-linked-load
```

The generator lays out stocked conveyor lanes, copper-fed Duos and recurring
Dagger waves around the core. The fixture uses a 25-second stock wave interval
and reduced enemy damage. The stock server reopens the save and checks it
every five seconds for five minutes. Each minute requires a sample with at
least 20 enemies and active turret projectiles together. Every sample requires
the core, all 15 Duos and at least 400 loaded conveyors. The generator prints
the save checksum after these stock-server checks pass.

The archived v160.8 stock-server run reached wave 13 and peaked at
50 enemies. All 60 samples retained 15 Duos and 539 loaded conveyors.
The five minutes had 8, 6, 7, 6, and 6 qualifying
combat samples out of 12 per minute. The save SHA-256 is
`f20375875de5436d706e22bdd7635debd487e9b2fc5e67f9554cd4a480f1dc05`.
[Exact Glacier save](evidence/linked-world-load/linked-load.msav) ·
[Stock server workload log](evidence/linked-world-load/stock-server.txt)

Use the generated `linked-load.msav` as a separate test save. Start following
the core area from the same fixture for each zoom and record the save hash
printed by the generator. Log the physical console model, camera, and
workload counts with the measured timing windows.

For an emulator pre-flight with this fixture, use
`tools/verify_native_linked_camera.py --workload-only --workload-zoom 0.25`
with a fresh output directory. This replay requires both SELECT+L presses and
a completed quarter-zoom window with the stock enemy, turret and belt load.

### Emulator pre-flight

The [ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47522039429)
used runtime revision `9c63ae0cd623f6b9e29128c9955864fc79750fe2` and ROM SHA-256
`BBB913FB5E6B8A3DDAD7732A5B8557EC8CE9867D5F037B0F77E89113F384A1E9`.
New 3DS Azahar completed both zoom windows in offline Ground Zero and
excluded the time spent in Map and Status. This fixture had zero enemies,
turrets and loaded belts. The 0.25× emulator view needed over 100 seconds
to finish a 120-frame window. The hardware target still requires a physical
high-load session.

| World zoom | Windows | Sampled seconds | Slowest window FPS | Worst p95 (ms) | Lowest free linear MiB |
| --- | ---: | ---: | ---: | ---: | ---: |
| 1× | 6 | 36.66 | 18.77 | 50.18 | 3.00 |
| 0.25× | 2 | 205.43 | 1.16 | 852.40 | 3.00 |

| 1× World | 0.25× World |
| --- | --- |
| ![Linked World on both screens at 1×](evidence/linked-frame-pacing/world-1x.png) | ![Linked World on both screens at 0.25×](evidence/linked-frame-pacing/world-quarter.png) |

### Glacier high-load emulator pre-flight

The archived Glacier fixture completed a 120-frame SD window at each zoom
in New 3DS Azahar. The [1x build](https://github.com/levkeveli/Min3DStry/actions/runs/47575657280)
used revision `b5f2669c`. The [0.25x ARM11 package](https://github.com/levkeveli/Min3DStry/actions/runs/47594830222)
used revision `6b0319c0c1b4a9cc56e86284068d9edb2a5a9b45` and ROM SHA-256
`899eb4675ac54683586c9f5650ef725e1c6376322737eadad6d1094bb8ddfe76`.
The native shoulder chord rendered the shared 80 by 48 tile view before
sampling. The test compared the recorded counters against the fixture's
enemy, turret and loaded-belt thresholds.

| World zoom | Enemies | Turrets | Loaded belts | Azahar FPS | p95 (ms) | Lowest free linear MiB |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 1x | 45 | 15 | 539 | 1.583 | 801.69 | 3.05 |
| 0.25x | 38 | 15 | 539 | 0.619 | 1621.48 | 3.05 |

[1x SD record](evidence/linked-world-load/emulator-sd-cadence.txt) and
[0.25x SD record](evidence/linked-world-load/emulator-quarter-sd-cadence.txt).
These timings are from Azahar. The physical New Nintendo 3DS 24 FPS
acceptance test is pending.

![Linked World at 0.25x during the loaded Glacier run](evidence/linked-world-load/emulator-quarter-world.png)

### SD cadence capture

The [New 3DS Azahar menu replay](https://github.com/levkeveli/Min3DStry/actions/runs/47530694427)
used runtime revision `85297cce977aef74632713cf1a3c9cf9c931d272` and ROM SHA-256
`c3e7b49cbdabf26b8c7e7dc2cef825b43b1aadd0378d57befd637cf264de3a98`.
The recorder started off. Enabling it in Advanced and returning to the
1× World view produced four complete SD records, all matching the emulator
debug log. Disabling it cleared the persistent flag and left the existing
records intact after gameplay resumed. The offline fixture had no enemies,
turrets, or loaded conveyors. This run verifies the recorder on ARM11.

![Frame cadence enabled in the lower Advanced panel](evidence/linked-frame-pacing/advanced-on.png)

The [raw SD capture](evidence/linked-frame-pacing/emulator-sd-records.txt)
contains 24.65 seconds of completed windows. Its slowest emulator window
was 19.25 FPS. Physical high-load measurements remain pending.

## Platform harness procedure

### 1. Build and record provenance

Use a build from a merged `main` commit (CI `3DS full build` artifact, or a local `./dev.sh build`).
Record the full SHA and the `.3dsx` SHA-256; the ingest tool hashes the ROM for you:

```bash
sha256sum build/min3dstry.3dsx
git rev-parse HEAD
```

The binary logs the commit it was built from (`BUILD commit=<sha> dirty=<0|1>`). The Makefile prefers
`M3DS_BUILD_COMMIT` (exported by `dev.sh build`), then `git rev-parse`, then a git-free reader
(`tools/git_head_sha.sh`) so container builds without a git package still get a real SHA. A build from
a dirty tree logs `dirty=1` and cannot be used as evidence.

For audio coverage build with the upstream assets:

```bash
UPSTREAM_MINDUSTRY=/path/to/Mindustry ./dev.sh build
```

### 2. Prepare the SD card

```text
sd:/3ds/min3dstry/min3dstry.3dsx      (optional if deploying over NetLoader)
sd:/3ds/min3dstry/min3dstry.smdh      (optional)
sd:/3ds/min3dstry/sector-serpulo-170.msav   (required for the canonical scenario)
```

`sector-serpulo-170.msav` is [`tests/fixtures/glacier-v13.msav`](../../tests/fixtures/glacier-v13.msav),
a real v160.8 save. Without it the loader logs `loaded=0` and the canonical checks cannot pass.
Keep `sd:/3ds/dspfirm.cdc` present if you want NDSP audio rather than the fallback backend.

### 3. Deploy and capture

1. Homebrew Launcher → **Y** (NetLoader) and note the console IP.
2. From the repo:

```bash
./dev.sh device deploy \
  --rom build/min3dstry.3dsx \
  --ip <3DS_IP> \
  --stream-logs \
  --log-out build/device-logs/hw-$(date +%Y%m%d-%H%M).log
```

`deploy` passes `m3ds-stream-logs`, so the app connects back to `3dslink` on TCP 17491 and streams its
records. Add devkitPro to `PATH` (or set `THREESLINK_BIN`) if `3dslink` is not found.

SD-only launches do not stream; they only give screenshots. Prefer NetLoader for evidence runs.

### 4. Exercise the app

- Boot: both screens render; bottom screen shows the console/HUD.
- Camera: D-pad pan, L/R zoom, Y reset, touch arrows and ±.
- Lighting: B toggles.
- Pause: A pauses/resumes; SELECT opens the menu; D-pad/touch select; A confirms; SELECT closes.
- Touch: bottom-screen palette rows.
- Audio build: UI click, turret shot, block place/break audible; X mutes.
- Stability: 5+ minutes, then START to quit.

Note anything that crashes, hangs, glitches, or lags; the log's last line is the useful clue.

### 5. Ingest the log

```bash
python3 tools/hw_evidence.py \
  --input build/device-logs/hw-YYYYMMDD-HHMM.log \
  --rom build/min3dstry.3dsx \
  --commit "$(git rev-parse HEAD)" \
  --target "New 3DS XL" \
  --profile new3ds \
  --scenario sector170 \
  --strict \
  --out docs/hardware/evidence/new3ds-<short-sha>.md
```

`--scenario smoke` drops the save-specific checks for a
console without the fixture. `--format json` emits the same data for automation; without `--out` the
record goes to stdout.

The tool exits `0` only when every required check matches and `1` otherwise (with `--strict`); `2`
means the log or ROM path is missing. The logged `BUILD` commit must match `--commit`, and `dirty=1`
fails: evidence has to come from a clean checkout of the commit you name. Builds older than the
provenance change have no `BUILD` record and need to be rebuilt. The record also carries the ROM
SHA-256 and every raw captured line, so a reviewer can re-run the tool on the same file.

### 6. Expected canonical values

| Record | New 3DS | Original 3DS |
| --- | --- | --- |
| `BUILD` | `commit=<12-char sha> dirty=0` | same |
| `HW:` tag / AppMem | `N3DS`, `124 MiB` | `O3DS`, `64 MiB` |
| `STORAGE_ROUNDTRIP` | `status=ok` | `status=ok` |
| `SAVE_SLOT` | `present=1 valid=1 version=13` | same |
| `SECTOR_LOADER` | `available=1 loaded=1 tiles=37500 buildings=2` | same |
| `SECTOR_ALLOC` | `hash=783fbd80e415dcd7` | same |
| `SECTOR_TILE_STATE` | `linked=2 hash=e35397041df8e5fe` | same |
| `SECTOR_PARITY` | `hash=3a375fd4f81c5680` | same |
| `PARITY` | `scenario=starter_copper_defense_v1 hash=0x53a483c7` | same |
| `WORKERS` | `match=1 checksum=0x4bb2b98d` | same |
| `FRAME` | `drop=0` | `drop=0` |
| `AUDIO` | `state=ready` with dspfirm | `state=ready` with dspfirm |

`AppMem` values come from the detected application-memory region, not the installed RAM. The match is
exact on purpose: Azahar reports `96 MiB` for both profiles, so an emulator capture can never pass as
hardware evidence. A physical console reporting a different value is a finding to investigate, not
something to relabel.

### 7. Attach and promote

Open a PR (or comment on #43) with:

- the generated `docs/hardware/evidence/<target>-<sha>.md`,
- the raw captured log under `docs/hardware/evidence/` or linked in the PR,
- the console details (model, region, firmware, Luma version, SD, dspfirm present),
- any screenshots.

Then record the physical result on the specific capabilities the log proves, and regenerate the gauges
with `python3 tools/port_progress.py --write-svg`. Keep the evidence file in the same PR so the change
is reviewable.

`docs/port-capabilities.json` keeps software and hardware separate since schema version 2:

```json
{
  "id": "hud-menus-minimap",
  "stage": "emulator-tested",
  "hardware": "verified",
  "hardware_evidence": ["docs/hardware/evidence/new3ds-xl-a328c70.md"]
}
```

- `stage` is the software ladder only: `planned`, `experimental`, `host-tested`, `emulator-tested`,
  `complete`. It drives `docs/progress-gauge.svg`.
- `hardware` is `verified` or `pending` per capability, backed by `hardware_evidence` files that the
  validator requires to exist. It drives the capability section of `docs/hardware-gauge.svg`.
- A physical run therefore never has to overwrite a software stage, and a software promotion never
  discards the physical record. `docs/hardware-test-queue.md` remains the place for the
  `HWT-01`…`HWT-06` run checklist.

## Limitations to state in the report

- Run results apply to the exact commit and `.3dsx` SHA-256 you captured.
- Temperature/thermal throttling and SD quality affect frame numbers; note them.
- `fallback_no_dsp` means the console lacks `sd:/3ds/dspfirm.cdc`; it is not a code regression.
- Cross-platform multiplayer is not verifiable until the live client networking path lands.
- One console per generation is enough for parity, but not for multiplayer or region coverage.
