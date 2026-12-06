# Native Plan Queue cross-play replay

The New 3DS Azahar client from [ARM11 build 47419631564](https://github.com/levkeveli/Min3DStry/actions/runs/47419631564)
connected to the unmodified Mindustry v160.8 PC server. The runtime revision was
`9ca851846e3d6a57f6ad05a49f59fc5dd57c8065`, and the ROM SHA-256 was
`3b0ecfe65f59d6017cc9202f0741a71070f75805aa365a7e02da39ecc282f4c5`.

The client paused its builder and submitted a conveyor at Glacier tile
(86, 26). The PC server saw the paused flag, kept the plan and confirmed
the tile was still empty. Cancel last removed that exact pending stroke
from the server queue. Submitting it again while paused preserved it
again. Resuming built the conveyor in the stock server world, and the
client left the match cleanly.

![Plan Queue with Builder paused and Resume visible on the bottom screen](evidence/native-plan-queue/live-queue-paused.png)

Run the replay with the corresponding ARM11 ROM and stock server JAR.

```sh
python3 tools/verify_stock_paused_queue.py --rom <rom> \
  --server <server-release.jar> --output <directory>
```

## Rebuild and derelict repair

The New 3DS Azahar client from [ARM11 build 47425249681](https://github.com/levkeveli/Min3DStry/actions/runs/47425249681)
ran revision `770a0b12418bdb5756c1883910e741f97ac9cbf7` with ROM SHA-256
`ACEF6BDA378C9ABF31615CE7B78560D38982F99AE133D892A313D6DFBA766170`.
An unmodified v160.8 Java server created a real destruction record for a
Lead sorter at (85, 25) and a derelict conveyor facing rotation 2 at (87, 27).
The fixture gave the allied core 500 copper and 500 lead before the client joined.

The client staged one area and submitted two plans. The server confirmed an
allied sorter with its Lead filter restored and an allied conveyor still at
rotation 2. The builder queue was empty after completion, and the allied core
held 498 copper and 498 lead. The grouped JVM fixture also covers exclusion
of deleted ghosts and the derelict repair rule toggle.

![Two stock rebuild plans staged on the bottom screen](evidence/native-plan-queue/live-rebuild-staged.png)

Run the focused replay with `--rebuild-only`, the corresponding ARM11 ROM and
the stock server JAR. Physical New 3DS verification remains pending.

## Merged World Tools replay

The [post-merge ARM11 package](https://github.com/levkeveli/Min3DStry/actions/runs/47643310261)
at revision `0acb23a98dc3300da733a6b7114ab26a12560e35` ran in Windows
New 3DS Azahar against the unmodified Mindustry v160.8 server. Plan queue
is on the primary World Tools page. The server retained the staged
Conveyor while paused, removed that exact stroke, retained a replacement
stroke, and built the replacement after Resume.

More tools opened Rebuild area. The server verified that the rebuilt
Sorter kept its Lead filter and the derelict Conveyor kept rotation 2.
The grouped replay reached the live Session menu after the stock readback.
A second replay on the same ROM used the Session Disconnect action and
confirmed the stock server closed the connection cleanly.
[Stock server readback and exact ROM hash](evidence/native-plan-queue/main-world-tools-readback.txt).

![Two rebuild plans staged on the merged New 3DS World Tools layout](evidence/native-plan-queue/main-world-tools-rebuild.png)
