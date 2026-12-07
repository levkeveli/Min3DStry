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
| Map metadata → Next → Map locales | Edit stock map translation bundles and transfer clipboard text through SD |
| Map metadata → Next → Next → Map assets | Import, inspect, replace, export or remove data patches and transfer an assets ZIP |
| Export map | Write a new stock map file |
| Exit editor | Ask before discarding unsaved changes |

Exports appear in the 3DS Custom Game map list. The next free `Edited-N.msav`
filename protects existing maps. A configured command-line export also
requires an unused filename.

**Map locales** lists the bundles stored in this map. Add a language,
then select it to add or edit properties. Search by key or text, filter
translations, append stock icons, or copy a property into bundles that
lack it. **Edit all locales** applies property creation, rename and
deletion across the map's bundles. **Apply map locales** commits the
draft before the map is exported.

**Transfer all locales** uses `sd:/3ds/min3dstry/map-locales.txt`.
**Transfer this locale** uses `sd:/3ds/min3dstry/map-locale.txt`.
Both use the pinned desktop editor's clipboard syntax, including its
newline escapes. The host reference checks that editing and copying to a
missing locale preserve an existing translation and that the stock map
reader reopens all three values. Use `--native-locales` to replay the
lower-screen workflow and check the exported map with stock Java.

