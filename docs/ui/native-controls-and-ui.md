# Native controls and dual-screen UI

You are working in the existing Mindustry port for New Nintendo 3DS and New Nintendo 3DS XL. The rest of the port is already implemented. Implement the native controls and dual-screen UI specified below, including real world zoom down to 0.25x. Complete the integration, build, validation and documentation; do not stop after producing a plan or a demonstration.

## 1. Scope, repository discovery and implementation standard

Read applicable repository instructions and inspect the actual source tree, port language, Mindustry revision, input layer, renderer, UI framework, save/settings system, networking and build commands. Work with the existing architecture and real gameplay operations. Do not assume the port uses upstream Java classes, particular filenames or a specific graphics library.

Preserve unrelated user changes and existing gameplay semantics. Respect capabilities, resources, range, fog/visibility, server authority and game rules. Implement this in the actual port, with real data and working actions. A web mockup, screenshot-only menu, hard-coded sample statistics, dead menu entry or simulated confirmation is not an implementation.

If the accompanying UI guide and PNG sketches are present, use them as visual references. This prompt is the authoritative product specification, particularly for the new zoom controls. The older guide's SELECT mapping is extended here with a zoom modifier. The prompt is self-contained; missing reference images are not a blocker. Make routine implementation decisions independently and document material choices. Ask only about a genuine unresolved requirement or access blocker.

## 2. Display and visual contract

Use logical coordinates: top 400 x 240 per eye, bottom 320 x 240. Both New 3DS sizes use the same layout. Keep normal world graphics on top, including buildings, units, terrain and gameplay effects. Put game UI below, including the wave counter, health bars, reticle, labels, grid, build ghosts, selection/range circles, connection overlays, chat and menu panels. The construction materials strip is the sole gameplay HUD on top. Place it in the lower-left corner only while the local builder is actively constructing, with stock item sprites and current allied core counts for the active plan's stocked requirements. Clear it as soon as the plan finishes or is canceled. World previews and diagnostic overlays render only on the bottom.

Bottom geometry is fixed:

- Main tabs: x=0..319, y=0..23, height 24.
- Content/world viewport: x=0..319, y=24..215, size 320 x 192.
- Context action footer: x=0..319, y=216..239, height 24.

The 320 x 192 world viewport and 400 x 240 top view share a 5:3 aspect ratio. By default they show identical world centres and extents. UI controls, fonts and hit areas never scale with world zoom. Overlay buttons consume touch before world hit testing.

Match the references' restrained Mindustry-style dark theme. Reference palette: background #15191d; controls #262d34; borders #47515a; primary text #e9ecee; secondary text #aab4bc; selected/action fill #d0aa65 with #161a1e text; warning text #f3ab9b; positive text #92d2b4. Reuse real game icons/assets. Use a readable native bitmap/game font with essential text at least 11 logical pixels high. Keep focus conspicuous, support wrapping/paging, and combine colour with labels or symbols. Do not shrink long labels until unreadable. Aim for at least 24-pixel stylus targets; validate them at native resolution.

## 3. Main navigation and persistent state

Exactly three permanent gameplay tabs, in this order: STATUS, WORLD, BUILD.

- ZL selects the previous tab; ZR selects the next; wrap at the ends.
- Status: ZL -> Build; ZR -> World.
- World: ZL -> Status; ZR -> Build.
- Build: ZL -> World; ZR -> Status.
- Touching a tab selects it directly.
- Selecting a block or schematic in Build opens World with the Place tool and a preview. Selection alone never submits construction.

Preserve category, scroll position, focused recipe, selected block/schematic, world cursor, rotation, camera, zoom, unfinished draft and command selection when switching tabs. A tab switch does not commit or discard a draft. Freeze any in-progress touch gesture as an uncommitted draft and consume its remaining touch events; do not deliver the release into the new screen.

Apply the same rule when START, SELECT-map, X-inspect or any other overlay/modal changes the interaction context during a captured world gesture: freeze the draft, cancel the old capture and consume the remaining physical touch events through release. That release must not activate new UI or submit an old operation.

World initially opens in Inspect with no placement or demolition draft unless the user has explicitly chosen a tool or recipe. Modals own input. Configuration, text and confirmation dialogs must finish through Apply/Done or Cancel/Back before main-tab switching. Show disabled navigation and an understandable reason. Dirty edits must never silently apply or disappear.

## 4. Exact default physical controls

STATUS / normal play:

