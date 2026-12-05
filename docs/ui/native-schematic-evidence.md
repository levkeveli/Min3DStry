# Native schematic workflow

Press Y in BUILD or tap Schematics to open the stock SD-card library. Use Search and browse the paged list. Tap a saved schematic or press X for details. Press A on its library entry to open World with the placement preview. Requirements shows stock item costs and shortages. Place preview switches to WORLD with an uncommitted schematic. The library retains its search and focus when you return.

In WORLD, open More tools and choose Copy area. Set the first corner with A, move the cursor, and press A again to review. A stylus drag stages both corners and the Review copy button opens the same result. Save schematic writes the original .msch format to the SD card. The save action asks before replacing an existing named entry. The library can import and export stock schematic text through the existing clipboard.txt file in the schematic directory.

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
