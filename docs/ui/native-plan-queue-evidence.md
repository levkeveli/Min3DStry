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

The grouped JVM fixture verifies Rebuild area using the stock destruction
event and checks eligibility for derelict repair. Rebuild area still needs
an emulator replay. Physical New 3DS verification remains pending.
