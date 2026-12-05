# Native action audit

This audit traces the linked gameplay branch based on `1dd6ea20` with the Illuminator color change in this PR. It also records follow-up results for the native-view path. The individual evidence links identify the revision and test environment. Use the [controls specification](native-controls-and-ui.md) for acceptance criteria.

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
| Mission overview and resource grid | UpstreamNativeStatusTab and UpstreamNativeResourceCounts | D-pad pages the overview; A toggles Resources | STATUS footer | The merged resource UI shows stocked items with their stock sprites. Host passed depletion and active-construction checks. New 3DS Azahar verified the stocked grid and construction strip lifecycle. [Resource evidence](https://github.com/levkeveli/Min3DStry/pull/963). |
| Block catalogue and category | UpstreamNativeBuildTab | D-pad, L/R and A | BUILD category, page and content controls | Stock catalogue and lock reasons. Host tab routing, source grid paging. |
| Choose block | UpstreamNativeBuildTab, selectRecipe | BUILD A on a recipe | Tap a catalogue cell | Entering World stages selection. Host staged planning. Expanded BUILD recipe detail and the X route remain open. |
| Single, line, area, diagonal placement | worldToolsInput, UpstreamNativeDraftPlanner, primaryAction | Choose tool, A to stage and confirm | Tools, drag or tap, labelled Place | Requires compatible recipe and builder. Host real BuildPlan and stock tile conditions. |
| Removal and rebuild | primaryAction and plan queue | Tools, then A | Tools and confirm footer | Stock break permission and rebuild records. Azahar sent two Rebuild plans and unmodified v160.8 restored the Lead sorter and rotation-2 conveyor. [Rebuild evidence](https://github.com/levkeveli/Min3DStry/pull/987). |
| Rotate draft and cancel | rotate and cancelPlacement | L/R and B | World Place footer | Rotates applicable recipes. B clears the draft before leaving the tool. Source and host geometry. |
| Inspect while preserving draft | UpstreamNativeInspectMenu | World X | Tools, More tools, Inspect here | Requires a cursor tile. New touch route needs native verification. |
| Plan queue | UpstreamNativePlanQueue | World Tools, Plan queue | Tools, Plan queue | Pause/resume, cancel one or all; bulk asks for confirmation. Host. |
| Schematic capture and requirements | UpstreamNativeSchematics.worldAction | Tools, More tools, Copy area, two A presses | Copy area, drag, Review copy | Disabled by server rules where applicable. Host stock copy and saved relative configs. |
| Schematic select, place and transform | UpstreamNativeSchematics, UpstreamSchematicTransforms | A selects in library; A confirms placement; Y opens transform tools | Saved details, Place preview, footer tools | Queue and config transformations tested on host. |
| Schematic search, metadata and delete | UpstreamNativeSchematics | BUILD Y, focus action and A | BUILD Schematics and labelled actions | Saved file must still match. Delete and discarding edits require confirmation. Host. |
| Schematic import/export | UpstreamNativeFilePicker, UpstreamSchematicPlacement | D-pad and A in library, details and picker | File action, folders, entries and confirmation | Stock .msch and Base64 clipboard.txt, SD overwrite confirmation. Host. |
| Command selection and groups | UpstreamNativeCommand, UpstreamCommandOrders | World Tools, Command, menu and A | Tools, Command, menu or rectangle gesture | Allied commandable entities only. Host group identity and stock selection. |
| Commands, queue, stances and rally | UpstreamCommandOrders, UpstreamCommandMenu | Command menu and confirm destination | Command menu, world target and confirm footer | Options come from selected units. Stock RPCs keep authority. Host movement, Stop, queue and rally. |

## Inspect and configuration

| Action | Native dispatch | Button route | Touch route | Availability and evidence |
| --- | --- | --- | --- | --- |
| Details, recipe picker, mining | UpstreamNativeInspectMenu and UpstreamNativeDetailsMenu | World X, D-pad and A | Inspect, then Details, Pick recipe or Mine | Host tested stock eligibility, fog, recipes and mining. Offline and stock-server New 3DS replays opened the same tile with X and touch and displayed stock terrain stats and Actions. [Inspect evidence](https://github.com/levkeveli/Min3DStry/pull/920). |
| Building rotation | Call.rotateBlock | Inspect, Actions, Rotate | Inspect, Actions, Rotate row | Stock team and building rules. Host. |
| Item, liquid, toggle, text and factory fields | UpstreamNativeBuildingConfig | Inspect, Actions, Configure, edit row and Apply | Configure and labelled fields | Visible interactable building and live values rechecked. Host selected fixtures. |
| Illuminator color | UpstreamNativeBuildingConfig to stock LightBuild Configure | Inspect, Actions, Configure, Edit color, Apply | Same bottom rows and shared keyboard | Stock RGB/RGBA field, malformed color rejected. Host. |
| Canvas and Large Canvas pixels | UpstreamNativeCanvasEditor and stock CanvasBuild Configure | D-pad cursor, A edit, L/R color, Y tool, X grid, ZL/ZR import/export, START Apply, B Back | Touch palette, Pencil/Fill/Pick, grid, canvas, file picker and Apply or Back | Host verified both byte formats, editing, cancellation and image file handling. A New 3DS replay verified both complete palettes and saved paint with stock Java. ARM11 JPEG import and PNG export replay remain open under #999. |
| Block-specific callback inventory | UpstreamNativeConfigurationManifest | See each route family above | See each route family above | [Generated v160.8 field inventory](native-stock-configuration-inventory.md). The inventory identifies gaps and does not attest that every row has run. |
| Link or unlink | UpstreamNativeLinkTarget | Inspect Actions, Link, cursor, A | Inspect Actions, Link, tap target, footer | Stock range, alignment, link limits and team. Host representative targets. |
| Logic source, instructions and parameters | UpstreamNativeLogicEditor | Inspect Actions, Configure and D-pad/A | Configure and labelled rows | Processor must remain visible. Stock parser and source Apply. Host. |
| Logic variables, jumps and links | UpstreamNativeLogicEditor and UpstreamNativeLinkTarget | Focus the operand, jump, variables or links row | Corresponding bottom rows | Original stock types and processor links. Host. |
| Logic file import/export | UpstreamNativeLogicEditor and UpstreamNativeFilePicker | Focus Import or Export, navigate folders with D-pad and A | Import or Export, folders, file and confirmation rows | Host checks cover staging stock `.mlog` files, invalid input, cancel and confirmed overwrite. The clipboard path remains available. Native replay pending. [Logic files](https://github.com/levkeveli/Min3DStry/pull/980). |
| Transfer, drop or discard items | UpstreamNativeInventory | Inspect Actions, Inventory, select and confirm | Inventory and labelled rows | Stock inventory and cooldown, discard requires confirmation. Host. |
| Pick up, place or enter payload | UpstreamNativePayloadMenu | Inspect Actions, More, Payloads | Inspect Actions, More, Payloads and world target | Stock carrying, range, valid target and capacity. Host. |
| Take or leave control, respawn | UpstreamNativePossessionMenu | Inspect Actions, More, possession actions | More, then labelled control or respawn row | Stock team and entity eligibility. Host. |
| Ping or ping text | UpstreamNativePing | Map X or Inspect More | Map or Inspect ping row | Shared keyboard for text, stock ping packet and visibility. Host. |

## Session, campaign and editor

| Action | Native dispatch | Button route | Touch route | Availability and evidence |
| --- | --- | --- | --- | --- |
| Map view, pan, zoom and return | UpstreamLinkedMap | SELECT, D-pad, C-stick, shoulder and A/View; B to return | Tap map, View and Options | View moves camera only. Independent map zoom. Host and earlier emulator coverage. |
| Resume, save, load, quit or disconnect | UpstreamNativeSessionMenu and runtime action handlers | START, D-pad, A/B | Session rows after opening START | New 3DS Azahar verified START pauses and resumes offline while the stock live server keeps ticking. Destructive actions use confirmation. [START replay](https://github.com/levkeveli/Min3DStry/pull/914) and [Load Game replay](https://github.com/levkeveli/Min3DStry/pull/977). |
| Host, stop hosting, players and respawn | UpstreamNativeSessionMenu and stock runtime | START, applicable row | Applicable Session row | Host availability depends on session. Host shell behavior and source routes. |
| Settings and content database | UpstreamNativeSessionMenu and stock offline menus | START, Settings or Core database | Session row | Legacy panels still handle some views. Complete bottom-only and button/touch audit pending. |
| Native control options | UpstreamNativeControlSettings, LeftHandedStylus | START, Controls, D-pad/A | Controls rows | Settings persistence, release isolation and defaults tested on host. |
| Live chat and channels | UpstreamNativeChat, UpstreamNativeTextEntry | START, Chat, D-pad and A | Chat, channel, history and Compose rows | Admin selectable only with client permission and stock server remains authoritative. Host prefix and cancel. |
| Campaign, sector launch and research | Runtime campaign and research handlers | START, Planets or Research | Session row; downstream views vary | Stock save and progression logic exists. Native focus, loadout and launch audit pending. |
| Server address and saved hosts | UpstreamUnifiedApp, UpstreamNativeTextEntry | Title Join and address rows | Title controls and on-screen keyboard | Stock address parsing tested on host. Direct boot and older title panels still have separate paths. |
| Editor entry and map source | UpstreamNativeEditorPicker and stock MapIO | Title Editor, D-pad and A/B | Editor list and SD browser | Host selected a blank, bundled, and nested SD map and rejected a corrupt file. New 3DS Azahar opened bundled Caldera and a nested SD Glacier map, returned to the title from both, and exported an edited map that stock Java reopened. [Editor chooser](https://github.com/levkeveli/Min3DStry/pull/989). |
| Editor canvas and stock tools | UpstreamMapEditorApp, Arm11MapEditor and EditorTool | D-pad, C-stick, ZL and A | World paint, Tools, and mode rows | Stock tool paths tested on the JVM. Azahar and stock Java reopened the orthogonal line export and preserved the off-axis tile. [Editor tools evidence](https://github.com/levkeveli/Min3DStry/pull/982). |
| Editor Undo and Redo | UpstreamMapEditorApp and stock OperationStack | X/Y | Editor menu rows | Host and New 3DS Azahar passed undoing the Glacier tile to Ice and redoing it to Crater Stone. [Editor history evidence](https://github.com/levkeveli/Min3DStry/pull/982). |
| Editor overview and canvas zoom | UpstreamLinkedMap and LinkedWorldCamera | SELECT, D-pad, L/R, A and B | View, Back, and canvas zoom controls | Azahar verified independent zoom, View, staged-line retention, and Reset to 1×. Stock Java reopened the exported line and verified the off-axis tile was intact. [Overview evidence](https://github.com/levkeveli/Min3DStry/pull/985). |
| Editor grid and layer visibility | UpstreamNativeEditorGrid and stock MapEditor layer flags | ZL, R, D-pad and A | Tools, Next, and the visible display rows | Host verified that toggles preserve tiles and history. New 3DS Azahar sampled repeated vertical and horizontal tile lines at 1× and 2× on the lower screen while world layers were hidden. [Grid and layers](https://github.com/levkeveli/Min3DStry/pull/992). |
| Map metadata, export and exit | UpstreamNativeEditorSession, Arm11MapEditor.export | Editor START, focus rows, A/B | Editor menu, metadata and export rows | Host stock v160.8 readback and unsaved confirmation. Azahar export preserved the edited author and logged canceling discard. [Editor export evidence](https://github.com/levkeveli/Min3DStry/pull/982). |
| Editor dimensions and offsets | UpstreamNativeEditorSession and stock MapEditor.resize | START, Map metadata, Resize map, D-pad and A/B | Editor menu, Resize map, keyboard and Apply | Host verified cancel, signed offsets, stone fill and cleared history. New 3DS Azahar resized and shifted Glacier at 0.5×. Stock Java read back the dimensions, shifted floor, stone fill and author. [Resize map](https://github.com/levkeveli/Min3DStry/pull/995). |
| Editor playtest and return | UpstreamEditorPlaytest and stock custom-game loader | Editor menu, Map metadata, Playtest and modal D-pad/A. START and confirmed Return to editor in play. | Corresponding rows and confirmation | New 3DS Azahar launched the edited Glacier map, moved the stock player, returned to the editor, and cleared the private snapshot. Stock Java reopened the final export. [Playtest](https://github.com/levkeveli/Min3DStry/pull/1003). |
| Enemy wave groups and graph | UpstreamNativeEditorWaves, UpstreamNativeWaveGraph, and the stock spawn-group serializers | Map metadata, Map waves, D-pad and A/B | Wave groups, fields, graph and clipboard rows | Host verified staged edits, duplication, canceled removal, and stock export readback. ARM11 build passed. Native wave replay remains pending. [Map waves](https://github.com/levkeveli/Min3DStry/pull/1005). |
| Stock map rules | UpstreamNativeEditorRules and stock Rules | Map metadata, Next, Map rules, D-pad and A/B | Settings rows, toggles and shared keyboard | Host confirmed fog and enemy-team edits preserve existing waves and lighting in stock export. Native replay and remaining selectors are pending. [Map rules](https://github.com/levkeveli/Min3DStry/pull/1007). |
| Objectives, prerequisites and markers | UpstreamNativeEditorObjectives and stock MapObjectives | Map metadata, Next, Map objectives, D-pad and A/B | Objective and marker rows, shared keyboard and Apply | Unmodified stock Java read back a hidden timer, minimap point marker, and dependent core-item objective. Native replay is pending. [Map objectives](https://github.com/levkeveli/Min3DStry/pull/1010). |
| Generation filters and preview | UpstreamNativeEditorGeneration, UpstreamNativeGenerationPreview and stock GenerateFilter | Map metadata, Next, Generation filters, D-pad and A/B | Filter, preview and apply rows | Host checked preview and actual stock generation through editor playtest. The authored draft was preserved and stock export reopened the filters. Native replay is pending. [Generation filters](https://github.com/levkeveli/Min3DStry/pull/1012). |
| Remaining editor tools | Stock editor APIs | Routes tracked per operation | Routes tracked per operation | Brush and palette work is tracked by [#442](https://github.com/levkeveli/Min3DStry/issues/442). |

## Acceptance still open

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

The action families above need exact-revision New 3DS replay or physical evidence as specified. Remaining route gaps include Build favourites and detailed focus, custom bindings, the remaining stock Configure fields, complete campaign/editor interfaces, and SD picker reuse. Physical acceptance still needs sustained playable high-load frame times and control, display and audio checks. The [authoritative controls specification](native-controls-and-ui.md) remains the full scope.
