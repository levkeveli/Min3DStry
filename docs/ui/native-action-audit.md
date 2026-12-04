# Native action audit

This audit traces the linked gameplay branch based on 1dd6ea20, the native configuration changes in dbc0aa9e, and the Build selector changes in this PR. The map editor rows trace its separate 8d96f9ed branch. The audit covers the native-view opt-in. Use the [controls specification](native-controls-and-ui.md) for the acceptance criteria.

Host means the JVM fixture exercises the behavior against pinned v160.8 objects. Source means the native path exists and needs action-level verification. Earlier emulator runs apply to their recorded ROMs. There is no physical New 3DS evidence for this revision.

## World and Build

| Action | Native dispatch | Button route | Touch route | Availability and evidence |
| --- | --- | --- | --- | --- |
| Switch STATUS, WORLD, BUILD | GameplayTabs.navigate | ZL and ZR | Tap tab | Modal ownership blocks switching. Host routing. |
| Move the player | UpstreamLinkedWorldView.movementAxes | Circle Pad, or face buttons with the World stylus preset | Movement remains on hardware controls | Host presets and release isolation. |
| Cursor and pan | moveCursor, panFromStick, LinkedWorldCamera.View.touchTile | D-pad and C-stick | Tap a world tile | Requires a drawn view. Earlier offline and stock Java emulator replays. |
| World zoom | SelectGesture, changeZoom | SELECT plus one shoulder | World zoom controls or Camera menu | Four clamped stops. Previous world factor persists. Host and earlier emulator replays. |
| Camera Follow, core, reset | cameraAction | World Tools, Camera | Tools, Camera | Core needs an eligible core. Host menu dispatch. |
| Pilot aim, fire and boost | pilotInput and stock weapons | C-stick, R, L | Aim and fire on the world, with L for boost | Weapon and boost depend on unit. Host stock weapon state. |
| Mission and resource grid | UpstreamNativeStatusTab | A switches view; D-pad pages the mission overview | STATUS footer | The resource grid shows stock sprites and counts for every item currently in the allied core. Host count coverage. |
| Wave details and early wave | UpstreamNativeWaveMenu | STATUS, X, then A when available | STATUS header, Waves, then Send next wave | Uses the stock wave and spawn checks. Local/host uses stock logic; an admin client requests the action from the server. |
| Gameplay alerts and history | UpstreamNativeAlerts | STATUS, Y, D-pad to page, B to return | STATUS header, Alerts and footer | Core health and guardian-wave events trigger a bottom-screen cue and stock notification sound. Native input and the active tool retain ownership. |
| Active construction materials | UpstreamNativeResourceCounts.construction and top-screen renderer | Submit a valid stock plan while building | Confirm a valid placement preview | The lower-left strip shows only the active plan's required materials and clears on completion or cancellation. Host plan and inventory coverage. |
| Block catalogue and category | UpstreamNativeBuildTab | D-pad, L/R and A | BUILD category, page and content controls | Stock catalogue and lock reasons. Host tab routing, source grid paging. |
| Choose block and open details | UpstreamNativeBuildTab, selectRecipe | BUILD A chooses; X opens stock details | Focus a cell, then tap it again or tap Details | Entering World stages selection. Details show stock stats and separate recipe quantities. Host. |
| Local Build selectors and favourites | UpstreamNativeBuildTab | D-pad from the grid to footer, then A | Blocks, Schematics or Favourites footer | Favourites are stored by stock block name. Focusing the list or toggling a favourite never submits a plan. Host. |
| Single, line, area, diagonal placement | worldToolsInput, UpstreamNativeDraftPlanner, primaryAction | Choose tool, A to stage and confirm | Tools, drag or tap, labelled Place | Requires compatible recipe and builder. Host real BuildPlan and stock tile conditions. |
| Removal and rebuild | primaryAction and plan queue | Tools, then A | Tools and confirm footer | Stock break permission and original rebuild records. Host. |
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
| Details, recipe picker, mining | UpstreamNativeInspectMenu and UpstreamNativeDetailsMenu | World X, D-pad and A | Inspect, then Details, Pick recipe or Mine | Fog, visibility, actual stock object, ore and mining eligibility. Host. |
| Building rotation | Call.rotateBlock | Inspect, Actions, Rotate | Inspect, Actions, Rotate row | Stock team and building rules. Host. |
| Item, liquid, toggle, text and factory fields | UpstreamNativeBuildingConfig | Inspect, Actions, Configure, edit row and Apply | Configure and labelled fields | Visible interactable building and live values rechecked. Host selected fixtures. |
| Illuminator color | UpstreamNativeBuildingConfig to stock LightBuild Configure | Inspect, Actions, Configure, Edit color, Apply | Same bottom rows and shared keyboard | Stock RGB/RGBA field, malformed color rejected. Host. |
| Block-specific callback inventory | UpstreamNativeConfigurationManifest | See each route family above | See each route family above | [Generated v160.8 field inventory](native-stock-configuration-inventory.md). The inventory identifies gaps and does not attest that every row has run. |
| Link or unlink | UpstreamNativeLinkTarget | Inspect Actions, Link, cursor, A | Inspect Actions, Link, tap target, footer | Stock range, alignment, link limits and team. Host representative targets. |
| Logic source, instructions and parameters | UpstreamNativeLogicEditor | Inspect Actions, Configure and D-pad/A | Configure and labelled rows | Processor must remain visible. Stock parser and source Apply. Host. |
| Logic variables, jumps and links | UpstreamNativeLogicEditor and UpstreamNativeLinkTarget | Focus the operand, jump, variables or links row | Corresponding bottom rows | Original stock types and processor links. Host. |
| Logic file import/export | UpstreamNativeLogicEditor | Focus Import or Export and A | Import or Export row | Stock .mlog clipboard file. Arbitrary SD browsing for logic remains open. Host clipboard behavior. |
| Transfer, drop or discard items | UpstreamNativeInventory | Inspect Actions, Inventory, select and confirm | Inventory and labelled rows | Stock inventory and cooldown, discard requires confirmation. Host. |
| Pick up, place or enter payload | UpstreamNativePayloadMenu | Inspect Actions, More, Payloads | Inspect Actions, More, Payloads and world target | Stock carrying, range, valid target and capacity. Host. |
| Take or leave control, respawn | UpstreamNativePossessionMenu | Inspect Actions, More, possession actions | More, then labelled control or respawn row | Stock team and entity eligibility. Host. |
| Ping or ping text | UpstreamNativePing | Map X or Inspect More | Map or Inspect ping row | Shared keyboard for text, stock ping packet and visibility. Host. |

