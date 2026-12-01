# Native World Inspect

In the experimental linked World view, place the cursor over a tile and press X. The Inspect footer opens the same drawer from the Inspect tool. Both open a bottom-screen drawer with tile coordinates, discovered terrain and ore, and the visible building's name, team and health. B and the Back bar return to the current World tool. Tab switching is disabled while the drawer is open.

A or the Mine row targets the selected ore through the stock unit mining field. The same row stops mining that tile. The live client transmits the selected tile through its existing v160.8 snapshot field. The drawer shows why mining is unavailable when the unit is out of range, cannot carry the ore, or has no vision of the tile.

D-pad Up/Down and A choose Mine or Pick recipe. The Pick recipe row also accepts a tap. Picking follows the v160.8 placement eyedropper, preferring the player's queued plan at the cursor over the visible building and respecting the recipe's research and environment restrictions. Place opens with the compatible configuration and waits for an explicit placement. Finish or cancel a staged draft before picking a different recipe.

D-pad Right or Next opens the Actions page. Choose Rotate left or Rotate right with D-pad/A or the corresponding row. These commands target a visible, interactable building only when its block supports stock in-place rotation. The live client requests rotation with the generated v160.8 call and updates the building on the server's reply. The active placement draft is preserved. B or Back returns to Inspect details first.

The stock Glacier JVM fixture in the upstream runtime tests checks tile and building data, touch Mine, A to stop, range and carrying restrictions, missing fog discovery, the stock multiplayer snapshot, both Back inputs, picking a sorter filter, pending-plan priority, and preservation of an existing draft. It also checks both rotation directions, the ownership check, the live request packet and dispatch of a stock rotation reply. The grouped New 3DS replay exercises opening the drawer from both inputs and captures the details and Actions pages.

Full content information, selection of units, inventory and payload controls, possession, pings and configuration remain part of the [native UI specification](native-controls-and-ui.md).
