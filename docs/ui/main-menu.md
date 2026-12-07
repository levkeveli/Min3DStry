# Stock title menu shell

The unified Java runtime opens its title menu on ordinary startup. It uses the
live Core Database and the existing Campaign, Join Game, Custom Game, Load
Game and Editor routes. Settings uses the same saved HUD preferences as the
pause menu. About shows the upstream links and the complete credits packaged
from the pinned release. Hold X to join directly, L for Custom Game, R for
Campaign, or L and R together for the Editor.

To launch the offline session directly, pass `--direct` through the Homebrew
Launcher or set `sd:/3ds/min3dstry/startup.txt` to `direct`. Holding Y opens
the title even when the SD preference requests direct startup.

The [New 3DS offline replay at `c225586`](https://github.com/levkeveli/Min3DStry/actions/runs/45727286685/artifacts/15076074292)
opened the database, reopened the saved HUD setting, rendered 200 stock
contributors, opened a stock schematic, and loaded and exited a Ground Zero
save. The [multiplayer replay](https://github.com/levkeveli/Min3DStry/actions/runs/45727286685/artifacts/15076517911)
retained the stock German locale and joined and left an unmodified v160.8
Java server from the title's Join Game route.

## Native title navigation

In the linked native layout, use the bottom-screen rows to choose a title
action. Move focus with the D-pad and press A, or tap a row to open it
directly. L/R and the footer page through longer menus. B returns to the
previous menu and keeps its selection.

The [New 3DS Azahar replay](https://github.com/levkeveli/Min3DStry/actions/runs/47528346141)
used runtime revision `5956f20c` and ROM SHA-256
`b1ad823e9d92f9dd130669669b904ba2d4cd59eb8314bf04c06ff6f0e440c9ed`.
It opened Play by button, tapped Join while Campaign was focused, and
opened Address once by button and once by touch. The lower-screen keyboard
rejected a blank address, canceled back to Join, and connected to the
unmodified v160.8 Java server with the entered IP and TCP port. The World
view rendered and the client and server recorded a clean disconnect.

![Title actions on the New 3DS lower screen](evidence/native-title-navigation/title-menu.png)

To open this layout manually with the ROM from the replay, place an empty
`native-view.txt` in `sd:/3ds/min3dstry/` and start the ROM from Homebrew
Launcher. The replay creates the marker in its isolated SD profile.

```sh
python3 tools/verify_native_session_menu.py --native-title-navigation \
  --rom upstream-probe.3dsx --server server-release.jar --output title-evidence
```

### Default startup verification

The unified build selects the native layout on ordinary startup. To replay
startup with a virtual SD containing no layout flags, run the offline
title and native tabs workflow and the stock server join workflow.
Give each run a fresh output directory.

```sh
python3 tools/verify_native_session_menu.py --native-default-offline \
  --rom upstream-probe.3dsx --server server-release.jar --output native-default-offline
python3 tools/verify_native_session_menu.py --native-title-navigation --default-layout \
  --rom upstream-probe.3dsx --server server-release.jar --output native-default-live
```

The [New 3DS Azahar check](https://github.com/levkeveli/Min3DStry/actions/runs/47533593892)
used runtime revision `b6b0ead8` and ROM SHA-256
`31ab052eaa815dbbee15d504d6c7c40a3db54f3abd1bdeb4796c9cc7504a9d09`.
With neither layout marker present, a clean virtual SD profile opened
the lower-screen title. The offline replay loaded a stock Glacier save,
visited Status, World and Build, paused and resumed from Session, then
saved and quit. Stock Java reopened the resulting save and verified the
map, allied core and copper. The live replay entered a numeric address
from the title, joined an unmodified v160.8 server, rendered the linked
World view and disconnected cleanly.

The [combined editor and Session build](https://github.com/levkeveli/Min3DStry/actions/runs/47549881839)
at runtime revision `c66b72e7` repeated the marker-free offline and stock-server
flows on New 3DS Azahar. Its ROM SHA-256 was
`b4b1bce5b409537280f1f05998ea2bb502a57d5cdbc50d909d10d7192777f1ab`.
The title also opened the editor, where the replay changed a World Processor's
name, icon and program, exported a new map, and returned to the title. Stock
v160.8 reopened the exported map with the same name, icon and exact program
bytes. The replay now writes the program fixture without host newline conversion.

That build also hosted Ground Zero through **Play → Load Game → START →
Host Game** on a virtual SD with neither layout marker. The stock Java client
joined, rejoined, received the live core snapshot and got its chat echo. The
unmodified graphical v160.8 client mined copper and built the conveyor at
tile (125, 50). The New 3DS host drew the same conveyor and recorded the
client's disconnect. [Hosted replay telemetry](evidence/native-default-startup/hosted-stock.txt).

```bash
python3 tools/verify_upstream_hosted_world.py --rom upstream-probe.3dsx \
  --stock-jar server-release.jar --desktop-jar Mindustry.jar \
  --native-map groundZero.msav --output native-default-host
```

| Native Session before hosting | Linked World after the PC player built a conveyor |
| --- | --- |
| ![Host Game in the bottom Session menu](evidence/native-default-startup/default-host-session.png) | ![The PC player's conveyor in both linked world views](evidence/native-default-startup/default-host-world.png) |

The [integrated startup build](https://github.com/levkeveli/Min3DStry/actions/runs/47559187098)
at runtime revision `0088127ee39a4894f130cb6a812c89c449dcb39b` repeated both marker-free
replays on New 3DS Azahar with the merged Controls changes and focus-reset code.
Stock Java reopened the offline save. The live replay rejected an empty address,
canceled an entry, then joined and disconnected from unmodified v160.8. The
Build capture below is from this ROM, SHA-256
`a91643dc1e57671965e27e22dad8ec561dc859861576a2679c2ad2fd30cebbd7`.

The [startup-only ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47563203309)
used runtime revision `453e6a48c2259f4a4fb6d6b7bf362fc5903a8c5c` and ROM SHA-256
`371851630b3de84cfa136af091976f9ee59e99f3d843a4cef6d878da65f396db`.
Both marker-free replays passed on New 3DS Azahar. The offline run visited
all three tabs, paused, resumed and saved. Stock Java independently
reopened the Glacier save. The live run rejected an empty address,
canceled and re-entered it, joined the stock server and disconnected cleanly.
The offline Session and live World captures below are from this ROM. The
Build capture is from the earlier integrated ROM listed above.

The same startup-only ROM also opened the local Host Game and Stop hosting
actions. The replay canceled the first Respawn, confirmed the second, and
recorded exactly one stock respawn request. After hosting again, stock
v160.8 joined the restarted Ground Zero match, loaded the world and live
core snapshot, and received its chat echo.
[Hosted restart telemetry](evidence/native-default-startup/hosted-restart.txt).

| Offline Build | Offline Session | Live World |
| --- | --- | --- |
| ![Build on default offline startup](evidence/native-default-startup/default-build.png) | ![Session on the lower screen](evidence/native-default-startup/default-session.png) | ![Linked World after marker-free stock server join](evidence/native-default-startup/default-live.png) |

### Both cross-play directions on the same integration ROM

The [instrumented ARM11 package](https://github.com/levkeveli/Min3DStry/actions/runs/47601679315)
at revision `79835569f1c3d44b5877fa57b9dd442a9c87bb86` has ROM SHA-256
`8c46387c5dde0e2d14d076eea80ea23752768a5cc67e84e22aeb2170b54f8d9f`.
In Linux New 3DS Azahar the ROM joined Glacier on the unmodified
v160.8 Java server. Both movement inputs released cleanly, the client
received wave two, and the server recorded disconnection.
[Linux LAN trace](evidence/native-default-startup/integration-lan-linux.txt).

In Windows New 3DS Azahar the same ROM opened a Ground Zero host from
the normal title and Session menus. The stock Java client joined and
rejoined, decoded the original world, and checked the live snapshot,
chat echo and core synchronization. The unmodified graphical desktop
client mined copper and placed a Conveyor at (125, 50). The host
recorded the same placement and drew it in both views. The replay
stopped hosting, canceled one Respawn, confirmed a second, and restarted
the host. Stock Java joined the restarted world and checked its snapshot,
chat echo and core state again.
[Hosted replay trace](evidence/native-default-startup/integration-hosted-stock.txt).

![New 3DS Azahar host showing the stock desktop client's Conveyor in both views](evidence/native-default-startup/integration-hosted-world.png)

#### Local integrated replay

The same two directions passed again on local ARM11 runtime revision
`7eacf2e9be3a37ce0b4ac191af1ca6569980d62c` in Windows Azahar New 3DS mode.
The handheld joined stock Glacier and the server confirmed the power, item,
liquid and processor link results. In the reverse direction, the stock
graphical desktop client joined Ground Zero, mined at (125, 47), and placed
a Conveyor at (125, 50). The handheld drew the placement in both world views.
The stock Java client also rejoined after a host restart.
On the same ROM, the stock server confirmed staged and canceled construction,
then verified two stylus and one button removal, a four-tile stylus conveyor
line and a two-tile button conveyor line.
[Build provenance and stock readback](evidence/native-default-startup/local-integration-7eacf2e9.txt).

| Stock server link targeting | Stock desktop placement on the handheld host |
| --- | --- |
| ![Link target selected in New 3DS Azahar](evidence/native-default-startup/local-integration-7eacf2e9-link.png) | ![Conveyor built by the desktop client in both New 3DS views](evidence/native-default-startup/local-integration-7eacf2e9-hosted.png) |

## Stock settings

Settings in the shared title/pause routes (the offline and unified runtimes use the same menu code) lists the five handheld HUD toggles, then the stock
Game, Graphics and Sound categories. Each category is driven by
`UpstreamStockSettings`, the mobile-applicable subset of
`SettingsMenuDialog.addSettings()` at the pinned revision: checks toggle with A,
sliders step with Left/Right using the stock ranges and formatting (`%`, `x`,
seconds), and every change is written through `arc.Settings` and saved. The
category list, keys and defaults are asserted on the host and the marker is
grep-enforced in the smoke job:

```
UPSTREAM_STOCK_SETTINGS entries=35 checks=26 sliders=9 labels=ok source=ok format=ok clamp=ok toggle=ok
```

The [offline replay](https://github.com/levkeveli/Min3DStry/actions/runs/45727286685/artifacts/15076074292)
also reopens a saved HUD setting on Azahar, covering the handheld persistence
path.

## Local mods

The pinned v160.8 loader enumerates installed folders and archives, resolves
their manifests and dependencies, and reads the enabled flags from Arc Settings.
The discovery fixture in #835 records the original loader's menu order, load
order, and serialized mod versions by running
`tools/verify_stock_local_mod_discovery.py` with the unmodified v160.8 server JAR.
It covers a nested ZIP, an HJSON folder, an absent dependency, a disabled
installation, an invalid archive, and an empty mods directory.

The `stock_local_mod_discovery` ARM11 smoke dispatch compares the staged JVM
probe with that stock result before generating TeaVM C and building the ROM.
The same verifier accepts `--rom` to replay both the installed and empty
inventories in New 3DS Azahar. Commit `681cc176` matched the stock JVM
field for field and in order, including the saved disabled installation
and the nested ZIP's dependency. The standalone probe uses the original
`Mods.load` and retains the original metadata fields for Arc Json on TeaVM.
[New 3DS console captures and inventory logs](https://github.com/levkeveli/Min3DStry/actions/runs/46337976105/artifacts/15340119008)

The live title route and startup integration, asset repacking, scripts and
desktop JVM class mods remain open.
[Pinned Mods loader](https://github.com/Anuken/Mindustry/blob/19a0f40d44514f4802a8b79770456e7e32e34da0/core/src/mindustry/mod/Mods.java)

The declarative content probe for #839 uses the pinned
`ContentLoader.createModContent` and `ContentParser`. Its JVM reference puts
the original stock IDs and the fixture's item, liquid and crafter registry in
`stock-content.txt`. The compressed add-on's crafter references copper and
the folder dependency's ore and liquid. The fixture also verifies that disabled
and unresolved mods add no content, and that an invalid JSON entry reports
the original content error. Run `tools/verify_stock_local_mod_content.py`
with the unmodified v160.8 server JAR to produce the reference. The
`stock_local_mod_content` smoke dispatch builds the corresponding ARM11 probe.
The staged Arc JSON reader keeps the original field access for this probe.
Handheld liquid bar caches are transient so the original parser validates the
stock block fields when loading a mod. TeaVM retains the original constructors
and fields used by the fixture, including the item and liquid recipe stacks.

The [New 3DS Azahar replay at `7553d70c`](https://github.com/levkeveli/Min3DStry/actions/runs/46342249972/artifacts/15343201784)
matched the unmodified v160.8 JVM in both installed and empty cases. Both
reported the unchanged stock ID fingerprint `eecf02f6694a0e22`. The
installed case registered ore 22, alloy 23, solvent 11 and refiner 447 with
matching requirements, inputs, outputs and craft time. The original parser
rejected the malformed definition, and disabled and unresolved packages
added nothing.

## Unified ARM11 Core Database

Open the Core Database from the offline pause menu with Y or from the unified
title route. It reads the pinned v160.8 content registry and localized assets,
including stock icons, unlock state, Serpulo and Erekir filters, search and
entry details. The grouped replay on both 3DS emulator profiles opened Copper
details, switched the All tab to Erekir and returned cleanly. The host reference
also checks all 389 visible stock entries for a supported stat display path.
Physical console verification is pending.

[ARM11 offline replay and screenshots](https://github.com/levkeveli/Min3DStry/actions/runs/45439198209/artifacts/14945967038)

## Historical native harness

Status: **harness-only**. The navigation shell runs on host and in Azahar; the upstream Scene2D
`MenuFragment`, the core database, schematics and RTS command are not ported.

## Upstream source

- `core/src/mindustry/ui/fragments/MenuFragment.java` at
  [`19a0f40d44514f4802a8b79770456e7e32e34da0`](https://github.com/Anuken/Mindustry/blob/19a0f40d44514f4802a8b79770456e7e32e34da0/core/src/mindustry/ui/fragments/MenuFragment.java)
- Labels: `core/assets/bundles/bundle.properties` (`play = Play`, `campaign = Campaign`,
  `joingame = Join Game`, `customgame = Custom Game`, `loadgame = Load Game`,
  `database.button = Database`, `editor = Editor`, `mods = Mods`, `settings = Settings`, `quit = Quit`).

Upstream desktop hierarchy:

```text
Play      -> Campaign, Join Game, Custom Game, Load Game
Database  -> Schematics, Core Database, About
Editor
Mods
Settings
Quit
```

## What this port implements

`include/ui/main_menu.h` / `src/ui/main_menu.c` model that hierarchy as a five-screen state machine
(`title`, `play`, `settings`, `database`, `about`) with the same keys and English labels.

| Branch | Behaviour |
| --- | --- |
| Play -> Campaign | closes the menu and resumes the existing offline sector session (`MAIN_MENU action=play.campaign`) |
| Settings -> Audio | toggles the live mixer mute (`MAIN_MENU action=settings.audio muted=<0\|1>`) |
| Settings -> Lighting | toggles the live scene lighting (`MAIN_MENU action=settings.lighting lighting=<0\|1>`) |
| Settings -> Reset camera | recentres the camera (`MAIN_MENU action=settings.camera reset=1`) |
| Settings -> Back | returns to the title menu |
| Database | opens the upstream `database.button` submenu |
| Database -> Schematics | opens the read-only list of 210 pinned base-part `.msch` files |
| Database -> Core Database | opens the generated items/blocks catalog (D-pad scrolls, L/R switches Items/Blocks, B returns) |
| Database -> About | opens the About page (upstream version, source commit, GPL-3.0, port status) |
| About -> Back | returns to the Database submenu (B from Database returns to the title) |
| Quit | exits the app |
| Join Game / Custom Game / Load Game / Editor / Mods | rendered as `-` (unavailable); log `MAIN_MENU unavailable=<key>` |

The settings rows are the port's live audio/lighting/camera controls, not upstream's tabbed settings
dialog. The title, Play submenu and labels match the pinned upstream source; the rest of the upstream
menu tree is intentionally visible but disabled so the gap is obvious rather than silently missing.

### Core Database browser

`include/ui/content_catalog.h` and the generated `include/ui/content_catalog_data.h` expose the pinned
v160.8 bundle entries (`item.<id>.name`, `item.<id>.description`, `block.<id>.name`,
`block.<id>.description`) plus each block's upstream `Category` from `Blocks.java`: **22 items** and
**258 blocks**. Blocks without a `description` entry (parallax, cliffs, boulders, floor variants) are
environment-only and excluded. The console view shows 12 rows with wrap-around scrolling; L/R switches
Items/Blocks; X cycles the block-category filter (`All`, `distribution`, `production`, …); A opens a
wrapped description detail showing the category (A or B returns); B leaves the catalog.

Data and header are reproducible:

```bash
python3 tools/gen_content_catalog.py --bundle /path/to/bundle.properties
python3 tools/gen_content_catalog.py --check   # also runs in ./dev.sh test
```

Upstream category tabs, icons, descriptions and unlock state are not modelled yet.

### Schematics (read-only)

`include/ui/schematics_catalog.h` and the generated `include/ui/schematics_catalog_data.h` list the
**210** pinned base-part schematics from the `core/assets/baseparts` `.msch` files at `19a0f40d4451`.
The generator decompresses each `.msch` (magic `msch`, version byte, zlib payload), reads
`width/height`, tags, block count and block-type names, and stores the first five types as a summary.

The list shows the upstream file name (truncated to the console width) with wrap-around scrolling; A
opens a detail page with dimensions, block count and the block summary; B returns. **L/R** switches
between the built-in table and user files scanned from `sd:/3ds/min3dstry/schematics/`: the same
metadata parser runs on each `*.msch` (bounded to 64 files and 64 KiB per file, malformed files
skipped), and the empty state points at the expected path. It is read-only: importing into the game,
exporting or editing schematics is not implemented.

```bash
python3 tools/gen_schematics_catalog.py --dir /path/to/core/assets/baseparts
python3 tools/gen_schematics_catalog.py --check   # also runs in ./dev.sh test
```

## Input

- D-pad: move selection (wraps)
- A: confirm
- B: back (Play/Settings -> title; no-op on title)
- START: exit

While the title menu is open the demo world keeps running behind it and gameplay input is ignored.
The menu is drawn on the bottom-screen console; the top screen keeps the scene visible.

## Verification

- `tests/ui/test_main_menu.c` (host): labels/counts, wrapping, Play entry and Campaign exit,
  unavailable branches, settings toggles and back navigation, quit, screen names. `MAIN_MENU PASS`.
- Azahar 2126.2, New 3DS and Old 3DS profiles (build `de3e249` + this change): boot renders the menu and
  logs `MAIN_MENU screen=title selected=play items=6`; scripted D-pad/A/B input produces:

```text
MAIN_MENU screen=settings selected=audio
MAIN_MENU action=settings.audio muted=1
MAIN_MENU action=settings.lighting lighting=0
MAIN_MENU action=settings.camera reset=1
MAIN_MENU screen=title selected=play
MAIN_MENU screen=play selected=campaign
MAIN_MENU action=play.campaign
```

  After Campaign the menu closes and the HUD resumes (`Tick: ... (RUN)`, `Audio: ... (MUTED)`). Old 3DS
  renders the same hierarchy; both runs keep `SECTOR_LOADER loaded=1` and `PARITY hash=0x53a483c7`.

Scripted Database/About navigation on both profiles:

```text
MAIN_MENU screen=database selected=schematics
MAIN_MENU screen=about selected=back
MAIN_MENU screen=database selected=schematics   # B from About
MAIN_MENU screen=title selected=play            # B from Database
```

The About page shows `Mindustry v160.8`, `Upstream: Anuken/Mindustry`, `Commit: 19a0f40d4451`,
`License: GPL-3.0`, and `Port: Min3DStry (in progress)`. Schematics stays visible as `-` and logs
`MAIN_MENU unavailable=<key>`.

Core Database navigation on both profiles:

```text
MAIN_MENU screen=catalog selected=beryllium   # 1/22, Items
MAIN_MENU catalog=Blocks count=258            # L switches category
MAIN_MENU screen=database selected=database   # B returns
```

The catalog renders `Core Database 1/22` (then `1/258` for Blocks), the category name, and 12 rows with
wrap-around scrolling. Screenshots confirm the Items list (`Beryllium … Phase Fabric`), the Blocks list
(`Additive Reconstructor … Basic Assembler Module`), and both detail pages:

```text
MAIN_MENU catalog=Items selected=copper detail=1
MAIN_MENU catalog=Blocks selected=additive-reconstructor detail=1
MAIN_MENU filter=distribution count=28
```

`Copper` shows "Used in all types of construction and ammunition."; `Additive Reconstructor` shows
"Upgrades inputted units to the second tier." Descriptions are the pinned bundle prose with formatting
tags and literal newlines normalised for the console. The block detail adds `Category: distribution`
(from `Blocks.java`), and the filtered Blocks list shows `Blocks / distribution` with its own count.

Schematics navigation on both profiles:

```text
MAIN_MENU screen=schematics selected=<file> detail=0
MAIN_MENU screen=schematics selected=<file> detail=1
```

The list shows `Schematics n/210` with the upstream file names; the detail page shows `WxH, N blocks`
and the first block types (for example `2x2, 1 blocks` / `power-node-large`).

With two fixtures staged at `sd:/3ds/min3dstry/schematics/` (`a single large power node.msch`,
`battery node.msch`), both profiles report:

```text
MAIN_MENU source=sd count=2
MAIN_MENU screen=schematics selected=battery node detail=1
```

and render `Schematics 2/2`, `Source: SD card`, `battery node`, `5x3, 2 blocks`,
`battery-large, power-node-large`.

### Historical harness gaps

- Port the real upstream Scene2D `MenuFragment` rendering instead of the console shell.
- Schematic import/export and RTS unit selection/command.
- Database category tabs, icons, descriptions and unlock state (the current browser lists the pinned
  bundle names only).
- The About page is a static port page, not the upstream links/credits dialog.
- Upstream settings dialog (graphics/audio/game/controls tabs) instead of the live-control subset.

## New 3DS local server browser

Open Play, then Join Game. The browser sends the pinned Arc discovery
datagram to the local IPv4 broadcast on the stock server port and to the
Mindustry multicast group. During the three-second scan, Back returns to
Play. The results list keeps one response per address. Select a server to
view the stock advertisement's map, mode, player count and version, then
select Join Game. Address opens the manual keyboard and Refresh scans again.

Remote Servers opens the saved address list. Add Server stores an IPv4
address or DNS name and port. Select an entry to join, edit or delete it.
The list uses the stock `servers` value in `settings.bin`, including the
original Arc binary records. Imported desktop endpoints that exceed the
handheld transport's current IPv4 support stay in the list and can be edited.
As in the desktop Join dialog, an older `server-list` value takes priority
when present. Saving an edit writes the current stock format and migrates
the old value. An incomplete legacy list is preserved for recovery.
[Pinned desktop loader](https://github.com/Anuken/Mindustry/blob/19a0f40d44514f4802a8b79770456e7e32e34da0/core/src/mindustry/ui/dialogs/JoinDialog.java#L628-L639).

The grouped New 3DS replay at `4a5c714` opened a legacy list of two saved
addresses, deleted one, joined stock Java Glacier through the remaining
entry, used both movement controls and left the session. The stock v160.8
settings reader confirmed the rewritten list held exactly one entry on
port 16686. [Screenshots and logs](https://github.com/levkeveli/Min3DStry/actions/runs/46049884043/artifacts/15224498826)

libctru handles the sockets, while the pinned Mindustry NetworkIO reader
decodes the same bytes as the Java PC client. The loopback host reference
checks a real stock v160.8 server reply, duplicate suppression, malformed
packet rejection and unsigned port handling. The New 3DS smoke replay uses
a stock Glacier session on port 6567 and removes the endpoint file so the
join must use the discovered server. Physical LAN verification is pending.

In the [New 3DS Azahar replay at `0eb9015`](https://github.com/levkeveli/Min3DStry/actions/runs/45727812457/artifacts/15076928162),
the German Join Game route discovered one stock v160.8 Glacier session.
The details screen showed the stock mode, player count, version and
advertised address. The server log recorded the same client connecting and
disconnecting after the gameplay replay.

The [integrated replay at `879dd83`](https://github.com/levkeveli/Min3DStry/actions/runs/46044023907/artifacts/15222303071)
repeated the German title route and the stock server's movement, wave, and
leave checks. The details capture shows Glacier, Attack, build 160, and the
advertised port 6567.

## Community server directory

Community Servers uses the pinned v160.8 directory and HTTPS mirror. The
handheld reads `server_list.json` from its settings directory. Refresh
validates the downloaded directory before publishing the stock cache file,
and a transport or parse failure leaves the previous directory available.
The `communityservers` preference controls whether this menu fetches or
displays the directory.

The browser queries up to eight stock endpoints concurrently with the
original Arc discovery datagram. Pinned `NetworkIO.readServerData` decodes
the map, mode, population, version, and description. Search uses those
fields and the group name. The group favorite and hidden preferences use
the stock keys. The server details show a version mismatch before joining
and allow compatible servers to be added to Remote Servers.

If a DNS hostname fails to answer at the default Mindustry port, the
handheld also looks up its `_mindustry._tcp` SRV records and probes their
targets in the stock priority and weight order. It uses the configured
Wi-Fi resolvers first, with Arc's built-in resolver list when none are
available.

The packaged TLS trust store and source information are in
[`data/net/community-ca.txt`](../../data/net/community-ca.txt). The New 3DS
verification is tracked in [issue #756](https://github.com/levkeveli/Min3DStry/issues/756).

The grouped smoke replay uses a truncated primary and a valid backup
directory pointing to a loopback stock Java server. It favorites the
directory group, opens the live Glacier advertisement, accepts the
upstream community notice, and joins from the title menu. The stock JVM
reads the resulting favorite and acknowledgement from `settings.bin`.
On `da0af3e`, the saved directory supplied the live Glacier details and
the unmodified server confirmed both controls on the same unit, the
next wave, and a clean disconnect. The stock settings readback verified
both the favorite and community notice acknowledgement.
[Grouped verification](https://github.com/levkeveli/Min3DStry/actions/runs/46063372156)
· [Details screenshot, stock settings and logs](https://github.com/levkeveli/Min3DStry/actions/runs/46063372156/artifacts/15230912376)

The optional `public_community_tls` smoke dispatch boots with an empty
cache and a current emulated date, fetches through the handheld's packaged
trust store, and checks the resulting stock JSON file. At `2df2ced`,
the New 3DS replay fetched 100 groups from the pinned primary endpoint
and persisted them. It repeated the check with the primary hostname
blocked on the runner and fetched 100 groups from the stock HTTPS mirror.
The same run recovered a stock Glacier listing, joined it, and verified
the favorite and disclaimer with the unmodified v160.8 settings reader.
[Primary and mirror logs and Glacier screenshots](https://github.com/levkeveli/Min3DStry/actions/runs/46070418636/artifacts/15233723680)

New 3DS Azahar repeated the recovered-cache join and the public HTTPS
checks on `159d665` with the integrated saved-server browser. The captured
Glacier detail and gameplay frames match the stock server advertisement
and the live session. The stock server received D-pad and Circle Pad
movement on the same unit before it disconnected.
[Integrated screenshots and logs](https://github.com/levkeveli/Min3DStry/actions/runs/46315740475/artifacts/15333099851)
