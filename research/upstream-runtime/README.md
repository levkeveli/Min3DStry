# Upstream source runtime probe

This spike compiles the pinned upstream Mindustry LogicOp.java directly from Git. The small driver calls the existing implementation. The official v160.8 server release provides the matching Arc and Mindustry dependencies. Generated code and upstream files stay in the build directory.

## Reproduce

Use Java 17, Gradle 9.3.1, Git, an upstream v160.8 checkout and the [official server JAR](https://github.com/Anuken/Mindustry/releases/tag/v160.8). From this directory, pass absolute input paths.

    gradle -PupstreamCheckout=/path/to/Mindustry -PreferenceJar=/path/to/server-release.jar runProbeJvm generateC

From an x64 Visual Studio developer prompt, compile the generated C.

    cd build\generated\teavm\c
    cl /nologo /std:c11 /O2 all.c /Fe:upstream-logic.exe
    upstream-logic.exe

Both runs should print UPSTREAM_LOGIC quotient=-3 remainder=1 xor=6.

## Stock scripted mods

The opt-in `mod-script` probe uses the Rhino interpreter from the official
v160.8 server JAR and checks the JAR digest before compiling. It exercises
interpreted JavaScript, sandboxed CommonJS module loading, Unicode
normalization and collation, and access to an original Arc Java field.

    gradle -Pprobe=mod-script -PupstreamCheckout=/path/to/Mindustry \
      -PreferenceJar=/path/to/server-release.jar runProbeJvm

The Java 17 reference prints
`UPSTREAM_STOCK_RHINO interpreter=ok module=ok unicode=ok java=ok proxy=ok slots=thread-safe collation=ok`.
It includes an interpreted JavaScript callback coerced to a Java `Runnable`.

Add `-PrhinoCheckout=/path/to/rhino` to test the TeaVM bridge variant.
The checkout must contain Rhino commit `32395f942976a6d1d21ec9877664554cd5762306`.
The build stages that commit's `VMBridge` and preserves the original
invocation handler. It uses `Proxy.newProxyInstance` with a TeaVM
reflection policy for the fixture. The callback passes on Java 17 in both
variants. A separate TeaVM-generated C executable also invoked a registered
`Runnable` proxy on the Windows host.

The same variant stages the original thread-safe slot map with monitor-backed
shared reads and exclusive writes. The iterator keeps its caller-held read
lock. The Java 17 fixture exercises the thread-safe object setting with and
without the adapters. A standalone TeaVM-generated C check verified shared
reads, exclusive writes, and interrupt preservation on Windows.

Add `-PjdkBaseModule=/path/to/jdk-17/jmods/java.base.jmod` to stage the
original Java 17 normalization classes and ICU data. The build checks the
module version and both ICU 67 data files. It keeps the module's legal
notices in the intermediate archive. With the Rhino checkout and Java module
enabled, the build also exports the collator rules of the same Java 17
installation and reuses its original `RuleBasedCollator`. Rhino keeps its
locale, identical-strength comparison and canonical decomposition settings.

The independent normalization probe has passed on Java 17 and in a
TeaVM-generated C executable on Windows. It covers all four normalization
forms, combining-mark order, Hangul and supplementary characters.

    gradle -Pprobe=mod-normalizer -PupstreamCheckout=/path/to/Mindustry \
      -PreferenceJar=/path/to/server-release.jar \
      -PjdkBaseModule=/path/to/jdk-17/jmods/java.base.jmod runProbeJvm generateC

The independent `mod-collator` entry point uses the same command as
`mod-normalizer` with the probe name changed. The exported data had 744
locale entries and 31 distinct rule sets on the checked Java 17 build.
The Java and TeaVM-generated Windows executables agreed on English,
Swedish, Turkish, Japanese, Thai, canonical equivalence and locale fallback.
The integrated Rhino fixture also passed on Java 17. Run the same probe
with both adapter properties and `generateC` to generate the native host
fixture. The adapter build uses the existing TeaVM 0.16.0 world compiler
overlay. It preserves entry-block coroutine liveness and fixes C local and
array typing. The 3 GiB compiler heap is used on the build host.

    gradle -Pprobe=mod-script -PupstreamCheckout=/path/to/Mindustry \
      -PreferenceJar=/path/to/server-release.jar -PrhinoCheckout=/path/to/rhino \
      -PjdkBaseModule=/path/to/jdk-17/jmods/java.base.jmod runProbeJvm generateC

The full probe generates C and builds with MSVC on Windows. The probe
policy registers the original built-in accessors, interpreter constructor,
and `Scriptable` proxy. The compiler overlay retains classes registered for
name lookup as TeaVM discovers them, and skips static interface methods
when it generates proxy instance methods. It registers the cached Java
method objects as garbage-collection roots before runtime initialization.
The native interpreter starts and
reaches the fixture script. The native class-lookup adapter uses TeaVM's
linked class registry to resolve Java references within Rhino's existing
class visibility checks. The original JAR supplies Rhino's error messages.
Dispatch `upstream-arm11-smoke.yml` with `stock_rhino_script=true` to check
the standalone fixture in New 3DS mode. The job retains the JVM reference,
the emulator log and the console capture. The standalone fixture passed on
Java 17, Windows native C, and ARM11 in New 3DS Azahar at `347b6c4`.
The captured console and debug log match the Java reference. The ROM
SHA-256 was `7d8481d6c9bf759b3a973b6006b62a33caff11676501ea5c6caee17295ded281`.
Playable-runtime integration remains open.
[New 3DS screenshot, debug log and Java reference](https://github.com/levkeveli/Min3DStry/actions/runs/46508990910/artifacts/15423520518)
· [ARM11 ROM](https://github.com/levkeveli/Min3DStry/actions/runs/46508990910/artifacts/15422966171).

[Pinned Rhino source](https://github.com/Anuken/Rhino/blob/32395f942976a6d1d21ec9877664554cd5762306/src/rhino/VMBridge.java)
· [TeaVM reflection policy](https://www.teavm.org/docs/runtime/compiler-extensions.html#reflectionpolicy)
· [Scripted Mods issue](https://github.com/levkeveli/Min3DStry/issues/873).

## Continuous verification

[`upstream-arm11-smoke.yml`](../../.github/workflows/upstream-arm11-smoke.yml)
runs the `logic`, `map`, `resource`, `executor`, `campaign-settings` and
`wave-routing` probes for PRs and pushes touching this
directory, then cross-builds each generated C output with the pinned devkitARM
container and uploads the `.3dsx`/ELF artifacts. It also runs the pinned
upstream save-writer, sound/music, sector/tech-tree, and unit/bullet metadata
baselines, and converts the three mapped pinned sounds to PCM16 with provenance.
It uses no secrets and read-only repository permissions. The initial logic/map run was
[44798365837](https://github.com/levkeveli/Min3DStry/actions/runs/44798365837);
the three-probe run including Arc resources is
[44801673667](https://github.com/levkeveli/Min3DStry/actions/runs/44801673667).

Local equivalent (the same three probes, from this directory):

    gradle -PupstreamCheckout=/path/to/Mindustry -PreferenceJar=/path/to/server-release.jar \
        -Pprobe=logic runProbeJvm generateC
    gradle -PupstreamCheckout=/path/to/Mindustry -PreferenceJar=/path/to/server-release.jar \
        -Pprobe=map runProbeJvm generateC
    gradle -PupstreamCheckout=/path/to/Mindustry -PreferenceJar=/path/to/server-release.jar \
        -ParcCheckout=/path/to/Arc -Pprobe=resource runProbeJvm generateC

    # Cross-build the generated C for ARM11 (devkitPro environment):
    bash arm11/build.sh build/generated/teavm/c build/probe-3ds

The resource probe must print
`UPSTREAM_RESOURCE size=709 crc32=3921318438 classpath=ok internal=ok missing=ok`.

## Evidence

- Java 17 and x64 C generated by [TeaVM 0.16.0](https://teavm.org/docs/c-backend/getting-started.html) produced identical results.
- GNU Arm Embedded GCC 15.2.1 with the flags below stopped at a missing newlib uchar.h header. The generated runtime selects Unix APIs for GNU targets, including memory mapping and POSIX signal timers. A 3DS target needs equivalent runtime services.

    arm-none-eabi-gcc -march=armv6k -mtune=mpcore -mfpu=vfp -mfloat-abi=hard -std=gnu11 -c all.c

## ARM11 smoke build

After generating the C, source devkitPro's `3dsvars.sh` and run the following from this directory with Python 3.10+.

```sh
bash arm11/build.sh build/generated/teavm/c build/probe-3ds
```

This produces `build/probe-3ds/upstream-probe.3dsx` and a symbolized ELF. Use a fresh output directory because the staging script copies and adapts the generated runtime files.

Boot the probe in Azahar with the desired console model. The top screen and the emulated debug log should show the same result as Java. For logging, set the Azahar log filter to `*:Info Debug.Emulated:Debug`. START exits the probe.

[Test build 44757615581](https://github.com/levkeveli/Min3DStry/actions/runs/44757615581) linked with devkitARM and libctru. In Azahar 2126.2 Original and New 3DS modes, the build emitted `UPSTREAM_LOGIC quotient=-3 remainder=1 xor=6`, matching the JVM baseline.

The probe provides libctru event waits, clocks, debug output, and a fully backed scratch heap. It aligns dynamic class entries on ARM so TeaVM's compressed references can represent them. It uses TeaVM's small existing character-conversion fallback and a libctru SD adapter for Arc file streams. Full game runtime services, Unicode coverage, physical hardware, gameplay and multiplayer are unverified. See [the port plan](../../docs/upstream-port.md).

## Combined offline and stock-server build

The experimental `unified` target compiles the offline app and the graphical
v160.8 network client into the same TeaVM program. Build it with the pinned
Mindustry and Arc checkouts, server JAR, official v160.8 `assets.jar`, and desktop `Mindustry.jar` for its original Logic Display font.

```sh
gradle -PupstreamCheckout=/path/to/Mindustry -PreferenceJar=/path/to/server-release.jar \
    -ParcCheckout=/path/to/Arc -Pprobe=unified generateC
python3 arm11/prepare_terrain_assets.py --assets /path/to/assets.jar \
    --server /path/to/server-release.jar --desktop /path/to/Mindustry.jar --singleplayer --output-dir build/terrain-assets
bash arm11/build.sh build/generated/teavm/c build/unified-3ds --unified build/terrain-assets
```

The resulting `build/unified-3ds/upstream-probe.3dsx` starts offline play by
default. Hold **X** while launching to open Join. Enter an IPv4 address or
hostname and an optional port, such as `game.example.org:6567`.
Direct entry uses the IPv4 transport and accepts ASCII hostnames.
Omitting the port uses the upstream default, 6567. The keyboard reopens
with a validation prompt after an invalid address. Cancel leaves the app
without opening a network connection. Address input stays in memory.
For scripted launches, put the host and port on one line in
`sd:/3ds/min3dstry/server-endpoint.txt` to skip the keyboard.
Argument-capable launchers can also pass `--join [endpoint-file]`.
The [unified launch test build](https://github.com/levkeveli/Min3DStry/actions/runs/45071161323)
booted and rendered Ground Zero on both Azahar 2126.2 profiles with fresh
virtual SD cards and no input. With **X** held at launch, the same ROM
rejected port 0 and joined an unmodified v160.8 Glacier server after the
address was corrected, without writing an endpoint file.
The unified client uses its packaged v160.8 atlas in both modes. Restart the
ROM to switch modes. Menu and browser integration are tracked in
[#40](https://github.com/levkeveli/Min3DStry/issues/40) and
[#44](https://github.com/levkeveli/Min3DStry/issues/44).
From the repository root, replay the stock-server join and input with
`python3 tools/verify_upstream_live_net.py --rom /path/to/upstream-probe.3dsx
--server /path/to/server-release.jar --controls --controls-replay --unified-boot`.
The controls verifier runs `runwave` on the stock server and requires
`UPSTREAM_LIVE_CONTROLS_STATE wave=2` in the client log before checking exit.

The [combined devkitARM test build](https://github.com/levkeveli/Min3DStry/actions/runs/45060811199)
also includes the campaign launch, research, and defeat/retry branches.
Both Azahar 2126.2 profiles ran the same ROM to capture Ground Zero,
research Router, launch Frozen Forest, and save both sectors. In separate
boots, both profiles joined unmodified v160.8 Glacier, synchronized both
movement inputs and the next wave, and exited with **START**. The server
logged a departure in each session. The build's offline executable and
configured memory subtotal is 66.49 MiB, above the Original 3DS 64 MiB
application budget before remaining runtime allocations. Physical cross-play
and the separate Old/New hardware budgets remain open in
[#43](https://github.com/levkeveli/Min3DStry/issues/43) and
[#44](https://github.com/levkeveli/Min3DStry/issues/44).

## Upstream map metadata probe

Add `-Pprobe=map` to the Gradle command to extract the original Glacier map from the pinned Git revision at build time. The fixture adapter supplies those exact bytes to upstream `MapIO.createMap` through a buffered stream. This keeps Arc's file initialization and executor dependencies outside the metadata test. Run the ARM11 build command with a new output directory after switching probes.

The JVM, native Windows x64 build, and both Azahar 2126.2 modes returned `UPSTREAM_MAP name=Glacier width=150 height=250 version=7`. [devkitARM build](https://github.com/levkeveli/Min3DStry/actions/runs/44759607972)

### Read the map from SD

Generate the probe with `-Pprobe=map-sd`, then use the ARM11 build command with a fresh output directory. In this mode `runProbeJvm` still runs the in-memory Java reference, while `generateC` builds the native SD entry point.

Place the original Glacier input at `/3ds/min3dstry/glacier.msav` on the target SD or Azahar virtual SD. For example, in Bash with `UPSTREAM` and `SD_ROOT` set to the respective directories:

```sh
mkdir -p "$SD_ROOT/3ds/min3dstry"
git -C "$UPSTREAM" show 19a0f40d44514f4802a8b79770456e7e32e34da0:core/assets/maps/default/glacier.msav \
    > "$SD_ROOT/3ds/min3dstry/glacier.msav"
```

TeaVM calls a native buffered read adapter, which opens the file through libctru's SD mount. The upstream parser still performs inflation and metadata decoding. The SD probe expects the original Glacier metadata, and the map bytes are not included in its payload.

[SD build 44761441455](https://github.com/levkeveli/Min3DStry/actions/runs/44761441455) produced the expected metadata from the virtual SD on both Azahar console profiles. Both profiles also reported an error when the file was missing and when given a malformed input, without freezing or crashing.

This checks metadata for one upstream map. Tile and building loading, save state, general-purpose filesystem support, and physical hardware are still unverified.

### Establish the JVM world-loading baseline

Run the baseline with Java 17 and the pinned upstream server JAR. Use a scratch
working directory because upstream initialization creates local data directories.

```sh
java -cp /path/to/server-release.jar \
    /path/to/Min3DStry/research/upstream-runtime/host/UpstreamWorldBaseline.java \
    /path/to/glacier.msav
```

Upstream `World.loadMap` loads Glacier and emits
`UPSTREAM_WORLD width=150 height=250 tiles=37500 buildings=2`. The building count
includes each building once at its origin tile. Use this JVM result as a
reference when bringing up upstream world loading on ARM11.

The source-runtime probe also exercises this path via the staged Arc file
handle and upstream content initialization. With the original Glacier map
extracted as above, run:

```sh
gradle -Pprobe=world -PupstreamCheckout=/path/to/Mindustry \
    -PreferenceJar=/path/to/server-release.jar -ParcCheckout=/path/to/Arc \
    runProbeJvm --args=/path/to/glacier.msav generateC
```

The probe uses the same seed on each platform for Glacier's upstream map
filters. It verifies 37,500 populated tiles, two `core-nucleus` building
origins at (81, 26) and (81, 224), and fingerprint `2e7b9f883994de6c`.
The fingerprint covers floor, overlay, block, and building links for each
tile, plus team and rotation at each building's origin. The probe also checks
saved construction statistics, the enemy core protection radius, and the
first wave group through the upstream JSON reader.
The unmodified v160.8 server JAR and the generated Windows x64 executable
with the reflection runtime patches produced the same result.
To reproduce the Windows check, run
`python3 arm11/fix_reflection_lifetime.py build/generated/teavm/c`
before compiling, then pass the path to Glacier to the executable.

With a second path, the probe calls upstream `SaveIO.load` on a v13
save generated by the pinned Java writer from the same world. The test
fixture contains a point marker with ID 37 at (80, 152). The test checks
the world fingerprint again and verifies that the marker was restored.
This check passed on the JVM and generated Windows x64 C.
With the same Gradle properties used above and a new output path, run
`makeWorldSaveFixture --args="/path/to/glacier.msav /path/to/generated-save.msav"`.
Then run `runProbeJvm --args="/path/to/glacier.msav /path/to/generated-save.msav"`
or pass both paths to the Windows executable. Look for
`UPSTREAM_SAVE version=13 marker=ok`.

## Upstream save decoder baseline

`-Pprobe=save-decode` loads a v13 save through the pinned upstream `SaveIO`
and prints per-building base fields plus item, power-link, and liquid values:

    gradle -PupstreamCheckout=/path/to/Mindustry \
        -PreferenceJar=/path/to/server-release.jar \
        -ParcCheckout=/path/to/Arc -Pprobe=save-decode \
        runProbeJvm "-PprobeArgs=/path/to/glacier-v13.msav"

For the generated Glacier fixture the aggregate must be
`UPSTREAM_SAVE_STATE buildings=2 hash=3a375fd4f81c5680`. The native Min3DStry
reader prints the same `SECTOR_PARITY` hash; the two are compared before
`.msav` world/building rows are called verified.

## TeaVM world-row producer

`-Pprobe=save-rows` loads a v13 save and streams every tile/building through
TeaVM `@Import` calls into the native `M3dsWorldTileRow`/`M3dsWorldBuildingRow`
arrays, then calls `m3ds_world_rows_alloc`. Generate the C and build with the
extra native sources:

    gradle -Pprobe=save-rows ... generateC
    bash arm11/build.sh build/generated/teavm/c build/probe-save-rows --save-rows

With `glacier-v13.msav` on the SD card, Azahar reports:

    UPSTREAM_ROWS flat=783fbd80e415dcd7 tile=e35397041df8e5fe save=3a375fd4f81c5680 building=9a691300c548b8fb buildings=2
    UPSTREAM_SAVE_ROWS status=0

The flat/tile/save hashes match the native reader; `building` omits raw entity
payload bytes.

The C build recompiles three compiler classes from the hash-checked TeaVM
0.16.0 source archive. The patches retain the original entry block's
liveness during coroutine splitting and use the primitive array opcode to
infer the value type of each element. The compiler retains object reference
typing when an array reaches an element read through a generic coroutine
spill. The C emitter stores local array references as `void*` because
coroutine lowering can reuse their registers for other Java objects.
The generated array access macros cast to the array header at access time.
The 3DS staging script also uses generic pointers for string pool references.
The graphical campaign build uses the original Arc field-access checks
for its retained settings fields. The dedicated sector metadata probes
retain the existing TeaVM field-accessibility workaround.
For offline generation, pass an already downloaded source archive with
`-PteavmCompilerSources=/path/to/teavm-core-0.16.0-sources.jar`.

Generate the ARM11 probe with the build command above and install the same
original Glacier file at `/3ds/min3dstry/glacier.msav` on the target SD.
The ARM11 build uses `-fwrapv` to retain Java's signed integer wraparound.
The staging script keeps every managed heap allocation eight-byte aligned
so a compaction move preserves the layout of `long[]` and `double[]`.
The probe reserves a 256 KiB native stack for the generated serializer.

Use `-Pprobe=world-save` to load both fixtures. Copy the generated v13 save
to `/3ds/min3dstry/glacier-v13.msav`. Use `-Pprobe=world-roundtrip` to also
write and reload `/3ds/min3dstry/glacier-roundtrip.msav`. The round trip
reserves a new output file and rejects an existing destination. The probe also
checks the new file through `SaveIO.isSaveValid` before reloading it. On the
JVM, pass the map, v13 input, and new output paths as arguments. The
round-trip check ends with `UPSTREAM_SAVE_ROUNDTRIP version=13 marker=ok`.

The shared runtime releases the stock building and block scratch references
after a world reset. The hosted campaign regression checks both collections
after loading the stock archive, and the unmodified Java release reopens the
two generated 600×600 sector saves. The 32 MiB ARM11 campaign check remains
tracked in [#538](https://github.com/levkeveli/Min3DStry/issues/538).
[Hosted campaign regression](https://github.com/levkeveli/Min3DStry/actions/runs/45318649486)

The stock ore index stores local coordinates within each 20×20 quadrant.
It preserves insertion and swap-removal order, including the first candidate
in each quadrant. The campaign regression compares floor and wall ore
selection on stock Serpulo sector 111.

Campaign map loading and team-stat updates reuse existing team data and
create it when teams first enter play. The configured wave team remains
present while waves are enabled, even without buildings or units. The
stock campaign regression checks both cases.

The single-player runtime writes stock zlib-framed saves with a 4 KiB
compression window and smaller hash tables to reduce contiguous scratch
allocations. It uses the same BSD-licensed jzlib 1.1.3 dependency as TeaVM
0.16.0. The original v160.8 Java release reopened a generated 600×600
Littoral Shipyard save with both embedded patches.
[Hosted stock save readback](https://github.com/levkeveli/Min3DStry/actions/runs/45329962046)

The world loader computes the original wall-darkness values from nearby tiles
without allocating two map-sized buffers. The hosted regression compares all
360,000 tile data bytes in Serpulo 111 against the unmodified Java calculation.
[Hosted darkness comparison](https://github.com/levkeveli/Min3DStry/actions/runs/45324692356)

The host-side [save resilience probe](host/README.md#save-resilience-checks)
uses the same pinned server JAR and Glacier fixture to reject truncated,
bad-header and unknown-version saves and to exercise the upstream backup path.
Port-side `MIN3DSTRY_SAVE_POLICY` checks separately verify that an injected
write failure leaves no final or temporary save. It runs without devkitARM; the
ARM11 write path still uses a new output file and rejects an existing
destination.

[DevkitARM test builds with standard flags](https://github.com/levkeveli/Min3DStry/actions/runs/44793525705)
and [with C optimization disabled](https://github.com/levkeveli/Min3DStry/actions/runs/44792277588)
matched the v7 map, v13 input, and v13 output world fingerprints in both
Azahar 2126.2 console profiles. The unmodified v160.8 server JAR loaded
the files written on emulated SD and found marker 37 at (80, 152).

The standard build's ELF load segments total 32.63 MiB rounded to pages.
Including its 16 MiB managed heap reservation and 256 KiB native
stack brings those components to 48.88 MiB. This subtotal leaves
15.12 MiB of a 64 MiB application budget for the rest of the runtime.
Physical hardware measurements still need to account for allocator
metadata, direct buffers, graphics, and the operating environment.

Graphics and audio JNI methods reached by compiler analysis throw if
called in this headless mode. Broader save coverage and physical-device
verification remain open in #28.

### Load a v160.8 multiplayer world snapshot

The `world-stream` probe feeds the compressed `WorldStream` payload to
the same upstream `NetworkIO.loadWorld` entry point as
`core/src/mindustry/core/NetClient.java` in pinned Mindustry v160.8.
The capture uses that release's Arc client, `PacketSerializer` and
`StreamBuilder`. The staged source extracts an overload that reports
entity IDs through a callback. The regular entry point still forwards
those IDs to `NetClient`. The probe records them locally so it can test
the deserializer before the 3DS client registers its network and UI
handlers.

In a scratch directory start the official `server-release.jar` and enter
`config port 16568` followed by `host Glacier`. With the local server
running, capture a new fixture from the repository root:

```sh
java -cp /path/to/server-release.jar \
  research/upstream-runtime/host/UpstreamWorldStreamCapture.java 16568 /path/to/glacier-world-stream.bin
```

Run `runProbeJvm` with `-Pprobe=world-stream` and pass the fixture path
through `--args`. The probe prints world dimensions, building origins,
the terrain fingerprint, rules and the local player ID and team. The
ARM11 entry point reads the same fixture from
`/3ds/min3dstry/glacier-world-stream.bin` on the SD.
Reuse the same capture when comparing platforms because each server
startup can produce different filter results and tick state.

Two captures from fresh official servers on loopback loaded the 150 × 250
map, both cores, wave 1 and the assigned player. The pinned JVM, generated
Windows x64 program and [ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44819568048)
reported matching state for each corresponding capture. Both Azahar 2126.2
console profiles reported the terrain fingerprints `cd909fce1d821404`
and `eabf9af0dd63684c` for the two captures, respectively.

Run the comparison from the repository root with the exact
`UPSTREAM_WORLD_STREAM ...` line from `runProbeJvm`:

```sh
python tools/verify_upstream_world_stream.py --rom /path/to/upstream-probe.3dsx \
  --azahar /path/to/azahar --fixture /path/to/glacier-world-stream.bin \
  --reference "$jvm_world_stream_line"
```

The ARM11 ELF load segments occupy 25.39 MiB after page rounding.
With its 16 MiB managed heap and 256 KiB native stack, those components
total 41.64 MiB. Physical-console memory and networking still need testing.
Live 3DS sockets, connection confirmation and gameplay synchronization
are tracked in #44.

### Arc `settings.bin` round-trip

`-Pprobe=campaign-settings` uses the real upstream Arc `Settings` class rather
than a native reimplementation. It writes a fresh `settings.bin` under the Java
temporary directory, reloads it with a second `Settings` instance, verifies an
integer and string value, and prints:

```text
UPSTREAM_CAMPAIGN_SETTINGS path=live bytes=112 int=12345 string=ok campaign=unlocked:conveyor,research:50 reload=ok
```

The JVM uses a temporary directory and reports `path=tmp`. On 3DS the probe
targets the live `/3ds/min3dstry`, snapshots existing settings/backup/backups,
runs the round-trip (including upstream campaign unlock/research keys), then
restores or removes the prior state. The ARM11 probe
is built with the normal `arm11/build.sh` command; both Azahar 2126.2 profiles
reported `path=live`.

### Sector slot `.msav` round-trip

`-Pprobe=campaign-sector` writes the real `sector-serpulo-170.msav` slot through
upstream `SaveIO`, verifies it via `SaveIO.isSaveValid`/reload, prints
`UPSTREAM_CAMPAIGN_SECTOR slot=sector-serpulo-170.msav ... version=13 marker=ok`,
and removes the slot. The same probe is built for ARM11 in the
`world-roundtrip` CI job. Azahar 2126.2 New and Old profiles both reported the
marker and left no slot file behind.

### Campaign content unlock state

`-Pprobe=campaign-content` verifies conveyor is locked with empty settings,
persists the upstream `conveyor-unlocked` and `req-conveyor-copper` settings,
reloads a fresh `Settings` from `settings.bin`, rebuilds content, and checks
`Blocks.conveyor.unlocked()` only from the reloaded state. JVM and ARM11/Azahar
report:

```text
UPSTREAM_CAMPAIGN_CONTENT path=live lockedBefore=ok conveyorUnlocked=true key=conveyor-unlocked research=50 reload=ok blocks=447
```

The probe snapshots and restores live settings on 3DS; Azahar 2126.2 New and
Old profiles both reported the marker and left no `settings.bin` behind.

### Join the upstream server from the ARM11 probe

`-Pprobe=network-live` uses the same upstream deserializer with live
libctru TCP and UDP sockets. The native bridge retains the Arc transport
after registration and exposes packet IDs and payloads. The Java entry
point reads the original `StreamChunk` packets as an input stream and
calls `NetworkIO.loadWorld`. It writes the generated `ConnectConfirmCallPacket`
and decodes the generated `StateSnapshotCallPacket` class.

Generate C with `-Pprobe=network-live`. Pass `--network` as the final
argument to `arm11/build.sh`. Stage a plain-text host and port in
`/3ds/min3dstry/server-endpoint.txt`, separated by whitespace. Run a
local official v160.8 server hosting Glacier. The probe attempts an
outdated build, then joins and disconnects twice with its test identity.
The `UPSTREAM_LIVE_NET_*` records report each step.

The emulator verifier starts a fresh official server for each console
profile, stages the loopback endpoint, and compares the emulator and
server records. Run from the repository root:

```sh
python tools/verify_upstream_live_net.py --rom /path/to/upstream-probe.3dsx \
  --azahar /path/to/azahar --server /path/to/server-release.jar
```

The live probe also calls the generated state and entity snapshot packets'
original client handlers. It stages the pinned `NetClient.java` with a
separate constructor for frontends that manage packet dispatch themselves.
The original snapshot methods and desktop constructor behavior are preserved.
The verifier hosts Glacier in Attack mode so the enemy core supplies
upstream ground spawns. It issues the official server's `runwave` command
after the first state snapshot on each join. It then checks for an advanced
wave and a newly created Dagger entity in the client world. The second join
waits beyond the server's 12-second TCP timeout to exercise Arc keepalive.
The regular connection UI, outgoing
player actions and other live packet handlers are tracked in #44.

During world loading, the ARM11 bridge sends the stock ArcNet TCP
keepalive on kernel event timeouts. The loader signals and joins the
worker before releasing the connection. Reliable sends and reads share
the lock while the worker is active, including any ping reply from a read.
The [large-sector build](https://github.com/levkeveli/Min3DStry/actions/runs/44906962673)
combined this bridge with the large-map collector changes. Both Azahar
profiles logged the keepalive and rendered the original Onset spawn.
The [standalone devkitARM build](https://github.com/levkeveli/Min3DStry/actions/runs/44910913867)
also logged the world-load keepalive on both profiles using Glacier.
The stock server rejected build 159, accepted movement after both
v160.8 joins, synchronized waves 2 and 3, and recorded orderly disconnects.

For the host reference, run `runProbeJvm` with `-Pprobe=network-live`
and pass a captured `WorldStream` file through `--args`. The JVM
version uses upstream item and unit serialization to verify the applied
wave, clock, core copper inventory and Dagger entity coordinates.

The [snapshot dispatch build](https://github.com/levkeveli/Min3DStry/actions/runs/44828359834)
passed on the Old and New 3DS profiles in Azahar 2126.2 at both `-O0`
and `-O2`. Each run rejected build 159, joined the stock v160.8 server,
applied wave 1 → 2, then rejoined and applied wave 2 → 3 after a
13-second wait. Each join registered a different Dagger in the upstream
sync group. The second join logged a TCP keepalive during the wait, and
the server recorded both departures. The optimized probe's page-rounded
ELF load segments account for 28.04 MiB. Including the configured heap,
stack and SOC buffer brings that subtotal to 45.29 MiB.

The same optimized probe shared a Glacier session with the unmodified
[v160.8 desktop client](https://github.com/Anuken/Mindustry/releases/tag/v160.8)
on each Azahar profile. The PC client stayed connected through both ARM11
joins and wave transitions. The desktop view showed the ARM11 player at
the core. To repeat the test, launch the official desktop JAR and add
`--model old3ds --desktop-name "Min3DStry PC Oracle"` to the verifier
command. Join the printed loopback address in the desktop game with that
player name. Repeat with `--model new3ds`.

Add `--movement` to check the outbound player snapshot path. After the
server assigns the probe an upstream unit, the probe moves that unit
east and sends the generated `ClientSnapshotCallPacket` over Arc UDP.
The stock server's console reports the same unit's coordinates and the
last sequence it accepted before the verifier triggers the next wave.
The [movement build](https://github.com/levkeveli/Min3DStry/actions/runs/44831430179)
at `-O2` passed on both Azahar profiles with the unmodified v160.8
desktop client connected. The server accepted snapshot 19 on both joins
on each profile, with the unit moving from x = 648.0 to about x = 680.63.
In the Old 3DS run the PC renderer showed the ARM11 player's unit move
from the core to the east during the scripted check.

An [updated build](https://github.com/levkeveli/Min3DStry/actions/runs/44832282453)
drains pending TCP input during shutdown with a 250 ms deadline.
Both console profiles passed the movement and reconnect checks at
`-O0` and `-O2`. The stock server reported orderly departures on both
joins in all four runs.

For interactive input, append `controls` after the address and port in
`/3ds/min3dstry/server-endpoint.txt`. The probe loads the upstream world
and waits for the server to assign a unit. The Circle Pad and D-pad move
the unit, releasing the input lets it decelerate, and START disconnects.
The top screen shows the session log.

### Stock sound effects and soundtrack

Add `--live-audio --desktop /path/to/Mindustry.jar` to the original atlas
stager with `--singleplayer` for a combined build or `--multiplayer` for
a standalone live renderer. The stager verifies the pinned desktop JAR,
keeps all 205 original effects and 16 original music files, and indexes
22.05 kHz PCM effects by their stock IDs. The 194 short effects use a
bounded cache of 16 clips and 640 KiB. A 205-byte stock-ID index reduces
resident cache lookups from up to 16 slot comparisons to one indexed access.
The eviction policy, PCM budget and stream lanes stay the same. The 11 long effects use four
double-buffered streams. The original Vorbis soundtrack uses its own
NDSP channel and the pinned SoundControl rules.

The graphical live path uses Arc's gain, pan, pitch and position,
including original server sound and soundtrack rule packets. Its
building ambience sampler runs at the original 20 Hz interval. World
loads reset the voice and track state. In the combined binary, the live
mixer starts in the Join path. The standalone singleplayer target uses the
shared world renderer without compiling the live audio adapter.

Run `python3 tools/verify_live_stock_audio.py /path/to/terrain-assets`
to exercise the PCM cache and stream decoder controls with the host
mixer mock. The JVM reference verifies the original registry, music
rules, and ambience. The live Glacier replay loads an active Mechanical
Drill, requests the stock UI, positional and streamed sound packets, and
applies the original `game1` soundtrack rule. The verifier accepts stock server output with or without terminal colors.

```bash
python3 tools/verify_stock_live_audio.py \
  --rom /path/to/upstream-probe.3dsx \
  --server /path/to/server-release.jar \
  --output build/stock-live-audio
```

The [unified ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/45121495805)
passed the stock-server replay on both Azahar 2126.2 profiles. Each route
resolved the original UI, wave, wind, drill and Gamma sounds. The music
decoder read 4,096 stereo frames of the original game1 track and closed
cleanly on disconnect. Each run reported 491,744 bytes of cached PCM.
Azahar used its missing-DSP fallback. Audible NDSP playback still
requires a physical console.

Add `--weather` to the unified audio verifier to have the stock Java server
send rain, snow and sandstorm while the client is playing. The ARM11 client
decodes the original weather packet and uses the server's stock entity
snapshot to create each `WeatherState` with its server-assigned ID. It
advances those entities and routes their sound through stock `SoundControl` fades. The
replay checks the original sound IDs, centered playback and the active DSP
mode. The JVM reference also checks the shared sporestorm sound and fade
after expiry.

The [unified ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/45138219018)
replayed all three loops on both Azahar profiles during stock-server play.
The replay also checked the connected unit's movement and weapons and
rejected entity snapshot decode errors. Azahar used the no-DSP fallback.

The live client draws the original weather underlay and overlay through the
same viewport and noise textures as offline play. Add
`--controls --verify-weather-layers --terrain-atlas /path/to/sprites.aatls`
to the Glacier replay. The stock server sends rain, snow, sandstorm and fog.
The verifier checks both repeating textures and compares the world and
touch screens. The JVM reference exercises all six stock weather types and
checks the original water splash sprites.

Both Azahar 2126.2 profiles passed the visual check with the same
[ARM11 network build](https://github.com/levkeveli/Min3DStry/actions/runs/45181589111).
With deferred graphics enabled, stock weather changed 1,316 sampled
world pixels on the Original 3DS profile and 266 on the New 3DS profile.
The sampled touch grid stayed unchanged on both.

Run the same verifier with `--controls --model old3ds` and then
`--controls --model new3ds`. Follow its prompts to move right with the
D-pad, move up with the Circle Pad, and leave after the next wave.
The verifier checks the stock server's position and continued receipt
of snapshots while the unit is stationary. The original scripted
`--movement` check remains available for unattended runs.
Add `--controls-replay` to replay held D-pad, Circle Pad, and START inputs
on Azahar 2126.2. It generates a temporary input movie, and the ARM11
probe receives those events through its libctru input calls.

The [controller build](https://github.com/levkeveli/Min3DStry/actions/runs/44835928843)
passed both directions on Old and New 3DS profiles at `-O0` and `-O2`.
Each test started at (648, 208). The stock server confirmed eastward
movement from the D-pad and northward movement from the Circle Pad.
After each release the unit stayed at the same coordinates while the
server continued to accept newer snapshots. The probe applied wave 2
and START closed the connection. The optimized build also passed the
scripted movement regression on Old 3DS. These checks use the debug
console on the 3DS side. The distance moved in each replay varied with
emulation timing.

### Render the live multiplayer Glacier world

Use `-Pprobe=network-render` to generate the graphical ARM11 client.
Prepare the pinned Glacier atlas with
`arm11/prepare_terrain_assets.py --multiplayer --desktop /path/to/Mindustry.jar`
using the official v160.8 desktop JAR, then pass both
`--network` and the resulting terrain assets directory to `arm11/build.sh`.
Put the official `sprites.aatls` beside `server-endpoint.txt` on the SD
card. The existing address and port connect directly to the Glacier
session. The top screen shows the received terrain, Nucleus cores and
the Gamma and Dagger body sprites from the original atlas. The camera
follows the server-assigned unit while the controls send upstream
movement snapshots. The bottom screen displays the connection log.

Run the live verifier with `--controls --controls-replay --terrain-atlas
/path/to/sprites.aatls`. It captures the top screen at spawn and after
each direction, compares the viewport against the server's settled
position, and checks wave reception and START disconnect.

The [optimized ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44843082564)
and the [debug ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44843103275)
passed this replay in Azahar 2126.2 on both console profiles. The server
spawned the player at (648, 208), then confirmed movement east and north
from the D-pad and Circle Pad respectively. At each stop the top-screen
viewport matched the server position. The client received wave 2, and
START closed its connection.

### Place a conveyor in the live stock session

In the graphical probe, press A to queue the pinned Conveyor four tiles
east of the controlled unit. The frontend uses upstream `BuildPlan`
validation and sends the queue in `ClientSnapshotCallPacket`, following
`NetClient.sync`. The server owns construction, rotation, team and
inventory. The client applies the generated upstream
`BeginPlaceCallPacket`, `ConstructFinishCallPacket`,
`RemoveQueueBlockCallPacket` and `BlockSnapshotCallPacket` handlers.
The viewport draws finished conveyors with the original
`ConveyorBuild.draw` and the packed v160.8 conveyor atlas.

Add `--building` to the graphical verifier to test an A press at spawn.
The verifier compares the original server's tile, conveyor rotation,
team and copper before and after placement. For a shared session, add
`--desktop-name "Min3DStry PC Builder"` and join from the stock v160.8
desktop client. Observe the ARM11 conveyor at (85, 26) on PC, then use the
PC build menu to put a second Conveyor at an empty tile in the ARM11
viewport while the ARM11 player stays near spawn. Tile (85, 28) is one
option. The verifier checks the builder identity and observed tile,
rotation, team and copper on the stock server, then captures both
conveyors on the top screen. Use `--model` for one console profile per
desktop connection.

The [devkitARM build](https://github.com/levkeveli/Min3DStry/actions/runs/44844853670)
uses the pinned v160.8 server and assets. The unmodified v160.8 Java desktop
JAR used for the shared session has SHA-256
`6dd6da921d5021a84823456e05b477ee8de8511990d40de850b37dd0905152f2`.
Both Azahar 2126.2 profiles passed the shared-session verifier through
START while the desktop stayed connected. On each profile the ARM11
placement at (85, 26) completed on team 1 at rotation 0 and reduced
copper from 200 to 199. The stock desktop drew that placement, then
placed a conveyor at (86, 24) on Old 3DS and (76, 24) on New 3DS.
The stock server confirmed the desktop builder identity, team 1,
rotation 1 and 198 remaining copper in both sessions. ARM11 applied and
drew both conveyors.

### Build and remove blocks with the touchscreen

The graphical multiplayer probe shows a bottom-screen palette after it
loads Glacier. Select Conveyor or Copper Wall, then tap the matching cell
in the bottom grid. The grid follows the 16 × 12 viewport on the top
screen. Rotate turns rotatable blocks a quarter turn. Remove toggles
deconstruction and gives the cursor a red outline. A submits at the
cursor, R rotates, and B toggles removal. For a placed Sorter or Inverted
Sorter, tap Config beside the grid, then tap the building. Select an
item or tap the active item again to clear it. The choices use the
original item eligibility rule from `ItemSelection.java`.

The multiplayer image keeps the original v160.8 translation bundles in
RomFS. It loads the 3DS system language through Arc's `I18NBundle` before
creating content so categories, blocks and items use the game's names.
To choose a packaged locale for the graphical probe, put its code in
`/3ds/min3dstry/locale.txt` on the SD card. For example, use `de` for
German or `pt_BR` for Brazilian Portuguese. A missing or unknown code
uses the console language. Some controls specific to the 3DS probe still
use English labels.

The touchscreen block catalog and Sorter item menu draw their original
icons. Multiplayer asset preparation uses the stock v160.8 registry and
`UnlockableContent.loadIcon` to select each texture by the upstream ID.
It exports 425 block icons, all 22 item icons, and seven original unit
icons for the stock configurable factory plans. The renderer keeps up
to six icon textures resident, with a combined texel budget of at most
384 KiB. It replaces each row's old texture after the preceding GPU
frame completes.

To verify the original crops and 3DS texture pixels independently, run
these commands from the repository root with the pinned asset and server
JARs and tex3ds v2.3.0 on PATH. The first command writes to a new
verification directory.

```sh
mkdir menu-icon-reference
java -Djava.awt.headless=true -cp /path/to/server-release.jar \
  tools/UpstreamSpriteAtlas.java /path/to/assets.jar menu-icon-reference --menu-icons
java tests/tools/VerifyUpstreamMenuIcons.java menu-icon-reference
```

The verifier compares the generated headers, alpha bytes and all visible
RGBA texels against devkitPro's tex3ds output. It compares transparent RGB
against the exported PNG because tex3ds clears RGB where alpha is zero.

Add `--menu-icons` to the `--touch-config --controls-replay` verifier
to check six rendered block icons and six item icons in both touchscreen
captures.

The [icon build](https://github.com/levkeveli/Min3DStry/actions/runs/44857778814)
passed this replay on both Azahar 2126.2 profiles with German labels.
Both captures showed the original Distribution and Sorter menu icons.
The stock server accepted the same Copper, Lead and clear configuration
sequence and both clients reached wave 2 and disconnected normally.

Loading the German bundle exposed a monitor exception during the original
`PlanetGrid.create` subdivision on ARM11. In the graphical build that
method runs synchronously on TeaVM C's cooperative execution lane. The
upstream cache, recursion and grid calculations are preserved.

Tap List beside the grid to browse the upstream construction catalog.
The arrows switch categories and the footer switches pages. Tap a block
name to return to the grid with that block selected. The build extracts
the visibility, host unlock and order methods from the pinned
`PlacementFragment.java`. The JVM test on the captured Glacier session
found 139 selectable entries and checked their block identities, category
navigation and the hide-banned rule.

Placement and deconstruction enter the original unit build queue. The
stock server applies the construction costs and refunds and sends its
original placement and deconstruction packets. The rendered probe uses
the original Conveyor and Copper Wall sprites. Debug messages continue
through `svcOutputDebugString` while Citro2D draws the bottom screen.

Add `--touch-build --controls-replay` to the graphical verifier command
using Azahar 2126.2. It taps Rotate, places a Conveyor at (85, 26) and
a Copper Wall at (86, 26), removes the wall and builds a Router at
(87, 26) from the second distribution page in a stock Glacier session.
It reads team, rotation, builder identity and copper from the
stock server, checks the cursor and grid in both screen captures, and
then exercises movement and START. For the JVM reference, use
`runBuildControlsJvm -Pprobe=network-render --args=/path/to/glacier-world-stream.bin`
with the captured Glacier WorldStream. The graphical probe still packs a
Glacier-specific atlas. The remaining block visuals, interface text and
configuration for other block types are tracked in issue #27.

The [devkitARM build](https://github.com/levkeveli/Min3DStry/actions/runs/44850937824)
passed the touch checks at `-O0` on both Azahar 2126.2 profiles. The
stock v160.8 server attributed both placements to the ARM11 player on
team 1, applied Conveyor rotation 1, and reported 200, 199, 193 and 196
copper before placement, after each build and after the wall refund.
The captured wall sprite appeared at the selected cell and cleared on
removal while the adjacent Conveyor remained.

The [catalog build](https://github.com/levkeveli/Min3DStry/actions/runs/44852094972)
opened Distribution page 2 and placed the original Router at (87, 26)
on both Azahar 2126.2 profiles. The stock server attributed the placement
to the ARM11 player on team 1 and reduced copper from 196 to 193. Both
captures showed the Router sprite after construction.

For the configuration replay, use `--touch-config --controls-replay`
with the same graphical verifier command. The fixture gives the
starting team enough Lead for one Sorter if needed. The replay places
the Sorter from Distribution page 2, selects Copper, receives Lead from
the stock server's `Building.configureAny` call, then clears the selection
by tapping Lead again. The probe uses `Building.configure`, generated
`TileConfigCallPacket` handlers and the original `SorterBuild.draw`.
The [configuration build](https://github.com/levkeveli/Min3DStry/actions/runs/44853250034)
passed this round trip on both Azahar 2126.2 profiles. The captured
Sorter changed from its unconfigured sprite to Copper and then Lead,
and returned to its first appearance after clearing the selection.
The JVM test also checks that selecting and clearing Copper changes
the original routing decisions for both Sorter variants.

Add `--locale de` to the graphical verifier to stage the override and
verify the selected bundle and its original labels. Pass an extracted
`assets/bundles/bundle` base path as the second JVM reference argument to
exercise all 35 packaged bundles and 12 system language mappings. The
JVM reference also compares the cached grid geometry at subdivision
levels 0–3 with fingerprints from the official v160.8 JAR.

The [English ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44854486151)
passed the Old 3DS catalog replay and the New 3DS movement replay. The
[German ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44856408064)
opened the translated catalog and Sorter menu on both Azahar 2126.2
profiles. Stock translations such as `Phasen-Förderband`, `Überlauftor`
and `Kupfer` appeared in the captures.

Before the snapshot dispatch extension, the [devkitARM verification build](https://github.com/levkeveli/Min3DStry/actions/runs/44824442974)
passed at `-O0` and `-O2` on both Azahar 2126.2 console profiles. Each run
rejected build 159 with `clientOutdated`, then joined Glacier twice with
build 160 and the same test identity. Both joins loaded the 150 × 250 map
with two cores, confirmed the connection and decoded an upstream state
snapshot. The server reported both departures. Its normal disconnect
callback logs `closed`, while its scheduled connection check can log
`disappeared` if it observes the closed transport first. Within each run,
the terrain fingerprint matched between the two joins.

At `-O2`, the Old 3DS profile loaded world transfers of 11,240 and
11,310 bytes with fingerprint `737c3c0723e849c0`. The New 3DS profile
loaded transfers of 11,708 and 11,783 bytes with fingerprint
`e65ad905aa4657a4` from its separately started server. All four
live state snapshots reported wave 1 and 145 bytes of core data.

The standard build's ELF load segments total 25.11 MiB after page
rounding. With the 16 MiB managed heap, 256 KiB native stack and 1 MiB
SOC buffer, these components account for 42.36 MiB. Physical Wi-Fi and
hardware memory still need verification.

The SOC adapter accepts the pending-connect result exposed by Azahar on
Windows and still checks `SO_ERROR` before sending packets. The probe
clears client mode before calling the original `Logic.reset` between
connections, matching the order of the upstream disconnect path.

### Verify upstream building layers

The live renderer traverses building footprints in the visible tile grid and
draws a multi-tile building once when any of its tiles is visible. It applies
the cached and dynamic flags, layer values and visibility check from the
pinned [BlockRenderer](https://github.com/Anuken/Mindustry/blob/19a0f40d44514f4802a8b79770456e7e32e34da0/core/src/mindustry/graphics/BlockRenderer.java).
The Arc batch adapter orders sprite commands and callbacks by layer, keeps
their submission order at equal depth and captures the original atlas
coordinates and blend mode. The native backend maps Arc normal, additive and
disabled blending to Citro3D.

Use the existing pinned Gradle settings with `-Pprobe=network-render`:

```sh
gradle runBuildingLayersJvm --args='/path/to/glacier.msav /path/to/sprites.aatls /path/to/block_colors.png'
```

Take `block_colors.png` from `assets/sprites/` in the stock v160.8 asset
archive. The multiplayer asset pack places the same file in RomFS.

The JVM verifier checks the sorted sprite state and actual upstream Conveyor,
Large Copper Wall and Mechanical Drill draw order. The wall's anchor is
outside the viewport, and a second wall lies entirely outside. The live
verifier's `--controls --building-layers --world-atlas` mode loads the
wall and drill through the stock Java server's original world stream.
The [ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44862056777)
passed on both Azahar profiles. The verifier checked the original wall,
drill and Core Nucleus colors and confirmed that the wall was clipped
to the viewport.

Damaged buildings use the original `Building.drawCracks` method.
The graphics build stages the generated class from the pinned server JAR
and redirects the crack texture field lookup to the 56 original atlas
regions. The existing damage-frame selection, rotation and tint run
unchanged, including Drill's inherited crack draw between its base and top
layers. The JVM fixture checks a cached wall and a dynamic drill at
half health. Add `--building-cracks` to the live building-layer check to
verify the same state from the Java server.
The [ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44862695989)
passed this check on both Azahar profiles. For each profile the 800
visible wall pixels matched a blend of the original wall and crack
textures within one RGB level, accounting for nearest-texel ties.

The liquid atlas supplies the 50 original liquid frames and 50 gas frames.
Graphics builds stage the pinned `Conduit` and `LiquidBlock` sources with
their frame lookup redirected to that atlas. The live probe advances
Arc's animation clock and runs the original conduit smoothing expression
on replicated liquid amounts. The stock Java server runs liquid transfers.
The JVM verifies two water frames through straight and reflected corners
and the original padding of a tiled gas draw.

Run the live verifier with `--controls --liquids --terrain-atlas` to
check a water route from the stock Glacier world stream. The
[ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44864567820)
passed on both Azahar profiles. The straight conduit and both plated
elbows showed animation. All 466 opaque comparison pixels on the elbow
shells matched the nearest original texels. The atlas cache now recycles
within the available linear heap, preserving space for the touch catalog.

Solid world shapes use the original
[Arc Fill vertices](https://github.com/Anuken/Arc/blob/7445105cd2683daf5b9ac7033ebb07265d3e814d/arc-core/src/arc/graphics/g2d/Fill.java)
and the original SpriteBatch triangle indices. The ARM11 backend submits
two Citro2D triangles with the original per-vertex colors and blend state.
The JVM checks the Phase Weaver line, the Overdrive outline and the
Shockwave Tower polygon, as well as draw ordering with reused vertex arrays.

Run the live verifier with `--controls --building-effects --terrain-atlas`
to load the server's frozen active Phase Weaver and Overdrive states.
The [ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44865356376)
passed on both Azahar profiles, including the original accent RGB at
four points on the Phase Weaver line.

Sprite mixing uses Arc's original tint and mix values. The native
renderer tints the Citro2D fade endpoint because Arc applies the sprite
tint after mixing the texture and mix colors. The original texture alpha
is preserved. The JVM checks the stock Payload Conveyor with an empty
crop, a partial team glow and a full team glow.

Run the live verifier with `--controls --payload-mix --terrain-atlas`
to load both glow strengths from a stock Java Glacier session. It also
checks the original base through the transparent overlay and at pixel
centers on an atlas tile boundary, and verifies that the subsequent Phase
Weaver line and touchscreen palette retain their colors.
The [ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44866500499)
passed on both Azahar profiles. Per profile, 616 opaque glow pixels matched
the original atlas and Arc mix equation within one RGB level. All 3,268
sampled base pixels under transparent overlays matched exactly after
clamping the internal atlas tile edges.

Payload Conveyors use upstream `updatePayload` to reconstruct a carried
building's position from the progress and rotation in the stock building
stream. Upstream `BuildPayload.draw` draws the building and its atlas
shadow. The graphics adapter loads original block icons with upstream
`loadIcon`, which lets the Conveyor and Payload Conveyor families use
their original `payloadDraw` overrides.

The JVM round-trips ten blocks through the original serializer, including
both Copper Wall sizes, the Mechanical Drill, all three belt tiers and
standard and reinforced Payload Conveyors and Routers. It checks original
atlas regions, position, shadow and the drill's upstream depth order.
Run the live verifier with `--controls --carried-buildings --terrain-atlas`
to check both wall sizes, a Mechanical Drill, a Conveyor and a Payload
Router against their upstream atlas colors in a stock Java Glacier session.
The [ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44867577413)
for the wall-only fixture passed on both Azahar profiles. The
[expanded ARM11 fixture](https://github.com/levkeveli/Min3DStry/actions/runs/44870610745)
passed on both profiles and matched all 7,600 opaque pixels from the
five carried sprites per profile, allowing either neighboring texel
at exact nearest-neighbor ties.

The live client alternates TCP and UDP while draining up to 16 packets
before drawing the next frame. This lets it catch up on stock snapshots
when emulation or rendering takes longer than the snapshot interval.
The JVM dispatch check replays a captured v160.8 block snapshot covering
both sides of a wall handoff. Run the live verifier with
`--controls --payload-handoff --terrain-atlas`. After connecting to
Glacier, the verifier lets the stock server transfer a Copper Wall and
a Dagger between two pairs of conveyors, pauses at known positions and
waits for its regular block snapshot. It checks that both source belts
are empty and that the cargo renders beyond their reach. The initial wall
[ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44869587011)
passed the wall-only handoff on the Old and New 3DS Azahar profiles.

The Gamma and Dagger use upstream `UnitType.loadIcon`, `UnitType.load`
and `UnitType.draw`. Their sprites run through the Arc layer queue with
stock shadows, engines, mirrored weapons and team-colored cells. The JVM
also traces the stock Dagger leg and base sprites. When the desktop
renderer is absent, the staged `Drawf.buildBeam` selects Mindustry's
existing unshaded line beam. The JVM verifies its two lines and focus square.

Run the live verifier with `--controls --unit-layers --terrain-atlas`
to see both free and carried Gamma and Dagger units streamed by the
stock server in paused Glacier. Upstream `UnitPayload.draw` handles
the carried pose, suppresses the Gamma's flight exhaust and restores
its elevation afterward. The JVM round-trips both serialized units and
checks the original six-world-unit offset on an incoming carrier.
The live verifier checks the free and carried team cells, the free Gamma's
exposed engine and the Dagger weapon tips in both poses. The first
[ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44871445657)
passed the free unit capture on both Old and New 3DS Azahar profiles.
The same build passed the `--controls --controls-replay --building`
replay on both profiles, including live construction, movement with
both inputs, wave synchronization and disconnect.

The [unit payload ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44872269291)
passed the free and carried unit capture on both profiles. On the same
build, the stock server's periodic block snapshot moved a Copper Wall
and a Dagger to their receiving belts after the client joined.

The unit renderer loads 30 Serpulo types, including all three core
drones, the five assault mechs, the five attack aircraft, Crawler,
Nova through Vela, Mono, Poly and all ten ships. The JVM traces each stock body,
cell and available weapon and heat sprites. The Quasar's
`ForceFieldAbility.draw` uses its original unshaded polygon and outline
when the desktop renderer is absent, matching the construction beam's
use of the stock unshaded mode.

Run `--controls --unit-roster --terrain-atlas` to check representative
mechs and aircraft streamed by an unmodified v160.8 server, plus the
outline of an active Quasar shield. The
[ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44872900057)
passed on both Old and New 3DS Azahar profiles with Alpha, Beta, Flare,
Fortress, Pulsar, Vela and Quasar in the same Glacier viewport.

The live draw path loads stock unit art when the unit or its payload first
appears in the viewport. It reads each type from the upstream content registry.
The JVM reference drew all 68 v160.8 world unit types with the official atlas,
including the Anthicus missile's textured quad and the segmented crawler
sprites. The registry also has two internal `BlockUnit` types that upstream
keeps attached to buildings. This check also covers team tint, weapon layers,
payloads, naval wakes, tank treads, and the Quasar shield. Add
`--expanded-unit-roster` to `--controls --unit-roster --terrain-atlas` to test
the expanded roster. The stock Glacier server sends an Elude, an Anthicus
missile, and a Mega carrying a Horizon. The verifier checks when their
atlas art loads and compares the regions before and after the additions.
The original [ARM11 test build](https://github.com/levkeveli/Min3DStry/actions/runs/45063728314)
rendered the Elude and missile on both Azahar profiles and passed the existing
team-cell and Quasar shield checks.
The same build also passed the live wall and Dagger handoff on both profiles.
The [combined ARM11 replay](https://github.com/levkeveli/Min3DStry/actions/runs/45116142229)
passed all three framebuffer comparisons on both Azahar profiles and
loaded the carried Horizon art through the live draw path. Use
`--unified-boot` with the combined ROM to select Join and keep the
camera still.

For naval wakes, the build exposes the original `WaterMoveComp` wake
update from the pinned generated `UnitWaterMove` class. The client
interpolates remote units with their stock network interpolation method,
then advances the wake history and calls the generated entity draw.
The asset pipeline packages the original `assets/sprites/block_colors.png`
for the upstream palette loader. This gives the wake the source water
color. The JVM checks both Risso wake trails, their color and that the
wake update leaves the boat's simulation state intact.

Run `--controls --naval-wake --terrain-atlas` to stream a Risso and
Retusa from the Java server, then check both Risso wakes after sending
a controlled sequence of stock entity snapshots. The
[ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44874607258)
passed on both Azahar profiles with 22 exact shallow-water wake pixels
on each side of the Risso per profile.
The same build passed pad construction on Old 3DS and touch construction
on New 3DS, including settled D-pad and Circle Pad movement, wave sync
and disconnect. The touch verifier waits for the matching presented
pixels and gives each movement time to settle before sending the next.

Stell, Locus, Precept, Vanquish and Conquer use the original Erekir
tank draw path and atlas strips. The visual update uses upstream
`updateLastPosition` and `deltaLen` to advance the tread frame by distance
without running the stock tank physics. The JVM checks frame selection
and both sides of every tread strip across all five tanks.

Run `--controls --tank-treads --terrain-atlas` for the stock Stell and
Locus fixture on Glacier. The verifier compares the original Locus tread
colors as the tank moves, aligning each comparison to the original hull.
The [ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44876093432)
passed on both Old and New 3DS Azahar profiles. The fixture matched the
original resting tread strip under the stock soft shadow, then observed
changes on both sides while receiving stock unit snapshots.

The live renderer uses the map streamed by the server and draws all six
stock Core Blocks through their upstream draw paths. The JVM checks the
original atlas region for each core. Run
`--controls --map-spawn Fortress --terrain-atlas <sprites.aatls>`
to compare the client world and camera with the stock server. The
Fortress fixture checks its 256 × 256 map, Core Shard at tile (116, 73),
Alpha spawn, and five original Core Shard pixels outside the unit shadow.
The [ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44877025445)
passed these checks against the unmodified v160.8 server in Survival mode
on both Old and New 3DS Azahar profiles. Both profiles also passed the
Glacier Core Nucleus, wall and drill regression on the same build.

Evoke, Incite and Emanate use the upstream unit draw path and original
atlas regions. The JVM checks all three bodies and team cells as part of
the 38-unit draw test. To check The Onset on the stock server, run
`--controls --map-spawn "The Onset" --erekir-sector onset --terrain-atlas <sprites.aatls>`.
The verifier imports the unchanged campaign map from the official server
jar and hosts it in Survival. It checks the 512 × 512 map, Core Bastion at
tile (276, 107), Evoke spawn, and pixels from the original core and hull.
The TeaVM world policy exposes the stock map objective constructors and
serialized fields to Arc JSON. The test checks the streamed objectives,
dependency and marker counts, and the first objective's 60 beryllium target.
The earlier 16 MiB live probe exhausted its managed heap while allocating
The Onset's tiles. The live probes use a 24 MiB managed heap and keep the
TCP session alive while decoding the world. The graphical client initializes
logic globals before the decode, then loads the atlas, graphics, and fonts
after the decoded world and posted tasks are ready. The TCP keepalive covers
world decoding, graphics initialization, and the world fingerprint through
the client’s join confirmation. To check the
ordering during a rendered join, pass `--require-deferred-graphics` to
`tools/verify_upstream_live_net.py`. The
[24 MiB build](https://github.com/levkeveli/Min3DStry/actions/runs/44879228986)
passed the Fortress spawn and emitted the TCP keepalive on both Azahar
profiles. The larger Onset map still triggered invalid pointer accesses in
TeaVM's compacting collector on the Old 3DS profile. A
[fixed-size heap build](https://github.com/levkeveli/Min3DStry/actions/runs/44879656955)
reproduced the fault. The debug probe's ELF, heaps, stacks and SOC buffer
total 65.04 MiB before GC metadata, above the Original 3DS application
budget. Large map loading and memory are tracked in
[#141](https://github.com/levkeveli/Min3DStry/issues/141).

A debugger watchpoint on TeaVM's 3,236-entry static-root table caught the
overflow in `GC.calculateRelocationTargets`. Relocation records grew past
the 1.5 MiB scratch area and wrote over the root entries. The ARM11 adapter
keeps the original compacting collector and moves only its relocation
table to temporary native storage if the shared scratch area fills. It
rebases the live record cursor, releases the allocation after compaction,
and checks bounds before publishing free-chunk entries. The managed heap
size is unchanged. Add `--require-relocation-spill` to the Onset verifier
to require a completed collection that exercised the new path.

The first bounded build completed repeated busy collections, with a
relocation table of up to 2,325,072 bytes, while the map continued loading.
Binding the factory method once per stock Block removed the allocation in
each Tile constructor and default setBlock call. The JVM round-trip test
preserved Glacier's fingerprint and v13 save marker. On ARM11, The Onset
then reached the upstream WorldLoadEvent with its keepalive active and
exhausted the 24 MiB heap while allocating the Pathfinder tile grid.
Remote clients now call the original tile-cost packer on demand. Local
simulation and the server retain the full grid for the flowfield thread.

The resulting [ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44901450104)
loaded all 262,144 tiles and 743 building anchors from the unmodified
v160.8 server on both Azahar profiles. Both kept the session active,
restored 20 objectives, 19 dependency links and 20 markers, verified the
first objective's 60 beryllium target, and matched eight original atlas
samples across Evoke and Core Bastion at the stock spawn.
The same Onset checks passed at both `-O0` and `-O2`. The builds reserve
65.03 MiB and 62.11 MiB respectively for load segments, stacks, heaps and
the SOC buffer. These subtotals exclude GC metadata and other native
allocations. Physical-console memory and frame rate remain to be verified.

The renderer still selects blocks that use the supported sprite operations.
Textured raw vertices, additional payload types and other rendering services
are tracked in [#139](https://github.com/levkeveli/Min3DStry/issues/139).

### Verify Erekir construction

The touchscreen starter shortcuts use the planet from the streamed rules.
On Erekir they select the stock Duct and Beryllium Wall and show the original
localized block names. Conveyor and Copper Wall remain the Serpulo shortcuts.
The original build queue and BlockRenderer handle placement and drawing.

Run the live verifier with
`--controls --controls-replay --map-spawn "The Onset" --erekir-sector onset --erekir-build --terrain-atlas <sprites.aatls>`.
The verifier hosts the original map with the stock server command
`host The_Onset survival`. The map's Attack flag stays set, and the fixture
adds 16 beryllium to the Core Bastion. The replay rotates the Duct with R,
places it at (280, 107) by touch, and then places a Beryllium Wall at (280, 106).
The verifier checks the server's placement, rotation, builder and balances
of 15 and 9 beryllium, then compares samples from the original atlas.
The pinned JVM control check also exercises the touchscreen Rotate button.

The [devkitARM build](https://github.com/levkeveli/Min3DStry/actions/runs/44903239394)
passed in Azahar 2126.2 Original and New 3DS modes using the unmodified
v160.8 server. In both modes the server recorded Duct rotation 1 and Beryllium
Wall rotation 0, attributed both builds to the ARM11 player, and deducted
exactly seven beryllium. The presented sprites matched the sampled RGB
values from the original atlas. Both modes also passed the Fortress spawn
capture and reported the Serpulo Conveyor and Copper Wall shortcuts.

To repeat with an unmodified v160.8 desktop peer, add
`--model old3ds --desktop-name "Min3DStry PC Builder"` and join the printed
loopback server with that player name. Repeat with `--model new3ds`. Both
profiles passed the placement and sprite checks while the official desktop
JAR stayed connected. With the New 3DS profile, the desktop view showed the
ARM11 Evoke and the newly placed Duct pointing north as the displayed
beryllium balance went from 16 to 15.

### Stock Erekir assembler production

The JVM check `runStockAssemblerJvm` runs a v160.8 Tank Assembler on the
original Erekir Caldera map. It supplies cyanogen and power through stock
blocks and delivers four Stell units and ten large Tungsten Walls. It checks
that all four builder drones reach position, that assembly stops without
cyanogen and that the stock save resumes with the same inputs, progress,
drones and rally point. The normal offline simulation finishes the Vanquish
and consumes the payloads after reload.

The check takes the original Erekir `caldera-erekir.msav`, output paths for the
in-progress and completed saves, and the stock English bundle stem.
`tools/verify_stock_assembler.py` reopens both files with the unmodified
v160.8 Java server and checks the saved materials, drone count, production
progress, completed unit and rally point. This evidence covers host simulation
and save interoperability. Handheld interaction and rendering require separate
verification.

### Stock Erekir payload production and recycling

`runStockPayloadLoopJvm` runs an original Constructor, Reinforced Payload
Conveyor and Small Deconstructor on Erekir Caldera. The stock blocks wait for
power, consume both original materials and pass the original Reinforced
Container through the production line. The check saves during recycling,
reopens the active payload and its fractional material buffer, and resumes
until all 45 tungsten and 60 graphite have been returned. The fixture uses a
1.5 build-cost multiplier and a 0.25 manual demolition refund multiplier to
check that payload recycling uses the original build-cost rule.

Use the assembler check's argument order. The separate
`tools/verify_stock_payload_loop.py` reopens both saves with the unmodified
v160.8 Java server. This checks offline simulation and save interoperability.

### Player mining input

Tap Mine beside the touchscreen grid and select a deposit. Tap that target
again to stop. The 3DS selects a world tile and uses the same upstream
`Unit.validMine` and item acceptance checks as the v160.8 player input.
Movement outside mining range clears the target. `ClientSnapshotCallPacket`
carries the target to the server, where the original MinerComp handles
extraction and item delivery.

The stock mining beam uses Arc's textured `Lines.line` draw. The batch
recovers the original line's rectangle from its UV corners and draws it
through the same paged atlas as other world sprites. The pinned JVM
building-layer test checks the stock mining texture, rotation and tint.

`runBuildControlsJvm` checks that Gamma selects copper floor ore, Evoke
selects beryllium wall ore, incompatible and out-of-range targets are
ignored, a carried stack can prevent selection, and targets can be switched
or canceled. Use the live verifier
with `--controls --controls-replay --terrain-atlas <sprites.aatls>` and one of:

- `--mining wall --map-spawn "The Onset" --erekir-sector onset`
- `--mining floor --map-spawn "Ground Zero"`

Each scenario loads the original campaign map from the pinned server JAR
and starts with zero of the tested item. It checks the server's selected
tile, core deposits, the client's core inventory update and the unchanged
balance after cancellation on The Onset or movement out of range on Ground
Zero. Progress is tracked in
[#176](https://github.com/levkeveli/Min3DStry/issues/176).

The [devkitARM build](https://github.com/levkeveli/Min3DStry/actions/runs/44908331970)
passed the Onset replay in both Azahar 2126.2 profiles. Original 3DS mined
144 beryllium from tile (294, 110), and New 3DS mined 142 from tile (291, 107).
The unmodified v160.8 server recorded both balances, each ARM11 client
received the inventory updates, and the balances held after cancellation.

The [Ground Zero build](https://github.com/levkeveli/Min3DStry/actions/runs/44908976165)
passed both profiles on the original map. Alpha mined copper at (129, 49),
and the ARM11 clients received the stock core inventory updates. Moving
outside the original unit's mining range cleared the server target and
left stable balances of 148 copper on Original 3DS and 149 on New 3DS.

### Live campaign objectives

The live client routes the v160.8 set, clear, and complete objective
packets to their original generated client handlers. The stock game
updates the objective graph, flags, and completion logic.

The pinned JVM snapshot reference round-trips all three generated
packets. It checks that the 60-beryllium objective survives the set
message, that its dependent research objective becomes eligible after
completion, and that clearing the executor removes the objectives.

Add `--verify-objectives` to the Onset wall mining replay. The stock server
starts with zero beryllium and objective 0 active. When the player mines the
required 60, the verifier compares the server and ARM11 completion record,
the eligible BuildCountObjective at index 1, and the objective flag count.

The [devkitARM build](https://github.com/levkeveli/Min3DStry/actions/runs/44910114596)
passed the replay on both Azahar 2126.2 profiles with the unmodified
v160.8 server. Both clients completed the original ItemObjective at
index 0, made index 1 eligible, and matched the server's objective flag
count. Index 1 requires one Turbine Condenser. The page-rounded ELF load
segments for this debug build total 41.14 MiB before heap, stack and
network allocations. Physical memory and frame rate remain to be tested.

### Campaign objective display

The graphical probe displays eligible, visible objectives on the top
screen in their upstream order. It uses the stock objective text and
localized content names. The 3DS adapter draws the original content
icons from the paged atlas alongside the system-font text.

Pass the path to the official `bundle` base as the optional fourth
argument to `runBuildingLayersJvm` to verify the changing Onset count,
the Turbine Condenser text and icons, and hidden objective filtering.
Run the stationary live verifier with `--controls --map-spawn "The Onset"
--erekir-sector onset --verify-objective-hud --locale en --terrain-atlas
PATH`. The stock server hosts the unchanged sector from the release JAR.
The verifier captures 0/60, sets 17 beryllium in the server's core and
captures the updated count, then sets 60 and captures the next objective
after the stock executor completes the first. The separate wall-mining
replay still checks objective completion through player mining.

The [ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44912172962)
passed this check on both Original and New 3DS Azahar profiles. Both
displayed the original Beryllium and Turbine Condenser icons and matched
the server's objective completion and flag count.

### Onset tutorial markers in world space

The live viewport calls the pinned `ShapeTextMarker.draw` and
`TextMarker.draw` for the objectives selected by the stock executor.
The renderer preserves the original Arc shapes, world anchors, world
visibility, localization lookup, layer, and zoom scaling. A staging
adapter redirects those two classes' `WorldLabel.drawAt` calls to
Citro2D with the stock background flag. Visible anchors keep long
text within the 3DS viewport. Marker text selects the upstream touch-control language
variant when present. Original glyph art and styled spans are tracked
in [#199](https://github.com/levkeveli/Min3DStry/issues/199). Lighting,
minimap marker drawing remains pending.

Run `runObjectiveMarkersJvm` under `-Pprobe=network-render` with the
original `maps/erekir/onset.msav` from the release JAR, `sprites.aatls`,
and the official `bundle` base. It checks the mining and research shapes
and labels and the later ducts text marker from the actual map.
Add `--verify-objective-markers` to the stationary objective HUD
verifier to use stock position corrections to frame the world markers
before and after the beryllium objective transition.

The [ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44914292683)
displayed both original shapes and the localized directions on Original
and New 3DS Azahar profiles connected to the unmodified v160.8 server.
Both captures show the stock touch mining prompt and the complete
research label inside the top-screen viewport.

### Original v160.8 font rasterization

The multiplayer asset pack carries the unmodified `font.woff`,
`font_jp.woff`, `icon.ttf`, and `icons/icons.properties` from the
official release assets. The ARM11 build uses devkitPro's 3DS FreeType
port. World labels use the stock 18 px face, rounded 2 px outline, and
Japanese face override when the selected locale is Japanese. Face-wide
hinting tables are initialized before opening the multiplayer socket.
The stock graphical client drops shadowed locale entries before
loading the world. The selected bundle still resolves the same keys,
fallback values and formatting locale.
The renderer keeps the current glyphs in one 512 × 512 RGBA8 texture.
It prefers VRAM so the world texture pages retain their linear-memory
budget. It reuses older slots after the previous frame has finished and rasters up
to two cold glyphs per frame so the live loop can service the connection.
The existing system-font path displays a label as its glyphs load.
During graphical sessions the serialized native TCP heartbeat stays
active while first-frame presentation or font work occupies the main
thread. World loading continues to use the same transport on its own phase.

For host verification, compile `arm11/m3ds_stock_font.c` and
`arm11/test_stock_font.c` with the system FreeType development library.
Pass the extracted `assets/fonts` directory to the test executable.
It covers the default and Japanese faces, original tech-tree glyph, blank
advance and outline. On the live emulator verifier, add
`--verify-stock-font` to the Onset marker check to require the original
font path on both world labels. Use `--locale ja` without the English-only
`--verify-objective-hud` check to validate and capture localised Japanese
world markers separately.

World labels use Arc's existing GlyphLayout parser for color runs and
newlines. It looks up the content icons used by each label in the
official ROMFS table. Built-in symbols use the original icon
face. Pass the original `icons/icons.properties` as the optional fourth
argument to `runObjectiveMarkersJvm` to check the original marker icon
regions and color runs. Add `--verify-styled-markers` to the live font
check to verify the ARM11 renderer submits both original item and block icons.
The objective HUD uses the same font and markup path, with the original
content art already displayed in its compact 3DS panel. Use
`--verify-stock-hud` with the Onset HUD or marker verifier to require
the original font for each checked objective row.

The touch palette, build catalog, and Sorter item menu use the same
glyph atlas. Their labels fit within the bottom-screen controls and use
the system font during glyph warm-up. Pass
`--controls --controls-replay --touch-config --menu-icons --verify-stock-menu-font`
with the stock Glacier fixture to check that each visible palette label
and both menus present the original font. Further Arc UI text remains
tracked under #199.

The [ARM11 menu build](https://github.com/levkeveli/Min3DStry/actions/runs/44923414603)
passed the palette and both menu checks on Original and New 3DS emulator
profiles. Both profiles displayed the original block and item icons
and agreed with the Java v160.8 server on the original Sorter's Copper,
Lead, and cleared states. The replay waited for matching sprite pixels
after each configuration packet.

The ARM11 ROM from [build 44921952248](https://github.com/levkeveli/Min3DStry/actions/runs/44921952248)
passed both Original and New 3DS emulator profiles against the unmodified
Java v160.8 server. The English HUD drew the 0/60 and 17/60 Beryllium
counts and the Turbine Condenser objective in the stock font. The Japanese
HUD drew the initial Beryllium count and the Turbine Condenser objective
in the original Japanese face. Both locales showed the original icons and
colors in the mining and research labels. At 60 Beryllium, client and server
agreed on the transition to the build objective. These runs used a
diagnostic build. Console frame-rate and memory-budget measurements remain
pending.

### Stock map logic markers

The live client applies the original v160.8 marker packets to
`GameState.markers`. The world pass uses the upstream visibility lists
and draw routines for text, points, shapes, lines, and atlas-backed texture
markers. The ARM11 visual clock feeds Arc's global time for the original
point animation. The texture marker adapter resolves names and content
icons through the original atlas, including the stock error sprite. For
atlas-backed QuadMarker draws, the batch submits the two original triangles
to Citro3D and clips them at atlas tile edges while preserving position, UV
and interpolated tint. Constant mix alpha interpolates RGB before tinting
while preserving texture alpha, as in the pinned Arc sprite shader. Quads
with varying mix colors or mismatched atlas dimensions are skipped with a
one-time debug message. Lighting, minimap display, standalone textures,
and varying legacy mix colors require further renderer support.

The `runProbeJvm` snapshot reference round-trips the original create,
control, text, texture, and remove packet classes against the client
registry. The `runObjectiveMarkersJvm` reference also compares the world
geometry and packed colors with direct stock draw calls on the same batch.
Run the live verifier with `--controls --verify-logic-markers` and
`--terrain-atlas` to compare marker visibility and position before
creation, after an update, and after removal on Glacier.

The [ARM11 ROM](https://github.com/levkeveli/Min3DStry/actions/runs/44925486810)
passed this replay on Original and New 3DS emulator profiles against
the unmodified Java v160.8 server. Both profiles displayed the point,
shape, line and label. The shape disappeared on a world-visibility
update, the line moved, the label changed, and removing the markers
restored the sampled terrain.
The [integrated renderer replay](https://github.com/levkeveli/Min3DStry/actions/runs/44937074108)
passed the same Glacier marker checks on both profiles with the original
v160.8 font renderer enabled.

Add `--verify-texture-markers` to compare opaque pixels from the original
Router and Copper sprites as the Java server creates, rotates, changes,
and removes the texture marker. The same replay sends an unresolved name
to check the original error sprite.

The [ARM11 texture marker build](https://github.com/levkeveli/Min3DStry/actions/runs/44927000612)
passed the stock geometry and texture replays on both emulator profiles.
The Java v160.8 server delivered the original create, rotation, texture
change, and removal packets. The replay verified the Router in both
orientations, the original Copper icon, the error sprite and the restored
terrain against sampled pixels.
The [integrated renderer build](https://github.com/levkeveli/Min3DStry/actions/runs/44937074108)
also passed those checks on both profiles with the stock font path enabled.

`./dev.sh test` covers textured triangle clipping, winding, area and tint
interpolation. Packed quad colors treat both alpha bytes 254 and 255 as fully
opaque, including for the constant mix color. `runObjectiveMarkersJvm` checks the original QuadMarker
vertices after stock packets set a UV before the first draw, move a corner,
and change the source texture. Add `--verify-quad-markers` to the Glacier
replay to compare stock Core Nucleus pixels that span atlas tiles, capture
a moved corner, and verify retargeting to the original Router sprite.
The [ARM11 quad build](https://github.com/levkeveli/Min3DStry/actions/runs/44928596265)
passed the replay on both 3DS emulator profiles connected to the
unmodified v160.8 Java server. Both runs checked the interpolated red
tint and original pixels in three atlas tiles before a corner was moved,
then captured the updated geometry, Router texture and marker removal.
The [combined ARM11 replay](https://github.com/levkeveli/Min3DStry/actions/runs/45116142229)
passed the same checks on both profiles. The fixture places the quad
below the in-game HUD. Add `--unified-boot` when using the combined ROM.

### Stock Canvas blocks

The renderer uses v160.8 CanvasBlock's packed palette data, pixmap
decoder, invalidation contract and border draw. Its 12×12 and 24×24
images upload to a bounded pool of 32×32 native textures. A TextureMarker
linked to a Canvas on the map uses the same pixel buffer and refreshes
it when the Canvas changes, including when its tile is offscreen.

`runBuildingLayersJvm` checks both palettes, neighbor blending, the
original Canvas save payload, image refresh and disposal. Add
`--verify-canvas` to the stationary Glacier replay to check Canvas
pixels decoded from the original WorldStream, then compare the building
and linked marker after an original configuration packet. The Canvas
editor remains open.

The [ARM11 Canvas build](https://github.com/levkeveli/Min3DStry/actions/runs/44930023192)
passed on both 3DS emulator profiles against the unmodified Java v160.8
Glacier server. The replay matched the original palette pixels on both
Canvas sizes at join, then matched the updated pixels in the small
Canvas and its linked marker after the stock configuration message.
The original logic, sprite and quad marker replays also passed.

The [unified ARM11 Canvas build](https://github.com/levkeveli/Min3DStry/actions/runs/45123257077)
repeated the snapshot, configuration packet and linked marker checks
against the unmodified Java server on both Azahar profiles. The JVM
also passed the Canvas checks alongside the full stock unit roster.

The same pixel buffer can feed a stock QuadMarker, with original corner
positions, local UV, interpolated tint and texture retargeting.
`runBuildingLayersJvm` checks that a linked quad refreshes without drawing
the source building. Add `--verify-canvas-quads` to the stationary Glacier
replay for an offscreen Canvas, live reconfiguration, a moved corner, and
retargeting from that Canvas to an original atlas sprite.

Stock QuadMarker inverts the requested local V in `setUv`. Arc submits
normalized texture UVs, which the ARM11 batch converts to source texels
before atlas clipping or Canvas sampling. Citro3D then normalizes against
the allocated texture, including padding around a Canvas.
The [ARM11 Canvas quad build](https://github.com/levkeveli/Min3DStry/actions/runs/44931099000)
passed on both 3DS emulator profiles against the unmodified Java v160.8
server. The viewport stayed at tile column 73 while the source Canvas
stayed at column 45. Both profiles showed the configured palette, moved
corner, and original Router texture without changing the camera position.

The [unified ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/45124554676)
passed the same offscreen Canvas replay on both Azahar profiles, along
with the atlas-backed quad replay. Both fixtures ran below the live HUD.

### Live stock logic processors

The graphical client stages the original `logicids.dat` from the pinned
assets and initializes Mindustry's actual logic globals before the
multiplayer world stream is decoded. It advances those globals and the
upstream LogicBuild instruction scheduler with the client clock.

Pass the original `logicids.dat` as the fifth argument to
`runBuildingLayersJvm` to verify a compressed processor configuration,
its Canvas link and a stock logic pixel write. The stationary Glacier
replay with `--verify-client-processor` updates a linked Canvas using
the stock world processor and `@client`. The verifier checks that
the ARM11 Canvas changes while the dedicated server keeps its original
pixels. The replay passed on both Azahar hardware profiles with the
[verified ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44932567269).
The [unified ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/45124973794)
repeated the original Canvas write and stock server readback on both
Azahar profiles. The updated JVM checks also passed with live audio.


### Stock Logic Displays

The graphical client stages the original display blocks and executor. The
display queue, command dispatch, linked-display updates, tile grouping and
transform serialization stay in upstream code. The port replaces the Arc
framebuffer with an RGBA8 raster batch and uploads its pixels through the
3DS texture cache. Content icon draws sample the same packed atlas tiles
used by the world renderer. Multiplayer asset preparation runs the pinned
desktop Arc FreeType backend on the original `logic.ttf` and packs its
glyph metrics and pixels for the 3DS client.
The client retains the original glyph metrics and stores the exact three
stock RGBA values in a palette with two bits per pixel (8 KiB of indices).
Sampling during Logic Display drawing requires no file reads. Display
framebuffer writes use their own mutable pixel storage.
The unified ARM11 smoke build checks both the stock sprite catalog and
every sampled font pixel with `runBuildingLayersJvm --args="--packaged-graphics
<packed-font-path> <stock-atlas-path>"`.

Pass the packed `world-atlas` directory and `logic-font.dat` as arguments
six and seven to `runBuildingLayersJvm`. The stock processor replay checks
clear, alpha, transform, linked display sampling, the original Copper icon,
the logic font and the grouped tile texture. Run the live verifier on stationary Glacier with
`--controls --verify-logic-displays --terrain-atlas /path/to/sprites.aatls`.
The unmodified Java server supplies the stock processor configuration.
The [ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44934523666)
passed on both Old and New 3DS Azahar profiles. Its replay checked framebuffer
pixels before and after configuration for the 80 px display, 176 px large
display and a joined 52 by 20 px tiled display. It also checked the visible
font and pixels sampled from the linked large display.

The [unified ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/45125615703)
passed the normal, large and joined tiled display replays on both
Azahar profiles with the unmodified Java v160.8 server. The normal
display fixture sits below the unified HUD. The combined JVM run also
exercised the original audio path alongside the display commands.

The stock TextureMarker and QuadMarker can sample the current framebuffer
of a display outside the viewport. Their preparation runs the original
queued display commands before sampling and rebinds the marker when a tiled
display replaces its framebuffer. The JVM reference checks the texture
orientation, draw order and framebuffer replacement.

Run `--controls --verify-display-markers --terrain-atlas /path/to/sprites.aatls`
on Glacier to check the original create, update and remove packets against
the unmodified v160.8 Java server. The server configures a processor linked
to an offscreen display, and the replay checks both color bands at each
marker before and after a configuration update and atlas retarget.
The [ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/44935934977)
passed this replay on both Azahar hardware profiles, including marker
removal and restoration of the original terrain pixels.
The [combined offline and multiplayer ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/45129961401)
also passed the same replay on both profiles with the updated TeaVM runtime.
The port logged the original white color and transparent mix bits received
in the stock quad creation packet.

### Verify the Arc executor pools

Use `-Pprobe=executor` with the JVM and ARM11 build commands. The JVM uses the
unmodified Arc class. The TeaVM build substitutes Arc's named bounded and
unbounded pool factories and exercises queued work, immediate worker
handoff, cancellation, shutdown, and monitor handoffs across
allocation-triggered garbage collection. It should report:

```text
UPSTREAM_EXECUTOR workers=1 result=37 exception=ok cancel=ok timeout=ok shutdown=ok
UPSTREAM_EXECUTOR_POOLS bounded=ok unbounded=ok
UPSTREAM_EXECUTOR_MONITOR_GC object=ok array=ok
```

The JVM and generated Windows x64 program emitted the first two lines. The
[devkitARM build](https://github.com/levkeveli/Min3DStry/actions/runs/44781211433)
emitted both in Azahar 2126.2 Original and New 3DS modes.

TeaVM 0.16.0 stores a monitor reference in the object header's hash word.
Native ARM11 staging and host C verification trace that reference during
collection and update it during compaction, including when the lock object
itself moves. The executor probe checks collection while a lock is held
and then verifies handoff and identity for an ordinary object and an array.
The wave-routing probe still compares the four Glacier wave records with the
stock JVM while running the upstream pathfinders and AsyncCore processes.
The Windows C executor probe reproduced the failure before applying the
collector fix and passed afterward. With the fix, the earlier
`fff7a8e` wave probe matched the stock trace 30 times at `-O0` and
30 times at `-O2`.

### Check the upstream content registry and building factories

The [JVM content and factory probes](host/README.md) compare the pinned release
with the Block class adapted for TeaVM. Use `-Pprobe=content` and
`-ParcCheckout=/path/to/Arc` with the ARM11 build instructions. Set
`-Dorg.gradle.jvmargs=-Xmx3g` for C generation. The
[devkitARM content build](https://github.com/levkeveli/Min3DStry/actions/runs/44770447356)
registered all 922 built-in entries in both Azahar 2126.2 console profiles.
Their ordered type, ID, and name records matched the pinned JVM and generated
Windows x64 programs. With debug logging enabled, extract those records using

```sh
grep 'Debug.Emulated' azahar_log.txt | sed -n 's/^.* UPSTREAM_CONTENT/UPSTREAM_CONTENT/p' > registry.tsv
sha256sum registry.tsv
```

Both logs produced
`4bf0187404d8be39036dcda871423de4fee9278e0bae6f220831839496d6895e`.
This covers base content registration. Native initialization and instance
checks for building factories are tracked in #55.

The [content initialization probe](host/README.md#initialize-content-and-instantiate-building-factories)
also runs upstream `ContentLoader.init`, tests Arc pixel buffers, and creates
one building from each of the 447 registered block factories.

### Read pinned Arc resources

Use `-Pprobe=resource` and `-ParcCheckout=/path/to/Arc` with the reproduction
command above. The Arc checkout must contain
[`7445105cd2683daf5b9ac7033ebb07265d3e814d`](https://github.com/Anuken/Arc/tree/7445105cd2683daf5b9ac7033ebb07265d3e814d).
This mode stages that revision's `Fi.java`, which is Arc's file handle. It replaces
the classpath URL check in `Fi.exists` with a closed resource stream and keeps
Arc's existing `Fi.read` implementation. The resource policy includes
`planets/serpulo.json` directly from the hash-checked server JAR. A TeaVM plugin
preserves virtual dispatch to `String.hashCode` for the generated resource table.

The expected line is
`UPSTREAM_RESOURCE size=709 crc32=3921318438 classpath=ok internal=ok missing=ok`.
The probe verifies the original bytes through both Arc file-handle types and
checks that a missing resource is absent. It uses a file handle limited to
these two types so it can exercise Arc without starting its global executor.

The JVM and generated Windows x64 program returned the expected line. The
[devkitARM build](https://github.com/levkeveli/Min3DStry/actions/runs/44767646164)
returned it in both Original and New 3DS modes in Azahar 2126.2. The probe
exercises the classpath fallback, including a failed filesystem lookup for the
internal handle. It has not verified reading a real file through Arc on SD or
running on physical hardware.

### Exercise upstream factory ticks

Use `-Pprobe=factory-ticks` with the world probe's Gradle properties and
pass the original Glacier path to `runProbeJvm`. The probe starts the
world through Mindustry's `Logic.play`, gives an upstream conveyor one
copper item, and calls the original `Logic.update` 240 times at a fixed
60 Hz clock. It checks core inventory and the exact delivery tick. A
second phase places a mechanical drill over four copper ore tiles and
checks deliveries through the original router and conveyor through tick
720. The probe initializes the upstream cache layers before creating the
content and registers the block indexer and wave spawner before the world
loads.

The pinned Java release, generated Windows x64 C, and both Azahar 2126.2
console profiles reported these results.

```text
UPSTREAM_FACTORY updates=240 wave=1 arrival=29 copper=201
UPSTREAM_DRILL updates=720 wave=1 copper=203 arrivals=464=202,626=203
```

The C build links `logicids.dat`, the base-part list, and the schematics
named by that list directly from the hash-checked server JAR.
[DevkitARM build 44795739970](https://github.com/levkeveli/Min3DStry/actions/runs/44795739970)
ran with C optimization disabled, a 24 MiB managed heap, a 4 MiB linear
heap for the debug console, and a 256 KiB native stack. Its ELF load
segments and those reservations total 67.50 MiB before GC bookkeeping
and other application allocations.
[DevkitARM build 44796141596](https://github.com/levkeveli/Min3DStry/actions/runs/44796141596)
used the standard `-O2` flags and matched both traces in the Original and
New 3DS Azahar profiles. The page-rounded ELF segments occupy 36.38 MiB.
With the same heap and stack reservations, the subtotal is 64.63 MiB
before bookkeeping and other allocations, above the 64 MiB Original 3DS
budget. Physical-console memory and performance still need verification.
Factory parity is tracked in #26.

### Exercise upstream power, water and production

[Issue #39](https://github.com/levkeveli/Min3DStry/issues/39) loads the pinned
Glacier scenario through `UpstreamSimulationWorld.play` and places a local
water fixture tile under a mechanical pump feeding a conduit into a cultivator,
plus two coal-fed combustion generators connected through a battery. Using
unmodified `Logic.update` at a 60 Hz clock, `-Pprobe=production-ticks` checks
unfueled liquid accumulation with zero power, active fuel consumption to the
first spore pod, battery removal disconnecting the `PowerGraph` across 60 ticks,
battery reconnection filling `itemCapacity` (10 pods), and capacity clamping.

```sh
gradle -PupstreamCheckout=/path/to/Mindustry -PreferenceJar=/path/to/server-release.jar \
  -ParcCheckout=/path/to/Arc -Pprobe=production-ticks \
  runProbeJvm --args=/path/to/glacier.msav generateC
```

The pinned JVM and generated TeaVM C compiled with `cc -std=gnu11 -fwrapv` at
both `-O0` and `-O2` (after `arm11/fix_reflection_lifetime.py`) emitted
identical traces:

```text
UPSTREAM_PRODUCTION_STARVED ticks=60 waterMilli=4641 pods=0
UPSTREAM_PRODUCTION_DISCONNECT first=199 paused=60 pods=1
UPSTREAM_PRODUCTION_FULL filled=2254 held=120 pods=10
```

Cross-building the generated C at `-O2` with `arm11/build.sh` produced a
21,897,852-byte `upstream-probe.3dsx` whose page-rounded ELF LOAD segments total
36.03 MiB (64.28 MiB subtotal including the 24 MiB managed heap, 4 MiB linear
heap, and 256 KiB stack before GC metadata and other allocations, exceeding
Original 3DS's 64 MiB application budget). A local `-O0` devkitARM build then
booted in both Azahar `2126.2` profiles and emitted the same three records,
with `UPSTREAM_MEMORY appHeap=83,783,680` on New 3DS and `54,423,552` on
Original 3DS. Physical hardware memory/frame-time measurements remain open
on #39. Source
behavior comes from pinned
[`Blocks.java`](https://github.com/Anuken/Mindustry/blob/19a0f40d44514f4802a8b79770456e7e32e34da0/core/src/mindustry/content/Blocks.java)
and [`GenericCrafter.java`](https://github.com/Anuken/Mindustry/blob/19a0f40d44514f4802a8b79770456e7e32e34da0/core/src/mindustry/world/blocks/production/GenericCrafter.java).

### Replay stock crafting in a multiplayer client

[Issue #701](https://github.com/levkeveli/Min3DStry/issues/701) uses a stock
Silicon Smelter and Large Solar Panel on Glacier. The v160.8 Java server
produces silicon from sand and coal, then the replay removes the inputs and
waits for the smelter to cool. The fixture sends the authoritative initial,
active and cooled building states through the stock connection. The initial
state comes from WorldIO, and the active and cooled states use
`NetServer.syncBuilding` / `blockSnapshot`. The replay samples the same
building in all three New 3DS screenshots.

[Azahar evidence at `cd43f6e`](https://github.com/levkeveli/Min3DStry/actions/runs/45726096904/artifacts/15075732812)
shows the smelter unlit at idle, lit after the server produced its first
silicon, and unlit after the server removed its inputs and the warmup
fell to zero. The server log records all three states.

The building lighting pass calls upstream `Building.drawLight` for visible
emitters when the map enables lighting. Stock radial requests flow through
the handheld additive sprite pass. The stock light buffer and its ambient
compositing are tracked separately.

```sh
python3 tools/verify_stock_live_crafting.py --rom /path/to/upstream-probe.3dsx \
  --server /path/to/server-release.jar --output build/live-crafting
```

### Exercise upstream combat and the first Glacier wave

[Issue #82](https://github.com/levkeveli/Min3DStry/issues/82) uses the same
Glacier setup and fixed simulation clock as the factory probe. The probe
feeds copper into an upstream conveyor that supplies a Duo. It runs the
original `Logic.update` until the turret destroys a stationary Dagger.
Holding the unit still isolates targeting, projectile motion and damage.
The fixture uses Arc's `MockAudio` for the headless sound device.

After the duel, it invokes `Logic.runWave` and counts the enemy types. The
raw map loads with `rules.waves=false` and no ground spawn markers, so this
call does not spawn a ground wave; the recorded `gamma=1` is the enemy
core's guard unit from `coreNucleus.unitType`. Real wave spawning and ground
routing are covered by the `wave-routing` probe below.

Use the world probe's pinned Gradle properties with `-Pprobe=combat-ticks`
and pass the original Glacier path to `runProbeJvm`. For a JVM reference
with the unchanged server JAR, compile `UpstreamWorldLoadProbe.java`,
`UpstreamSimulationWorld.java`, and `UpstreamCombatTickProbe.java` against
that JAR, then run `UpstreamCombatTickProbe /path/to/glacier.msav`.

The original v160.8 JVM ran three times with identical results. Generated
Windows x64 C matched both traces. The [DevkitARM builds](https://github.com/levkeveli/Min3DStry/actions/runs/44805028740)
at `-O0` and `-O2` matched them in the Original and New 3DS Azahar profiles.

```text
UPSTREAM_COMBAT delivery=29 shot=49 hit=62 destroyed=382 supplied=20
UPSTREAM_WAVE next=2 groundSpawns=0 enemies=1 units=gamma=1
```

The `-O2` ARM11 image, 24 MiB managed heap, 4 MiB linear heap and 256 KiB
stack total 64.99 MiB before GC metadata and other allocations.
This exceeds the 64 MiB Original 3DS application budget.

The upstream source boundaries are
[`Logic.java`](https://github.com/Anuken/Mindustry/blob/19a0f40d44514f4802a8b79770456e7e32e34da0/core/src/mindustry/core/Logic.java),
[`ItemTurret.java`](https://github.com/Anuken/Mindustry/blob/19a0f40d44514f4802a8b79770456e7e32e34da0/core/src/mindustry/world/blocks/defense/turrets/ItemTurret.java)
and [`WaveSpawner.java`](https://github.com/Anuken/Mindustry/blob/19a0f40d44514f4802a8b79770456e7e32e34da0/core/src/mindustry/ai/WaveSpawner.java).

### Exercise upstream waves and ground routing

[Issue #30](https://github.com/levkeveli/Min3DStry/issues/30) starts the
original `Pathfinder`, `ControlPathfinder` and `AsyncCore` before loading
Glacier. The raw map contains the generated wave groups but no `spawn`
overlays and loads with `rules.waves=false`, so the probe applies the
campaign sector rules (`waves=true`, `attackMode=true`) and resets the
upstream `WaveSpawner`. Ground groups then use the original enemy-core
spawn path in `WaveSpawner.eachGroundSpawn`.

The probe keeps a copper-fed Duo near the player core, advances four waves
for 900 ticks each, and records the first ground unit's tile path, distance
to the core, surviving count and turret ammo. It also fingerprints the
completed ground flowfield. Three unmodified v160.8 JVM runs agreed:

```text
UPSTREAM_WAVE_SETUP core=81,26 enemyCore=81,224 groundSpawns=1 fieldHash=629058db4926d64e
UPSTREAM_WAVE wave=1 spawned=dagger=1 groundSpawned=1 first=79,218->80,172 distance=1533->1165 min=1165 alive=1/1 ammo=30 nextWave=2
UPSTREAM_WAVE wave=2 spawned=dagger=1,gamma=2 groundSpawned=1 first=82,217->80,171 distance=1524->1159 min=1159 alive=1/1 ammo=30 nextWave=3
UPSTREAM_WAVE wave=3 spawned=dagger=2 groundSpawned=2 first=79,219->80,173 distance=1545->1177 min=1177 alive=2/2 ammo=30 nextWave=4
UPSTREAM_WAVE wave=4 spawned=dagger=2 groundSpawned=2 first=79,219->80,173 distance=1546->1177 min=1177 alive=2/2 ammo=29 nextWave=5
```

Use `-Pprobe=wave-routing -PprobeArgs=/path/to/glacier.msav` with the same
pinned Gradle properties as the combat probe. For a standalone JVM
reference, compile `UpstreamWorldLoadProbe.java`, `UpstreamSimulationWorld.java`
and `UpstreamWaveRoutingProbe.java` against the unchanged server JAR, then
run `UpstreamWaveRoutingProbe /path/to/glacier.msav`.

The Linux host check compares `-O0` and `-O2` C traces against the pinned
JVM. Before the optimized compile, `fix_wave_controller_local.py` marks
the generated `TypeIO.readController` pointer local volatile around
TeaVM's `setjmp` exception handling. GCC 13 otherwise can abort during SSA
coalescing. Both levels matched all four waves on the pinned main and
quad integration revisions in the [hosted comparison](https://github.com/levkeveli/Min3DStry/actions/runs/45119365097).

A local `-O0` devkitARM build matched all four records in both Azahar
`2126.2` profiles. The probe reported `appHeap=84,910,080` on New 3DS and
`appHeap=55,549,952` on Original 3DS, with the same
`UPSTREAM_WORLD_FINGERPRINT 2e7b9f883994de6c`. The CI smoke job cross-builds
the same probe with `-O2` in the pinned devkitARM container.
Physical-console behavior and memory remain unverified.

This probe validates the upstream simulation slice only; it is not yet
part of `min3dstry.3dsx`, so the ledger keeps `combat-waves-ai` at
`experimental` rather than claiming live-session parity.

The wave and routing calls use the pinned
[`Logic.runWave`](https://github.com/Anuken/Mindustry/blob/19a0f40d44514f4802a8b79770456e7e32e34da0/core/src/mindustry/core/Logic.java),
[`WaveSpawner.java`](https://github.com/Anuken/Mindustry/blob/19a0f40d44514f4802a8b79770456e7e32e34da0/core/src/mindustry/ai/WaveSpawner.java),
[`Pathfinder.java`](https://github.com/Anuken/Mindustry/blob/19a0f40d44514f4802a8b79770456e7e32e34da0/core/src/mindustry/ai/Pathfinder.java),
[`GroundAI.java`](https://github.com/Anuken/Mindustry/blob/19a0f40d44514f4802a8b79770456e7e32e34da0/core/src/mindustry/ai/types/GroundAI.java)
and [`AsyncCore.java`](https://github.com/Anuken/Mindustry/blob/19a0f40d44514f4802a8b79770456e7e32e34da0/core/src/mindustry/async/AsyncCore.java).

### Capture upstream Glacier terrain commands

[Issue #73](https://github.com/levkeveli/Min3DStry/issues/73) exercises the
renderer boundary without a graphics context. Arc reads `sprites.aatls`
from the [pinned v160.8 release](https://github.com/Anuken/Mindustry/releases/tag/v160.8).
Each page descriptor supplies its original dimensions so Arc computes
the same UVs for full sprites and split regions. No page images are
needed for this probe. It calls upstream `Floor.load` and `Floor.drawBase`
over a 16 × 12 viewport near the first copper tile in the original
Glacier world. A Batch captures the order, texture page, UVs, geometry,
and packed color and mix color of the draw requests.

The pinned `Floor.drawBase` calls `drawOverlay`, which submits ore
sprites as part of that floor pass.

With the verified official `assets.jar` from the
[sprite pipeline](../../docs/rendering/asset-pipeline.md), extract the
original atlas file into your scratch directory.

```sh
unzip -p /path/to/assets.jar assets/sprites/sprites.aatls > /path/to/sprites.aatls
gradle -PupstreamCheckout=/path/to/Mindustry -PreferenceJar=/path/to/server-release.jar \
  -ParcCheckout=/path/to/Arc -Pprobe=terrain-draw \
  runProbeJvm --args='/path/to/glacier.msav /path/to/sprites.aatls' generateC
```

The unmodified v160.8 JVM classes, adapted JVM build, and generated
Windows x64 C executable emitted this trace:

```text
UPSTREAM_TERRAIN viewport=18,0+16x12 commands=320 copper=26 edges=88 hash=de709773b1b58465
```

To check the original JVM classes, compile the probe and
`UpstreamWorldLoadProbe.java` against the unmodified server JAR, then
run `UpstreamTerrainDrawProbe` with the same two paths. To check the
generated C, run `arm11/fix_reflection_lifetime.py` on a scratch copy of
the generated directory before compiling `all.c` with the host compiler.
Pass the same two paths to the executable. The ARM11 build script applies
the reflection fix during staging.

For the ARM11 probe, put the original `glacier.msav` and `sprites.aatls` in
`/3ds/min3dstry/` on the SD card.
[DevkitARM build 44799955644](https://github.com/levkeveli/Min3DStry/actions/runs/44799955644)
used the standard `-O2` flags. Both Azahar 2126.2 console profiles
emitted the identical terrain trace and Glacier world fingerprint.
The trace precedes the Citro2D presentation step tracked in #38.

[The integration build](https://github.com/levkeveli/Min3DStry/actions/runs/44833286449)
reproduced the same 320 commands, 26 copper draws, and hash on both
Azahar console profiles after combining the probe with the merged world loader.

The current viewport uses 13 upstream atlas regions. A local build of
that set with tex3ds v2.3.0 produced a 128 × 256 RGBA8 page (128 KiB).
To reproduce the page, pass the names below, in this order, to the
[upstream sprite converter](../../docs/rendering/asset-pipeline.md).

```text
ice-edge ice1 ice2 ice3 ore-coal1 ore-coal2 ore-coal3
ore-copper1 ore-copper2 ore-copper3 stone1 stone2 stone3
```

Arc draws 32 × 32 subregions of `ice-edge`. Keep the 96 × 96 parent
rectangle so the renderer can translate the original page UVs.

### Build the Citro2D terrain viewport

[Issue #75](https://github.com/levkeveli/Min3DStry/issues/75) connects
that Arc batch to Citro2D. The 3DS program loads the original Glacier
map at startup. Arc emits the terrain draws and the native backend
translates their atlas page and rectangles to the packed RomFS texture.
The texture uses nearest-neighbor filtering. The renderer submits the
draws in Arc's order and uses the top screen with the debug console below.
This probe draws a single fixed viewport.

Use the same pinned inputs and Gradle properties as the terrain trace.
Generate C with `-Pprobe=terrain-render` and prepare the RomFS texture
with JDK 17+ and tex3ds v2.3.0 on `PATH`.

```sh
python3 arm11/prepare_terrain_assets.py --assets /path/to/assets.jar \
  --server /path/to/server-release.jar --output-dir build/terrain-assets
bash arm11/build.sh build/generated/teavm/c build/terrain-3ds build/terrain-assets
```

Run from this directory in the devkitPro 3DS environment. The build
produces `build/terrain-3ds/upstream-probe.3dsx`. Stage the original
`glacier.msav` and `sprites.aatls` in `/3ds/min3dstry/` on the SD card.

The [DevkitARM builds](https://github.com/levkeveli/Min3DStry/actions/runs/44802428728)
at `-O0` and `-O2` submitted all 320 draws and matched the terrain trace on
both Azahar 2126.2 console profiles. A host reference composited the same upstream draw
rectangles directly from the official atlas. Across 68,352 screenshot
pixels away from nearest-neighbor sampling boundaries, every RGB channel
matched the reference within one 8-bit level on both profiles.

The `-O2` ELF reserves 30.41 MiB in page-rounded load segments. With the
16 MiB managed heap, 4 MiB linear heap and 256 KiB stack, the subtotal is
50.66 MiB before GC metadata and other allocations. A fixed frame
provides no sustained frame-time measurement.

## Read SD file metadata on ARM11

[Issue #91](https://github.com/levkeveli/Min3DStry/issues/91) exposes
TeaVM's ARM11 home and temporary paths under `/3ds/min3dstry` and backs
file length and stream position with newlib `stat` and `ftell`.

Use `-Pprobe=file-metadata` with the pinned Gradle inputs. Run
`runProbeJvm --args=/path/to/glacier.msav` on the host and use
`generateC` and `arm11/build.sh` to produce the ARM11 executable.
Put the pinned `core/assets/maps/default/glacier.msav` at
`/3ds/min3dstry/glacier.msav` on the SD for the ARM11 run. The probe
checks the native Java path properties, file length, seek positions,
rewind and EOF. The host JVM reported:

```text
UPSTREAM_FILE_METADATA size=8550 header=789cbd3a last=108 seek=ok paths=ok
```

[DevkitARM build 44807942120](https://github.com/levkeveli/Min3DStry/actions/runs/44807942120)
reported the same record after checking the actual ARM11 path properties
and reading Glacier from the virtual SD card in both Azahar 2126.2 console profiles.
