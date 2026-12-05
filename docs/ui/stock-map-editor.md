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
top screen draws the stock map and cursor. The bottom shows the linked map,
current block, zoom and labelled editor actions.

| Native control | Action |
| --- | --- |
| D-pad / C-stick | Move the tile cursor / pan the camera |
| L / R | Previous / next stock block |
| SELECT + L / R | Step the editor zoom down / up |
| A / B | Pencil / eraser |
| X / Y | Undo / redo |
| START / Editor menu | Open the bottom-screen session |
| Tap a world tile | Paint at the projected tile |
| Map metadata | Edit stock name, description and author with the shared keyboard |
| Export map | Write a new stock map file |
| Exit editor | Ask before discarding unsaved changes |

Exports appear in the 3DS Custom Game map list. The next free `Edited-N.msav`
filename protects existing maps. A configured command-line export also
requires an unused filename.

The JVM reference creates a new stock map, tests pencil, eraser, undo and
redo, then opens the original Glacier, edits a tile and reopens the export.
Use the usual pinned upstream runtime options with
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

The New 3DS Azahar replay used
[ARM11 build 47542917426](https://github.com/levkeveli/Min3DStry/actions/runs/47542917426),
revision `7a2d6af66cc959cd7a25cfe2a7eb79ca5ed15711` and ROM SHA-256
`b91beae24a7c55812afe5875cd40ef7feA3ac90779c38d7864832c4147bf3175`.
The replay opened Editor by touch from the title, painted Glacier tile
(75, 125), then exercised Undo and Redo. It appended `3` to the map's
author with the bottom-screen keyboard, canceled the discard prompt,
and exported `Edited-1.msav`. Stock Java v160.8 reopened the export and
verified the edited tile, author, map name and generator metadata.
The export SHA-256 was
`6976d82463e421db06b6701a042d109db5341570579399c1f629c9b4b8afb746`.

![The New 3DS editor shows the stock Glacier map above the Author keyboard](evidence/native-editor-session/author-keyboard.png)

Pass `--native-ui` to the replay script to exercise this path. Physical input
verification and the remaining editor workflows are tracked separately.

## Map chooser

The title's native Editor opens a bottom-screen chooser. Use A or touch to create a blank map, choose a bundled
map, or browse the SD card for an existing `.msav`. Import File opens the
selected map for editing and Export writes a separate map file. Back returns
from the file browser to the chooser, then from the chooser to the title.
Use `--native-picker` with the editor replay to open a bundled map, import a
nested SD map, and reopen its export in stock Java.

The [New 3DS chooser replay](https://github.com/levkeveli/Min3DStry/actions/runs/47444683467)
used revision `00e8c755` and ROM SHA-256
`3F53AEF7ED690E277E039EF32B1D21904E3062CD6E1B443ADE41A6412B555F32`.
Button navigation opened bundled Ancient Caldera and returned to the title.
The SD browser opened `maps/imports/Glacier-SD.msav`. Export wrote
`maps/Edited-1.msav`, and Exit editor returned to the title. Stock Java v160.8
reopened the export with the changed floor and original metadata. The
nested SD input remained byte-identical. Physical verification is pending.

![Bundled maps and the Import File option on the New 3DS touch screen](evidence/native-editor-picker/map-list.png)
