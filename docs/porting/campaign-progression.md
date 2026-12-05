# Campaign Progression & Tech-Tree Persistence Baseline (Issue #41)

**Emulator-tested.** The graphical offline app resumes original PC sector
saves, starts the Serpulo and Erekir campaigns, and persists stock research
and capture progress. The [graphical gameplay verification](../gameplay/offline-singleplayer.md)
records the individual scenarios. The broader campaign interface and
progression matrix remain under [#41](https://github.com/levkeveli/Min3DStry/issues/41).

## Original campaign planet meshes

The planet-map work in [#693](https://github.com/levkeveli/Min3DStry/issues/693)
uses the mesh loaders configured by Mindustry v160.8 for Serpulo and Erekir.
The host exporter invokes those loaders from the unmodified desktop JAR.
It supplies Arc's headless GL object for buffer handles and keeps the original
positions, float normals, packed color and emissive attributes, and unsigned
16-bit triangle indices. Stock ContentLoader reads the bundled block palette.

```sh
mkdir -p build/planet-mesh-reference/classes
javac -cp "$DESKTOP_JAR" -d build/planet-mesh-reference/classes tools/UpstreamCampaignPlanetMeshes.java
java -cp "build/planet-mesh-reference/classes:$DESKTOP_JAR" \
  UpstreamCampaignPlanetMeshes build/planet-mesh-reference/data
```

Each generated file has a four-byte `M3PM` signature, four little-endian
32-bit values (format version 1, float stride, vertex count and index count),
then the original vertex words followed by the original 16-bit index words.
Two independent clean-state JVM runs on the checksum-pinned desktop release
produced these byte-identical results.

| Planet | Vertices | Indices | SHA-256 |
| --- | ---: | ---: | --- |
| Serpulo | 43,740 | 87,468 | `86f8de68d03357c80e2e5d868798218ab8cf2863bf81e4e3f7ac51bb3f7d032e` |
| Erekir | 14,580 | 29,148 | `fe8a1ef5e0a042f402261b27e967f2fac1d24190a6e1405bab4273f47220a892` |

The solar-system work in [#721](https://github.com/levkeveli/Min3DStry/issues/721)
exports the stock visible hierarchy rooted at the Sun. The same desktop JAR
supplies the Sun and the Gier, Notva, and Verilus asteroid meshes. Asteroid
parts retain the translations from stock `MatMesh`. The exporter joins their
vertex and index buffers into one mesh per body. Tantros is hidden by the
stock visibility rule. The Serpulo and Erekir mesh files and Serpulo surface
sample file match the earlier exports byte for byte.

The reference captures the stock surfaces at a fresh campaign state.
The campaign selector opens the globe with X. The Circle Pad or D-pad
orbits the globe, the bottom screen moves the cursor, the C-Stick changes
zoom, and Y switches between Serpulo and Erekir. A previews a sector with the
stock selection outline and confirms through its existing launch or resume
path. B dismisses the preview or returns to the sector list.

Press X from a globe to open the solar-system overview. The view uses
the stock Universe positions and PlanetRenderer orbit geometry. Use Left
and Right to choose a landable campaign planet or tap its position on the
bottom-screen view coordinates. The C-Stick controls zoom, A opens the
chosen globe, and B returns to the previous globe.

Serpulo and Erekir use their two stock `HexSkyMesh` layers in the
overview. The exporter stores each layer in the same `M3PM` format and
writes its original rotation speed to a versioned `M3PC` manifest.
Citro3D applies the pinned cloud shader's vertex lighting and alpha.
The focused globe keeps the stock hidden-cloud rule for the selected
planet at full sector-overlay opacity.

The stock JVM reference checks the six visible bodies, two selectable
planets, 742 orbit segments, touch selection by projected position and
all four cloud speeds. The New 3DS replay checks the rendered Sun and
cloud draw submissions, selects Erekir through the overview, and launches
The Onset through the original sector route.

The unified ROMFS stages all six original 1024×1024 campaign skybox PNGs
from the checksum-verified v160.8 desktop archive. The face names and
pixel data are preserved under `cubemaps/stars`, matching Arc's stock
cubemap lookup. The campaign renderer uses the globe and overview
camera orientation to sample the original pixels before drawing the
planet meshes. It decodes one face at a time and reuses the 400×240
image while orientation and field of view stay fixed. Host checks
exercise both axes of all six faces, direction scaling, and edge
clamping. The New 3DS replay requires a skybox draw submission and
compares overview screenshot pixels with the pinned PNGs sampled
through the stock Arc camera.

The native atmosphere reference translates v160.8's
`core/assets/shaders/atmosphere.frag` with the original three samples
for both optical depth and in-scattering. The host test evaluates the
real Serpulo and Erekir radii and colors on daylight, night, rim, and
overview rays. The CPU raster produces the per-pixel additive RGB contribution.
The mesh exporter stages the original `MeshBuilder.buildHex(Color.white, 2, 1.5f)`
proxy with its 540 vertices and 1,068 indices. The projection clips the
original triangles at the near plane before dividing by W, preserving
the mesh depth and aligning the texture UVs to framebuffer pixels.
Citro3D samples the scattering raster on the stock proxy and blends it
additively against the planet depth buffer, with depth writes disabled.
The focused globes and the overview use each world's stock atmosphere
settings. The New 3DS replay requires submissions for Serpulo and Erekir.
Held globe rotation uses frame time to maintain the normal 60 Hz turn rate.

The [New 3DS Azahar replay at `65ed770`](https://github.com/levkeveli/Min3DStry/actions/runs/45757621698)
held the D-pad across Serpulo sectors 170, 63, 179 and 16. The overview
screenshot matched 14 of 16 pinned skybox samples. The replay captured
both atmospheres, selected Erekir, rendered The Onset at 512×512, and
saved the sector. Unmodified Java v160.8 reopened its save and settings.

The [integrated New 3DS replay at `435c1af`](https://github.com/levkeveli/Min3DStry/actions/runs/46043573487/artifacts/15223044459)
repeated the 14-of-16 skybox sample match and the Erekir launch and stock
save readback. Its captures show the solar-system overview, the Erekir
atmosphere, and the selected 512×512 Onset sector.

The stock JVM reference confirms that the projected mesh centers and
`Planet.getSector` agree for Ground Zero and The Onset. It also exercises
rotation to Serpulo 16, camera zoom, and a miss outside the globe.

The globe draws lock shading, base and preset outlines, the alternate hidden
preset marker, and the hovered sector's fill and raised wall. The port uses
v160.8's `PlanetDialog` look-mode rules and stock colors, and takes the
coordinates from `Sector.tile`. The JVM comparison records the triangles
emitted by stock `Planet.fill`, `Planet.drawSelection` and `Planet.drawBorders`
and compares their positions and colors with the handheld batch for both
planets. The New 3DS replay checks both overlay submissions and captures
both planets before launching The Onset. The grid draws the original
`PlanetGrid` edges at the stock outline radius. It uses the cursor smoothing
from `Planet.renderSectors` and samples the stock fragment shader's distance
falloff along one-pixel PICA triangles. The stock JVM reference checks the
grid width, depth, and color under 540 camera and cursor positions per
planet. Launch routes, shield connections and invasion threats use the
stock sector relationships and the quadratic curves from `Planet.drawArcLine`.
The host reference compares the curve triangles and animated colors against
the stock vertex strip for all three styles. Selecting a sector with a base
also displays its stock export and import routes. The reference compares
both route colors and their centerlines against `Planet.drawArc`.
The [initial New 3DS replay](https://github.com/levkeveli/Min3DStry/actions/runs/45712720590/artifacts/15069727335)
drew Serpulo, changed its hovered sector, switched to Erekir, generated the
original 512×512 The Onset sector, and wrote its stock save. The follow-up
replay waits for a settled frame before capturing each globe and the preview.
Serpulo refreshes terrain colors and emissive values after campaign state
changes. The build exports the original mesh generator's 7,292 face samples.
The handheld evaluates the same generator over those samples and updates all
43,740 indexed vertices. The JVM test compares every packed color against a
full stock rebuild after adding a lit base. The New 3DS replay imports a
lit Ground Zero save and settings written by the unmodified v160.8 server.
It checks the recolored frame before switching to Erekir and launching
The Onset. Sector markers use the original content atlas and glyphs rasterized
with v160.8's Arc FreeType parameters. The handheld projects them onto the
stock sector planes with the saved content icon, warning, lock and preset
rules. The replay exercises a copper marker saved by stock v160.8. The wider
solar-system view remains open.

The unified globe build reserves an 8 MiB linear heap for stock mesh, overlay,
and marker vertex buffers alongside Citro2D. The [first 8 MiB replay](https://github.com/levkeveli/Min3DStry/actions/runs/45719661381/artifacts/15071829909)
submitted Serpulo's stock overlays, grid and updated terrain colors. It also
drew the lock and warning glyphs. The captured-sector fixture exercises the
saved copper marker with the stock attack warning inactive. The earlier 4 MiB build loaded
the Serpulo mesh but could not complete the overlay draw. The replay records
the heap reservation and the submitted overlay and marker batches.

The [grouped New 3DS replay](https://github.com/levkeveli/Min3DStry/actions/runs/45722953952/artifacts/15074382681)
at `1c89e93` captured both planets and the selected Erekir sector. It rotated
across original numbered Serpulo sectors, drew the saved copper marker and
the updated Serpulo surface, then launched and saved the original 512 by 512
Onset sector. The unmodified v160.8 Java release reopened that exact
`sector-erekir-10.msav` and its settings and checked the stock sector ID,
dimensions, game rules and Core Bastion.

## 1:1 Upstream Mandate

Per [AGENTS.md](../../AGENTS.md) and [the upstream port plan](../upstream-port.md), Min3DStry preserves exact 1:1 compatibility with unmodified Java PC Mindustry `v160.8` rather than introducing custom save schemas or progression subsets:

- **Pinned Mindustry revision:** `19a0f40d44514f4802a8b79770456e7e32e34da0` (`v160.8`)
- **Pinned Arc revision:** `7445105cd2683daf5b9ac7033ebb07265d3e814d`
- **Verified `server-release.jar` SHA-256:** `faeaf247a8b622de940181a96cb21cb20692d3c3da4e8ac3f79cb4af5059aa6c`

All campaign unlocks, research progress, sector metadata, and sector world saves MUST use upstream's native `Core.settings` (`settings.bin`), `JsonIO.json` serialization, and `.msav` slot naming.

## Upstream Persistence Key Schemas

Verified directly against `mindustry` and `arc` classes in pinned `v160.8`:

| State | `Core.settings` / File Key | Upstream Mechanism |
| --- | --- | --- |
| Content unlock flag | `<content.name>-unlocked` (`boolean`) | Read at `UnlockableContent.java:94`; written by `unlock()` (`251-259`), `quietUnlock()` (`262-267`), and `clearUnlock()` (`292-297`). |
| Tech-node research progress | `req-<content.name>-<item.name>` (`int`) | Loaded in `TechTree.TechNode.setupRequirements` (`TechTree.java:172-180`); saved by `TechNode.save()`; zeroed and saved by `TechNode.reset()`. |
| Sector metadata (`SectorInfo`) | `<planet.name>-s-<sector.id>-info` (JSON) | Serialized/deserialized in `Sector.saveInfo()` (`101-103`) and `Sector.loadInfo()` (`105-117`) via `Core.settings.putJson` / `getJson(..., SectorInfo::new)`; cleared by `Sector.clearInfo()` (`120-123`). Migrates legacy `Blocks.water` entries to `Liquids.water`. |
| Sector world save slot naming | `sector-<planet.name>-<sector.id>.msav` | Slot path resolved via `Saves.getSectorFile(sector)` (`Saves.java:249-251`); baseline checks slot naming/resolution and `SaveSlot` attachment only (full `.msav` read/write round-trips are verified separately by `UpstreamSaveBaseline.java`). |
| Settings store & backups | `settings.bin`, `settings_backup.bin` (plus `settings_backups/` in `arc.Settings`) | Handled by `arc.Settings.loadValues()` (`Core.settings`); baseline exercises `settings_backup.bin` recovery and corrupt-all fallback. |

### Critical Upstream Initialization & Remapping Details

1. **Mandatory `JsonIO.json` binding:** `Vars.loadSettings()` binds `Core.settings.setJson(JsonIO.json)` before `Sector.saveInfo()` or `Sector.loadInfo()` runs. Calling `SectorInfo` JSON serialization without `JsonIO.json` causes recursive reflection over `Block`/`TechNode` references and triggers a `StackOverflowError`. On headless/server harness runs where desktop resource bundles (`bundles/bundle`) are absent, initialize `Core.settings.setJson(JsonIO.json)` and `Core.settings.load()` directly.
2. **Sector preset ID remapping (`SectorPreset.initialize()`):** `SectorPreset` preserves `originalPosition` (`15` for `SectorPresets.groundZero`, `86` for `SectorPresets.frozenForest`) while remapping `sector` via `planet.getData().presets` (`SectorPreset.java:81-102`). Under pinned `v160.8` Serpulo (`375` tech nodes across `2` roots, `95` sectors):
   - `groundZero`: `originalPosition = 15` -> Serpulo `sector.id = 170` (`alwaysUnlocked = true`).
   - `frozenForest`: `originalPosition = 86` -> Serpulo `sector.id = 64` (`parent = groundZero`; unlock objectives (`SerpuloTechTree.java:450-455`) include `Objectives.SectorComplete(groundZero)`, `Objectives.Research(junction)`, and `Objectives.Research(router)`).
3. **Backup & corruption resilience (`arc.Settings.loadValues()`):**
   - A clean `settings.bin` load copies the file to `settings_backup.bin`.
   - If `settings.bin` is truncated or corrupt, `loadValues()` falls back to `settings_backups/` and `settings_backup.bin`.
   - If both `settings.bin` and all backups are corrupt or absent, `loadValues()` catches the failure and initializes empty defaults rather than crashing startup.

## Host Verification Baseline

Two host harnesses in [research/upstream-runtime/host/](../../research/upstream-runtime/host/README.md) run in CI (`progression-baseline` job in [upstream-arm11-smoke.yml](../../.github/workflows/upstream-arm11-smoke.yml)) against the pinned `v160.8` `server-release.jar`:

- **`UpstreamProgressionBaseline.java`** verifies the deterministic full catalog counts and SHA-256 manifest:
  ```text
  UPSTREAM_PROGRESSION tech_nodes=375 tech_roots=2 sectors=95 manifest_sha256=4a61e8b260eb4f698ed128eb6654e2fa61f295f64d29b44c7638c7b8dda2bd4a
  ```
- **`UpstreamCampaignPersistenceBaseline.java`** verifies initial locked/unlocked state, sector `.msav` slot naming/resolution (`sector-serpulo-170.msav` via `Saves.getSectorFile(sector)` and `SaveSlot` attachment, rather than a full `.msav` world save round-trip covered by `UpstreamSaveBaseline.java`), real `settings.bin` round-trip persistence (unlocks, partial `TechNode` item requirements `50/100`, captured `SectorInfo`, and `frozenForest` objective completion), legacy `Blocks.water -> Liquids.water` migration, `TechNode.reset()`, `settings_backup.bin` recovery from corrupt `settings.bin`, and clean default fallback when all backups are corrupt:
  ```text
  UPSTREAM_CAMPAIGN_INIT root=groundZero(id=170,unlocked=true) frozenForest(id=64,locked=true,objComplete=false) conveyorLocked=true junctionLocked=true routerLocked=true
  UPSTREAM_CAMPAIGN_RELOAD settings_bytes=204 conveyorUnlocked=true junctionUnlocked=true routerLocked=true routerProgress=50/100 groundZeroCaptured=true frozenForestObjComplete=true
  UPSTREAM_CAMPAIGN_RESILIENCE waterMigrated=true resetOk=true backupRecovered=true corruptHandled=true
  UPSTREAM_CAMPAIGN_PASS tech_nodes=375 sectors=95
  ```

## ARM11 Arc Settings Round-Trip

`-Pprobe=campaign-settings` compiles the real Arc `Settings` class and drives
`settings.bin` through the TeaVM/libctru file adapter:

```sh
gradle -PupstreamCheckout=/path/to/Mindustry \
  -PreferenceJar=/path/to/server-release.jar \
  -ParcCheckout=/path/to/Arc -Pprobe=campaign-settings runProbeJvm
bash research/upstream-runtime/arm11/build.sh \
  build/generated/teavm/c build/probe-3ds-campaign-settings
```

JVM and ARM11/Azahar both emit:

```text
UPSTREAM_CAMPAIGN_SETTINGS path=live bytes=112 int=12345 string=ok campaign=unlocked:conveyor,research:50 reload=ok
```

On 3DS the probe uses the live `/3ds/min3dstry` directory, snapshots any
existing `settings.bin`/`settings_backup.bin`/`settings_backups`, reruns the
round-trip (including upstream `conveyor-unlocked` and `req-conveyor-copper` keys), then restores or removes the saved state. On the JVM it uses a
temporary directory and reports `path=tmp`. It does not leave probe values in
live settings. Azahar `2126.2` verified `path=live` on both New and Old 3DS
profiles; the `.3dsx` build uses the pinned devkitARM image.

## ARM11 Sector Slot Round-Trip

`-Pprobe=campaign-sector` reuses the upstream world save/load path and writes
the real sector slot name `sector-serpulo-170.msav` on the target filesystem,
then reloads it:

```sh
gradle -PupstreamCheckout=/path/to/Mindustry \
  -PreferenceJar=/path/to/server-release.jar \
  -ParcCheckout=/path/to/Arc -Pprobe=campaign-sector \
  runProbeJvm "--args=/path/glacier.msav /path/glacier-v13.msav /path/sector-serpulo-170.msav"
```

JVM and ARM11/Azahar report:

```text
UPSTREAM_CAMPAIGN_SECTOR slot=sector-serpulo-170.msav bytes=11072 version=13 marker=ok
```

The probe deletes the slot after verifying it; Azahar `2126.2` New and Old
profiles both reported the line and left no `sector-serpulo-170.msav` behind.
The `.3dsx` is built by the `world-roundtrip` CI job's pinned devkitARM step.

## ARM11 Campaign Content Unlock State

`-Pprobe=campaign-content` loads upstream content with campaign unlock keys
already present in `settings.bin`, then checks the real `UnlockableContent`
state:

```sh
gradle -PupstreamCheckout=/path/to/Mindustry \
  -PreferenceJar=/path/to/server-release.jar \
  -ParcCheckout=/path/to/Arc -Pprobe=campaign-content runProbeJvm
```

JVM and ARM11/Azahar report:

```text
UPSTREAM_CAMPAIGN_CONTENT path=live lockedBefore=ok conveyorUnlocked=true key=conveyor-unlocked research=50 reload=ok blocks=447
```

The probe first runs the upstream `ContentLoader` (`createBaseContent`/`init`)
with empty settings and verifies conveyor is locked, writes the upstream
`conveyor-unlocked` and `req-conveyor-copper` keys through Arc `Settings`, then
reloads a fresh `Settings` instance from `settings.bin` and rebuilds content.
It verifies `Blocks.conveyor.unlocked()` plus the research value only after the
reload. On 3DS it targets the live `/3ds/min3dstry` directory and restores or
removes the prior settings state.
Azahar `2126.2` New and Old profiles both reported `path=live ... blocks=447`
and left no `settings.bin` behind.

## ARM11 Research Requirement State

`-Pprobe=campaign-research` reloads the upstream research keys from
`settings.bin` and verifies the Serpulo tech tree:

```sh
gradle -PupstreamCheckout=/path/to/Mindustry \
  -PreferenceJar=/path/to/server-release.jar \
  -ParcCheckout=/path/to/Arc -Pprobe=campaign-research runProbeJvm
```

JVM and ARM11/Azahar report:

```text
UPSTREAM_CAMPAIGN_RESEARCH path=live root=serpulo node=conveyor copper=50 lockedBefore=ok reload=ok blocks=447
```

The probe loads content once with empty settings (copper requirement `0`),
persists `req-conveyor-copper=50`, reloads a fresh `Settings` from
`settings.bin`, rebuilds content, and asserts the conveyor `TechNode` is under
the Serpulo root with `finishedRequirements` copper `50`. On 3DS it targets the
live `/3ds/min3dstry` directory and restores or removes the prior settings
state. Azahar `2126.2` New and Old profiles both reported `path=live`.

## ARM11 Campaign Slot Metadata

`-Pprobe=campaign-slot-meta` writes the real ground-zero sector slot and
reloads its upstream metadata:

```sh
gradle -PupstreamCheckout=/path/to/Mindustry \
  -PreferenceJar=/path/to/server-release.jar \
  -ParcCheckout=/path/to/Arc -Pprobe=campaign-slot-meta \
  runProbeJvm "--args=/path/glacier.msav /path/sector-serpulo-15.msav"
```

JVM and ARM11/Azahar report:

```text
UPSTREAM_CAMPAIGN_SLOT_META slot=sector-serpulo-15.msav bytes=11034 version=13 preset=groundZero wave=1 size=150x250 meta=ok
```

The probe sets `Vars.state.rules.sector` to `SectorPresets.groundZero.sector`,
writes `sector-serpulo-15.msav` through `SaveIO`, and verifies the `MSAV`
header/version plus `SaveMeta` tags (`sectorPreset=groundZero`, `wave=1`,
`width=150`, `height=250`) and `SaveIO.isSaveValid`. On 3DS it targets the live
`/3ds/min3dstry` directory and deletes the slot after verification. Azahar
`2126.2` New and Old profiles both reported the marker.

## ARM11 SectorInfo JSON Round-Trip

`-Pprobe=campaign-sector-info` persists and reloads the upstream
`serpulo-s-170-info` settings key with a TeaVM `ReflectionPolicy`:

```sh
gradle -PupstreamCheckout=/path/to/Mindustry \
  -PreferenceJar=/path/to/server-release.jar \
  -ParcCheckout=/path/to/Arc -Pprobe=campaign-sector-info runProbeJvm
```

JVM and ARM11/Azahar report:

```text
UPSTREAM_CAMPAIGN_SECTOR_INFO path=live key=serpulo-s-170-info api=ok captured=ok wave=7 items=250:75 core=coreShard resource=copper-wall reload=ok clear=ok blocks=447
```

The probe sets `Sector.info` for ground-zero sector 170 and calls the real
upstream `Sector.saveInfo()`, reloads a fresh `Settings` from `settings.bin`,
then calls `Sector.loadInfo()` and verifies `wasCaptured`, `wave`,
`storageCapacity`, `name`, the copper/lead `ItemSeq`, the `coreShard` core
block, and the copper-wall resource. It also exercises `Sector.setName()` and
`Sector.clearInfo()`, asserting the settings key and struct reset. `Core.settings` is bound to `JsonIO.json`
so the block/resource fields use the upstream content serializers. TeaVM needs
`SectorInfoReflectionPolicy` to expose `SectorInfo` fields to Arc's JSON
reader; `bestCoreType` is nulled for this scalar/items round-trip. On 3DS the
probe targets live `/3ds/min3dstry` and restores or removes the prior settings.
Azahar `2126.2` New and Old profiles both reported `path=live`.

## ARM11 Planet Last-Sector Routing

`-Pprobe=campaign-planet` verifies the upstream planet last-sector setting:

```sh
gradle -PupstreamCheckout=/path/to/Mindustry \
  -PreferenceJar=/path/to/server-release.jar \
  -ParcCheckout=/path/to/Arc -Pprobe=campaign-planet runProbeJvm
```

JVM reports:

```text
UPSTREAM_CAMPAIGN_PLANET path=tmp planet=serpulo sector=86 preset=frozenForest lastSector=86 reload=ok sectors=272
```

ARM11/Azahar reports the same marker with the live path:

```text
UPSTREAM_CAMPAIGN_PLANET path=live planet=serpulo sector=86 preset=frozenForest lastSector=86 reload=ok sectors=272
```

The probe initializes the real `Planets.serpulo` sectors and `SectorPresets`,
calls `Planets.serpulo.setLastSector` for frozen forest (86, deliberately not
the start sector), saves `settings.bin`, reloads a fresh `Settings`, and
asserts `getLastSector()` resolves sector 86 with the frozen-forest preset. On
3DS it targets live `/3ds/min3dstry` and restores/removes the prior settings.
Azahar `2126.2` New and Old profiles both reported `path=live`.

## ARM11 Campaign Sector State Transitions

`-Pprobe=campaign-sector-state` exercises the upstream sector play/capture
booleans without touching saves:

```sh
gradle -PupstreamCheckout=/path/to/Mindustry \
  -PreferenceJar=/path/to/server-release.jar \
  -ParcCheckout=/path/to/Arc -Pprobe=campaign-sector-state runProbeJvm
```

JVM and ARM11/Azahar report:

```text
UPSTREAM_CAMPAIGN_SECTOR_STATE sector=15 groundZero=ok played=ok captured=ok waves=locked gameOver=ok menu=ok
```

The probe puts ground zero into `GameState.State.playing` with waves and attack
mode disabled, asserts `Sector.isBeingPlayed()`/`isCaptured()`, then re-enables
waves and asserts the sector is no longer captured, marks the game over and
asserts it is no longer being played, resets game-over, and verifies the menu
transition alone ends play state. No settings or save files are
written. Azahar `2126.2` New and Old profiles both reported the marker.

## ARM11 Campaign Sector Capture

`-Pprobe=campaign-capture` runs the upstream `Logic.sectorCapture()` path,
asserts the `SectorCaptureEvent`, the cleared waves/attack rules, and the
`SectorInfo` JSON round-trip:

```sh
gradle -PupstreamCheckout=/path/to/Mindustry \
  -PreferenceJar=/path/to/server-release.jar \
  -ParcCheckout=/path/to/Arc -Pprobe=campaign-capture \
  runProbeJvm --args=/path/to/glacier.msav
```

JVM and ARM11/Azahar report:

```text
UPSTREAM_CAMPAIGN_CAPTURE_REWARDS copper=250 lead=75 core=core-nucleus storage=13000
UPSTREAM_CAMPAIGN_CAPTURE sector=15 captured=ok waves=off attack=off event=ok persisted=ok
```

The probe sets ground zero playing with waves and attack mode enabled, calls
`Logic.sectorCapture()`, verifies `wasCaptured`, `isCaptured()`, and
`rules.waves`/`rules.attackMode` are cleared, then the shared
`UpstreamSectorCapture` listener persists `SectorInfo`; the probe reads the
saved JSON key back. `Sector.clearInfo()` is deliberately not used
because upstream removes the settings key there. The ARM11 build uses the
scoped `M3DS_RELAX_POINTER_TYPES=1` setting required by the `SectorInfo`
reflection policy. Azahar `2126.2` New and Old profiles both reported the
marker.

The same `UpstreamSectorCapture` listener is installed by the live
single-player app. A live `Logic` capture emits
`UPSTREAM_CAMPAIGN_CAPTURED sector=<id>`, raises the timed
`UPSTREAM_CAMPAIGN_NOTIFICATION text=Sector Captured` HUD row, and writes the
`SectorInfo` settings key. `UpstreamSinglePlayerSession.save` persists the active sector's
`SectorInfo` before every `.msav` write, so SELECT and START-exit save-back
keep capture state in sync. The capture probe exercises the listener on JVM
and both Azahar profiles.

## ARM11 Campaign Sector Launch

`-Pprobe=campaign-launch` launches a real sector save through the upstream
sector save context:

```sh
gradle -PupstreamCheckout=/path/to/Mindustry \
  -PreferenceJar=/path/to/server-release.jar \
  -ParcCheckout=/path/to/Arc -Pprobe=campaign-launch \
  runProbeJvm "--args=/path/glacier.msav /path/sector-serpulo-15.msav"
```

JVM and ARM11/Azahar report:

```text
UPSTREAM_CAMPAIGN_LAUNCH slot=sector-serpulo-15.msav bytes=11036 version=13 sector=15 wave=5 world=150x250 launch=ok
```

The probe loads Glacier, sets `Rules.sector` to ground zero (15) and
`state.wave=5`, writes the sector slot through `SaveIO`, then calls
`SaveIO.load(slot, world.makeSectorContext(sector))`. It asserts the launched
state restores the sector, wave 5, and the 150x250 world. On 3DS it targets the
live `/3ds/min3dstry` directory and deletes the slot. Azahar `2126.2` New and
Old profiles both reported `launch=ok`.

## ARM11 Sector Slot Path API

`-Pprobe=campaign-saves` verifies the upstream `Saves` slot path builder:

```sh
gradle -PupstreamCheckout=/path/to/Mindustry \
  -PreferenceJar=/path/to/server-release.jar \
  -ParcCheckout=/path/to/Arc -Pprobe=campaign-saves runProbeJvm
```

JVM reports:

```text
UPSTREAM_CAMPAIGN_SAVES path=tmp sector=sector-serpulo-15.msav parent=m3ds-campaign-saves extension=msav saves=ok
```

ARM11/Azahar reports the live path:

```text
UPSTREAM_CAMPAIGN_SAVES path=live sector=sector-serpulo-15.msav parent=min3dstry extension=msav saves=ok
```

The probe supplies a minimal Arc `Files`/`AssetManager` for headless use, sets
`Vars.saveDirectory`, constructs the real `Saves` object, and calls
`Saves.getSectorFile(SectorPresets.groundZero.sector)`. It asserts the
`sector-serpulo-15.msav` name and parent directory. Azahar `2126.2` New and Old
profiles both reported `saves=ok`.

## Native SD Sector Catalog

`include/platform/sector_catalog.h` scans the live `/3ds/min3dstry` directory
for upstream `sector-<planet>-<id>.msav` names, validates each container through
`m3ds_save_slot_probe`, and keeps the result sorted by planet then sector id.
Each slot also carries the decoded upstream map name and wave when the save
metadata prefix parses. The scan is read-only: it never creates, rewrites or
deletes a slot. A missing directory is an empty catalog, not an error.

`main_3ds.c` reports the catalog at startup and in the bottom HUD:

```text
[MIN3DSTRY] SECTOR_CATALOG count=1
[MIN3DSTRY] SECTOR_SLOT planet=serpulo id=170 valid=1 compressed=1 bytes=11072 map=Glacier wave=1
```

```text
Sectors: 2
 erekir-64 v 16B
 serpulo-170 Glacier w1
```

The HUD lists the first four catalog rows, with map/wave when the metadata
prefix parses and version/bytes otherwise.

`tests/platform/test_sector_catalog.c` covers sorting, capacity limits,
malformed names, non-slot files, compressed and raw headers, and missing
directories. `./dev.sh test` runs it. With `sector-serpulo-170.msav` (raw
`MSAV` v13) and `sector-erekir-64.msav` (zlib wrapper) staged in Azahar's
`sdmc:/3ds/min3dstry`, `./dev.sh emu-test --expect-sector-catalog 2` verified
`count=2` and the HUD lines on both New 3DS (804 MHz) and Old 3DS (268 MHz)
profiles.

The upstream `campaign-slot-discovery` probe below validates `SaveIO`-style slot
enumeration and validation; the native catalog presents the discovered slots to
the HUD without adding a new save format.

## ARM11 Save-Slot Discovery

`-Pprobe=campaign-slot-discovery` writes a sector slot into a probe directory
and discovers it with upstream `SaveIO` validation:

```sh
gradle -PupstreamCheckout=/path/to/Mindustry \
  -PreferenceJar=/path/to/server-release.jar \
  -ParcCheckout=/path/to/Arc -Pprobe=campaign-slot-discovery \
  runProbeJvm "--args=/path/slot-base /path/glacier.msav"
```

JVM reports:

```text
UPSTREAM_CAMPAIGN_SLOT_DISCOVERY path=tmp slots=1 file=sector-serpulo-15.msav bytes=11035 discovery=ok
```

ARM11/Azahar reports the live path:

```text
UPSTREAM_CAMPAIGN_SLOT_DISCOVERY path=live slots=1 file=sector-serpulo-15.msav bytes=11036 discovery=ok
```

The probe loads Glacier, writes `sector-serpulo-15.msav` into
`/3ds/min3dstry/tmp/slot-discovery`, lists the directory, filters `*.msav`
non-backup files through `SaveIO.isSaveValid`, and asserts exactly one slot.
The one-byte `bytes` difference is the compressed stream size produced by the
JVM versus TeaVM C deflate implementation; both files pass upstream `SaveIO`
validation and reload/launch on their platform.

The ARM11 build sets `M3DS_RELAX_POINTER_TYPES=1` because TeaVM C 0.16 emits
pointer-typed object references that GCC otherwise rejects; locally use:

```sh
M3DS_RELAX_POINTER_TYPES=1 bash arm11/build.sh \
  build/generated/teavm/c build/probe-3ds-campaign-slot-discovery
```

The runtime result is verified on both Azahar profiles. The opt-in is tracked
for removal once the TeaVM object-reference cast issue is fixed.

## ARM11 sector selection and launch

The graphical offline app reads stock sector files in `saves/` and loose SD
slots, then opens the selected file using the original sector world context.
The app loads the stock Serpulo data before content initialization to resolve
Ground Zero to sector 170 and Frozen Forest to 64. Both slots were resumed and
saved on Old and New 3DS profiles in Azahar. The stock v160.8 PC server reopened
the resulting saves. [Offline resume and verification](../gameplay/offline-singleplayer.md#campaign-sector-selection)

## ARM11 `Saves.load()`

`-Pprobe=campaign-saves-load` wires the upstream save environment on the live
SD path: `Core.files`, `Core.settings`, `Core.assets`, `Vars.saveDirectory`,
and `Vars.mainExecutor` (`Threads.executor`). It writes two
`sector-serpulo-*.msav` slots, calls upstream `Saves.load()`, selects the
sector 15 slot, and launches it:

```sh
gradle -PupstreamCheckout=/path/to/Mindustry \
  -PreferenceJar=/path/to/server-release.jar \
  -ParcCheckout=/path/to/Arc -Pprobe=campaign-saves-load generateC
bash arm11/build.sh build/generated/teavm/c build/probe-3ds-campaign-saves-load
```

Both Azahar profiles report:

```text
UPSTREAM_CAMPAIGN_SAVES_LOAD path=live slots=2 selected=sector-serpulo-15.msav bytes=11036 load=ok launch=ok
```

The probe discovers both slots, selects `sector-serpulo-15.msav` by name, and
asserts the generic saves are not treated as sector remaps. It then launches the discovered slot through
`SaveIO.load(slot.file, Vars.world.makeSectorContext(sector))` and verifies the
sector, wave and `150x250` world are restored. The graphical startup uses the
same stock sector world context when resuming actual PC campaign saves.

## Native sector selection and launch

The native Session Planets route opens a focusable list of campaign slots on
the lower screen. Select a slot with A or tap it, then confirm whether to
resume or launch. B or the Back footer returns to the list with the sector
still selected. Planet Map opens the stock globe on the top screen with its
actions below. Use the Circle Pad to rotate it or return to Sector list to
choose without aiming at the globe.

For a departure from a different sector, the lower screen shows the source
and destination. Review the stock loadout, required and available items,
and cargo before confirming Launch. Cargo edits are staged until Apply
cargo. Returning from the launch confirmation keeps the selection and
does not spend resources. The existing campaign save and world generation
paths consume the confirmed stock loadout.

An established base offers Abandon in its sector details. Cancel is
selected on the confirmation. Confirming for an inactive base clears its
stored resources and production using the stock sector information.
Confirming for the active base returns to the world and schedules stock
core destruction after the menu closes.

The [New 3DS Azahar replay](https://github.com/levkeveli/Min3DStry/actions/runs/47527293635)
used runtime revision `06113d6e` and ROM SHA-256
`5b95e26047a6fd231b39004c0453b64ed5a4652ffab38528ddd4c9fac4cf8a18`.
It canceled the Ground Zero abandonment and resumed the same sector, then
confirmed abandonment of the inactive Erekir Onset. From Ground Zero, it
selected the custom loadout for Serpulo sector 15, staged eight copper, and
launched into the stock 432×432 world. The unmodified v160.8 Java server
reopened that save and verified the terrain, origin and cargo. The replay
also checked the inactive Onset save stayed byte-identical while stock
settings reflected abandonment.

| Sector 15 loadout | Launched world |
| --- | --- |
| ![Sector 15 loadout on the lower screen](evidence/native-campaign-sectors/sector-15-loadout.png) | ![Stock Serpulo sector 15 after landing](evidence/native-campaign-sectors/sector-15-world.png) |

## Native Launch Pad destinations

In an offline or hosted campaign, open Inspect Actions and choose Configure
on an allied Launch Pad or Advanced Launch Pad. D-pad or touch selects a
sector with a base on the active planet. Apply changes the current
sector's export destination and keeps the player in the current sector.
Cancel preserves the previous destination.

Both Launch Pad variants use the stock sector destination and persistence
format. Applying refreshes the previous destination's import rates.
The form rechecks the destination still has a base and the current sector
still matches the one where the form opened. Joined clients cannot change
campaign export routes.

Use `tools/verify_native_launch_destination.py` with the unified ARM11 ROM
and an unmodified Mindustry v160.8 server to replay a destination change
and read the resulting sector settings back in stock Java.

The [New 3DS Azahar replay](https://github.com/levkeveli/Min3DStry/actions/runs/47521342633)
used ARM11 runtime revision `0015ce53a5388ff01e4883b4bb18c339cc49a8db` and ROM SHA-256
`1F1DFA998FF53ACCE81DEFCCABF56926D65475C63F021C572785ED5A7CAB3B13`.
It opened a legacy Launch Pad in a Serpulo campaign save, canceled a
staged change, then applied sector 120 as the destination. Unmodified
Mindustry v160.8 reopened the settings and active sector 170 save and
verified the new route. The inactive sector saves matched their original
files byte for byte. The grouped JVM fixture also exercises Advanced
Launch Pad availability and rejects joined clients and stale selections.

![Launch Pad destination picker on the lower screen, showing the current Frozen Forest route and eligible bases](../ui/evidence/native-launch-destination/launch-destination.png)

## Interplanetary Accelerator

The staged v160.8 Accelerator source exposes the same resource consumption
and destination preparation used by the original launch dialog. The grouped
JVM fixture tests an uncharged accelerator, the stock 1,000,000-unit
battery requirement, surplus cargo transfer and reset after consumption.

The destination picker follows the stock planet candidates, base and
shield exclusions, tutorial-sector restriction, and procedural landing
rules. Host input checks cover explicit touch confirmation, controller
cancel, a stale source sector, and select/confirm restrictions for joined
clients. A confirmed request leaves cargo untouched until the runtime
accepts it.

The campaign landing path uses the stock core loadout and prepared cargo. It
records the destination as its own origin, as desktop `Control.playSector`
does for Accelerator launches. The campaign JVM reference verifies landing
with seven coal and a Core Nucleus, both on a fresh numbered Serpulo sector
and when retrying a lost base. It also verifies rejection of an occupied sector.

In World, open **Inspect → Actions → Launch** on the Accelerator. Choose a
destination with the D-pad and A or the stylus, then confirm the departure.
The lower screen owns input during takeoff. The stock sequence spends the
prepared core and power once, runs the charge effects, and saves the source
sector before loading the destination. A local host uses the stock world
reload to send the destination to connected clients.

The top screen follows the Accelerator with the stock charge and takeoff
camera curves, charge rings, flying core, wrapped clouds and final fade. The
3DS camera stops at 0.25× during the zoom-out and preserves the chosen World
zoom for play. The drawing reference checks the original arrow, shadow and
core atlas regions and the cloud sampling against the stock camera. The
campaign JVM reference also checks that the confirmed flight stays in its
origin through the stock transition tick.

A hosted replay of [ARM11 build 47556283499](https://github.com/levkeveli/Min3DStry/actions/runs/47556283499)
used runtime revision `f63add1e0ea0611cbbe47b162a6a01669ced428a` and ROM SHA-256
`8f0cde89238eb830aa809e5efa60e0889d055a92cb36002acce865b861345b14`.
It reached departure with the unmodified Java desktop still connected. During
early charge, a two-second Azahar RPC sample reported about 60 system frames
per second and one game frame per second. The replay then captured the
stock pad during charge and the airborne Core Nucleus, loaded the original
cloud texture, and retired the GPU command buffer. The host generated and
saved Serpulo sector 0. Stock Java v160.8 independently reopened that save
and confirmed a Core Nucleus with seven coal. The connected desktop lost
its session during destination generation, before the replacement world
could be sent. The Azahar movie reached its end while the host was
serializing the new world, so the replay now allows more time.
Pass `--frame-perf` to the Accelerator replay to collect the native renderer
counters leading into the flight.

For a hosted launch, the host now sends stock Arc keepalives and empty
entity snapshots during generation. The empty snapshots refresh the stock
client's snapshot timer without changing any entities. The host queues
the original world reset immediately before the replacement stream, so
the stock loading timer starts once data is ready. A Windows loopback
test verified that the keepalive follows earlier TCP frames, the heartbeat
goes to the registered UDP endpoint and inbound packets remain available
for the game thread.

The [New 3DS Azahar cross-play replay](https://github.com/levkeveli/Min3DStry/actions/runs/47561441092)
used runtime revision `efcef238e8e5a6b28e8dc626f968a0ff010b5361` and ROM
SHA-256 `e4bb5e26657a35e25483875412ad4b7403432241eaff1129848fe9056c9ca130`.
Unmodified desktop v160.8 joined Ground Zero and stayed on its original
connection until it loaded Serpulo sector 0. The emulator log shows about
76 seconds from the first transition keepalive to the prepared world stream.
The stock PC client saw the Core Nucleus and seven coal, and a separate stock
process reopened the New 3DS save and verified both. The replay also exercised
the stock cloud texture and GPU command-buffer retirement.
[Host and desktop telemetry](evidence/native-accelerator/hosted-transition.txt).

| Charge | Liftoff | New 3DS landing |
| --- | --- | --- |
| ![Stock pad and charge rings](evidence/native-accelerator/charge.png) | ![Core Nucleus and launch effects](evidence/native-accelerator/liftoff.png) | ![Serpulo sector 0 on the New 3DS host](evidence/native-accelerator/landing.png) |

[Stock desktop landing capture](evidence/native-accelerator/desktop-landing.png).

The `verify_native_accelerator.py` replay uses the saved stock battery fixture
from `runGraphicalCampaignPresetMapsJvm`. Use `--verify-visuals --verify-clouds`
to capture the charge and liftoff screens and check the packaged cloud texture.
Use `--desktop-jar` with the official v160.8 client to check that the PC player
arrives with the same connection and sees the stock core and cargo.
The initial New 3DS Azahar replay at `68b053b3` used ROM SHA-256
`3fee82728a9c3431b5c04ab00c2d9dccf0fa0fcbc403abe863e6b9a38dab95cf`.
It confirmed one launch from Ground Zero to Serpulo sector 0. The unmodified
v160.8 Java release reopened the destination save with a Core Nucleus and
seven coal. [Initial ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47552578508).

The linked world renderer draws the stock pad and arrows in single-player and
live sessions. When the desktop build shader is unavailable, it composites
the original core sprites with the current build progress as alpha. The
renderer JVM test checks the pad and arrows in the packaged atlas.

The [first takeoff-visual replay](https://github.com/levkeveli/Min3DStry/actions/runs/47553577014)
captured the charge and liftoff, then hit the GPU command-buffer limit as the
camera zoomed out. The linked renderer now checks the live libctru command
buffer alongside its geometry budget and submits work to the same screen
target before either buffer fills. Pass `--verify-command-budget` to require
this path to run during the New 3DS launch replay.

The latest native visual and PC connection results remain tracked in
[issue #1041](https://github.com/levkeveli/Min3DStry/issues/1041).

## Remaining campaign verification

The [ARM11 probes](campaign-verification.md) cover upstream settings,
`SectorInfo`, research requirements, and sector saves. Verify the full
campaign progression matrix and longer transitions between sectors.
The [graphical background turn](../gameplay/offline-singleplayer.md#serpulo-background-production-and-exports)
has a repeatable three-sector replay. Use [the SD path contract](sd-storage-paths.md)
when comparing the saves and settings with the unmodified Java release.
The [physical hardware milestones](../hardware-test-queue.md) track
the runs on New Nintendo 3DS/2DS.
