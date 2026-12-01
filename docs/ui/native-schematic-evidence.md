# Native schematic workflow

Press Y in BUILD or tap Schematics to open the stock SD-card library. Use Search and browse the paged list. Tap a saved schematic or press X for details. Press A on its library entry to open World with the placement preview. Requirements shows stock item costs and shortages. Place preview switches to WORLD with an uncommitted schematic. The library retains its search and focus when you return.

In WORLD, open More tools and choose Copy area. Set the first corner with A, move the cursor, and press A again to review. A stylus drag stages both corners and the Review copy button opens the same result. Save schematic writes the original .msch format to the SD card. The save action asks before replacing an existing named entry. The library can import and export stock schematic text through the existing clipboard.txt file in the schematic directory.

During placement, touch or D-pad repositions the stock preview. L/R and the footer rotate it. Tools opens both mirror directions. Rotation and reflection use the original placement pivot and configuration transforms. A or Place submits valid plans to the existing queue, preserving the rules for hidden or locked content and overlapping plans.

The stock Glacier host fixture copies a linked bridge pair, reads the saved file through the original schematic reader, exports and reimports the original Base64 format, checks that selecting a preview cannot queue it, and verifies the relative bridge configuration after rotation and reflection. It also checks that disabled schematics cannot be submitted. The grouped New 3DS replay opens the library from BUILD. Native capture and physical performance verification remain pending.

Edit metadata stages the name, description and tags. Apply writes them to the original file, retaining the schematic's dimensions, stock block IDs and configuration. Back asks before discarding changed fields. Delete requires confirmation and removes the selected library file.

Choose Import .msch file or press Y while browsing the library to open the SD-card picker. Export .msch file is in the saved schematic details. The picker starts in the port's data folder, allows navigation to the SD root, and lists folders and files with the original extension. Save as opens the system keyboard. Selecting an existing file asks before overwriting it. Success or cancellation returns to the prior library or details view.

The host fixture also tests staged metadata, cancellation, directory traversal, extension filtering, overwrite and delete confirmations, and reading the exported .msch with the pinned stock parser. The full acceptance requirements remain in the [native controls specification](native-controls-and-ui.md).