- Circle Pad: move the player's current unit.
- C-stick: aim.
- D-pad: focus dashboard entries/actions.
- A: activate the focused action.
- B: back/cancel the current interaction.
- X: details for the focused entry.
- Y: More/tools.
- L held: boost where the controlled unit supports it.
- R held: fire where supported.

WORLD / editing tools:

- Circle Pad: move the player's unit.
- C-stick: pan the linked camera.
- D-pad: move the shared world cursor exactly one tile per initial press; controlled repeat while held. Use existing tile/footprint snapping rules.
- A: current tool's labelled primary action or next selection step.
- B: cancel the active gesture/draft first; then return to Inspect or close the current panel, one level at a time. Never treat B as bulk deletion.
- X: inspect the tile/object or open its context actions, preserving an existing draft for return.
- Y: World Tools.
- L/R: rotate an applicable uncommitted placement preview counterclockwise/clockwise. In other tools they are inactive unless explicitly labelled. They never fire behind an editing tool.

BUILD:

- Circle Pad: continue moving the player's unit.
- C-stick: scroll the catalogue.
- D-pad: move focus across categories, local selectors, grid, lists and actions; automatically scroll focused content into view.
- A: select the focused block/schematic and open World / Place.
- B: back/cancel.
- X: details for the focused recipe/schematic.
- Y: More/library actions.
- L/R: previous/next category.

GLOBAL, subject to modal ownership and the zoom modifier below:

- ZL/ZR: previous/next main tab; never repurpose them for local categories.
- START: session menu. Pause only where the current game rules permit; multiplayer remains live. Restore the prior pause state correctly when closing.
- A plain SELECT press/release: open/close the map, restoring the previous screen and tool.

PILOT is a World tool, not another main tab. In Pilot, C-stick aims and L/R boost/fire as in normal play; World cursor/context controls remain applicable. An action without a valid labelled target stays inactive. Touch-down/drag on the world aims and fires at that point; lift stops firing. Circle Pad moves and L can boost while the right hand uses the stylus. Touching UI controls never shoots. Place, Inspect, Remove and Command touches never shoot.

Inside forms/modals: D-pad moves focus; A activates/edits/confirms; B backs out/cancels. Numeric fields provide explicit editing. Labelled L/R can page. Suppress gameplay inputs behind the panel. HOME, POWER and system sliders retain their platform functions. Do not require stick clicks, multitouch or pinch gestures. Read physical D-pad separately from Circle Pad; avoid combined directional aliases that would also navigate the UI during movement.

## 5. Zoom: exact user-facing behaviour

Provide the ordered default world magnification stops [0.25, 0.5, 1.0, 2.0]. Start at 1x on first launch; persist the selected world stop in settings and preserve it across tabs, tools and map-overlay visits. Reset 1x is an explicit Camera action. Follow/recentre does not reset zoom. Clamp at the ends; do not wrap. If the port already supports additional zoom-in magnifications above 2x, retain those as additional increasing stops rather than removing existing capability; the four required stops remain exact.

Define 1x as a fixed documented baseline from the port's normal default world projection, not an arbitrary currently loaded camera value. Inspect the renderer's parameter convention: a smaller engine zoom value does not necessarily mean a smaller displayed magnification.

For displayed factor z and baseline world extents W0,H0:

- Visible width = W0 / z.
- Visible height = H0 / z.
- 0.5x shows twice the width and height of 1x.
- 0.25x shows four times the width and height, hence sixteen times the world area.

This is actual world-camera zoom, not a minimap substitution or a larger offscreen framebuffer scaled down. Keep physical render targets, UI geometry and text sizes fixed. Change both linked views in the same update around the same camera centre. Use immediate discrete zoom steps for the initial implementation; no transition animation that could make rendering and hit testing disagree.

Required routes:

- Hold SELECT, press L: one stop out.
- Hold SELECT, press R: one stop in.
- Visible bottom-screen minus/plus controls: the same world zoom actions.
- Y -> Camera: focusable Zoom out, Zoom in, current factor, Reset 1x, Follow player and Centre on core.
- Show the current factor on the bottom, including while zooming from Status or Build. Put it in a reserved footer/status area so it does not cover controls or steal focus. No zoom indicator on top.

On World, use a compact lower-right overlay with at least 24-pixel plus/minus targets and a clearly readable factor. Keep it separate from the five-button placement footer and the lower-left Follow control. All touch-only camera controls must also be reachable through the focusable Camera menu.

