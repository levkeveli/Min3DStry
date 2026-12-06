# Native schematic workflow

Press Y in BUILD or tap Schematics to open the stock SD-card library. Use Search and browse the paged list. Tap a saved schematic or press X for details. Press A on its library entry to open World with the placement preview. Requirements shows stock item costs and shortages. Place preview switches to WORLD with an uncommitted schematic. The library retains its search and focus when you return.

In WORLD, open Tools and choose Copy area. Set the first corner with A, move the cursor, and press A again to review. A stylus drag stages both corners and the Review copy button opens the same result. Save schematic writes the original .msch format to the SD card. The save action asks before replacing an existing named entry. The library can import and export stock schematic text through the existing clipboard.txt file in the schematic directory.

During placement, touch or D-pad repositions the stock preview. L/R and the footer rotate it. Tools opens both mirror directions. Rotation and reflection use the original placement pivot and configuration transforms. A or Place submits valid plans to the existing queue, preserving the rules for hidden or locked content and overlapping plans.

The stock Glacier host fixture copies a linked bridge pair, reads the saved file through the original schematic reader, exports and reimports the original Base64 format, checks that selecting a preview cannot queue it, and verifies the relative bridge configuration after rotation and reflection. It also checks that disabled schematics cannot be submitted.

The [New 3DS live schematic replay](https://github.com/levkeveli/Min3DStry/actions/runs/47515279574) used revision `2c2abe5c87c8af08f6da164c772bc1336d403d97` and ROM SHA-256 `B76C977FCF643E057F1A103960BB0F9C20383389360BAF64AF05BCC3494F9238`. The client opened the SD library from BUILD, previewed the stock schematic, then rotated and placed it on an unmodified Mindustry v160.8 server. The server verified all three new buildings, the rotated bridge link, and the sorter's Lead configuration. Use `tools/verify_stock_schematics.py --native-live` to reproduce.

![New 3DS showing the stock schematic library below the live match](evidence/native-schematics/live-library.png)

![New 3DS schematic placement preview on the lower screen before submission](evidence/native-schematics/live-placement.png)

Live sessions initialise the schematic directory under the same SD data
directory used by the offline browser. The corrected replay checks that
opening and previewing a saved entry creates no plans before placement
is confirmed.

Edit metadata stages the name, description and tags. Apply writes them to the original file, retaining the schematic's dimensions, stock block IDs and configuration. Back asks before discarding changed fields. Delete requires confirmation and removes the selected library file.

Choose Import .msch file or press Y while browsing the library to open the SD-card picker. Export .msch file is in the saved schematic details. The picker starts in the port's data folder, allows navigation to the SD root, and lists folders and files with the original extension. Save as opens the system keyboard. Selecting an existing file asks before overwriting it. Success or cancellation returns to the prior library or details view.

The host fixture also tests staged metadata, cancellation, directory traversal, extension filtering, overwrite and delete confirmations, and reading the exported .msch with the pinned stock parser. The full acceptance requirements remain in the [native controls specification](native-controls-and-ui.md).

The native SD import creates the schematic library on the first successful
import. The stock JVM fixture starts with the library directory absent and
reopens the first imported file with the original schematic reader.

## First import from a fresh SD card

The [unified ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47584427483)
used revision `31d72c14b3c655763b07b05ca6f64638417e559f` and ROM SHA-256
`18527b477e69085be6e04baee083c820a5df32456400ef32c7ee748b66dc5f07`.
New 3DS Azahar joined unmodified Mindustry v160.8, opened the empty Build
schematic library and imported `00-exchange/nested/factory.msch`. The source
file stayed byte-identical. The first import created `schematics/Schematic-1.msch`
and removed the source Workshop identifier as stock import does.

Back preserved the existing `delivery.msch` at the overwrite prompt.
Confirm replaced it, and re-import wrote `schematics/Schematic-2.msch`.
Stock Java reopened the first import, export and re-import and checked
all three tiles, the relative bridge link, the Lead sorter, the name,
description and label. All three files had SHA-256
`f26ae9ceb46aa9711461dd7a159b0917de3da5c8567002391681df799d1686a3`.
The client queued no builds and the stock server observed a clean disconnect.

![The lower-screen overwrite prompt with Back selected](evidence/native-schematics/sd-overwrite-prompt.png)

Reproduce with `tools/verify_stock_schematics.py --native-files` using the
verified ARM11 ROM and stock v160.8 server JAR.

## Build clipboard round-trip

On the same ARM11 ROM, New 3DS Azahar imported text produced by stock v160.8
from the native Build library. Canceling kept the original text. Confirming
export replaced it, and re-import produced a byte-identical .msch file.
Unmodified v160.8 decoded the export and verified the relative bridge link,
Lead sorter, name, description and tag. The client queued no construction
and disconnected cleanly. [Replay and readback](evidence/native-schematics/clipboard-readback.txt).

![The native Build clipboard overwrite prompt below the live world](evidence/native-schematics/clipboard-overwrite.png)

Reproduce with `tools/verify_stock_schematics.py --native-clipboard`.

## Search, metadata and delete

New 3DS Azahar opened a library containing two files made by stock
Mindustry v160.8. Searching for h selected Other. The first name draft
was discarded with the original file intact. The second draft saved
Othera and the tag sparea. Stock Java reopened the edited copy and
confirmed its stock three-block layout, relative bridge link, Lead
filter, and original description.

Canceling the first Delete left the saved file intact. Confirming the
second deleted only Othera. The other schematic stayed byte-for-byte
identical and the client disconnected cleanly.

Reproduce with `tools/verify_stock_schematics.py --native-metadata`,
the [matching ARM11 package](https://github.com/levkeveli/Min3DStry/actions/runs/47594830222)
and the stock v160.8 server JAR. [Stock readback](evidence/native-schematics/metadata-readback.txt).

![Deletion confirmation for the saved Othera schematic on the lower screen](evidence/native-schematics/metadata-delete-confirmation.png)

## Horizontal and vertical mirroring

New 3DS Azahar placed the same asymmetric bridge-and-Sorter schematic
twice on the unmodified v160.8 server. The horizontal reflection put the
sending bridge at (86, 29), linked to (84, 29). The second placement
restored the horizontal orientation, rotated the preview and reflected
it vertically. The sending bridge at (86, 24) linked to (86, 22).

The first placement used A. The second used the touch Place footer.
The stock server checked both links and both Lead filters, and the
client disconnected cleanly. Run `tools/verify_stock_schematics.py --native-mirrors`
with the [matching ARM11 package](https://github.com/levkeveli/Min3DStry/actions/runs/47594830222)
and the stock server JAR. [Stock readback](evidence/native-schematics/mirror-readback.txt).

![Both reflected bridge layouts in the linked World](evidence/native-schematics/mirror-world.png)