The [New 3DS locales replay](https://github.com/levkeveli/Min3DStry/actions/runs/47651794849)
used revision `8e3537da148cf8efb1bdc793866eb058d5b98ded` and ROM SHA-256
`367BBD50E07BFB26B606FD62D071CD25076940C9180E22221D37D5DE3C9AFCD2`.
It imported a desktop-format SD clipboard, edited the English greeting
with the stylus keyboard, copied it to French, preserved the existing
German text, and exported both the clipboard and edited Glacier map.
Stock v160.8 loaded the exported map and verified all three translations.
Map SHA-256 `372E9B1A64E45F6E094E3F5DF757ECE6B079F93E54E5EDA6D217170D72DC6C83`.
Clipboard SHA-256 `A4CDA0E2D07562379444F51EE62E78EDEA39201447653CABF051494C58B5A871`.

The [combined editor build](https://github.com/levkeveli/Min3DStry/actions/runs/47658656788)
repeated the locale transfer on revision `18d35d448bf7d49f19b89bf0ed5ba70e9327be70`.
It reproduced the clipboard bytes, applied all three translations, and
exited cleanly after export. Stock Java verified the three translations
in map SHA-256 `F84AA519DB6373FF1DED2AE1A0EB88977C8607923CDE8BF8E977179742835536`.

![Map locales on the lower screen before importing the SD clipboard](evidence/native-editor-tools/map-locales.png)
Editor controls saves the Apply tool, Erase / cancel, Undo, and Redo bindings
in the console settings. Choosing a button that's assigned to another editor
action swaps the two assignments. The canvas shows the active buttons after a
change. The overview uses the Map View and Back bindings. Forms and keyboards
keep their standard navigation, and a held button must be released after
returning to the canvas.

Playtest uses a private stock map snapshot of the current editor draft. In
play, START opens a session with Resume, Respawn and Return to editor.
Returning restores the authored map and its metadata. The canvas keeps its
zoom, and the editor reloads the map history using the stock editor
lifecycle. Campaign and custom save slots are outside the playtest session.
Use `--native-playtest` for the New 3DS replay and stock Java export readback.

The [earlier New 3DS playtest replay](https://github.com/levkeveli/Min3DStry/actions/runs/47509365689)
used revision `870be8e0` and ROM SHA-256
`ED3A0D212911FFA0ACABF9D9211C1020AF384F96814E46CA51B7F62E5C7CA36F`.
It launched a Sandbox playtest of Glacier, moved the stock player unit with
the Circle Pad, returned to the 150×250 editor draft and exported it.
Stock Java v160.8 reopened the export with the authored tile and metadata.
The original map remained byte-identical and the temporary playtest map
was removed.

The [combined editor replay](https://github.com/levkeveli/Min3DStry/actions/runs/47658656788)
repeated that workflow with the newer playtest implementation on revision
`18d35d448bf7d49f19b89bf0ed5ba70e9327be70`. ROM SHA-256
`B1D0C3EBE14EC6F763EB01A5E74B0B66493C4828CD9F8908F2982C11B0B9ADE7`.
It returned from Sandbox and confirmed a clean exit after export.
Unmodified Java v160.8 reopened the edited map. Export SHA-256
`1309CF9FDD184B50785DA336C7F751E643E72A2351B868F2C2C7ED163632A0D5`.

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

The [combined New 3DS wave replay](https://github.com/levkeveli/Min3DStry/actions/runs/47658656788)
used revision `18d35d448bf7d49f19b89bf0ed5ba70e9327be70`. It imported the
stock wave clipboard, drew the edited wave graph, exported the clipboard,
applied the groups, and exited cleanly after map export. Unmodified v160.8
read back the authored group from the map and the exported clipboard.
Map SHA-256 `CBB2D1FE6FC623300391750141EB32E71AD84A3CCFDA36061785D5D92EB2A464`.
Clipboard SHA-256 `5B589C7239120760E6F8214AA92171BF9BD0076E6F6558B749EEEFCF2208B765`.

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

Open **Import, export and reset** on the second page of Map rules to
exchange `sd:/3ds/min3dstry/rules-clipboard.json` with the stock desktop
rules clipboard. Export writes the stock JSON and omits wave groups.
Import keeps the receiving map's wave groups and objectives. Reset
restores the stock editor defaults, including empty waves and objectives.
Import and reset update the draft after confirmation. Choose **Apply
rules** to commit either change to the map. Export asks before replacing
the existing SD file. Use `--native-rule-clipboard` to replay the
import and export and reopen both outputs with stock Java.

The [New 3DS clipboard replay](https://github.com/levkeveli/Min3DStry/actions/runs/47650404356)
used revision `2334d1dfb0a2c7a60ee2ba883fc350706ed167a3` and ROM SHA-256
`8858474F10DF9BDBD3763E259B5B8D86A260CA0C8195F042C6AD8F039C5FAD2C`.
It imported Attack mode and unit cap 321, confirmed SD overwrite,
canceled Reset, and exported Glacier after applying the draft. Stock
v160.8 verified both settings in the map and clipboard, confirmed that the
map kept its original waves and objectives, and found no waves in the
clipboard. Map SHA-256
`EDB0883E11753015C57DD6A73EE10A09B665CA0CBD4E1FFA1FE995BDC051249D`.
Clipboard SHA-256
`601D714C7BB6F40FB676DCAADCEB91AC2BED4282F25285608AD8380E2948CC03`.

The [combined New 3DS rules replay](https://github.com/levkeveli/Min3DStry/actions/runs/47658656788)
repeated the same checks on revision `18d35d448bf7d49f19b89bf0ed5ba70e9327be70`.
It reproduced the clipboard bytes and confirmed a clean editor exit.
Stock v160.8 verified the edited rules, original waves and objectives in
map SHA-256 `BE043448B95A7B907E05F79825FD657DCC2A5F7B7B61E64BFEC710E4F4F7ED12`.

![The lower-screen rules clipboard confirming the SD export](evidence/native-editor-tools/map-rules-clipboard.png)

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

**Map assets** uses the stock Mindustry JSON, HJSON and JSON5
patch formats. Browse the SD card or place desktop clipboard text at
`sd:/3ds/min3dstry/patch-clipboard.txt`. Inspect a patch's source and
the warnings from stock Mindustry, or export the original text.
Choose **Apply map assets** to activate the staged set. The stock map writer
embeds the applied patches when exporting the map.

**Assets ZIP** opens the SD browser for the stock archive format. The
archive uses the original `patches`, `content`, `bundles`, `sprites`,
`sounds` and `music` folders, including the content-type subdirectories.
Imports skip duplicate names or paths and stage the accepted assets.
Export preserves their original file bytes and asks before replacing a
ZIP. **Clear staged assets** removes the draft assets after confirmation.
Apply to update the live map before export.

**Individual assets** browses content, bundles, sprites, sounds and
music separately. Choose a stock content type before importing a
definition. The asset menu can inspect text, replace from SD, export the
original bytes, and delete with confirmation. Sprite details show a
scaled preview and the sprite menu can change its relative path.
**Sprites ZIP** imports and exports the original sprite-only ZIP layout
with relative PNG paths. The import uses the stock image size limit and
edge bleed. Clear sprites stages removal of just the image entries.
The host test checked nested paths, duplicate names, unchanged pixels and
preservation of the original map bundle when sprites are cleared.
**Preview audio** streams map Ogg Vorbis and MP3 assets from the SD asset
cache. Leaving the asset, editor, or application focus stops the preview.
The sound or music volume setting applies to the corresponding preview.
Content and bundle actions can write stock text to
`sd:/3ds/min3dstry/asset-clipboard.txt`. Use that file to replace either
type or to stage a new content entry after choosing its type and name.
Clipboard exports confirm overwrite. The host test checked bundle
replacement, an exact clipboard round trip and a newly named stock item.
Applying a changed content set rebinds the draft's compact tile IDs to
the stock content names and types. The palette keeps the selected block
when its name remains available. The host test placed an authored
Router, removed its asset, and confirmed the tile and building were
cleared and the palette refresh was requested.
The Windows MP3 decoder check verified EOF, rewind and invalid-file
handling on mono and stereo test files at 22.05 and 44.1 kHz.
Use `--native-assets --asset-ogg <fixture.ogg> --asset-mp3 <fixture.mp3>`
to replay ZIP import, sprite preview and ZIP export, both audio formats,
clipboard transfer, and map export.
The replay checks the lower-screen sprite colors, both native decode markers,
and exit after export. It expects only the stock warning for the protected
Duct field, and stock v160.8 Java checks the valid speed edit and embedded bytes.

The [first ARM11 preview build](https://github.com/levkeveli/Min3DStry/actions/runs/47656381609)
used revision `7fae403ce5b909e6eaf9e06d81fd14a33bc32b84` and ROM SHA-256
`5F3E2E4BA967A6893FEE564DA85D8E020B5747A2925484C885E3C576AA82BA1C`.
New 3DS Azahar rendered the 128×64 preview and decoded 4,096 frames at 44.1 kHz
from each stereo audio file. Unmodified Java v160.8 reopened the exported map
and matched all five asset files byte for byte. The export SHA-256 was
`1C55589CD8779007711194F131ACB84A93E7E22680BEBC4C736CEF52B25F35A9`.
That run reported an unretained Duct field on ARM11 and timed out waiting
for the exit after export.

The [follow-up ARM11 replay](https://github.com/levkeveli/Min3DStry/actions/runs/47659806690)
used revision `f0fb415ffbbc14b3ddcf227a9d67432897fba5cc` and ROM SHA-256
`60549064C516C90AB9D682C9E679C8CF1AB208A825FE1D0E11EA0BED9030C416`.
It applied the Duct speed patch with zero warnings, exported the map,
and reached a clean editor exit. Stock v160.8 verified the bytes of all
five assets and the patched speed of 7.5. The exported map matched the
earlier SHA-256 and the input map stayed byte-identical. The follow-up
also rendered the PNG and decoded both audio files again. Audible console
playback remains pending.

The [combined New 3DS asset replay](https://github.com/levkeveli/Min3DStry/actions/runs/47662332734)
used revision `d7f750430c9cbed3b073aa89bbf3418cd607f324` and ROM SHA-256
`667E615699620244A99A207AAEA0F67314EEDA10784C3E86BD6E19DB41384E2E`.
The bottom-screen sprite preview retained the 128×64 image and both audio
previews decoded 4,096 stereo frames at 44.1 kHz. The sprite ZIP contained
only the original PNG, the bundle clipboard matched the source bytes,
and the editor exited cleanly after exporting. Stock v160.8 reopened the
map, matched all five asset files, verified Duct speed 7.5, and confirmed
that the protected liquid flag stayed unchanged.
Map SHA-256 `8AB580BB88E7A9321F03533B76AF8834BE63968C3A215EE6418C00F3AF8099C7`.
Sprite ZIP SHA-256 `3C62C4F008586A3D6D216520CD5ABB7D8D2591C9CD7872F61759AE4A5337B232`.
Clipboard SHA-256 `068661F61FE0F79537E5DD0A6E4C8F8707D8B37A06364BDB3BA4D0A7A3055FC2`.

![A stock-format sprite asset preview on the bottom editor screen](evidence/native-editor-tools/map-asset-sprite.png)

The editor host reference verified a patch changing Duct speed to 7.5
and the first Dagger weapon's stock shoot pattern to three shots. Removing
the patch restored both original values. Stock Java v160.8
reopened the exported map, matched the original text, applied the same
value, and restored the original setting when the patch was unloaded.
The ZIP host test checked all six folder types, confirmed that duplicate
entries and unconfirmed overwrite preserve existing data, and compared the
exact bytes in both archives. The editor then entered stock Sandbox with
the Duct patch and bundle, returned to the draft, and verified their order
and bytes in both states. Clearing the assets restored the Duct's original
speed. The stock v160.8 process also reopened the ZIP-authored map.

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

The [combined New 3DS chooser replay](https://github.com/levkeveli/Min3DStry/actions/runs/47546000189)
used runtime revision `88108ffd735eb63367880dcd16d8da42159fe120` and ROM SHA-256
`d1a6330d1f81a5216f5063d62d69e1cb5cb6ca456224781c9cc7e9e90ca5376b`.
Button navigation opened bundled Ancient Caldera and returned to the title.
The SD browser opened `maps/imports/Glacier-SD.msav`. Export wrote
`maps/Edited-1.msav`, and Exit editor returned to the title. Stock Java v160.8
reopened the export with the changed floor and original metadata. The
nested SD input remained byte-identical. Physical verification is pending.

The [combined ARM11 artifact](https://github.com/levkeveli/Min3DStry/actions/runs/47575657280)
repeated the editor-picker replay. New 3DS Azahar opened bundled Caldera
and returned to the title, then browsed to `maps/imports/Glacier-SD.msav`.
It exported the edited Glacier as `Edited-1.msav` and returned to the title
again. Stock Java reopened the exported tile, and the imported file stayed
byte-for-byte identical to the source fixture.

![Bundled maps and the Import File option on the New 3DS touch screen](evidence/native-editor-picker/map-list.png)

## Native tools and history

Use `--native-tools` to choose the stock Line
tool and Orthogonal mode by touch, set the line endpoints with buttons, and
check that the stock Java reader finds the orthogonal line in the export.
The host fixture checks that the Reset 1x header sits outside the editable
canvas and that the first pixel row below the header still picks a tile.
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

The [combined chooser and editor build](https://github.com/levkeveli/Min3DStry/actions/runs/47546000189)
also imported Glacier through the nested SD picker before entering the
overview. View kept the canvas at 0.5× and centered it at (82, 128).
The next visit retained 1.5× overview zoom. One A press applied the
staged line, and Reset returned the canvas to 1×. Stock Java reopened
the export and verified the orthogonal line from (75, 125) to (81, 125)
and the unchanged off-axis tile at (81, 128).

![The edited Glacier world above and the independent map overview below](evidence/native-editor-tools/editor-overview.png)

The [New 3DS editor-tools build](https://github.com/levkeveli/Min3DStry/actions/runs/47424046965)
used revision `0d3cb85510adbb9aa55916e094d2541b77f50c1a` and ROM SHA-256
`ee6ff91fa105a214502bbae9ad73e5e4fa963b8737a11add7f11561441ae349c`. The
stock Java v160.8 reader reopened the edited Glacier map with the line
painted from (75, 125) to (80, 125), the off-axis endpoint unchanged,
and the entered author preserved. The native session also logged
canceling the discard prompt before exporting and then exiting.

![The bottom screen shows the staged orthogonal editor line above the editor controls](evidence/native-editor-tools/orthogonal-line-preview.png)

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

The grouped JVM editor reference also passed on main at `d73a0171`
with these changes applied. It exercised the stock modes, pencil drag
and undo, independent overview zoom, and a staged line surviving overview
navigation. It reopened the exported Glacier map at its original 150×250
dimensions.

## World Processors

Use Map metadata → World processors to search or add a processor and open
its actions. A or a row tap selects a processor. Rename opens the shared
keyboard. Choose icon shows the stock UI icon art and visible content
sprites. Choose None to clear the icon. Edit program opens the stock logic
editor with the current program and links. Delete requires confirmation, and B
or Back cancels. D-pad and the footer move through pages.

The grouped JVM fixture verifies button and touch selection, rename cancel
and acceptance, icon selection and clearing, and canceled and confirmed
deletion. It exports a new map through the stock map writer and reopens it
with the name, icon code, edited program, and original links. Unmodified
PC Java v160.8 independently reopened the new 16×16 fixture and verified
the name, stock icon code 59475, and program. Pass a third output filename
to the stock editor JVM task to preserve this processor fixture for readback.
The fixture also checks placement on the first available tile and rejects
a full map.

The [ARM11 replay](https://github.com/levkeveli/Min3DStry/actions/runs/47548606288)
used revision `56f90fa697ca6b5c857a828cc8e103de76200079` and ROM SHA-256
`2ca9be82b9a4bc5c56fa717a0b58e5d018383dbfafb05f6bc4125ce8872e7a09`.
New 3DS Azahar opened a blank 200×200 map, added and renamed a World
Processor, rendered the original icons and selected stock icon 59475.
It applied a program through the shared logic editor, canceled deletion,
and exported the map. Unmodified Java v160.8 reopened the export and
verified the name, icon code, and exact program bytes.

![The stock glyphs in the World Processor icon picker on the lower screen](evidence/native-editor-world-processors/processor-icons.png)

Run the editor verifier with `--native-world-processors` to reproduce the
native icon and export checks.

The grouped JVM reference passed again on the updated editor chooser
and overview stack. It verified stock tile placement, icon selection,
program edits with preserved links, confirmed deletion and map export.


The editor Tools options also toggle Grid, Show Floor, Show Terrain and
Show Blocks. Floor, terrain and placed buildings are independently visible
on both world views. The grid and map guides stay on the touch screen and
track its canvas through zoom and panning. These options affect display only
and leave map tiles, saved metadata and undo history intact.
Pass `--native-display` to capture the bottom grid at 1× and 2× with the
floor, terrain and buildings hidden.

The [New 3DS display build](https://github.com/levkeveli/Min3DStry/actions/runs/47445417402)
used revision `0725e0a3` with ROM SHA-256
`3044304993F1D56E0BFF489E300D784478E00B0CEA8414A9706F7FCC24E6341F`.
The replay toggled floor, terrain and buildings independently and sampled
repeated vertical and horizontal tile lines at 16 and 32 pixels per tile
on the lower screen. The upper screen remained clear when all three
world layers were hidden. Physical verification remains pending.

| 1× canvas | 2× canvas |
| --- | --- |
| ![Grid at sixteen pixels per tile](evidence/native-editor-tools/grid-1x.png) | ![Grid at thirty-two pixels per tile](evidence/native-editor-tools/grid-2x.png) |

## Embedded map sprites

The renderer hands the pinned data image packer native atlas pages. The
packer retains the original sprite names, generated-image precedence,
environment packing limits, and pixel processing. The handheld samples
these pages through the same tiled texture cache as the packaged atlas.
The editor uses the stock tinted block border for the team indicator.
Visible authored buildings with a map sprite also enter the stock
building draw pass.
World replacement restores the packaged regions and frees the map pages.
Returning from editor playtest resolves the palette selection against the
restored map content.

The host test `runStockEmbeddedAssetJvm` loads a stock v160.8 fixture,
checks the packed `dp-fixture` region, switches to the stock map, and
checks that the original region returns. Stock Java reopens its saved
map and checks the original image bytes. The New 3DS drawing and
stock-server world rotation replay are tracked in
[#1095](https://github.com/levkeveli/Min3DStry/issues/1095).

Create the visual fixture with `tools/stock_embedded_map_assets.py
--sprite-block` and the official v160.8 server JAR. Pass the generated
`embedded.msav` to `verify_stock_map_editor.py --native-map-sprite` to
compare the sprite's colors and orientation in the editor and playtest.
Pass the same file as `--sprite-map` to `verify_stock_live_rotation.py`
to view it on a stock-hosted map and check that it disappears when the
same connection moves to Ancient Caldera.
