# Native action audit

This audit traces the native action branch based on the merged Controls revision `d7dded8a`. The evidence links identify each replay revision and test environment. Use the [controls specification](native-controls-and-ui.md) for acceptance criteria.

Host means the JVM fixture exercises the behavior against pinned v160.8 objects. Source means the native path exists and needs action-level verification. Earlier emulator runs apply to their recorded ROMs. There is no physical New 3DS evidence for this revision.

## World and Build

| Action | Native dispatch | Button route | Touch route | Availability and evidence |
| --- | --- | --- | --- | --- |
| Switch STATUS, WORLD, BUILD | GameplayTabs.navigate | ZL and ZR | Tap tab | Modal ownership blocks switching. Host routing. |
| Move the player | UpstreamLinkedWorldView.movementAxes | Circle Pad, or face buttons with the World stylus preset | Movement remains on hardware controls | Host presets and release isolation. |
| Cursor and pan | moveCursor, panFromStick, LinkedWorldCamera.View.touchTile | D-pad and C-stick | Tap a world tile | Requires a drawn view. Earlier offline and stock Java emulator replays. |
| World zoom | SelectGesture, changeZoom | SELECT plus one shoulder | World zoom controls or Camera menu | Four clamped stops. Previous world factor persists. Host and earlier emulator replays. |
| Small-map projection and edge targeting | LinkedWorldCamera.View.touchTile and the linked renderer | D-pad after centring on the core | Touch the four map corners from the World canvas | New 3DS Azahar kept an 80×48 viewport at 0.25× on a 32×24 map. Outside-map taps were ignored, all four corners were selected, and Right advanced one tile. [Camera evidence](https://github.com/levkeveli/Min3DStry/pull/918). |
| Camera Follow, core, reset | cameraAction | World Tools, Camera | Tools, Camera | Core view needs an eligible core. Offline and stock-server Azahar exercised the four stops, Follow, Centre and Reset with an unchanged staged build. Relaunch into live play restored the offline zoom. [Camera evidence](https://github.com/levkeveli/Min3DStry/pull/918). |
| Pilot aim, fire and boost | pilotInput and stock weapons | C-stick, R, L | Aim and fire on the world, with L for boost | Weapons and boost depend on unit. Host snapshot checks and offline/live Azahar firing transitions. The stock server replay did not attribute projectile damage. [Pilot evidence](https://github.com/levkeveli/Min3DStry/pull/916). |
| Mission overview and resource grid | UpstreamNativeStatusTab and UpstreamNativeResourceCounts | D-pad focuses Resources, A or X opens it | Resources row or Status footer | The merged UI shows stocked items with their stock sprites. Both displays omit zero counts. Host coverage includes depletion to zero and an empty build strip. New 3DS Azahar verified three stocked items and the active construction strip clearing on completion. [Resource evidence](https://github.com/levkeveli/Min3DStry/pull/963). |
| Wave details and alert history | UpstreamNativeStatusTab and UpstreamNativeAlerts | Status, D-pad to Waves or Alerts, A or X for details, then A to send an eligible wave | Waves or Alerts rows and the labelled send action | Offline New 3DS Azahar sent the next wave under stock manual-wave rules and displayed the guardian warning in the alert history. The physical audio cue remains pending. [Wave and alert evidence](https://github.com/levkeveli/Min3DStry/pull/967). |
| Block catalogue and category | UpstreamNativeBuildTab | D-pad, L/R and A | BUILD category, page and content controls | Stock catalogue and lock reasons. Host tab routing, source grid paging. |
| Choose block and open details | UpstreamNativeBuildTab, selectRecipe | BUILD A chooses; X opens stock details | Focus a cell, then tap it again or tap Details | New 3DS Azahar opened Conveyor Details by button and touch in live play. The details panel showed the stock Copper cost. [Build replay](native-build-details-evidence.md). |
| Local Build selectors and favourites | UpstreamNativeBuildTab | D-pad from the grid to footer, then A | Blocks, Schematics or Favourites footer | New 3DS Azahar saved and reopened Conveyor from Favourites, then opened Schematics with no build submitted. Favourites are stored by stock block name. [Build replay](native-build-details-evidence.md). |
| Single, line, area, diagonal placement | worldToolsInput, UpstreamNativeDraftPlanner, primaryAction | Choose tool, A to stage and confirm | Tools, drag or tap, labelled Place | Requires compatible recipe and builder. Host real BuildPlan and stock tile conditions. |
| Removal and rebuild | primaryAction and plan queue | Tools, then A | Tools and confirm footer | Stock break permission and rebuild records. Azahar sent two Rebuild plans and unmodified v160.8 restored the Lead sorter and rotation-2 conveyor. [Rebuild evidence](https://github.com/levkeveli/Min3DStry/pull/987). |
| Rotate draft and cancel | rotate and cancelPlacement | L/R and B | World Place footer | Rotates applicable recipes. B clears the draft before leaving the tool. Source and host geometry. |
| Inspect while preserving draft | UpstreamNativeInspectMenu | World X | Tools, More tools, Inspect here | Requires a cursor tile. Offline and stock-server New 3DS Azahar opened the same tile via X and More tools, then verified the identical staged Conveyor endpoints with no submission. [Inspect replay](native-inspect-evidence.md#inspect-with-a-staged-placement). |
| Plan queue | UpstreamNativePlanQueue | World Tools, Plan queue | Tools, Plan queue | On New 3DS Azahar, stock Java kept a staged Conveyor pending while the builder was paused, removed its exact stroke on Cancel last, and built it after Resume. The host also covers individual cancellations and bulk confirmation. [Plan queue replay](native-plan-queue-evidence.md). |
| Schematic capture and requirements | UpstreamNativeSchematics.worldAction | Tools, Copy area, two A presses | Copy area, drag, Review copy | On New 3DS Azahar the stylus captured three stock buildings and the bottom keyboard named the schematic. Stock PC reopened the file and confirmed its relative bridge link and Lead sorter. Server schematic restrictions remain in effect. [Capture evidence](https://github.com/levkeveli/Min3DStry/pull/952). |
| Schematic select, place and transform | UpstreamNativeSchematics, UpstreamSchematicTransforms | A selects in library; A confirms placement; Y opens transform tools | Saved details, Place preview, footer tools | New 3DS Azahar placed both mirror directions with button and touch confirmation. Stock Java checked both directed bridge links and both Lead filters. [Mirror replay](native-schematic-evidence.md#horizontal-and-vertical-mirroring). |
| Schematic search, metadata and delete | UpstreamNativeSchematics | BUILD Y, focus action and A | BUILD Schematics and labelled actions | New 3DS Azahar filtered the library, discarded one draft, edited the name and tags, canceled Delete and then confirmed it for the selected file. Stock Java reopened the edited copy and checked the original layout and settings. [Metadata replay](native-schematic-evidence.md#search-metadata-and-delete). |
| Schematic import/export | UpstreamNativeFilePicker, UpstreamSchematicPlacement | D-pad and A in library, details and picker | File or clipboard actions, entries and overwrite confirmation | New 3DS Azahar created a fresh library, canceled and confirmed overwrite, and re-imported the stock .msch and clipboard text. Stock Java reopened the files and clipboard export with the stock block configuration intact. [SD replay](native-schematic-evidence.md#first-import-from-a-fresh-sd-card) and [clipboard replay](native-schematic-evidence.md#build-clipboard-round-trip). |
| Command selection and groups | UpstreamNativeCommand, UpstreamCommandOrders | World Tools, Command, menu and A | Tools, Command, menu or rectangle gesture | New 3DS Azahar selected two allied Daggers and targeted a destination. The host fixture also verifies group recall and stock eligibility. [Command replay](https://github.com/levkeveli/Min3DStry/pull/925). |
| Commands, queue, stances and rally | UpstreamCommandOrders, UpstreamCommandMenu | Command menu and confirm destination | Command menu, world target and confirm footer | Unmodified Java verified both Daggers moved following a queued order and the factory received the chosen rally point. Host coverage includes the stock Stop stance. [Command replay](https://github.com/levkeveli/Min3DStry/pull/925). |

## Inspect and configuration

| Action | Native dispatch | Button route | Touch route | Availability and evidence |
| --- | --- | --- | --- | --- |
| Details, recipe picker, mining | UpstreamNativeInspectMenu and UpstreamNativeDetailsMenu | World X, D-pad and A | Inspect, then Details, Pick recipe or Mine | Host tested stock eligibility, fog, recipes and mining. Offline and stock-server New 3DS replays opened the same tile with X and touch and displayed stock terrain stats and Actions. [Inspect evidence](https://github.com/levkeveli/Min3DStry/pull/920). |
| Allied turret range | UpstreamNativeRangeOverlay and stock BaseTurretBuild.drawSelect | Move the Inspect cursor onto the turret. SELECT, Y, and the Turret ranges row toggle display. | Tap the turret in World. Tap Map Options and the Turret ranges row. | The JVM fixture drew the original allied range and hid it for enemy turrets and when disabled. New 3DS Azahar verified the range at 0.5�, hid it by touch in Map Options, and recorded the disabled setting on SD. [Graphics overlay evidence](https://github.com/levkeveli/Min3DStry/pull/1030). |
| Building rotation | Call.rotateBlock | Inspect, Actions, Rotate | Inspect, Actions, Rotate row | New 3DS Azahar used A and touch to rotate a stock Conveyor left and right. Stock Java recorded both actions and checked the restored rotation. [Rotation replay](native-inspect-evidence.md#building-rotation-and-map-pings-on-a-stock-server). |
| Item, liquid, toggle, text and factory fields | UpstreamNativeBuildingConfig | Inspect, Actions, Configure, edit row and Apply | Configure and labelled fields | Visible interactable building and live values rechecked. Host selected fixtures. |
| Illuminator color | UpstreamNativeBuildingConfig to stock LightBuild Configure | Inspect, Actions, Configure, Edit color, Apply | Same bottom rows and shared keyboard | New 3DS Azahar entered an RGBA value through the shared keyboard and applied it. Stock Java reopened the new color. The JVM also checked that malformed input preserves the prior value. |
| Reset a factory or reconstructor output command | UpstreamNativeBuildingConfig and the stock void config callback | Inspect, Actions, Configure, locate Reset output command with D-pad/A, then Apply | Reset output command and Apply rows | Stock command state and the visible building are rechecked before Apply. New 3DS Azahar cleared the Air Factory command. Stock Java reopened the same production plan with the command cleared. The JVM also exercised the reconstructor callback, stale commands and an already-cleared command. |
| Canvas and Large Canvas pixels | UpstreamNativeCanvasEditor and stock CanvasBuild Configure | D-pad cursor, A edit, L/R color, Y tool, X grid, ZL/ZR import/export, START Apply, B Back | Touch palette, Pencil/Fill/Pick, grid, canvas, file picker and Apply or Back | Host verified both byte formats, editing, cancellation and image file handling. A New 3DS replay verified both complete palettes and saved paint with stock Java. The native file replay imported JPEG into Large Canvas and stock Java and PNG checks verified the saved pixels. |
| Block-specific callback inventory | UpstreamNativeConfigurationManifest | See each route family above | See each route family above | [Generated v160.8 field inventory](native-stock-configuration-inventory.md). The inventory identifies gaps and does not attest that every row has run. |
| Launch Pad export destination | UpstreamNativeBuildingConfig and stock SectorInfo | Inspect, Actions, Configure, select and Apply | Configure, sector row and Apply | On New 3DS Azahar a legacy Launch Pad canceled a draft and then changed sector 170's same-planet export destination to 120. Stock Java reopened the saved settings and the inactive sector saves were byte-identical. Both variants and joined-client restrictions were tested on host. [Launch Pad evidence](https://github.com/levkeveli/Min3DStry/pull/1017). |
| Interplanetary Accelerator | UpstreamNativeAcceleratorMenu, the stock Accelerator resource callbacks and the campaign transition | Inspect, Actions, Launch, D-pad and A, then confirm | Launch, destination, and confirmation rows | Requires a visible charged Accelerator and an eligible unoccupied sector. New 3DS Azahar and a stock v160.8 desktop client reached Serpulo sector 0 on the original connection. Stock Java independently reopened the saved Core Nucleus and seven coal. Host coverage includes one-time resource use and fresh and lost destinations. [Accelerator evidence](https://github.com/levkeveli/Min3DStry/pull/1043). |
| Target Dummy enemy team, flying, armor, reset time and hit size | UpstreamNativeBuildingConfig and stock TargetDummyBuild | Inspect Actions → Configure, D-pad and A through both pages | Configure, page arrows, field rows and Apply | Host verified staging, validation, cancellation and rejection of changed settings. New 3DS Azahar edited all five fields and stock Java verified the saved values. [Replay evidence](#target-dummy-replay). |
| Link or unlink | UpstreamNativeLinkTarget | Inspect Actions, Link, cursor, A | Inspect Actions, Link, tap target, footer | New 3DS Azahar linked power and liquid, unlinked an item bridge and canceled then applied a processor link. Stock Java verified the original endpoints and processor source. [Links replay](native-inspect-evidence.md#native-building-links-on-a-stock-server). |
| Logic source, instructions and parameters | UpstreamNativeLogicEditor | Inspect Actions, Configure and D-pad/A | Configure and labelled rows | Processor must remain visible. Stock parser and source Apply. Host. |
| Logic variables, jumps and links | UpstreamNativeLogicEditor and UpstreamNativeLinkTarget | Focus the operand, jump, variables or links row | Corresponding bottom rows | Original stock types and processor links. Host. |
| World processor name | UpstreamNativeLogicEditor and stock LogicBlock String config | Inspect, Actions, Configure, Right, then Edit world processor name | Configure, second page and name row | Only a visible privileged processor allowed by stock rules. The JVM verified name changes, Cancel, revocation, target replacement and stock save serialization. New 3DS Azahar canceled the first name edit and sent one rename through the stock server with no program change. [World processor name](https://github.com/levkeveli/Min3DStry/pull/1033). |
| Logic file import/export | UpstreamNativeLogicEditor and UpstreamNativeFilePicker | Focus Import or Export, navigate folders with D-pad and A | Import or Export, folders, file and confirmation rows | New 3DS Azahar browsed a nested SD folder, imported a draft and exported its exact bytes on confirmed overwrite. Stock Java recorded one Apply, preserved the processor name and observed a clean disconnect. Host coverage includes invalid input and cancellation. [Logic files](https://github.com/levkeveli/Min3DStry/pull/980). |
| Paint and configure Canvas or Large Canvas | UpstreamNativeCanvasEditor and the stock CanvasBuild packed pixel config | Inspect, Actions, Configure, then D-pad and A | Configure, palette, paint, and Apply | New 3DS Azahar edited both sizes. Stock Java reopened the edited save and verified the expected pixel data. Apply rejects a replaced target or externally changed configuration. [Canvas evidence](https://github.com/levkeveli/Min3DStry/pull/1000). |
| Canvas SD image import and export | UpstreamNativeCanvasEditor and UpstreamNativeFilePicker | Canvas Import or Export, D-pad and A | Import or Export, file rows and overwrite confirmation | New 3DS Azahar imported JPEG to Large Canvas and exported the resulting 24×24 PNG. Host checks cover palette mapping and rejecting malformed JPEG. [Canvas file evidence](https://github.com/levkeveli/Min3DStry/pull/1000). |
| Transfer, drop or discard items | UpstreamNativeInventory | Inspect Actions, Inventory, select and confirm | Inventory and labelled rows | Stock inventory and cooldown apply. Discard requires confirmation. The New 3DS Azahar replay withdrew from a stock Container and deposited into a Duo. Stock Java reopened the save and checked both amounts. [Inventory replay](#inventory-replay). |
| Pick up, place or enter payload | UpstreamNativePayloadMenu | Inspect Actions, More, Payloads | Inspect Actions, More, Payloads and world target | New 3DS Azahar picked up a configured Sorter and an allied Dagger against stock v160.8 Java. The server confirmed both original payloads, the Lead filter, and the empty carrier after placement. A separate Azahar run verified Enter through the native touch row. The stock server retained the original Dagger in the conveyor and the client disconnected cleanly. [Drop replay](native-inspect-evidence.md#payload-drops-on-a-stock-server) and [entry replay](native-inspect-evidence.md#entering-a-stock-payload-conveyor). |
| Take or leave control, respawn | UpstreamNativePossessionMenu | Inspect Actions, More, possession actions | More, then labelled control row. Session confirms respawn | New 3DS Azahar possessed and released an allied Dagger and Duo on unmodified v160.8 Java. The stock server confirmed the Duo fired and the player returned to Gamma. A separate Azahar replay canceled and then confirmed one explicit respawn before hosting again. [Possession replay](native-inspect-evidence.md#possession-on-a-stock-server). [Respawn trace](evidence/native-default-startup/hosted-restart.txt). |
| Ping or ping text | UpstreamNativePing | Map X or Inspect More | Map or Inspect ping row | Stock Java recorded a plain Inspect ping, a plain Map ping and a Map ping typed on the bottom keyboard, all at the expected coordinates. [Ping replay](native-inspect-evidence.md#building-rotation-and-map-pings-on-a-stock-server). |

The [New 3DS configuration replay](https://github.com/levkeveli/Min3DStry/actions/runs/47562764084)
used runtime revision `5d5989f89e09e6d01a322aadfd6051edc0b2fde6` and ROM SHA-256
`b6f88e64985f342d8bb262be60eaf94387e5af9bfc5398abf171927c9800f336`.
Stock v160.8 prepared the Glacier save and verified both versions. The
Illuminator changed from `#12345678` to `#123456aa`. The Air Factory kept
plan index 0 and cleared its output command. [Replay and stock readback log](evidence/native-configuration-forms/readback.txt).

The [combined ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47575657280)
repeated both edits offline and on a stock v160.8 server. Stock Java
reopened the offline save and verified light color `#123456aa`, the
cleared Air Factory command and unchanged plan index 0. The live server
verified the same fields, recorded one configuration per building, and
saw the client disconnect. Reproduce the live case with
`tools/verify_native_configuration_forms.py --live --rom <rom> --server <server-release.jar> --output <directory>`.
[Server and client readback](evidence/native-configuration-forms/live-readback.txt).

| Illuminator Configure | Route to Air Factory Configure |
| --- | --- |
| ![The stock RGBA field in the lower-screen form](evidence/native-configuration-forms/illuminator-form.png) | ![Air Factory Actions with Configure](evidence/native-configuration-forms/factory-actions.png) |

## Session, campaign and editor

| Action | Native dispatch | Button route | Touch route | Availability and evidence |
| --- | --- | --- | --- | --- |
| Map view, pan, zoom and return | UpstreamLinkedMap | SELECT, D-pad, C-stick, shoulder and A/View; B to return | Tap map, View and Options | View moves camera only. Independent map zoom. Host and earlier emulator coverage. |
| Resume, save, quit or disconnect | UpstreamNativeSessionMenu and runtime action handlers | START, D-pad, A/B | Session rows after opening START | New 3DS Azahar verified START pauses and resumes offline while the stock live server keeps ticking. Destructive actions use confirmation. [START replay](https://github.com/levkeveli/Min3DStry/pull/914). |
| Create a named offline save | UpstreamNativeSessionMenu, shared keyboard and UpstreamSinglePlayerSession | START, New named save, D-pad and A in the keyboard | New named save, labelled keys and Done | The JVM reopened two independently named stock saves with distinct inventories. New 3DS Azahar canceled a draft, entered `ore`, created slot `1.msav`, and saved back to that slot on quit. Stock Java confirmed the name in settings and reopened the new Glacier save. The seeded slot and quick save stayed byte-for-byte unchanged. [Keyboard capture](evidence/native-session-load/save-name-keyboard.png). [ARM11 artifact](https://github.com/levkeveli/Min3DStry/actions/runs/47572180122). |
| Custom Game map, mode and resume | UpstreamSinglePlayerApp, UpstreamCustomGameMaps and stock map loading | Play, Custom Game, D-pad and A. B returns focus to the map. | Tap a map, a mode and Play. Tap the save to resume. | New 3DS Azahar exposed the two eligible modes for Caldera, launched Sandbox, saved and resumed through the default title. Stock v160.8 reopened the save. [Map picker](evidence/native-custom-game/maps.png), [mode picker](evidence/native-custom-game/modes.png), and [readback](evidence/native-custom-game/readback.txt). |
| Load Game or reload the active campaign sector | UpstreamNativeSaveSlots and the stock save loader | START, Load Game, D-pad, A and confirmation | Load Game, save row and confirmation buttons | New 3DS Azahar canceled and confirmed Ground Zero and Onset reloads. It also loaded a named PC save and saved back to the selected slot. Stock v160.8 reopened the resulting saves. [Load Game replay](https://github.com/levkeveli/Min3DStry/pull/977). |
| Host, stop hosting and respawn | UpstreamNativeSessionMenu and stock runtime | START, applicable row | Applicable Session row | A New 3DS Azahar host started from the default interface. An unmodified desktop v160.8 client joined, mined copper and placed a conveyor that appeared on both clients. The stock headless client separately joined, rejoined, and verified chat and core synchronization. A startup-only replay stopped hosting, canceled and confirmed Respawn once, and started hosting again. Stock v160.8 received the new world and live core snapshot. [Stop, respawn and restart replay](https://github.com/levkeveli/Min3DStry/blob/cd8cc660/docs/ui/evidence/native-default-startup/hosted-restart.txt). [Hosting replay](https://github.com/levkeveli/Min3DStry/blob/b20b3b56b54eaca2e1a2e5a46dbe717dacc8738d/docs/ui/evidence/native-default-startup/hosted-stock.txt) and [both directions on one integration ROM](main-menu.md#both-cross-play-directions-on-the-same-integration-rom). |
| Players and moderation | UpstreamNativePlayerMenu and stock NetServer administration | START, Players, D-pad and A | Players, named player, action rows and confirmation | Host checked stock vote and kick packets, role and fog restrictions, stale target rejection, and the hosted admin store. In New 3DS Azahar, stock Java returned a trace and recorded one confirmed kick. The canceled vote and first kick stayed local. [Players evidence](https://github.com/levkeveli/Min3DStry/pull/1025). |
| Game, graphics and sound settings | UpstreamNativeSessionMenu and UpstreamNativeSessionSettings | START, Settings, D-pad and A. Shoulders adjust sliders by ten steps. | Settings row, category tabs and slider tracks | Offline and stock-server New 3DS Azahar changed the music volume to 50 percent and resumed gameplay. The live server stayed unpaused. [Settings evidence](https://github.com/levkeveli/Min3DStry/pull/971). |
| Graphics status and connection opacity | UpstreamBuildingLayers, stock Building.drawStatus and Renderer opacity fields | Settings, Graphics, select the preference | Graphics rows and sliders | Stock JVM verified allied status, zoom fade and a visible or hidden power link. A New 3DS Azahar comparison showed the stock status diamond and power link on both linked World screens with their preferences enabled. [Graphics overlays](https://github.com/levkeveli/Min3DStry/pull/1030). |
| Core Database | UpstreamNativeSessionMenu and UpstreamNativeDatabase | START, Core Database, D-pad and A | Core Database row, planet tabs, search and content rows | Offline and stock-server New 3DS Azahar searched for Copper via the bottom keyboard, opened its stock details and returned to gameplay. [Database evidence](https://github.com/levkeveli/Min3DStry/pull/965). |
| Frame cadence diagnostics | UpstreamLinkedFrameLog and UpstreamLinkedFramePacing | START, Advanced, Frame cadence | Advanced and Frame cadence rows | New 3DS Azahar verified the toggle and matching SD and debug records. The [combined ROM](https://github.com/levkeveli/Min3DStry/actions/runs/47575657280) also captured a full SD window at 1× on the archived Glacier workload with 45 enemies, 15 turrets and 539 loaded belts. A second exact ROM recorded 38 enemies, 15 turrets and 539 loaded belts at 0.25x. Physical high-load verification remains pending. [Both load windows](../hardware/verification-runbook.md#glacier-high-load-emulator-pre-flight). [SD record](../hardware/evidence/linked-world-load/emulator-sd-cadence.txt). [Workload capture](../hardware/evidence/linked-world-load/emulator-world.png). |
| Title Core Database | UpstreamSinglePlayerApp and UpstreamNativeDatabase | Title, Database, Core Database | Database rows, search and catalog | New 3DS Azahar opened the shared catalog from the title, entered Copper by touch, displayed its eleven stock detail rows, and returned to the title. The upper screen stayed clear through the catalog, keyboard, results and details. [Database evidence](https://github.com/levkeveli/Min3DStry/pull/965). |
| Native control options | UpstreamNativeControlSettings, LeftHandedStylus | START, Controls, D-pad/A | Controls rows | Host checks covered settings persistence, menu focus wrap, release isolation and both native input layouts. The stock v160.8 server observed east, north and south movement in World. A then confirmed the Session action and the New 3DS Azahar client disconnected cleanly. [Controls replay](native-control-settings.md). |
| HOME and lid sleep | Shared ARM11 HID sampler and SelectGesture | Use the system HOME button or close the lid, then resume | Release the stylus before touching the world again | The host passed stale SELECT release and fresh-gesture checks. A compiled sampler with simulated APT events preserved its neutral gating for touch, keys and both sticks. Physical HOME and lid sleep evidence is pending. [Focus reset](https://github.com/levkeveli/Min3DStry/pull/1046). |
| Context-specific face buttons | UpstreamNativeBindings, UpstreamLinkedWorldView and UpstreamMapEditorApp | START, Controls, Button bindings, view, then D-pad/A. In the editor, open Map metadata, Next, and Editor controls. | Controls rows and the active view's binding hints | In a New 3DS Azahar match against stock Java, Y opened remapped Build Details and still opened Map Options. The standalone editor replay used physical Y for Undo and X for Redo, and stock Java reopened the resulting map. Host coverage includes persistence, defaults, and release across modal transitions. [Button bindings](https://github.com/levkeveli/Min3DStry/pull/1014). |
| Live chat and channels | UpstreamNativeChat, UpstreamNativeTextEntry | START, Chat, D-pad and A | Chat, channel, history and Compose rows | New 3DS Azahar opened an unmodified server's notice and sent a Team message. The stock server accepted the send, the canceled draft stayed local, and the client disconnected cleanly. Admin availability and prefix are covered on host. [Chat evidence](https://github.com/levkeveli/Min3DStry/pull/952). |
| Default native startup | UpstreamUnifiedApp and UpstreamLinkedWorldView | Launch, then Play and an offline or live route | Native title and session rows | New 3DS Azahar verified the marker-free offline tabs, save and quit, and live stock Java join and disconnect. Stock Java reopened the offline save. [Default startup evidence](https://github.com/levkeveli/Min3DStry/pull/1029). |
| Title rows and pages | UpstreamNativeTitleMenu and the stock title action handlers | D-pad, A/B and L/R for pages | Labelled rows and Previous, Next and Back | Host verified direct selection, full long labels, read-only context, and preserved Back focus after a warning. New 3DS Azahar opened Play by button and selected Join by direct touch while a different row had focus, then joined and disconnected from stock Java. [Title replay](https://github.com/levkeveli/Min3DStry/pull/1024). |
| Campaign research | UpstreamNativeResearch and the stock campaign research operation | START, Research, D-pad and A. X switches eligible trees. | Research row, tree header, node and contribution rows | New 3DS Azahar contributed three copper to Conveyor on Serpulo and completed Duct on Erekir. Stock PC v160.8 reopened both saves and settings and verified research and inventory. [Research evidence](https://github.com/levkeveli/Min3DStry/pull/973). |
| Research from the planet globe | UpstreamSinglePlayerApp and the shared UpstreamNativeResearch panel | Focus Research and press A. B returns to the sector preview. | Tap Research, the node and its cost. Back returns to the preview. | New 3DS Azahar used both routes while the planet stayed above. Stock v160.8 verified each contribution and remaining inventory. [Serpulo replay](evidence/native-campaign-globe/serpulo-readback.txt) and [Erekir replay](evidence/native-campaign-globe/erekir-readback.txt). |
| Campaign planet and sector launch | Runtime campaign and launch handlers | START, Planet map, focus a sector and confirm with A | Session, sector, loadout, cargo and confirmation rows | New 3DS Azahar canceled active Ground Zero abandonment, confirmed inactive Onset abandonment, and launched to Serpulo sector 15 with a custom loadout. Stock Java reopened the result and verified the terrain, origin, and eight copper. [Campaign evidence](https://github.com/levkeveli/Min3DStry/pull/1020). |
| Campaign defeat and retry | UpstreamSinglePlayerApp and stock campaign retry | A on Continue, then select and launch the lost sector | Tap Continue, the sector and its launch action | New 3DS Azahar captured the lower-screen prompt on both planets and retried each lost sector. Unmodified v160.8 verified the loss, attempt count, and stock rebuilt terrain. [Replay and readback](evidence/native-campaign-defeat/readback.txt). |
| Server address and saved hosts | UpstreamUnifiedApp, UpstreamNativeTextEntry | Title Join and address rows | Title controls and on-screen keyboard | New 3DS Azahar rejected empty input, canceled, then used a tapped address and TCP port to join unmodified v160.8. The replay confirmed Disconnect and observed the stock server close the connection. Saved-host editing has host parsing coverage. [Address evidence](https://github.com/levkeveli/Min3DStry/pull/952). |
| Editor entry and map source | UpstreamNativeEditorPicker and stock MapIO | Title Editor, D-pad and A/B | Editor list and SD browser | Host selected a blank, bundled, and nested SD map and rejected a corrupt file. New 3DS Azahar opened bundled Caldera and a nested SD Glacier map, returned to the title from both, and exported an edited map that stock Java reopened. [Editor chooser](https://github.com/levkeveli/Min3DStry/pull/989). |
| Editor canvas and stock tools | UpstreamMapEditorApp, Arm11MapEditor and EditorTool | D-pad, C-stick, ZL and A | World paint, Tools, and mode rows | Stock tool paths tested on the JVM. Azahar and stock Java reopened the orthogonal line export and preserved the off-axis tile. [Editor tools evidence](https://github.com/levkeveli/Min3DStry/pull/982). |
| Editor Undo and Redo | UpstreamMapEditorApp and stock OperationStack | X/Y | Editor menu rows | Host and New 3DS Azahar passed undoing the Glacier tile to Ice and redoing it to Crater Stone. [Editor history evidence](https://github.com/levkeveli/Min3DStry/pull/982). |
| Editor overview and canvas zoom | UpstreamLinkedMap and LinkedWorldCamera | SELECT, D-pad, L/R, A and B | View, Back, and canvas zoom controls | Azahar verified independent zoom, View, staged-line retention, and Reset to 1×. Stock Java reopened the exported line and verified the off-axis tile was intact. [Overview evidence](https://github.com/levkeveli/Min3DStry/pull/985). |
| Editor grid and layer visibility | UpstreamNativeEditorGrid and stock MapEditor layer flags | ZL, R, D-pad and A | Tools, Next, and the visible display rows | Host verified that toggles preserve tiles and history. New 3DS Azahar sampled repeated vertical and horizontal tile lines at 1× and 2× on the lower screen while world layers were hidden. [Grid and layers](https://github.com/levkeveli/Min3DStry/pull/992). |
| Map metadata, export and exit | UpstreamNativeEditorSession, Arm11MapEditor.export | Editor START, focus rows, A/B | Editor menu, metadata and export rows | Host stock v160.8 readback and unsaved confirmation. Azahar export preserved the edited author and logged canceling discard. [Editor export evidence](stock-map-editor.md). |
| Editor World Processors list, name, icon and program | UpstreamNativeEditorProcessors, UpstreamNativeLogicEditor and stock editor tile operations | START, Map metadata, World processors, D-pad and A/B | Search, Add, processor rows, shared keyboard, icon and program pages, and confirmed Delete | New 3DS Azahar rendered the original icon picker, selected an icon, applied an edited program and canceled deletion. Stock v160.8 reopened the exported map and verified the name, icon code and program bytes. Host coverage includes link preservation and confirmed deletion. [World Processors panel](https://github.com/levkeveli/Min3DStry/pull/1039). |
| Editor dimensions and offsets | UpstreamNativeEditorSession and stock MapEditor.resize | START, Map metadata, Resize map, D-pad and A/B | Editor menu, Resize map, keyboard and Apply | Host verified cancel, signed offsets, stone fill and cleared history. New 3DS Azahar resized and shifted Glacier at 0.5×. Stock Java read back the dimensions, shifted floor, stone fill and author. [Resize map](https://github.com/levkeveli/Min3DStry/pull/995). |
| Editor playtest and return | UpstreamEditorPlaytest and stock custom-game loader | Editor menu, Map metadata, Playtest and modal D-pad/A. START and confirmed Return to editor in play. | Corresponding rows and confirmation | New 3DS Azahar launched the edited Glacier map, moved the stock player, returned to the editor, and cleared the private snapshot. Stock Java reopened the final export. [Playtest](https://github.com/levkeveli/Min3DStry/pull/1003). |
| Enemy wave groups and graph | UpstreamNativeEditorWaves, UpstreamNativeWaveGraph, and the stock spawn-group serializers | Map metadata, Map waves, D-pad and A/B | Wave groups, fields, graph and clipboard rows | New 3DS Azahar opened Glacier's 27 groups and graphed an imported and edited Dagger group. Stock Java verified the first wave, interval, and count in both the map and the clipboard. The host exercise also covered duplication and canceling removal. [Map waves](https://github.com/levkeveli/Min3DStry/pull/1005). |
| Stock map rules | UpstreamNativeEditorRules and stock Rules | Map metadata, Next, Map rules, D-pad and A/B | Settings rows, toggles, Search rules and shared keyboard | New 3DS Azahar edited fog, teams and both stock music lists. The search replay found Planet and reset Erekir's environment flags and heat. Stock Java read back the changes and preserved the original spawn groups. [Map rules](https://github.com/levkeveli/Min3DStry/pull/1007). |
| Objectives, prerequisites and markers | UpstreamNativeEditorObjectives and stock MapObjectives | Map metadata, Next, Map objectives, D-pad and A/B | Objective and marker rows, shared keyboard and Apply | New 3DS Azahar authored two objectives on Glacier. Unmodified stock Java verified the hidden timer, minimap point marker, dependent core-item objective, and prerequisite in the exported map. [Map objectives](https://github.com/levkeveli/Min3DStry/pull/1010). |
| Generation filters and preview | UpstreamNativeEditorGeneration, UpstreamNativeGenerationPreview and stock GenerateFilter | Map metadata, Next, Generation filters, D-pad and A/B | Filter, preview and apply rows | New 3DS Azahar previewed and applied the stock Mirror filter. Stock Java verified its rotation, neutral seed and the authored tile edit. The host exercise additionally applied filters through a stock playtest and preserved the draft on return. [Generation filters](https://github.com/levkeveli/Min3DStry/pull/1012). |
| Editor block, floor, overlay and brush selection | UpstreamNativeEditorTools and stock MapEditor brush radii | ZL, R twice for Paint, D-pad and A; L/R page the palette | Tools, Next twice, Block or Brush rows, then a labelled entry | New 3DS Azahar selected Craters and radius 2, undid and redid the stroke, then exported nine tiles that stock Java reopened. The later [ARM11 artifact](https://github.com/levkeveli/Min3DStry/actions/runs/47573953012) drew the original sprites from the block catalog. The replay checked that the icon pixels differ for Craters, Charred Stone, Basalt and Hot Rock. [Palette capture](evidence/native-editor-tools/editor-palette.png). [Editor palette task](https://github.com/levkeveli/Min3DStry/issues/442). |

## Acceptance still open

### Inventory replay

The [ARM11 artifact](https://github.com/levkeveli/Min3DStry/actions/runs/47566031340)
used revision `060d8c33da639d05bdfa9b11d0ed555992d1464f` and ROM SHA-256
`e7d0e42a7bc4d7258c489991569a5e1c531ad6f329cdf347b29bd7e6412d3782`.
New 3DS Azahar opened Inventory through the lower-screen Inspect actions.
The stylus withdrew 70 copper from the Container at (76, 24), and the A
button transferred stock-compatible ammo to the Duo at (86, 26). Stock
Java v160.8 reopened the offline save and verified the source lost exactly
70 copper, the Lead stayed intact, and the Duo held the expected ammo.
Use `tools/verify_stock_inventory_transfer.py --native-ui` for the offline
replay. Add `--live` to check a stock server and its authoritative stack.
The corrected offline and live runs both passed on the
[updated ARM11 artifact](https://github.com/levkeveli/Min3DStry/actions/runs/47570031099),
runtime revision `93c4950acd6ec070ff56f61fd2e52657c45f1001` and ROM SHA-256
`df53b3ed6fdd8ffb1e98d42b37e079987e584486aff732c8350e9cc67a239d92`.
Stock Java verified the authoritative player stack after feeding the turret,
and the live client disconnected through the final Session row.

![Stock Container inventory on the New 3DS bottom display](evidence/native-inspect/inventory-transfer.png)

### Target Dummy replay

The [New 3DS ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47447293481)
used revision `c84a70ea` and ROM SHA-256
`582427B45DBEC2E8E10179775342C3C62A5A6CBE23E4E996A5DBEC9918357F77`.
Stock Java v160.8 reopened the handheld save and found enemy team and flying
enabled, armor 75, reset time 2.5 seconds, and hit size 2.25 blocks.
Reproduce with `tools/verify_native_target_dummy.py` and the matching ROM.

![Target Dummy's stock settings on the New 3DS bottom screen](evidence/native-inspect/target-dummy.png)


Canvas imports accept PNG, JPEG and JPG. On ARM11 the JPEG decoder uses
the [same pinned stb_image revision](https://github.com/nothings/stb/blob/013ac3beddff3dbffafd5177e7972067cd2b5083/stb_image.h)
as Arc. JPEG inputs are capped at 4 MiB and 1,048,576 pixels before decoding
to fit the handheld memory budget. The ARM11 build verifies the header
checksum even when supplied with an offline copy via `M3DS_STB_IMAGE`.
The New 3DS replay script `tools/verify_native_canvas_editor.py` prepares both
stock block sizes, checks the palettes and reads the saved pixels in Java.
The [New 3DS Canvas build](https://github.com/levkeveli/Min3DStry/actions/runs/47507637998)
used revision `686b7747` and ROM SHA-256
`60D754D66F910F0DC622B88EC2CAB879FB17A595D453069CF5E18ABA63A2D991`.
Stock Java v160.8 read back two edited pixels on the 12×12 Canvas and a pixel
using palette entry 15 on the 24×24 Large Canvas.

The [native JPEG replay build](https://github.com/levkeveli/Min3DStry/actions/runs/47510351497)
used revision `703c02be` and ROM SHA-256
`FBD84799CCB628D1932DD61CD1619305B690F1F9B189C5236733DE1D737D9497`.
In New 3DS Azahar, the bottom-screen picker imported a JPEG into the Large
Canvas. The exported 24×24 PNG contained the imported green centre and
the newly painted pink corner. Unmodified Java v160.8 reopened the native
save and verified both Canvas sizes and the imported pixels. Use
`tools/verify_native_canvas_editor.py --jpeg` to reproduce the replay.

![Stock Canvas with its eight colors](evidence/native-inspect/canvas-small.png)
![Stock Large Canvas with its sixteen colors](evidence/native-inspect/canvas-large.png)

## Integrated build evidence

The ordinary native title launch shipped in [#1029](https://github.com/levkeveli/Min3DStry/pull/1029).
The [combined ARM11 smoke](https://github.com/levkeveli/Min3DStry/actions/runs/47575657280)
passed the Ground Zero offline and save cases and the stock multiplayer
and audio checks on revision `b5f2669c1a57624abf235ba3da8879553036d2fc`.
The verified `upstream-probe.3dsx` SHA-256 is
`4e7dc911db63f4c4e1da12f30a7df992c902ad4940e398ac443ad70f18e41fad`.
The same ROM passed Serpulo and Erekir research and reload through the
native Session menu. [Campaign reload evidence](native-session-load-evidence.md).
The editor-picker replay opened bundled Caldera and a nested SD Glacier
map. Stock Java reopened the edited Glacier export. [Editor evidence](stock-map-editor.md).
The stock-server logic replay browsed a nested folder, imported
`set x 42`, and exported those exact bytes after overwrite confirmation.
Stock Java observed one Apply, the retained processor name, and a clean
disconnect. [Logic file evidence](#integrated-logic-file-replay).

The same ROM exercised the stock light color and Air Factory command
reset offline and against the stock server. The individual rows give the
replay evidence and verification scope for each workflow.
Physical acceptance requires the controls, display, audio, HOME and lid
sleep checks, and sustained high-load measurements.
[Acceptance criteria](native-controls-and-ui.md#15-required-acceptance-checks-and-completion-evidence).

### Integrated logic file replay

```text
UPSTREAM_NATIVE_LOGIC_FILE open=import
UPSTREAM_NATIVE_LOGIC_FILE open=export
UPSTREAM_NATIVE_LOGIC_APPLY x=84 y=25
STOCK_LOGIC_FILE_RESULT source=exact name=preserved applies=1
```

Reproduce with `tools/verify_native_logic_files.py` and the combined
ARM11 artifact from run `47575657280`.
