# Native Resources and construction HUD

The New 3DS Azahar replay of [ARM11 build 47395441470](https://github.com/levkeveli/Min3DStry/actions/runs/47395441470) used revision `255de85878f19e34a2a58792fc8e2d002849a594` and ROM SHA-256 `92f746c17ce2ff541a06b64ab6fff4da1046723d3590585a7abd21c21471d955`. The unmodified Mindustry v160.8 server saved and reopened the Glacier fixture with 500 copper, 310 lead and 125 graphite, totaling 935 items.

All three stocks appear in the bottom grid. The fourth position is blank. A staged conveyor preview left the construction strip hidden. Submitting the plan showed its single required material in the upper screen's lower-left corner. Stock build telemetry recorded completion at tile (86, 26) and the strip cleared. The grouped JVM test separately covered a stock three-material recipe, depletion in both displays, an active plan with all material counts at zero, a missing core and cancellation. The captures below predate the zero-count filter in the construction strip.

| Stocked Resources | Active conveyor construction | Construction completed |
| --- | --- | --- |
| ![Three stocked resource sprites](evidence/native-resources/stocked-resources.png) | ![Copper count in the upper-screen construction HUD](evidence/native-resources/construction-active.png) | ![Construction HUD cleared after completion](evidence/native-resources/construction-finished.png) |

Run `python3 tools/verify_native_construction_resources.py --rom <rom> --server <server-release.jar> --output <directory>` to reproduce. Physical New 3DS acceptance remains pending.
