# Native Resources and construction HUD

The New 3DS Azahar replay of [ARM11 build 47437371018](https://github.com/levkeveli/Min3DStry/actions/runs/47437371018) used revision `ae2e487ddb4a9f9ecd1c7593c9f5685d9586a644` and ROM SHA-256 `EC185F5692C760CAC7F8C690874D4504AC913E8425AF43F355082F1E943A047A`. The unmodified Mindustry v160.8 server prepared the Glacier fixture with 500 copper, 310 lead and 125 graphite.

All three stocks appear in the bottom grid. The fourth position is blank. A staged conveyor preview left the construction strip hidden. Submitting the plan showed its single required material in the upper screen's lower-left corner. Stock build telemetry recorded completion at tile (86, 26) and the strip cleared. This ROM includes zero-count filtering in both displays. The grouped JVM test separately exercised a stock three-material recipe, depletion in both displays, an active plan with all material counts at zero, a missing core and cancellation.

| Stocked Resources | Active conveyor construction | Construction completed |
| --- | --- | --- |
| ![Three stocked resource sprites](evidence/native-resources/stocked-resources.png) | ![Copper count in the upper-screen construction HUD](evidence/native-resources/construction-active.png) | ![Construction HUD cleared after completion](evidence/native-resources/construction-finished.png) |

Run `python3 tools/verify_native_construction_resources.py --rom <rom> --server <server-release.jar> --output <directory>` to reproduce. Physical New 3DS acceptance remains pending.

## Full stock inventory

The [integration ROM](https://github.com/levkeveli/Min3DStry/actions/runs/47601679315)
at revision `79835569f1c3d44b5877fa57b9dd442a9c87bb86` used ROM SHA-256
`8c46387c5dde0e2d14d076eea80ea23752768a5cc67e84e22aeb2170b54f8d9f`.
Unmodified v160.8 prepared Glacier with a unique positive count for every
stock item. New 3DS Azahar showed all 22 stock sprites and counts together,
with the final two grid positions empty. The image includes both native
screens at 400×480. Use `tools/verify_native_construction_resources.py
--all-items --rom <rom> --server <server-release.jar> --output <directory>`
to repeat the check.

![All 22 stocked item sprites and counts on the lower screen](evidence/native-resources/all-stocked-resources.png)

## Three-material construction strip

The same integration ROM selected the stock Kiln from Crafting. The
staged preview left the upper screen clear. While the unit built the Kiln,
the lower-left strip showed the remaining Copper, Graphite and Lead with
their stock sprites. The strip cleared when the stock build completed.
The fixture used a reduced stock build speed to capture the active strip.
[Build trace](evidence/native-resources/kiln-construction-readback.txt)

| Staged | Building | Complete |
| --- | --- | --- |
| ![Staged Kiln with no resource strip](evidence/native-resources/kiln-before.png) | ![Copper, Graphite and Lead while building](evidence/native-resources/kiln-active.png) | ![Finished Kiln with no resource strip](evidence/native-resources/kiln-finished.png) |

Run `tools/verify_native_construction_resources.py --kiln --rom <rom>
--server <server-release.jar> --output <directory>` to reproduce.

## Live zero-count filtering

The same ROM queued a Kiln on unmodified Mindustry v160.8 Java. During
construction, the stock server fixture set the allied core's lead to zero.
The New 3DS client removed the lead card and kept the copper and graphite
counts visible. Lead returned when the server restored it to 310. The
server confirmed the completed Kiln, and the client cleared the strip.
[Stock server and client trace](evidence/native-resources/live-kiln-depletion.txt)

| Lead depleted | Lead restored |
| --- | --- |
| ![Only copper and graphite remain in the upper strip](evidence/native-resources/construction-lead-zero.png) | ![Lead is visible again when stocked](evidence/native-resources/construction-lead-restored.png) |

Run `tools/verify_native_construction_resources.py --live-depletion --rom
<rom> --server <server-release.jar> --output <directory>` to reproduce.
