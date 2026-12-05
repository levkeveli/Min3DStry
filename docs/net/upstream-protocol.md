# Upstream v160.8 Network Framing & Handshake

**Issue:** [#31](https://github.com/levkeveli/Min3DStry/issues/31) / [#44](https://github.com/levkeveli/Min3DStry/issues/44)

**Stage:** `host-tested` (wire-exact framing & host session baseline verified live against unmodified Mindustry v8 build `160.8` `server-release.jar` via `tools/verify_upstream_net.py`; `net_3ds.c` compiled into `min3dstry.3dsx`; separate TeaVM ARM11 Azahar sessions are tracked in [`research/upstream-runtime/`](../../research/upstream-runtime/README.md) and [`port-capabilities.json`](../port-capabilities.json); physical New Nintendo 3DS/2DS Wi-Fi sessions remain pending under `#44` / `#43`)

---

## Architectural Role & 1:1 Port Boundary

- **Reusable 3DS Socket Transport Adapter ([`src/platform/3ds/net_3ds.c`](../../src/platform/3ds/net_3ds.c)):** Provides on-demand `libctru` `socInit` initialization (1 MiB `memalign(0x1000, 0x100000)` buffer) and non-blocking BSD TCP/UDP sockets behind `M3dsNetTransport`, replacing desktop Java NIO `Selector` / `SocketChannel` / `DatagramChannel` on ARM11.
- **Issue #31 Wire-Exact Framing & Handshake Oracle ([`include/net/mindustry_net.h`](../../include/net/mindustry_net.h), [`src/net/mindustry_net.c`](../../src/net/mindustry_net.c)):** Fulfils Issue #31 (`include/net/` framing + connect/disconnect handshake verified against unmodified Java PC v160.8) using byte-exact codecs matching pinned `ArcNetProvider.java:33,479-605`, `NetworkIO.java:188-231`, `Packets.java`, `Net.java`, and Arc `7445105cd2`.
- **Not a Parallel Gameplay Net Stack:** Full multiplayer gameplay sessions ([#44](https://github.com/levkeveli/Min3DStry/issues/44)) will adapt TeaVM-compiled upstream `NetClient`/`NetServer` and packet handlers over the `net_3ds.c` `libctru` socket adapter rather than expanding `mindustry_net.c` into a bespoke C gameplay client.

---

## Pinned Upstream Protocol Reference

- **Mindustry:** [`19a0f40d44514f4802a8b79770456e7e32e34da0`](https://github.com/Anuken/Mindustry/tree/19a0f40d44514f4802a8b79770456e7e32e34da0) (`v160.8`, build `160`, versionType `"official"`, GPLv3)
  - `core/src/mindustry/net/ArcNetProvider.java` (lines `33`, `479-605`: TCP length framing, `PacketSerializer` envelope + `0`/`1` raw/LZ4 compression byte, `FrameworkMessage` IDs, 512-byte discovery buffer)
  - `core/src/mindustry/net/Net.java` (packet ID registration order `0..6`)
  - `core/src/mindustry/net/Packets.java` (`ConnectPacket`, `StreamBegin`, `StreamChunk`)
  - `core/src/mindustry/net/NetworkIO.java` (lines `188-231`: `writeServerData` / `readServerData` UDP discovery payload written into 500 bytes)
- **Arc:** [`7445105cd2683daf5b9ac7033ebb07265d3e814d`](https://github.com/Anuken/Arc/tree/7445105cd2683daf5b9ac7033ebb07265d3e814d) (`NetSerializer`, `FrameworkMessage`, `Client`/`Server` `RegisterTCP` + `RegisterUDP` handshake)

---

## Wire Format Implemented in `mindustry_net`

- **Code:** [include/net/mindustry_net.h](../../include/net/mindustry_net.h), [src/net/mindustry_net.c](../../src/net/mindustry_net.c)
- **3DS platform adapter:** [src/platform/3ds/net_3ds.h](../../src/platform/3ds/net_3ds.h), [src/platform/3ds/net_3ds.c](../../src/platform/3ds/net_3ds.c) (`libctru` `socInit` initialized on demand with a 1 MiB aligned buffer, not allocated until networking starts; descriptor cleanup on reconnect)

### Host transport

The host registration and frame reader use pinned ArcNet's server order.
The TCP listener's connection ID is sent in `RegisterTCP`. After the peer's
UDP socket returns that ID in `RegisterUDP`, the host sends the stock
acknowledgement over TCP. The TCP reader returns only complete incoming
frames and leaves incomplete bytes with the caller. It applies the stock
provider's 16 KiB incoming object-buffer bound.

The host C tests cover split and coalesced frames, rejected registrations,
and the stock acknowledgement. The nonblocking socket adapter queues TCP
frames, receives UDP by registered endpoint, and exposes connection,
disconnect and discovery events to the ARM11 bridge. The host listens for
the stock direct broadcast and joins the stock multicast discovery group
when the socket service supports it. A local loopback check
used the unmodified v160.8 Arc client and packet serializer to complete
registration, deliver the original `ConnectPacket` and a UDP ping, and
disconnect. The stock world stream and gameplay dispatch through `NetServer`
are tracked in [#713](https://github.com/levkeveli/Min3DStry/issues/713).

The host packet adapter uses the original v160.8 generated packet types and
their stock read/write methods. It selects the bundled pure-Java LZ4
implementation directly for TeaVM. The adapter supplies the ARM
architecture property when the runtime leaves it unset, before the bundled
compressor initializes. The reusable packet bodies are Java
arrays behind Arc's data streams, so the adapter holds no cached native
address across world loads or heap collections. The unified build runs
`runStockHostPacketCodecJvm` to exchange compressed `ConnectPacket` data
in both directions, check byte-identical raw `StreamChunk` framing, and
read handheld-encoded state and entity snapshots with the stock serializer.
The hosted-world replay checks delivery on ARM11 separately.
The host socket uses the configured peer capacity as its TCP listen backlog
so it also builds against libctru. The unified ARM11 build emits individual
function sections so the linker can reach generated functions beyond the
range of an ARM branch as the stock server code increases text size.

The hosted provider hands original packets to `Net.handleServerReceived`
and queues world streams as stock `StreamBegin` and `StreamChunk` packets.
It uses `NetworkIO.writeServerData` for LAN advertisements. The unified
app starts the stock `NetServer` after world load and advances it each
frame. In a loaded world, open the pause menu and press R to host or close
the server. The game keeps simulating while guests are connected and the
menu is open. Hold X and Y at startup or pass `--host` to host on launch.

The New 3DS replay at `0f94cc2` accepted the stock Java transport and
queued the 18,936-byte Ground Zero world. The host then threw before
the PC read the world. `UPSTREAM_HOST_TICK_ERROR` identifies whether an
exception came from transport polling or the original server update.
The unified app reports the stack for an unhandled host failure.
[Exact ARM11 replay](https://github.com/levkeveli/Min3DStry/actions/runs/45741527039/artifacts/15082593063)

A focused New 3DS replay at `87bb39c` queued the original world and
reported the exception in the stock server tick. The compact ARM11
stack has no source names. `UPSTREAM_HOST_SYNC_ERROR` identifies the
failing snapshot phase, and `UPSTREAM_HOST_PACKET_ERROR encode`
identifies an outgoing packet if its serializer fails. The hosted
world replay still runs if an independent controller replay fails.
The build adapts the stock debug message for stream sizes to use bytes
because TeaVM lacks the Java formatter.

The New 3DS replay at `0ccd85f` got past snapshot compression. The stock
Java transport then received 19 full 1,024-byte chunks for an advertised
18,934-byte world. TeaVM 0.16's allocating `ByteArrayInputStream.readNBytes`
implementation leaves the cursor in place. The host uses a bulk read into
an exactly sized chunk to consume the stream. The stock fixture checks that
the bytes received equal the announced size before loading the world.

The hosted-world Azahar replay uses the unmodified v160.8 Java transport
to receive a world stream. Stock `NetworkIO.loadWorld` opens the map and
checks the player's core before the client confirms the join, waits for the
original server's first state snapshot, and sends a chat message through the
stock handler. It requests a live snapshot of the player's core over UDP and
reads the reply using the original Java client handler. The replay repeats
these checks after disconnecting and rejoining with the same stock identity.

The graphical v160.8 desktop client joined the Ground Zero host in Azahar
2126.2 New 3DS mode. It mined copper at `(126, 46)` and queued a conveyor
at `(125, 50)`. The ARM11 host committed the conveyor at the same tile
with rotation 0, the stock desktop received the finished placement, and
the host released the peer slot on disconnect. The handheld uses the
remote builder's plans for the stock preview and keeps the stock build
beam. This replay used commit `5401c27` and ROM SHA-256
`a0fdee63cb98b678752b0ad2aa261af037262fe48e92238ec64fcc13a0a082ec`.
[ARM11 ROM artifact](https://github.com/levkeveli/Min3DStry/actions/runs/46043454166/artifacts/15222975748)

The grouped ARM11 run at `1401321` passed both the stock Java transport
join/rejoin and graphical v160.8 replay on the same ROM. The graphical
client and host logs both reported the conveyor at `(125, 50)`, and the
host log showed the peer slot released on disconnect. Both framebuffers
were inspected. This evidence covers emulated New 3DS hosting.
[Replay screenshots and logs](https://github.com/levkeveli/Min3DStry/actions/runs/46050081057/artifacts/15225851380) ·
[Exact ARM11 ROM](https://github.com/levkeveli/Min3DStry/actions/runs/46050081057/artifacts/15224299432)

```sh
python3 tools/verify_upstream_hosted_world.py --rom upstream-probe.3dsx \
  --stock-jar server-release.jar --desktop-jar Mindustry.jar \
  --output build/hosted-world-smoke
```

1. **TCP Outer Framing:** `uint16_be payload_len` + `payload` bytes, read via stateful `TcpFrameReader` so partial headers/bodies across TCP segments and short UDP poll windows resume cleanly without dropping bytes.
2. **ArcNet `FrameworkMessage` (`0xFE` sentinel + id):**
   - `0` `Ping(i32 id, u8 isReply)` (answered automatically across all handshake receive loops)
   - `1` `DiscoverHost` (UDP ping request `[0xFE, 0x01]`)
   - `2` `KeepAlive`
   - `3` `RegisterUDP(i32 connectionID)` (client sends over UDP; server acknowledges over TCP)
   - `4` `RegisterTCP(i32 connectionID)` (note: Arc assigns signed 32-bit IDs which may be negative)
3. **UDP `DiscoverHost` Response (`NetworkIO.writeServerData`):**
   - `str8 name`, `str8 map`, `i32 players`, `i32 wave`, `i32 version`, `str8 vertype`, `u8 gamemode`, `i32 playerLimit`, `str8 description`, `str8 modeName`, `u16 port` (defaults to `6567` if `0`).
   - Upstream writes into a 500-byte `ByteBuffer` and reads into 512 bytes (`NetworkIO.java:193`, `ArcNetProvider.java:33`); `m3ds_net_ping_host()` uses a 1024-byte receive buffer for headroom against oversized responses.
4. **PacketSerializer Envelope (`ArcNetProvider.java:516-580`):**
   - `[u8 packet_id][u16_be uncompressed_len][u8 compression][payload...]`
   - Upstream `PacketSerializer` uses only `0` (raw uncompressed, always used when uncompressed length `< 36` or `StreamChunk`) and `1` (raw LZ4 block via `net.jpountz.lz4`; deflate is never used). `m3ds_net_decode_packet()` rejects any other compression byte.
   - `compression == 1` (`net.jpountz.lz4`) decompression is verified both by a deterministic vector emitted by pinned `ArcNetProvider.PacketSerializer` in [tests/net/test_mindustry_net.c](../../tests/net/test_mindustry_net.c) and live during `tools/verify_upstream_net.py` by decoding compressed server snapshot frames (`compression=1`) captured from unmodified `server-release.jar`.
5. **`ConnectPacket` (packet ID `3`):**
   - `i32 version` (`160`), `TypeIO` strings (`versionType`, `name`, `locale`, `usid`), 8-byte raw UUID + 8-byte big-endian IEEE 802.3 CRC32 (16 bytes total), `u8 mobile`, `u32 rgba_color`, `u8 mod_count` + mod strings.

---

## Verification Evidence

### 1. Host Unit Tests (`./dev.sh test`)
- [tests/net/test_mindustry_net.c](../../tests/net/test_mindustry_net.c): **Host-tested** (TCP length framing, all `FrameworkMessage` types including negative connection IDs, `NetworkIO.writeServerData` decoding including >512-byte datagrams, `ConnectPacket` + CRC32 round-trip, LZ4 RLE/bounds decoding + non-0/1 compression byte rejection, mock-transport full handshake with `KeepAlive` + `Ping` reply across steps + `StreamBegin`, 1-byte TCP segmentation with mid-frame timeout recovery, and early non-framework kick reporting).

### 2. Live Unmodified Java PC v160.8 Verification (`tools/verify_upstream_net.py`)
Tested against unmodified official `server-release.jar` (`sha256: faeaf247a8b622de940181a96cb21cb20692d3c3da4e8ac3f79cb4af5059aa6c`, `Mindustry 8-release official / build 160.8`) on `127.0.0.1:16567` hosting `Glacier`:

```text
PING_OK name=Server map=Glacier players=0 wave=1 version=160 vertype=official limit=30 port=16567
HANDSHAKE status=0 conn_id=1293980436 udp=1 stream_id=1 stream_total=11492 stream_type=2 first_pkt=0 payload_len=9 pings=0
HANDSHAKE status=1 conn_id=-559963639 udp=1 stream_id=-1 stream_total=0 stream_type=0 first_pkt=66 payload_len=1 pings=0
```

Server log excerpt:
```text
[I] Min3DStryOK has disconnected. [QUJDREVGR0gAAAAAaNy2HA==] (error)
[I] Kicking connection 127.0.0.1 / AAAAAAAA; Reason: clientOutdated
```

- Compatible build `160` + `versionType="official"` completed `RegisterTCP` -> `RegisterUDP` -> `ConnectPacket` and received `StreamBegin` (`stream_id=1`, `total=11492`, `type=2` `WorldStream`). Arc assigns a fresh signed 32-bit `conn_id` per TCP connection (and serialized world stream byte counts vary slightly across freshly started `Glacier` server instances).
- Mismatched build `159` was cleanly rejected by the server (`clientOutdated`, packet ID `66`).

### 3. End-to-End Live Session Baseline (`#44` — `UpstreamNetSessionBaseline.java` + LZ4 Cross-Check)
`tools/verify_upstream_net.py` also runs [UpstreamNetSessionBaseline.java](../../research/upstream-runtime/host/UpstreamNetSessionBaseline.java) against the unmodified v160.8 `server-release.jar` and cross-verifies a captured live `compression == 1` frame through C11 `m3ds_net_decode_packet`:

```text
UPSTREAM_NET_DISCOVERY map=Glacier version=160 vertype=official players=0 wave=1
UPSTREAM_NET_MISMATCH build=159 kick=clientOutdated
UPSTREAM_NET_ACTION run=1 op=build conveyor=85,26@rot1 wall=86,26 copper=200->193 buildings=2->4
UPSTREAM_LZ4_PACKET id=141 compressed_bytes=140 payload_len=182 sha256=5114dba0d37c186c661de1ddd898ccc8f0c1facf799937c05e02e19937fded38
UPSTREAM_NET_SESSION run=1 map=Glacier width=150 height=250 buildings=4 wave=1 playerId=213 state_snapshots=4 entity_snapshots=3 lz4_packets=8
UPSTREAM_NET_ACTION run=2 op=rejoin_deconstruct persisted=4 wall_removed=86,26 copper=193->196 buildings=4->3
UPSTREAM_NET_SESSION run=2 map=Glacier width=150 height=250 buildings=3 wave=1 playerId=219 state_snapshots=4 entity_snapshots=2 lz4_packets=7
UPSTREAM_NET_PASS sessions=2 mismatch=clientOutdated lz4_packets=15
DECODE_PKT_OK id=141 compression=1 wire_len=140 payload_len=182
```

- **Version mismatch:** Build `159` received `KickCallPacket2` with `KickReason.clientOutdated`.

- **Two bidirectional gameplay sessions (build, disconnect/rejoin persistence, and deconstruct):**
  - **Session 1 (`run=1`):** Completed `ConnectPacket` -> `WorldStream` (`150x250` `Glacier`, `2` core origins, `copper=200`) -> `ConnectConfirmCallPacket`, applied incoming `StateSnapshotCallPacket` + `EntitySnapshotCallPacket` on the main thread until the server-spawned player unit was synced, transmitted outbound UDP `ClientSnapshotCallPacket` build plans for a `Conveyor` at `(85, 26)` rotation `1` and a `Copper Wall` at `(86, 26)`, applied server `ConstructFinishCallPacket` confirmations, and verified authoritative core copper sync (`200 -> 193`, `buildings=2->4`).
    The starting Glacier tiles may be air or replaceable stock decoration, such as snow boulders. Both targets must be unoccupied by buildings.
  - **Session 2 (`run=2`):** Reset client state (`Vars.logic.reset()`), reconnected with the same UUID, confirmed the server's fresh rejoin `WorldStream` persisted all `4` buildings and `copper=193`, sent an outbound `ClientSnapshotCallPacket` deconstruction `BuildPlan(86, 26)`, applied `DeconstructFinishCallPacket`, and verified authoritative core copper refund sync (`193 -> 196`, `buildings=4->3`).
- **Live LZ4 parity:** The raw `net.jpountz.lz4`-compressed server packet (`id=141`, `compressed_bytes=140`, `payload_len=182`, `compression=1`) decoded byte-for-byte identically via C11 `m3ds_net_decode_packet` (`DECODE_PKT_OK`).
- **Run-to-run variability:** Because this harness connects to a freshly started live `server-release.jar`, server-assigned `playerId`s, `state_snapshots` / `entity_snapshots` / `lz4_packets` counts, and the captured `UPSTREAM_LZ4_PACKET` SHA-256 vary between runs (for example, `lz4_packets=15` and `16` across consecutive runs); `tools/verify_upstream_net.py` asserts the deterministic `UPSTREAM_NET_DISCOVERY`, `UPSTREAM_NET_MISMATCH`, both `UPSTREAM_NET_ACTION` build/rejoin/deconstruct lines, non-zero `entity_snapshots`, and C11 `DECODE_PKT_OK` invariants rather than fixed snapshot counts or hashes.

### 4. 3DS ARM11 Build (`./dev.sh build`)
- **3DS-build-tested:** `src/net/mindustry_net.c` and `src/platform/3ds/net_3ds.c` compile cleanly under devkitARM `arm-none-eabi-gcc` (`-std=c11 -Wall -Wextra -Werror`) into `build/min3dstry.3dsx`.
- **Not yet tested:** Physical New Nintendo 3DS/2DS Wi-Fi handshake and play sessions (`#31`, `#44`, `#43`); this host/wire document stays at `host-tested` while separate TeaVM ARM11 emulator runs are recorded under [`research/upstream-runtime/`](../../research/upstream-runtime/README.md).

---

## Stock multiplayer chat

Press **Y** to open the 3DS touch keyboard during a live game. Use **A** to
send or **B** to cancel. The first keyboard layout covers Latin letters,
digits, punctuation, and stock server commands such as `/help`. The client
sends the original reliable `SendChatMessageCallPacket`, so the unmodified
server handles player formatting and commands. Player and server messages
use the original receive packets and stock text renderer on the top screen.
World snapshots and the TCP heartbeat continue while the keyboard is open.
Additional text entry languages remain open work.

Use `tools/verify_upstream_live_net.py --controls --verify-chat --terrain-atlas
/path/to/sprites.aatls` with the matching ROM and stock v160.8 server. The
replay sends both stock receive packet variants, types a reply on the touch
keyboard, and waits for authoritative world snapshots during and after entry.

The [devkitARM build](https://github.com/levkeveli/Min3DStry/actions/runs/45197857282)
passed the chat round trip on Original and New 3DS in Azahar 2126.2. The
ROM SHA-256 was `0e016fb9726e62703f8690fa2cdc1fdfd49dac3f827166dbd2d2d9e66586cc93`.
The stock Java server sent a notification and a formatted player line. The
client drew the newest line, accepted a touch-entered reply, and drew the
server's formatted echo. The following wave snapshot reached the client
with the composer open and another arrived after submission. A stock PC
client displayed the ARM11-origin text in the shared local session.

## Stock server kicks and restart

The 3DS client displays the stock kick reason or the message supplied by the
server. A stock `serverRestarting` reason opens the reconnect screen and
triggers discovery at the same address. Press **B** on that screen to cancel.

Run `tools/verify_upstream_live_net.py` with the matching ARM11 ROM and the
stock v160.8 server. Use `--server-kick restart` to stop and reopen the server
and require a second join. Use `--server-kick restart-cancel` to keep the server
offline, press **B**, and require cancellation without a second join.
Use `--verify-kick-notice` with `--server-kick text` or `--server-kick enum`
to check the rendered reason for a regular disconnect.

The restart replay passed on both Azahar console profiles. The cancellation
replay passed on the New 3DS profile.
[New 3DS restart](https://github.com/levkeveli/Min3DStry/actions/runs/45290486799) ·
[Original 3DS restart](https://github.com/levkeveli/Min3DStry/actions/runs/45293324404) ·
[New 3DS cancellation](https://github.com/levkeveli/Min3DStry/actions/runs/45296040600)

## License Audit

All C wire/framing code in `src/net/mindustry_net.c` and `src/platform/3ds/net_3ds.c` was written cleanly for Min3DStry from the wire specification documented in pinned upstream Mindustry (`GPLv3`) and Arc (`Apache-2.0` / `BSD-style` ArcNet heritage), with zero proprietary Nintendo code and zero undistributable third-party binaries.


### Multiplayer match results

> Status: **verified**. Host JVM replay, stock Java readback and New 3DS
> Azahar replays pass for the match result, map rotation and asset stream.

The live client handles the original v160.8 `UpdateGameOverCallPacket`
from a dedicated server and `GameOverCallPacket` from a desktop host. The
pinned Logic handlers keep the authoritative winning team and match state.
The handheld HUD uses the original localized game-over or PvP winner text
and shows the final wave in wave modes.

The unified JVM reference round-tripped both generated result packets and
verified a dedicated-server loss and a desktop-hosted win. The stock-bundle
draw reference checked the survival and PvP result text. The ARM11 smoke job
replays the result on Azahar before the rotation.


### Stock server map rotation

The active client accepts v160.8 `WorldDataBegin` and the following
`WorldStream` on its existing Arc session. It clears map-specific selections,
applies the original world reset, and streams the replacement map in chunks.
The stock `ConnectConfirm` follows the successful load. World and match
result HUD state come from the new map.

`tools/capture_stock_rotating_server.py` captures both WorldStreams from
one localhost connection to the original v160.8 server. The server uses
its stock WorldReloader to move from Glacier to the supplied original map.
Pass the two capture files to `runProbeJvm`. The JVM replay replaced
Glacier with Ancient Caldera, preserving the server-assigned player ID
while clearing the previous entities and result state. The separate
`tools/build_stock_rotation_stream.py` helper writes a second fixture
directly if only the decoding path needs verification. The ARM11 smoke job
replays the stock match result and the rotation on Azahar
(`tools/verify_stock_live_rotation.py`) and requires the client to receive the
round result before the replacement map appears on the same connection.

Use `tools/verify_stock_live_rotation.py` with the unified ROM, the pinned
server and atlas, and the pinned Azahar executable on New 3DS. It stages
the original Ancient Caldera map from the server release and checks that
the server sees the same player, connection and continuing input snapshots
after rotation. The ARM11 log must report the new map on the original
player ID and then receive its second wave. CI also requires the client to
receive the stock match result before rotation.

The client waits for zlib's checksum and the end of the declared stream
before accepting the world. The JVM replay puts the last four compressed
bytes into a separate packet for both Glacier and Ancient Caldera. The
New 3DS Azahar replay of the [ARM11 artifact](https://github.com/levkeveli/Min3DStry/actions/runs/47572678823)
then loaded Glacier, switched to Ancient Caldera as player 213, and
received wave 2 while continuing to send input on the same connection.

### Stock server asset streams

The ARM11 smoke job also replays the exchange on Azahar:
`tools/verify_stock_live_assets.py` writes the pinned stock save with embedded
image and bundle assets, hosts it with the unmodified v160.8 server, joins it
from the handheld and requires the uncached request to be served with matching
hashes (`UPSTREAM_LIVE_ASSETS_CHECK required=2 ... hash=ok`).

Joining or rotating to a world with external data can start with
`AssetRequirementStream`. The client requests missing indices using the
stock `RequestAssets` packet. It streams the returned `AssetStream` to
temporary files, checks their SHA-256 hashes against the declared keys,
and publishes verified files to the original cache format. With a warm
cache the empty asset request lets the server send the world immediately.
After a download the client sends the stock `RequestWorld` packet.

The JVM probe exercises the pinned server's writer with cold, warm and
damaged cache entries. To test the exchange over localhost, run
`tools/capture_stock_rotating_server.py` twice with the same
`--asset-cache` directory and the original Ancient Caldera map from
`maps/erekir/caldera-erekir.msav` in the server jar. The unmodified server
requires one bundle on Glacier and adds another when it rotates. A fresh
cache requests one asset on each world. A fresh process with the warm
cache must request zero assets and receive both worlds.

The ARM11 frontend uses the original `DataBundleLoader` to install each
world's locale overrides after loading. It restores the previous bundle before
applying the replacement map's strings and when the client exits. Pass the
two captures, the populated cache and the stock English bundle stem to
`runStockServerBundlesJvm` to check the localized wave label on both maps and
its restoration on exit.

### Planet-targeted gameplay patches

The handheld applies the stock player-side patch rules. The
`requiredPlanets` filter runs on the dedicated server, while the client
uses the patches delivered in the replacement WorldStream. A map change
restores the old world's patched fields before applying the new world.

Capture a rotation to the original Erekir Caldera with
`tools/capture_stock_rotating_server.py --planet-patch`, then pass both
captured WorldStreams to `runStockPlanetPatchJvm`. The unmodified server
applies the Erekir-only duct speed change. The headless port detects that
change after joining Caldera and recovers the original speed on Glacier.

### Map pings

The live client decodes the original forwarded `PingLocationCallPacket`.
The upstream handler keeps the teammate rule and the 40-character text
limit. The handheld world view uses the stock diamond, arrow, labels,
fade and 20-second countdown.

The snapshot reference replays both teams and checks text truncation.
The building-layer reference records the stock shapes and both labels,
then advances the ping to expiry. A graphical cross-platform check is
tracked separately.

### Scripted tile and building updates

The client applies the original v160.8 packets for single, batched and
rectangular block, floor and overlay changes. It also dispatches stock
building damage, destruction, ownership transfers and tile removal through
the upstream handlers. The JVM snapshot reference round-trips the packet
bytes and verifies the resulting terrain, rotated block, damage, removal,
team, inventory and linked power graph. Live graphical verification remains
tracked separately.

### Scripted map bounds

The live client applies the original v160.8 `SetMapArea` packet through
the stock map-area handler. The JVM replay contracts the playable area,
checks that the inside drill stays enabled and the outside drill is
suspended, then reopens the world and checks that the drill runs again
and the border darkness clears.
The live ARM11 replay also sends the pinned server's generated
`Call.setMapArea` broadcasts and checks the client's actual rule state
after both changes. In the
[New 3DS replay at `e59111d`](https://github.com/levkeveli/Min3DStry/actions/runs/45758795565/job/139709347324),
the stock server narrowed Glacier from 150×250 to 142×242, then restored
the full bounds. The handheld applied both updates and completed the
movement, wave and disconnect checks. The stock graphical border pass
remains open.

The grouped [CI replay at `da46fff`](https://github.com/levkeveli/Min3DStry/actions/runs/46044299973)
repeated the stock broadcast and movement checks. The current verifier
compares the server's expected dimensions directly with the handheld's
effective rule bounds after each packet.

The movement verifier measures each input from the assigned unit's starting
position. If stock Java destroys a unit between inputs, the replay requires
the original destroy packet, the replacement spawn and that unit's input
events before using the new origin. The client and server must still agree
on where the unit stops while snapshots continue. The regression test uses
the captured Gamma replacement during the Glacier replay.
[New 3DS and stock Java logs](https://github.com/levkeveli/Min3DStry/actions/runs/46336881322/artifacts/15342066847)

Two saved-server replays also recorded a Gamma replacement between inputs.
The updated verifier accepts both recordings through the idle snapshots,
using the replacement spawn at `(648, 208)` in each. The old assertion
stopped before those runs requested a wave.
[Lighting branch recording](https://github.com/levkeveli/Min3DStry/actions/runs/46340500992/artifacts/15343049110) ·
[Autosave branch recording](https://github.com/levkeveli/Min3DStry/actions/runs/46337869751/artifacts/15341604847)

The direct title join in the installed-mod branch's vanilla replay also
received a new Gamma between inputs. The verifier recovered the replacement's
spawn at `(648, 208)`. ARM11 and stock Java agreed on its stopped Circle Pad
position, and the stock snapshot counter advanced from 231 to 233.
[Vanilla title join recording](https://github.com/levkeveli/Min3DStry/actions/runs/46349160187/artifacts/15347222283)

In a third saved-server replay, the replacement was destroyed before the
Circle Pad release. The saved-server fixture now sets the stock enemy team's
unit and turret damage multipliers to zero before joining. The movement checks
still require a real release, matching positions and advancing snapshots.
The stock server test also confirmed that the manual wave advances to wave
two with those fixture settings.
[Third recording](https://github.com/levkeveli/Min3DStry/actions/runs/46337396173/artifacts/15342455715)

The recovered community-directory replay also joined stock Glacier and
drew its first network frame. The stock server then destroyed Gamma 1198
before the D-pad release. This browser replay shares the saved-server fixture
settings and checks both movement devices and the manual wave.
[Recovered community recording](https://github.com/levkeveli/Min3DStry/actions/runs/46347613359/artifacts/15346546203)

The LAN title replay for the profile branch recorded both input releases,
then the server destroyed Gamma 726 before Java could sample the Circle Pad
stop. The test fixture now applies the same stock damage settings to all
title-screen movement replays. The separate entity lifecycle and combat
replays exercise live packet handling and lethal combat.
[LAN title recording](https://github.com/levkeveli/Min3DStry/actions/runs/46348033529/artifacts/15346476954)

### Entity visibility and disconnects

The live client dispatches the original HiddenSnapshot and PlayerDisconnect
packets. Hidden units leave the synchronized group and can return when the
server sends a visible update. The original disconnect handler removes the
player and rejects delayed snapshots for their ID. The stock Java packet
reference checks both lifecycles and verifies that the local player remains
in the player group. The grouped New 3DS replay also sends an original
entity snapshot followed by the hidden and disconnect packets. It checks
that the unit and player are present before their packets and absent afterward.
The New 3DS replay at `f006b90` kept the hidden entity eligible for later
snapshots, retired the departed player's network ID, and completed movement
and disconnect with the same local player.
[Grouped run](https://github.com/levkeveli/Min3DStry/actions/runs/46052317222)
· [Replay evidence](https://github.com/levkeveli/Min3DStry/actions/runs/46052317222/artifacts/15227000629)
