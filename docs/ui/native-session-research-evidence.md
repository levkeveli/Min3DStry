# Native Session research evidence

Both offline replays used Azahar in New 3DS mode with [ARM11 build 47402877357](https://github.com/levkeveli/Min3DStry/actions/runs/47402877357), runtime revision 3b2d33dd and ROM SHA-256 07df235427fab2065400219070974b4ee662d022f9001c28cdff4f4b4b10addd.

The Serpulo replay contributed three of five copper to Conveyor research. The Erekir replay completed Duct research for four beryllium. Both replays returned from Research to gameplay. The unmodified Mindustry v160.8 PC server reopened the sector saves and settings and verified the inventory and research progress.

| Serpulo partial research | Erekir completed research |
| --- | --- |
| ![Conveyor research at three of five copper](evidence/native-session-research/serpulo-research.png) | ![Duct research completed at four of four beryllium](evidence/native-session-research/erekir-research.png) |

Run tools/verify_upstream_campaign_research.py with --native-session, the ARM11 ROM, fixtures and the stock server JAR. This evidence is from the emulator.

The grouped JVM reference also passed after integrating the research menu
with main at `d73a0171`. It checked the Session entry and return, partial
contribution across two Serpulo cores, a save request, an empty-stock retry,
and preserved research focus when opening the Core Database.
The fixture also verified that a stock client connection cannot spend the
campaign inventory and that a stock host can contribute from the same panel.

The legacy replay remains available through its explicit SD controls override.
The [combined ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47575657280)
at `b5f2669c` opened the original Serpulo research tree from the legacy
pause menu and contributed three copper. Stock Java v160.8 reopened the
save and settings and verified the inventory and research result. Normal
native Session uses the bottom-screen panel above.
