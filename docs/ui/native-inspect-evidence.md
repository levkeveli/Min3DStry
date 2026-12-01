# Native World Inspect

In the experimental linked World view, place the cursor over a tile and press X. The Inspect footer opens the same drawer from the Inspect tool. Both open a bottom-screen drawer with tile coordinates, discovered terrain and ore, and the visible building's name, team and health. B and the Back bar return to the current World tool. Tab switching is disabled while the drawer is open.

A or the Mine row targets the selected ore through the stock unit mining field. The same row stops mining that tile. The live client transmits the selected tile through its existing v160.8 snapshot field. The drawer shows why mining is unavailable when the unit is out of range, cannot carry the ore, or has no vision of the tile.

The stock Glacier JVM fixture in the upstream runtime tests checks tile and building data, touch Mine, A to stop, range and carrying restrictions, missing fog discovery, the stock multiplayer snapshot, and both Back inputs. The grouped New 3DS replay exercises opening the drawer from both inputs and captures the bottom panel.

Full content information, selection of units, recipe picking with configuration, inventory and payload controls, possession, pings, rotation and configuration remain part of the [native UI specification](native-controls-and-ui.md).