## Session, campaign and editor

| Action | Native dispatch | Button route | Touch route | Availability and evidence |
| --- | --- | --- | --- | --- |
| Map view, pan, zoom and return | UpstreamLinkedMap | SELECT, D-pad, C-stick, shoulder and A/View; B to return | Tap map, View and Options | View moves camera only. Independent map zoom. Host and earlier emulator coverage. |
| Resume, save, quit or disconnect | UpstreamNativeSessionMenu and runtime action handlers | START, D-pad, A/B | Session rows after opening START | Live session stays live. Destructive actions use confirmation. Host session behavior. |
| Load Game or reload sector | UpstreamNativeSaveSlots and stock load operation | START, Load Game, D-pad, A, confirm | Session row, save rows, footer and confirmation | Regular saves use stock metadata order. Campaign reloads preserve the current sector selection. [New 3DS replay of cancellation and confirmed sector reload](native-session-load-evidence.md). |
| Host, stop hosting, players and respawn | UpstreamNativeSessionMenu and stock runtime | START, applicable row | Applicable Session row | Host availability depends on session. Host shell behavior and source routes. |
| Session settings | UpstreamNativeSessionSettings and UpstreamStockSettings | START, Settings; D-pad to browse, A to edit, B to return | Session row, categories, setting rows, slider and footer | Uses the stock Game, Graphics and Sound keys and bounds. Settings stay local during multiplayer. |
| Core database | UpstreamNativeDatabase and UpstreamCoreDatabaseStats | START, Core database; L/R planet, X search, D-pad browse, A details, B back | Session row, planet arrows, Search, entry rows and footer | Uses the stock catalogue, campaign locks and stock stats. Returns to the same Session selection offline and in live multiplayer. Host workflow coverage. |
| Native control options | UpstreamNativeControlSettings, LeftHandedStylus | START, Controls, D-pad/A | Controls rows | Settings persistence, release isolation and defaults tested on host. |
| Live chat and channels | UpstreamNativeChat, UpstreamNativeTextEntry | START, Chat, D-pad and A | Chat, channel, history and Compose rows | Admin selectable only with client permission and stock server remains authoritative. Host prefix and cancel. |
| Campaign research | UpstreamNativeResearch, UpstreamCampaignResearch | START, Research, D-pad, A, B; X switches eligible trees and Y opens the database | Session row, tree entries, details and footer | Stock visibility, objectives, sectors and spending. The active world stays above and confirmed contributions save the campaign. |
| Campaign and sector launch | Runtime campaign handlers | START, Planet map | Session row; downstream views vary | Stock save and progression logic exists. Native focus, loadout and launch audit pending. |
| Server address and saved hosts | UpstreamUnifiedApp, UpstreamNativeTextEntry | Title Join and address rows | Title controls and on-screen keyboard | Stock address parsing tested on host. Direct boot and older title panels still have separate paths. |
| Editor canvas, undo and redo | UpstreamMapEditorApp, Arm11MapEditor | D-pad cursor, C-stick pan, SELECT+shoulder, A/B, X/Y | World paint, footer and session rows | Stock floor and block changes through original tool and undo stack. Host. |
| Map metadata, export and exit | UpstreamNativeEditorSession, Arm11MapEditor.export | Editor START, focus rows, A/B | Editor menu, metadata and export rows | Host stock v160.8 readback and unsaved confirmation. Native replay pending. |
| Additional editor tools and map operations | Stock editor APIs | Native routes pending | Native routes pending | Brush, additional tools, rules, generation, resize and playtest require integration or action-level evidence. |

## Acceptance still open

The action families above need exact-revision New 3DS replay or physical evidence as specified. Remaining route gaps include custom bindings, the remaining stock Configure fields, complete campaign/editor interfaces, and SD picker reuse. Physical acceptance still needs sustained playable high-load frame times and control, display and audio checks. The [authoritative controls specification](native-controls-and-ui.md) remains the full scope.

## Resource display replay

Run tools/verify_native_construction_resources.py with an exact native ROM,
the pinned stock server release and a fresh output directory. It creates a
stock Glacier save with a stocked core and slower construction speed, opens
the full Resources grid, then confirms one real conveyor. The replay saves
native-size captures before, during and after the material strip. The JVM
fixture separately verifies a stock recipe with copper, graphite and lead.