The map overview has its own zoom state. Unmodified L/R zoom the map while it is open. SELECT+L/R, if used there, also zoom that active map and consume SELECT; they must not modify the hidden gameplay camera. Closing the map restores the unchanged world zoom. A standalone editor canvas uses its own camera with the same magnification actions and shortcut; SELECT alone opens its editor overview, not the gameplay map. Editor forms/text dialogs still capture input. Main gameplay tabs cannot escape an editor session with unsaved changes.

The map overview and editor canvas are eligible camera contexts even if implemented using modal containers: their handler zooms their own visible camera. Child forms, text fields and confirmation dialogs capture input and block camera zoom.

## 6. Zoom chord arbitration: implement a real state machine

The plain SELECT map action occurs on release, after determining that no chord/context transition consumed it. Do not open the map on SELECT-down. No long-press timing threshold is required.

Rules, including awkward press orders:

1. Modal/form/text ownership wins. A zoom chord cannot bypass a dialog or change a camera behind it.
2. While SELECT is held in an eligible live view, it owns L and R before ordinary action dispatch. Suppress boost, fire, rotation and category switching.
3. Accept SELECT first then a fresh shoulder press, or SELECT and a shoulder newly pressed in the same input sample. Process the modifier first.
4. A shoulder already held before SELECT is not a fresh zoom press. Stop its underlying held action and require release/repress before it zooms. Mark the SELECT gesture consumed when any shoulder participates, including this case.
5. One fresh shoulder press changes one stop. No held auto-repeat by default.
6. If both shoulders are active together, consume them and perform no zoom. Require release before another unambiguous zoom press.
7. Every attempted chord consumes SELECT and involved shoulders, even at a zoom limit, when a drag blocks zoom, or when both shoulders are pressed. Releasing SELECT must not open the map.
8. After SELECT is released, a shoulder still held stays suppressed until its own release. It cannot suddenly fire, boost, rotate or change category.
9. A tab change, modal entry/exit or focus loss cancels a pending SELECT map gesture. Never deliver a delayed map action in a new context.
10. Ordinary Circle Pad movement continues across live main tabs and during zoom because its meaning remains movement.

For an actively captured stylus world-drag, consume but ignore hardware zoom attempts until the stylus is lifted; show a brief bottom-only hint. Do not queue a delayed zoom. Lifting leaves the preview uncommitted, after which it can be zoomed normally. A touch on a zoom button is a UI interaction, not a world-drag. Anchored D-pad lines/rectangles may zoom between endpoint adjustments while preserving their world coordinates.

## 7. Camera, cursor and low-zoom selection

Default camera mode is linked FOLLOW: both views share the same centre and extent and follow the player. Manual C-stick pan or touch Pan moves both views and enters FREE. Player movement does not snap Free back to Follow. Explicit Follow restores tracking at the current zoom.

Freeze following during placement/selection gestures. Restore the previous follow state after completion only if the user has not explicitly changed camera mode during the gesture. Manual pan enters Free and persists; an explicit Follow action also takes precedence over the saved state. Keep the cursor, schematic origin, selected tiles, line/rectangle anchors, link targets and order destinations in world coordinates. Zooming a staged draft never commits, deletes, rotates or relocates it.

Convert touch through the bottom viewport's actual current draw transform. Subtract its 24-pixel top offset and reject touches in tabs/footer/overlay controls. Rendering and hit testing must use the same camera snapshot. Do not use top-screen pixel coordinates or a global mouse transform without proper viewport conversion. Preserve existing even/odd multi-tile footprint anchoring rules.

At every zoom, D-pad still advances one tile. At 0.25x, a minimum-visible cursor outline/bracket may supplement the true footprint, but must not enlarge the logical target or select adjacent tiles. Adapt or hide the faint grid when projected tile spacing becomes too dense; retain precise selection, preview validity and readable bottom information. Do not silently zoom in, switch to coarse multi-tile movement or make 0.25x read-only.

## 8. The three primary screens

STATUS: show actual wave/timer, current mission and progress, core resource totals, player HP, carried resource stack, payload state and alerts. Resources shows all stocked items at once. Keep payload separate from resource cargo. Use D-pad up and down to focus a dashboard row and left or right to page. Press A or X, or tap a row, to open its stock details. The initial focus is Waves. The lower-screen panel shows the stock wave status and exposes Send next wave only when the original HUD permits it. An eligible network client sends the original admin request to the stock server. Press Y or tap More for links to Map, Research, Planet map, Core Database and Players. Ineligible routes show a reason. Back from the Map, Core Database or Players shortcut returns to the same focused link. Allied core damage and guardian warnings use the stock notification sound and an amber cue on the bottom display. World also shows the message below the tabs. The cue has no touch action and leaves the active tool in control. Focus or tap the Alerts row to read the latest 24 notices for the current world and team. Focus or tap Resources, or use the footer shortcut, to open the stocked-item grid.

