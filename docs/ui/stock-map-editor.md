# Stock editor on 3DS

The experimental source-based editor uses the original Mindustry v160.8
`MapEditor`, `EditorTile`, `EditorTool`, and `MapIO`. The 3DS viewport
draws the atlas and block icons. The stock brush and undo stack modify the
same tile objects that the original map writer exports.

Hold L and R while starting the offline upstream build to open the editor.
Place an existing stock `.msav` map at `/3ds/min3dstry/editor-map.msav` on the
SD card. When this file is absent, the editor creates a 200-by-200 map with
the stock stone floor. Emulator or command-line launches can use
`--editor <source.msav> <export.msav>`.

The original handheld layout uses these controls.

| Control | Action |
| --- | --- |
| D-pad or Circle Pad | Move the tile cursor |
| R or L+R | Select the next or previous block in the stock editor palette |
| A / B | Stock pencil / stock eraser |
| X / Y | Undo / redo |
| SELECT | Export a new map to `/3ds/min3dstry/maps/` |
| START | Exit |

The native layout uses the native-view.txt flag in the port data folder. The
top screen draws the stock map. The bottom shows the linked map, cursor,
active tool, current block, zoom and labelled editor actions.

| Native control | Action |
| --- | --- |
| D-pad / C-stick | Move the tile cursor / pan the camera |
| L / R | Previous / next stock block |
| SELECT + L / R, or on-screen minus / plus | Step the current editor view zoom down / up |
| SELECT | Toggle the editor overview |
| Editor overview View / A | Centre the editor camera on the selected tile in Free mode |
| Editor overview Back / B | Return to the existing editor camera |
| Follow / Reset 1x | Follow the editor cursor / restore 1x canvas magnification |
| A / B | Apply the active tool / normal eraser or cancel a staged line |
| ZL / Tools | Select a stock tool and mode |
| R / Next in the tool selector | Open Paint options for stock team and rotation |
| X / Y | Undo / redo |
| START / Editor menu | Open the bottom-screen session |
| Touch the canvas | Apply the stock tool, including drag strokes and line preview |
| Map metadata | Edit stock name, description and author with the shared keyboard |
| Map metadata → Resize map | Set dimensions and signed tile offsets, then Apply resize |
| Map metadata → Playtest | Choose a valid stock game mode and start a private playtest |
| Map metadata → Map waves | Edit and apply stock enemy spawn groups |
| Map metadata → Next → Map rules | Stage stock rules for waves, building, units, combat, environment, and teams |
| Map metadata → Next → Map objectives | Author the stock objective graph |
| Map metadata → Next → Generation filters | Edit the stock generation filter pipeline |
| Map metadata → Next → Editor controls | Change or restore the canvas face buttons |
| Export map | Write a new stock map file |
| Exit editor | Ask before discarding unsaved changes |

Exports appear in the 3DS Custom Game map list. The next free `Edited-N.msav`
filename protects existing maps. A configured command-line export also
requires an unused filename.

Editor controls saves the Apply tool, Erase / cancel, Undo, and Redo bindings
in the console settings. Choosing a button that's assigned to another editor
action swaps the two assignments. The canvas shows the active buttons after a
change. The overview uses the Map View and Back bindings. Forms and keyboards
keep their standard navigation, and a held button must be released after
returning to the canvas.

