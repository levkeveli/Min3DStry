# Mod support on the TeaVM/ARM11 build

The unified ROM compiles the pinned v160.8 sources with TeaVM and links them as
C for the ARM11 host. That toolchain decides which parts of the original mod
loader can exist at all, so this page records what is supported, what is
excluded by the platform, and how each claim is verified.

## Supported

| Area | Status | Evidence |
|---|---|---|
| Local folder and ZIP discovery, manifests, dependencies, enabled flags | supported | `tools/verify_stock_local_mod_discovery.py`, `Mods.load` staged for TeaVM, New 3DS replay at `681cc176` |
| Declarative content mods (JSON/HJSON: items, liquids, blocks, recipes) | supported | `tools/verify_stock_local_mod_content.py`, pinned `ContentLoader.createModContent`/`ContentParser`, New 3DS replay at `7553d70c` (stock ID fingerprint `eecf02f6694a0e22`) |
| Mods list in the unified title | supported | `UPSTREAM_TITLE_MODS count=<n>` route, opened by the unified title replay |

## Excluded by the platform

These are not missing work items. They are limits of compiling to AOT C and
are recorded here so the parity ledgers stay honest.

### JVM bytecode mods

TeaVM is an ahead-of-time translator: the guest has no class loader, no
`java.lang.ClassLoader.defineClass`, and no bytecode interpreter. A mod that
ships `.class` files cannot be executed on the handheld at all. Verified:
the generated C for the unified probe contains zero references to
`mindustry_mod_Scripts` and zero to `org_mozilla_javascript` (Rhino), and the
`DataManager` orchestration that drives script and class loading is not part
of the staged class list in `research/upstream-runtime/build.gradle`.

### JavaScript script mods

The pinned loader executes `scripts/*.js` through Rhino. There is no JavaScript
engine in the TeaVM guest and Rhino is not part of the ROM build (see the same
zero-hit check), so script mods cannot run.

### Runtime sprite-atlas repacking

`DataImagePacker` is compiled into the ROM (it backs content colour packing),
but the `DataManager.regenerateContentSprites` orchestration is not staged, and
the handheld renderer loads its atlas from `romfs` at startup. Mod-supplied
sprites are therefore not packed at runtime; declarative mods that reuse stock
sprites work, and mods that add new textures do not.

## Reproducing the exclusion check

The unified probe generates TeaVM C under
`research/upstream-runtime/build/generated/teavm/c`. After
`-Pprobe=unified generateC`:

```bash
grep -rc 'mindustry_mod_DataManager' research/upstream-runtime/build/generated/teavm/c   # 0
grep -rc 'mindustry_mod_Scripts'    research/upstream-runtime/build/generated/teavm/c   # 0
grep -rc 'org_mozilla_javascript'   research/upstream-runtime/build/generated/teavm/c   # 0
grep -rc 'DataImagePacker'          research/upstream-runtime/build/generated/teavm/c   # >0 (colour packing only)
```

The unified-build smoke job runs that check itself after `generateC` and fails if any
of the three zero counts changes, so this page cannot drift from the build.

## Consequence for the parity ledger

`menus-title-settings-shell` covers the title shell, the settings routes and the
stock Mods route. Its software-verifiable part is supported and replayed on the
handheld; the excluded areas above are platform scope, not outstanding work.
Anything that changes here (for example wiring a runtime atlas rebuild) must
update this page and the entry together.