WORLD: show the world with a subtle grid, shared tile cursor, tool label, relevant costs/validity, zoom controls, Follow and contextual actions. Initial tool is Inspect. Y opens a focusable two-column palette: Inspect, Place last, Remove, Copy area, Command, Pilot, Camera, Plan queue. More tools opens Place line, Diagonal route, Place area, Schematics, Rebuild area and Inspect here. Use L/R or the labelled footer to change pages. Place footer is five equal 64 x 24 cells: Rotate left, Rotate right, Tools, Place, Back. Other tools use clearly labelled equivalent footers. Active tool meaning must always be visible.

STATUS Resources shows every item currently stocked in the allied core in one
bottom-screen grid, with its stock sprite and exact count. Entries disappear when
their count reaches zero. The heading distinguishes an empty core from a missing
core. The construction strip also hides required materials at zero and clears
when none of the active recipe's materials are in stock.

BUILD: use a paged 4 x 3 block grid, category controls, selected recipe name/cost/availability, details and local Blocks/Schematics/Favourites selectors. Within the 192-pixel body, a practical reference is 8-pixel side padding, about 7-pixel vertical padding, a 23-pixel category row, 3-pixel grid gaps, about 34-pixel-high cells, and a compact selected-item summary. Keep all controls inside the available height. D-pad reaches every local selector and page; L/R categories do not change the main tab. Show why content is locked/unavailable. Use actual content data rather than the screenshots' example subset.

## 9. Building, removal and plan queue

Stylus single placement: select recipe -> tap to stage position -> rotate if desired -> tap Place. Stylus line/area: choose shape -> drag preview -> lift to retain it -> Place/Confirm. Touch release never commits construction. Repeated placement keeps the recipe selected.

Button single placement: select recipe -> D-pad target -> L/R rotate -> A place. Button line/rectangle: select shape -> A anchors start -> D-pad adjusts endpoint -> A confirms. Show the current step. B cancels without submitting work. Expose alternate/diagonal routing as visible options before a gesture; no mandatory simultaneous touch-and-button modifier.

Use actual build validation and queue operations for placement, replacement/upgrades, plan configuration and moving uncommitted plans. Remove previews eligible buildings with a removal symbol, colour and count before confirmation. Distinguish cancelling pending plans from deconstructing existing buildings.

Plan queue includes pause/resume builder, select/cancel pending plans, cancel all pending plans and rebuild a destroyed area. Builder pause is independent of simulation pause. Adding plans while the builder is paused leaves it paused. Implement Cancel last pending stroke as a port convenience if the queue can identify still-pending plans reliably; never undo completed work or restore already spent resources. If part of a stroke completed, cancellation affects only its remaining pending plans and reports that accurately. Rebuild area stages stock destroyed-building plans and eligible derelict structures with their original configuration and rotation. [New 3DS cross-play evidence for the plan queue](native-plan-queue-evidence.md).

## 10. Inspection, configuration, items and payloads

X/Inspect exposes all relevant actions for the actual tile, building or unit: full stats, content information, health/inventories/status, pick recipe, supported configuration, explicit rotation of existing buildings, inventory, payload, possession and pings. Preserve compatible configuration when picking/copying a block where the engine supports it. Unsupported actions are disabled with a readable reason.

Ore inspection provides Mine and Stop mining. Resource inventory supports choosing an item and take amount, depositing the carried stack into a valid accepting target, and explicitly discarding carried items with confirmation. Do not invent partial-deposit semantics or recoverable ground piles if the backend does not support them.

Payload controls are separate: select/pick eligible building or unit, inspect carried payload, choose drop location and enter a supported payload structure where applicable. Respect capacity/range/rules. Manual unit/turret possession and leaving possession are distinct from an explicit respawn/return-to-core action.

Configuration covers every enabled block-specific callback/form, not just the pictured sorter. Include filters, recipes, switches, text, connections, logic and other supported data. Link workflow: source -> Link action -> target in World using touch/D-pad -> Link/A confirmation; B cancels targeting. Existing-building rotation is an explicit contextual operation, never an accidental side effect of preview rotation.

## 11. Schematics, commands and advanced interfaces