The [New 3DS editor binding replay](https://github.com/levkeveli/Min3DStry/actions/runs/47517158091)
used revision `33f6579e18b5cd7c6836d99b76c975d583fd58b3` and ROM SHA-256
`8C14652865A1E060221C7408D3D7F486CD230F52EC156537B983571EB9665435`.
After swapping buttons in Editor controls, physical Y restored Glacier's
Ice tile and physical X redid the Crater Stone edit. Stock Mindustry
v160.8 verified the tile and metadata after export. Use
`--native-bindings` to reproduce.

![Editor canvas showing Y for Undo and X for Redo](evidence/native-editor-tools/editor-remapped-canvas.png)

Playtest uses a private stock map snapshot of the current editor draft. In
play, START opens a session with Resume, Respawn and Return to editor.
Returning restores the authored map and its metadata. The canvas keeps its
zoom, and the editor reloads the map history using the stock editor
lifecycle. Campaign and custom save slots are outside the playtest session.
Use `--native-playtest` for the New 3DS replay and stock Java export readback.

The [New 3DS playtest replay](https://github.com/levkeveli/Min3DStry/actions/runs/47509365689)
used revision `870be8e0` and ROM SHA-256
`ED3A0D212911FFA0ACABF9D9211C1020AF384F96814E46CA51B7F62E5C7CA36F`.
It launched a Sandbox playtest of Glacier, moved the stock player unit with
the Circle Pad, returned to the 150×250 editor draft and exported it.
Stock Java v160.8 reopened the export with the authored tile and metadata.
The original map remained byte-identical and the temporary playtest map
was removed.

![Select the stock Sandbox mode on the bottom screen](evidence/native-editor-tools/playtest-mode.png)

Map waves opens a bottom-screen list of spawn groups. Add, duplicate, or
remove a group, and edit its unit, first and last waves, interval, unit
counts, shield scaling, team, spawn tile, and status. Apply waves writes the
stock spawn groups into the map rules. Back asks before discarding staged
edits. Wave tools filters by wave and unit, sorts the displayed list, and
can clear, reset, or regenerate the staged groups after confirmation.
The wave graph plots stock unit counts and base health. D-pad left/right
or touch selects a wave, L/R or Previous/Next changes the range, X changes
the metric, and Y selects a unit in the per-type view. The same options
are available by touch. Import and Export transfer stock wave JSON through
`/3ds/min3dstry/waves-clipboard.json`. Import stages the replacement, so
the authored map keeps its current waves until Apply. Export asks before
overwriting the transfer file.

Map rules opens the stock settings in sections. A or a touch toggles a
switch or opens a numeric field in the shared keyboard. Disabled rules
follow the prerequisites shown by the stock rules dialog. Apply rules
updates the map. Back asks before discarding a changed draft. Building and
Units include stock content lists and whitelist switches. Building also
edits the starting items. Teams includes player and enemy team selection
and per-team settings. Environment includes weather, ambient light,
planet rules, map bounds, and the stock ambient and dark music lists.
Enter comma-separated track names, or clear a list to restore its default
music. Apply rules saves the music lists with the other map rules.
Use Search rules to find settings by name across the rules sections and
team overrides. A matching result focuses its original editable row.
No planet restrictions resets the environment flags and attributes to
the stock unrestricted environment.
The remaining stock selectors are tracked in
[#1006](https://github.com/levkeveli/Min3DStry/issues/1006).

The [New 3DS rules replay](https://github.com/levkeveli/Min3DStry/actions/runs/47512110686)
used revision `be82c1a7` and ROM SHA-256
`80273C73651DD77376D339A0F604845A2672706FDE25E05E971192D369D5E338`.
The replay enabled fog and set Malis as the enemy team. Unmodified
Mindustry v160.8 reopened the edited Glacier map and verified those rules
and the original spawn groups. Use `--native-rules` to reproduce.

![Map rules open on the New 3DS bottom screen](evidence/native-editor-tools/map-rules.png)

Map objectives lists the authored objectives in stock execution order.
Add objective opens the stock type list. Each objective has its own fields,
visibility, details, completion logic text, flags, markers, and prerequisites.
Markers can be added, edited, and removed. Their position fields use tile
coordinates, and shape and texture markers expose their stock appearance
fields.
Choosing a prerequisite that would create a cycle leaves the graph intact.
Apply objectives updates the map, and Back offers to discard changed
drafts. Import and Export use the stock objective graph JSON at
`/3ds/min3dstry/objectives-clipboard.json`. The host export fixture reopens
a hidden timer and its dependent core-item objective through the stock
reader, including the timer's point marker.

The [New 3DS objective replay](https://github.com/levkeveli/Min3DStry/actions/runs/47513977466)
used the integrated editor revision `8a574c1d` and ROM SHA-256
`887C4C8AB1C84313D023BA84FF497542F104DFCCCB44880E28B173A8748C6C3E`.
It added both objectives, enabled a point marker on the minimap, and
linked the core-item objective to the timer. Unmodified Java v160.8
reopened the exported Glacier map and verified the fields, marker, and
prerequisite. Use `--native-objectives` to reproduce.

![The Map objectives editor before adding the two goals](evidence/native-editor-tools/map-objectives.png)

Generation filters exposes the stock filter list, numeric options, content
choices, mirror axis, and generation logic. Use Move, Duplicate, or Remove
to change the order. The preview samples the staged terrain on the bottom
screen, and Randomize preview tries new seeds. Apply writes the ordered
stock filter metadata. Playtest then runs the full stock generator in its
private world and restores the authored map on return. Import and Export
transfer the stock JSON list in
`/3ds/min3dstry/generation-clipboard.json`.

The [New 3DS generation replay](https://github.com/levkeveli/Min3DStry/actions/runs/47513977466)
used revision `8a574c1d7ca211cc109f9772d148ea4d4fb01fd4` and ROM SHA-256
`887C4C8AB1C84313D023BA84FF497542F104DFCCCB44880E28B173A8748C6C3E`.
It added, previewed and applied the stock Mirror filter on Glacier.
Unmodified Mindustry v160.8 reopened the export and verified the filter
type, Rotate setting, neutral seed, and authored tile edit. The input map
remained byte-identical. Use `--native-generation` to reproduce.

![Generation preview of a staged Mirror filter on the bottom screen](evidence/native-editor-tools/generation-preview.png)

Resize accepts the stock 50–800 tile dimension range. D-pad and A or touch
open each field in the bottom-screen keyboard. Back discards the proposed
values. Applying runs the upstream tile and building shift, fills new space
with stone, and clears the stock undo and redo history. The editor clamps the
cursor and preserves canvas zoom. Use `--native-resize` in the editor replay
to resize Glacier and check the shifted edit with the stock Java map reader.
Physical memory and performance at the upper size limit remain unverified.

The [New 3DS resize replay](https://github.com/levkeveli/Min3DStry/actions/runs/47445247993)
used revision `675e9c8f` and ROM SHA-256
`475DAD547D03D0F0742763C4FB31DF03D69C57400A11DA8E2A89E511F9655FB4`.
It grew Glacier from 150×250 to 160×250, applied a −2 tile X shift, and
kept the canvas at 0.5×. Stock Java v160.8 reopened the export and found
the edited Crater Stone at (78, 125), stone in newly added space, and the
entered author. The input map remained byte-identical.

![Glacier resized while the bottom screen shows its new dimensions](evidence/native-editor-tools/resized-glacier.png)

The JVM reference creates a new stock map, tests pencil, eraser, undo and
redo, then opens the original Glacier, edits a tile and reopens the export.
The host test also confirms that the stock Pencil applies the selected team
and rotation. Redo of a newly placed conveyor restores its team and uses the
stock default rotation. Use the usual pinned upstream runtime options with
`runStockMapEditorJvm --args='<stock-map.msav> <new-export.msav>'`.

The [devkitARM build](https://github.com/levkeveli/Min3DStry/actions/runs/45191797017)
passed the graphical replay on both Azahar 2126.2 hardware profiles. The ROM
SHA-256 was `273c20472d6798db8267f605412b214a1d3e374be0d4429a6440099c15256631`.
The original Glacier map opened at 150 by 250 tiles. The editor changed
tile (75, 125) from Ice to Craters. Undo restored Ice and redo restored
Craters. SELECT wrote `maps/Edited-1.msav` without modifying the input.
The original Java v160.8 reader reopened both exports with the changed
floor, original map name and original generator metadata. The stock game
applies generation filters on launch, so the editor comparison reads the
raw map tiles through the original import path.

Run `tools/verify_stock_map_editor.py` with the matching ROM, original Glacier
map, stock server JAR and Azahar to reproduce the result.

The native session host fixture verifies metadata acceptance and cancellation,
the default safe choice when exiting with unsaved edits, and stock export.
The replay script's --native-ui option tests the bottom-screen author editor
and stock Java readback. The editor overview retains its own zoom between
visits. View changes the canvas centre and preserves its magnification and
any staged controller line. Use `--native-tools` to also choose the stock Line
tool and Orthogonal mode by touch, set the line endpoints with buttons, and
check that the stock Java reader finds the orthogonal line in the export.
Use `--native-overview` to replay independent zoom, View and Reset 1x in the
same run. The [New 3DS overview build](https://github.com/levkeveli/Min3DStry/actions/runs/47430352856)
logged opening the overview at its independent 1× zoom while the canvas was
at 0.5×. Zooming the overview changed it to 1.5×. View centred the canvas on
(81, 128) at 0.5×, and Reset returned the canvas to 1×. The tested ROM's
SHA-256 was `7749FFBFEA3E76B1A0A391F43EE3D340018A118809DB0C22CBA1099253B49339`.
That ROM still had the Undo regression described below. The combined editor
ROM records the corrected native Undo and Redo.

A focused replay on the same ROM opened the overview with a controller
line staged. View kept the canvas at 0.5×. The next overview visit restored
the map's 1.5× zoom and Back left the staged line intact. It applied once
when A was pressed on the canvas, and the Reset control returned to 1×.

![The edited Glacier world above and the independent map overview below](evidence/native-editor-tools/editor-overview.png)

The [New 3DS editor-tools build](https://github.com/levkeveli/Min3DStry/actions/runs/47424046965)
used revision `0d3cb85510adbb9aa55916e094d2541b77f50c1a` and ROM SHA-256
`ee6ff91fa105a214502bbae9ad73e5e4fa963b8737a11add7f11561441ae349c`. The
stock Java v160.8 reader reopened the edited Glacier map with the line
painted from (75, 125) to (80, 125), the off-axis endpoint unchanged,
and the entered author preserved. The native session also logged
canceling the discard prompt before exporting and then exiting.

![The bottom screen shows the staged orthogonal editor line above the editor controls](evidence/native-editor-tools/orthogonal-line-preview.png)

The earlier grouped native replay revealed that the painted tile (75, 125)
remained Crater Stone after Undo, although the grouped JVM test restored the
original floor.

The [editor history diagnostic build](https://github.com/levkeveli/Min3DStry/actions/runs/47430677031)
confirmed that ARM11 records the original Ice floor at (75, 125) with stock
content ID 74. The first Undo and Redo still reported Crater Stone and the
trace did not report applying the record at that tile. The diagnostic can
now log the number of entries passed to the stock undo and redo loops and
the decoded position of each applied record. Enable it with `--trace-undo`.

The [expanded ARM11 trace](https://github.com/levkeveli/Min3DStry/actions/runs/47435126675)
showed that the stock stack contained one entry and that the write recorded
Ice at (75, 125). The read produced (0, 0) and value 4096150 when Undo consumed
it. The handheld now stores each packed `TileOp` as a pair of 32-bit words.
The original operation order, tile changes and undo/redo history remain in
the stock implementation.

The [combined editor build](https://github.com/levkeveli/Min3DStry/actions/runs/47439143674)
used revision `7b894c8f` with ROM SHA-256
`E2E307689BDD4474EFDA6ABDE5FB345840E634928A8575361FA3F0988D750D93`.
In New 3DS Azahar, Undo read Ice ID 74 at (75, 125) and restored the tile.
Redo read Crater Stone ID 34 at the same position and restored the edit.
The same replay kept the staged line through two overview visits, returned
to 1× with Reset, accepted a new author, and canceled an unsaved-changes
discard prompt before exporting. Stock Java v160.8 reopened `Edited-1.msav`
and confirmed the author, the horizontal line from (75, 125) to (80, 125),
and the original floor at the off-axis endpoint (80, 128). The input map
remained unchanged. Physical verification remains pending.
