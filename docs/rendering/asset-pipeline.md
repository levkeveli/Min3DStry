# Sprite asset pipeline

Status: **Complete** on software evidence (`host-tested`, `3ds-build-tested`, `emulator-tested` via Azahar `2126.2`: `ATLAS loaded`, textured screenshots, parity verified). Physical New 3DS frame-time verification is hardware residue (see [hardware-test-queue.md](../hardware-test-queue.md)) and does not gate the software gauge. Deterministic byte-identical generation and the 5,200-region upstream importer are host-tested; renderer integration is verified by the textured world/unit draw replays.

Capability stage scope: the emulator-tested part is packing the generated fixture sheet into RomFS, loading it and rendering textured frames. Deterministic byte-identical generation and the 5,200-region upstream importer remain host-tested; renderer integration is still tracked by the terrain/world issues.

The source port reads the official Mindustry v160.8 atlas using Arc's `TextureAtlasData`. The importer inventories the official sprites and packs a first set for Glacier and the factory scenario. The platform prototype has a separate sheet of geometric test fixtures.

## Import upstream sprites

Download `assets.jar` and `server-release.jar` from the [official Mindustry v160.8 release](https://github.com/Anuken/Mindustry/releases/tag/v160.8). The importer verifies both SHA-256 digests. The server JAR supplies the pinned Arc reader. The artwork and region metadata come from the asset JAR entries `assets/sprites/sprites.aatls` and `assets/sprites/sprites{,2,3,4}.png`.

```sh
python3 tools/build_upstream_sprite_atlas.py \
  --assets /path/to/assets.jar --server /path/to/server-release.jar \
  --output-dir build/assets/upstream-factory
python3 tests/tools/verify_upstream_sprite_atlas.py build/assets/upstream-factory
```

Use JDK 17+, Python 3.10+, and tex3ds v2.3.0. The pixel check also uses ImageMagick 7. The output directory must be new. Append explicit upstream region names to build a different page.

- `regions.tsv` inventories 5,200 regions from four pages in Arc load order. It records page coordinates, packed dimensions, trim offsets and original dimensions, rotation, and nine-patch splits and pads. Original dimensions of zero in the Arc data indicate that the source region has no separate trim record. When names repeat, the exporter uses the last region, matching Arc's lookup.
- `png/` contains the selected packed regions at their upstream size. The importer compares every exported RGBA texel against the region in the release atlas. Use the trim metadata when positioning a cropped region.
- `sprites.t3x` and `sprites.h` contain the Citro2D page and named indices. The first 39 regions include ice, ice-snow, snow and copper-ore variants, all 20 conveyor frames, the router, mechanical drill layers, the shard core and its Sharded team overlay, and the copper item. They fit in a 256 × 512 RGBA8 page (512 KiB). Host verification decoded 61,740 texels from the T3X. Every alpha channel and every RGB channel at nonzero alpha matched. Tex3ds clears RGB under fully transparent texels. Two builds with the same tools produced identical outputs.

Renderer integration is tracked in [issue #38](https://github.com/levkeveli/Min3DStry/issues/38). The page has been verified on the host.

## Stock atlas lookup on ARM11

The loader counts records with a sequential ROMFS pass before reserving
Arc's region sequence and name lookup tables. The unified CI build compares
all 5,200 records with the original Arc decoder, including page positions,
trim, split and pad data, duplicate-name lookup order, and error fallback.

## Complete atlas backing for world draws

Multiplayer asset preparation also imports all four source images into
2,048 uncompressed 128 × 128 RGBA8 tiles. Coordinates in the Arc atlas
still address the same image and pixel positions. The Citro2D backend
can draw a rectangle that crosses backing tiles with the original
pivot, signed scale, rotation, tint and layer order. The Core Nucleus and
team overlay use this path in the live Glacier probe.

The world cache holds at most 24 backing textures, or 1.5 MiB of texels.
The runtime allocates both screen outputs first and retains room in the
linear heap for six menu icons. When pending draws occupy every
available slot, the renderer submits them to the
same framebuffer and waits for the GPU before reusing a texture. Only
the final submission presents the completed frame. The compact sheet
continues to supply the other frequently used Glacier regions. The
complete raw atlas in RomFS uses 128 MiB plus tile headers.

Generate and independently decode just the world atlas from the
official artifacts with the following commands.

```sh
mkdir world-atlas-reference
java -Djava.awt.headless=true -cp /path/to/server-release.jar \
  tools/UpstreamSpriteAtlas.java /path/to/assets.jar world-atlas-reference --world-pages
java tests/tools/VerifyUpstreamWorldAtlas.java /path/to/assets.jar world-atlas-reference
```

The host check compares every RGBA texel against the release PNGs
including RGB beneath transparent pixels. Use `--world-atlas` with the
graphical live verifier to check the six-fragment Core Nucleus draw and
compare captured pixels at the seams to the earlier compact-sheet draw.
The [ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44858877932)
passed this check in the Azahar Old and New 3DS profiles on a live
Glacier session from the stock v160.8 Java server. Both profiles matched
the nine sampled pixels across the Core Nucleus seams.

With the cache reduced to three slots at compile time
(`-DM3DS_WORLD_ATLAS_SLOTS=3`), the [stress build](https://github.com/levkeveli/Min3DStry/actions/runs/44860006787)
also passed on both profiles. Run the live verifier with `--world-atlas`
and `--world-atlas-recycle` to require the GPU submission and recycling
event at spawn and check the original seam pixels. On each profile, all 8,328
pixels in the Core Nucleus crop outside the player unit area matched the
earlier build.

The default cache allows up to 48 slots (3 MiB of RGBA8 texture backing),
subject to a linear-memory reserve for menu icons, one maximum-size logic
display, and the stock glyph atlas. Frame timing records also report the
minimum free linear memory observed at frame submission in each window.

A stationary Glacier save replay in Azahar 2126.2 (New 3DS) compared
`6da488e0` with `dc56ab9e`. Across the first 13 complete 16-frame windows
after warm-up at viewport `73,20`, median renderer time per frame went from
157.7 ms to 40.9 ms. Atlas imports went from six to zero per frame and
mid-frame recycles went from one to zero. Both runs saved and exited.
The 24-slot run spent a median of 106.9 ms per frame inside atlas import.
After warm-up with 48 slots, bottom-screen rendering took a median of 23.3 ms
and terrain submission took 13.2 ms. These guest renderer timings exclude
simulation and do not establish physical-console frame rates.

A separate replay held Circle Pad right for 20 seconds from the same
Glacier save on each ROM. Windows with different starting and ending
viewports had a median of 49.2 ms (eight windows) with 24 slots and
49.1 ms (seven windows) with 48 slots. The slowest such window averaged
156.6 ms with 24 slots and 49.3 ms with 48 slots. These small samples
describe this camera route only.

The rebased build at `5e843088` (ROM SHA-256
`94823d73078b06e83e3ca3a5bb6d8cf356da28f7d5891f039e2e7329a73d0fb7`)
loaded Glacier, saved it, and exited in New 3DS Azahar 2126.2 with software
Vulkan. A repeat of the 24-slot `6da488e0` baseline used the same fixture,
input movie, and emulator configuration.
At viewport `73,20`, 28 stationary windows had a median renderer time of
40.8 ms per frame, compared with 157.8 ms across seven baseline windows.
The panning medians were 49.2 ms and 49.1 ms, with eight windows each.
The slowest panning window went from 157.7 ms to 49.2 ms per frame.
Median atlas imports in the rebased build were zero in both
groups. Free linear memory sampled at frame submission stayed at or above
3.7 MiB in those windows.

Citro2D uses positive screen-space extents and flips the texture coordinates
for negative sizes. A mirrored atlas fragment is placed by its distance from
the far edge of the complete sprite.
[`tests/render/test_world_fragment.c`](../../tests/render/test_world_fragment.c)
checks positive, mirrored and offset multi-tile fragments, and `./dev.sh test`
runs it. Atlas eviction now begins the next submission with
`C3D_FRAME_SYNCDRAW` before freeing a sheet, so the GPU is idle when the
texture is recycled. These two fixes are host-tested and ARM11
compile-checked.

The live Core Nucleus check accepts each documented color within a 3x3
neighborhood: splitting the 160 px sprite at the 115/45 px atlas boundary
can move the rasterized seam by one pixel. The verifier still requires the
six-fragment draw, the recycle event and the full viewport characteristics;
`tests/tools/test_verify_world_atlas.py` covers the exact, shifted, missing
and wrong-color cases.

## Build the platform test fixtures

The 3DS build uses this converter to generate the fixture sprite indices and embed the atlas in RomFS. The native Makefile accepts `PYTHON` and `TEX3DS` executable overrides. At runtime the factory test scene loads the sheet with nearest-neighbor filtering and uses geometric primitives if the sheet is unavailable.

Use Python 3.10+ and [devkitPro tex3ds v2.3.0](https://github.com/devkitPro/tex3ds/tree/37220c696e873812df41af62d1db0b20c66661fe). Put `tex3ds` on `PATH` or pass its path with `--tex3ds`. Run from the repository root in Bash.

```sh
python3 tools/build_sprite_atlas.py --output-dir build/assets/first
python3 tools/build_sprite_atlas.py --output-dir build/assets/second
cmp build/assets/first/sprites.t3x build/assets/second/sprites.t3x
cmp build/assets/first/sprites.h build/assets/second/sprites.h
```

Both comparisons should exit successfully. For repeatability between machines, record the converter build and its ImageMagick version along with the ordered inputs. To pack your own local inputs, append PNG paths in a fixed order. Use unique lowercase names, such as `floor.png` and `belt-0.png`. The header maps sprite names to Citro2D indices. Keep animation order in the caller and use those named indices rather than relying on atlas layout.

The initial Windows verification used tex3ds v2.3.0 with ImageMagick 7.1.2-36. Two runs produced byte-identical outputs. The five fixture sprites fit in a 32 × 64 sheet (8 KiB of texture data), and their decoded RGBA pixels matched the PNGs. Azahar `2126.2` now reports `ATLAS loaded` on both models and renders textured screenshots; physical New 3DS frame time remains pending. See [azahar-atlas-evidence.md](azahar-atlas-evidence.md).

## Image quality and texture budget

- Keep source dimensions and transparent margins so an overlay or animation frame retains its alignment. The converter uses RGBA8 and a one-pixel edge border around each sprite. It does not resample, trim, or generate mipmaps.
- Set nearest-neighbor filtering and align sprites to screen pixels at the default zoom when integrating the sheet. Compare the same scene while stationary and while panning.
- The converter prints base-level texture bytes, calculated from the packed dimensions, including unused space and borders. Each page has a 1 MiB cap (the cost of 512 × 512 RGBA8). Track the combined footprint of simultaneously loaded pages and measure free memory and frame time on Original 3DS hardware. Keep the frequently drawn world sprites together where possible to limit texture switches.
- If the measured footprint is too high, compare lower-cost formats on opaque terrain first. Treat tiny sprites, crisp outlines, and partially transparent edges as the visual reference when deciding which pages to keep in RGBA8.

## Source and license audit

The five PNGs in `tests/assets/` were created for Min3DStry from simple geometric patterns and are provided under [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/). The external converter is licensed under GPLv3-or-later according to its [source notice](https://github.com/devkitPro/tex3ds/blob/37220c696e873812df41af62d1db0b20c66661fe/source/tex3ds.cpp) and is invoked as a separate build-time executable.

For a future upstream asset batch, this audit examined candidate paths at Mindustry revision [`19a0f40`](https://github.com/Anuken/Mindustry/tree/19a0f40d44514f4802a8b79770456e7e32e34da0). Its [repository license](https://github.com/Anuken/Mindustry/blob/19a0f40d44514f4802a8b79770456e7e32e34da0/LICENSE) is GPLv3. The tree has no separate license file in the candidate sprite directories. This records the repository-level license and source locations. Per-file authorship and any third-party terms still need review before distribution.

| Category | Candidate path under `core/assets-raw/sprites/` |
| --- | --- |
| Floor | `blocks/environment/ice1.png`, `blocks/environment/ice-snow1.png`, `blocks/environment/snow1.png` and their numbered variants |
| Ore overlay | `blocks/environment/ore-copper1.png` |
| Conveyor frames | `blocks/distribution/conveyors/conveyor-*-*.png` |
| Router | `blocks/distribution/router.png` |
| Drill | `blocks/drills/mechanical-drill.png`, `blocks/drills/mechanical-drill-rotator.png`, `blocks/drills/mechanical-drill-top.png` |
| Shard core | `blocks/storage/core-shard.png`, `blocks/storage/core-shard-team.png` (the latter feeds the upstream generated `core-shard-team-sharded` region) |
| Item | `items/item-copper.png` |

Upstream [Generators.java](https://github.com/Anuken/Mindustry/blob/19a0f40d44514f4802a8b79770456e7e32e34da0/tools/src/mindustry/tools/Generators.java) builds the team palette variant. [Arc's atlas reader](https://github.com/Anuken/Arc/blob/7445105cd2683daf5b9ac7033ebb07265d3e814d/arc-core/src/arc/graphics/g2d/TextureAtlas.java) interprets the packed metadata. The importer uses local JAR inputs, and generated artwork stays in the local build directory.

Before shipping a converted atlas, record each included asset's exact upstream revision, source path, attribution and applicable license, and include required notices and corresponding source with the distribution. The table is a starting point for that review.