SCHEMATICS: copy a world rectangle, inspect requirements, save, search, rename/tag, select/place, rotate, mirror horizontally/vertically, edit where supported, delete with confirmation, and import/export through SD-card files and text. Keep the library's focus/scroll. All transformations preserve engine-compatible configuration. Do not depend on a desktop clipboard.

COMMAND: provide individual/rectangle selection, add/remove selection, same-type/visible/all selection, supported factory/transport selection and saved control groups. Separate Orders, Stances and Groups. Populate options from actual supported actions in the port's revision and selected entities. Cover movement/targeting, repair, rebuild, assist, mining, applicable payload loading/unloading/entry/loop orders and applicable stances. Include Queue On/Off, cancel orders, factory rally destinations and group save/recall. A two-corner button selection and explicit target confirmation must replace modifier-dependent desktop gestures. Preserve server authority.

LOGIC: provide an actual paged instruction editor with add, edit, duplicate, reorder and delete, parameter/variable fields, jump destinations, links, supported inspection and file/text import/export. Use focusable jump-target lists or explicit fields instead of requiring tiny drag connectors. Apply/cancel and import errors must preserve the correct prior program. Long values remain readable/editable.

TEXT: provide a shared bottom-screen keyboard for chat, search, names/tags, server addresses/passwords, messages, save names and logic values. Include case/Shift, numbers, required punctuation/symbols, Space, Delete, cursor movement/selection as needed, Done and Cancel. It must work by D-pad+A and by touch. No arbitrary short limit that breaks supported game inputs. Use a custom keyboard if the system applet would put game UI on top.

FILES: provide a focusable SD-card file picker with directory navigation, names, extensions, paging, overwrite confirmation and useful errors. Preserve the existing port's file compatibility and save semantics.

The Logic editor uses the shared SD browser for **Import .mlog from SD**
and **Export .mlog to SD**. Select directories and files with D-pad and A or
tap a row. A valid source opens as a draft and changes the processor only
after Apply. Export saves the draft and requires confirmation before
overwriting a file. The clipboard actions remain on the first page.

The [New 3DS logic-file replay](https://github.com/levkeveli/Min3DStry/actions/runs/47558877287)
used runtime revision `966a598f21dcffa29366a49728934fc4ae154b1e` and
ROM SHA-256 `c7f73107114d7b7c89257f46b622e74fb836db2ac66aae94de8d1fc265e3e86b`.
It browsed into a directory on the SD, staged a stock program, exported its
exact bytes on confirmed overwrite and applied it once. Stock Java v160.8
verified the complete source and the unchanged processor name, then observed
the client disconnect. Run `tools/verify_native_logic_files.py` to reproduce.

| Import browser | Export browser |
| --- | --- |
| ![Stock logic file import on the bottom screen](evidence/native-logic-files/logic-file-import.png) | ![Stock logic file export on the bottom screen](evidence/native-logic-files/logic-file-export.png) |

The Logic editor offers **Edit world processor name** on its second page for
privileged processors that the current stock rules allow you to edit. Open the
row by touch or D-pad and A. Done submits the name through the stock Configure
callback and preserves any staged program edits. B cancels the name edit.

The [New 3DS Azahar replay](https://github.com/levkeveli/Min3DStry/actions/runs/47539275404)
used runtime revision `f625b24c4276ed1e2b92b8b2a4c229d48f11840b` and ROM
SHA-256 `d653bc458c879062c8d47edab673479ecb28997b71ebe014f9493f4ce47425bf`.
The unmodified v160.8 Java server read back `Gateq` and an unchanged
program after one configuration packet. Canceling the first edit left it
local. The processor's existing name appeared in the shared bottom keyboard.

![Stock world processor name on the bottom-screen keyboard](evidence/native-world-processor-name/name-keyboard.png)

## 12. Map, campaign, session and editor

In the native title menus, tap a visible row or choose it with the D-pad
and A. Previous and Next page through long action lists and read-only
details. The lower Back footer and B return to the previous menu. These
routes use the existing campaign, saves, server and editor actions.

In a live or hosted session, Players opens the roster. Select a player
with D-pad and A or tap their row. View player centres the camera when
stock fog and team rules allow it. Admin actions come from the stock
server rules and refresh when the player's role or availability changes.
Back is selected when confirming a kick, ban or change to admin access.
Vote kick uses the shared keyboard and the original stock command. An
admin trace stays in the current Players panel and closes with Back.

MAP: SELECT press/release opens it, SELECT/B returns to the previous context. D-pad moves map cursor; C-stick pans; L/R zoom this map; A/View moves the world camera to the selected location; X/Ping pings; Y opens map options. Touch selects a location then uses labelled actions. View enters Free camera; it never teleports or orders the player unit. Order targeting must have a distinct label from merely viewing.

CAMPAIGN/RESEARCH: expose research/prerequisites, planets/sectors, sector information, source/destination/loadout/resources and explicit launch confirmation. Offer a focusable list/tree alternative to tiny map/tree targets. Preserve selection while inspecting. In an active campaign, Session Research opens the stock tree as a focusable bottom-screen list. A or an entry tap shows prerequisites and costs. A second A press or the Research footer contributes through the stock sector-inventory rules and saves the campaign. X switches eligible trees and Y opens the Core Database. Use --native-session in the campaign research replay to capture the lower-screen panel and reopen its saved research and inventory with stock PC v160.8. Handle supported destructive sector operations with explicit confirmation.

The globe's Research action opens the same stock tree on the lower screen
while the planet remains visible above. The D-pad moves focus in the menus
and L/R pages through sector lists. The Circle Pad rotates the open globe.
The tree and its Core Database own input until Back closes them. Returning
preserves the focused Research
action and any selected sector. Contributions update the active sector
save when available, or the campaign settings from the title flow.
Use `--native-globe` in the campaign research replay to exercise this route.
In [New 3DS Azahar](https://github.com/levkeveli/Min3DStry/actions/runs/47587522999),
both a tap and A opened the [lower-screen research tree](evidence/native-campaign-globe/serpulo-tree.png).
Stock v160.8 reopened Ground Zero with three copper applied to Conveyor
research and The Onset with [Duct research](evidence/native-campaign-globe/erekir-duct.png)
completed. The replays preserved their respective sector previews on return.
[Serpulo replay](evidence/native-campaign-globe/serpulo-readback.txt) and
[Erekir replay](evidence/native-campaign-globe/erekir-readback.txt).
The [input regression replay](evidence/native-campaign-globe/input-readback.txt)
repeated those routes on the D-pad and Circle Pad update.
The [Conveyor details capture](evidence/native-campaign-globe/serpulo-conveyor.png)
shows the stock prerequisites beneath the Serpulo globe.

After a sector loss, the stock message and Continue appear on the lower
screen while the last world view stays above. Press A or tap Continue to
return to sector selection and retry using the stock campaign rules.
The campaign defeat replay takes `--native-ui` to check both input routes
and reopen the lost and rebuilt sectors with stock PC v160.8.
The [New 3DS Azahar run](https://github.com/levkeveli/Min3DStry/actions/runs/47589477723)
used touch on [Ground Zero](evidence/native-campaign-defeat/serpulo.png) and A
on [The Onset](evidence/native-campaign-defeat/erekir.png). Stock PC v160.8
reopened the saved loss and rebuilt sector for both planets.
[Replay and stock readback](evidence/native-campaign-defeat/readback.txt).
The [updated input replay](evidence/native-campaign-defeat/retry-focus.txt)
held the Circle Pad after Continue on both planets. A still opened the lost
sector, and stock v160.8 reopened the rebuilt world.

SESSION: actual save/load/resume/quit, settings/remapping, chat, players, join/host/network operations, permitted administration, respawn, research/campaign and content database. Chat includes channel/mode, history/scrolling, composition and sending. Pause and early-wave behaviour obey current rules. Multiplayer menus never promise that other players are paused. Core database opens in Session on the lower screen in both offline and live games. Use L/R or the header arrows to select a stock planet, X or Search to open the shared keyboard, and A or a row tap to read the stock content stats. B or Back returns to the previous view. Run `python3 tools/verify_native_session_database.py --rom <rom> --output <directory>` for an offline New 3DS replay. Provide `--server <server-release.jar>` to repeat it against the stock PC server.

A fresh SD card without stored preferences stays free of empty settings files.
Stored preferences use the stock Arc settings format and backup handling.

From the title, open Custom Game under Play to list stock maps, SD maps and
compatible saves on the lower screen. Open a map with A or a tap, choose a mode
permitted by the stock map's spawn and team rules, then select Play. B or Back
from mode selection restores focus to the chosen map. A map that cannot be
loaded or has no eligible modes shows the stock invalid-map notice.
The [New 3DS replay](evidence/native-custom-game/readback.txt) exercised Caldera,
returned to its focused map entry, and reopened the Sandbox save. Stock PC
v160.8 confirmed infinite resources and the original non-campaign map.
Use `tools/verify_upstream_custom_game.py --native-ui` with the ROM and stock server JAR.

Session Settings opens the stock Game, Graphics and Sound preferences on the bottom screen while keeping the active world above. Use A or a tap to toggle a checkbox or open a slider. Adjust by one step with Left/Right or by ten with L/R. The stylus can set a value on the bar. B or Back returns one level and settings save on leaving the category. Pass `--verify-settings` to the Session Database replay to exercise an in-game volume change after the database workflow. Pass `--status-server <server-release.jar>` to add an offline replay of the stock early-wave action and guardian alert.


Session Load Game lists valid regular saves newest first on the bottom screen and includes the current quick save. In a campaign it offers the current sector save. A or a row tap selects a save, then Confirm loads it with the stock loader. Back cancels and preserves the active world. Run the campaign research replay with --native-session --reload-sector to exercise cancellation and confirmed reload in the same test.
Session confirmations accept input from the visible Back and Confirm buttons and the controller. Touches elsewhere in the confirmation leave it open.
Bottom display options include power connections, ranges/status and other supported overlays. Retained screenshot, debug/performance or console functions belong in a reachable Advanced page.

EDITOR, if included: retain every supported tool and operation: pencil, line, eraser, fill, spray, picker, alternate tool modes, brush size, team, block/floor/overlay palette, rotation, grid/layers, real editor Undo/Redo, map metadata/rules/waves/objectives, supported resizing/generation, save/import/export and playtest. Reuse tile cursor, pan, zoom, focusable forms and keyboard. Treat it as its own editing context with unsaved-change handling, not an escape route into gameplay. Its preview is world content; its UI stays below.

Open the editor tool selector with **Tools** or ZL. Choose a stock tool and its
alternate mode using touch or the D-pad and A. The active tool, mode and block
are named above the canvas. Draw with the stylus or apply the tool at the shared
cursor with A or **Apply tool**. Pencil, Eraser and Spray interpolate between
stylus samples and group each stroke into one undo step. Line previews its
stock path while dragging, then applies on lift. For a controller line, press
A to anchor, move the cursor, and press A again to apply. B cancels an anchored
line. Within the tool selector, R or **Next** opens the paint options for
the stock team and rotation. On the canvas, L/R select a block, X/Y undo and
redo, and B otherwise uses the normal
Eraser. Picker selects the stock block, floor or overlay under the cursor.

## 13. Input ownership, accessibility and state safety

Use one authoritative input/state model with main tab, active tool, modal stack, focus, selection/draft, camera mode, zoom, capture owner and modifier consumption. Route each event once: active modal first; then applicable global modifier/navigation; then current tool/screen. The touch target that receives a press owns that gesture through release/cancel.

Touch and buttons manipulate the same world cursor and selection. Do not maintain two competing targets. A held A that selected a recipe cannot place it in the new context. Changed meanings require release/neutral, including R fire -> rotate and C-stick aim -> pan. Preserve Circle Pad movement across main tabs where its meaning is unchanged; require fresh gameplay input after exiting a modal. Suspend/focus-loss paths clear held actions and pending map/chord gestures safely.

After the New 3DS HOME menu or lid sleep, the shared input sampler discards
the first frame and waits for held buttons, stylus contact and deflected
sticks to return to neutral. World drops touch capture and cancels any
pending SELECT gesture. Staged construction remains available for explicit
confirmation. The editor clears the pending SELECT gesture, retains edits
already applied, and discards an interrupted stylus line preview. On
physical New 3DS, hold SELECT when suspending and release
it after resuming. The map should stay closed until the next fresh press
and release. Repeat while aiming or dragging and check that resumed input
cannot fire or extend the previous gesture.

The [ARM11 smoke build](https://github.com/levkeveli/Min3DStry/actions/runs/47558182252)
passed with the focus reset at revision `b3b85bd0`. The host fixture
exercised canceling a pending SELECT gesture and accepting a fresh press
after focus loss. The host suite also compiles the shared ARM11 sampler with
mocked APT and HID to verify suppressed held keys, stale releases, a fresh
stylus press, independent stick neutrality and exit. The draft fixture
checks that an interrupted drag keeps its endpoints through the following
neutral frame. The physical HOME and lid sleep checks remain pending.

Every essential action has a sequential touch route and a button-only route. Right-handed stylus users can rely on Circle Pad/L plus touch; no essential editing action requires ABXY/R/ZR while dragging. Add a documented left-handed stylus preset, with ABXY digital movement in live interaction and touch actions, restoring ordinary face-button menu roles in modal panels. Explain that this is not analog Circle Pad parity. Keep remapping context-aware with consistent displayed hints, conflict handling and restore defaults. Sensitivity/dead-zone/repeat tuning can use existing settings facilities.

## 14. Action audit, performance and implementation process

The [native action audit](native-action-audit.md) records the button and touch routes, availability rules, and verification evidence. The [stock configuration inventory](native-stock-configuration-inventory.md) lists the v160.8 block callbacks by route.

Build an action matrix for the exact port revision: action, native dispatch path, button route, touch route, availability/disabled reason and validation status. Enumerate all enabled action families and every block-specific configuration field. A menu entry alone is insufficient if its dialog contains unreachable controls. Existing platform-specific features need their supported native route or an accurate existing availability restriction; do not fabricate backend support.

Implement in dependency order: inspect and map existing systems; input/state/modifier routing; linked camera and zoom; primary screens; construction/context operations; advanced forms and files; then validation/polish. Keep using the real game throughout. Continue until the requested implementation is complete, rather than stopping after scaffolding the first screens. Preserve permission boundaries and repository conventions; do not publish or push unless separately authorised.

Profile low zoom against the port's existing frame-time/memory targets on representative maps. At 0.25x the visible area is 16 times the baseline, while framebuffer dimensions remain fixed. Use appropriate culling, batching, cache reuse and visual-detail reduction without changing simulation, visibility, networking or essential information. Avoid unnecessary duplicate world rendering when existing architecture can reuse it. Do not silently raise the minimum zoom, remove 0.25x, substitute a minimap or invent hardware results.

## 15. Required acceptance checks and completion evidence

Use meaningful automated tests for input arbitration, state transitions, projections and action dispatch, plus native-size rendered/manual checks. Prefer existing test/build infrastructure. Do not substitute tests that merely repeat constants for behavioural coverage.

Zoom and input:

- From 1x, two SELECT+L presses produce 0.5x then 0.25x; SELECT+R reverses them.
- Limits clamp; limit attempts still consume SELECT/L/R and never open a map or perform the underlying shoulder action.
- SELECT alone toggles the map on release. Chords, both shoulders, context changes and modal capture never leak a delayed toggle.
- R held before SELECT is not reinterpreted as zoom and does not resume firing when SELECT is lifted. Releasing SELECT before L/R cannot start an underlying action.
- SELECT+R while placing never rotates; in Build it never changes category; while playing it never fires.
- Modal text/configuration ownership wins. Active touch-drag zoom attempts are consumed and ignored without delayed execution.
- World zoom persists across tabs, tools and map visits; map/editor cameras have their own state.

Geometry and display:

- At each required zoom, both world views have equal world extents and centre; 0.5x/0.25x expose the required dimensions.
- Verify 0.25x on maps smaller than the visible camera extent and near every edge. Keep the requested magnification, render outside-map space appropriately and reject invalid out-of-map gameplay targets; do not increase zoom to satisfy camera-bound constraints.
- Touch/world projection and round trips work at centre, edges and representative multi-tile footprints using the rendered bottom camera.
- Tabs, footer and overlay touches never reach the world.
- D-pad advances exactly one tile at 0.25x; drafts, schematic origins and anchors retain identical world coordinates through zoom.
- UI geometry/font/target sizes stay fixed. Top stays free of UI in gameplay, menus and zoom operations.
- Inspect all primary and secondary templates at native resolution; no clipped essential controls, unreadable text or invisible focus.

Complete both button-only and stylus workflows: choose/place/repeat blocks; draw and cancel belts; deconstruct and cancel queued work; pause builder and add plans; copy/save/mirror/place/export/reimport schematics; configure filters/recipes and links; mine and transfer resources; pick/drop payloads; possess/release/respawn; select groups, queue/cancel orders and set rally points; research/launch; chat, file navigation and logic editing; every supported editor operation.

Build the actual native target using the repository's commands and fix introduced failures. Capture genuine implementation screenshots/evidence where available. Separate host tests, emulator results and real-hardware validation honestly. If hardware is unavailable, provide the hardware checklist and measured host evidence without calling the hardware checks passed. If an external blocker remains, describe its exact effect after completing all unblocked work; do not label a placeholder or untested claim as finished.

Final report: what changed and why; relevant implementation files; how existing gameplay operations were connected; the completed action matrix; native build/test evidence; zoom/camera results; screenshots; actual performance measurements; and any remaining hardware-only tuning or genuine blockers.
