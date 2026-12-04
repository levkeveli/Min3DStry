# Native Camera replay

The [combined Pilot and Camera ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47427708296) compiled revision `d836a314706f0ab75d28efc588f716a04a573012`. Both New 3DS Azahar replays used ROM SHA-256 `D6A3C51731DD7ABA8107B3DA9DE0B68CC12860D3110A2D8F2E574F27D0060929`. The live replay joined Glacier on the unmodified Mindustry v160.8 Java server.

Both replays used the bottom Camera menu to zoom to 0.5× and 0.25×, centre on the core, reset to 1×, follow the player, zoom to 2×, and reset to 1× again. The 0.25×, 0.5× and 2× world spans were 80 by 48, 40 by 24 and 10 by 6 tiles respectively. The staged conveyor draft held the same coordinates across all seven actions in each mode. Neither replay submitted the draft.

| Live Glacier at 0.25× | Live Glacier at 2× |
| --- | --- |
| ![Wide world view and bottom Camera menu](evidence/native-camera/live-0.25x.png) | ![Close world view and bottom Camera menu](evidence/native-camera/live-2.0x.png) |

Run `python3 tools/verify_native_linked_camera.py --pilot-camera-only --rom <rom> --output <directory>` and add `--server <server-release.jar>` for the live run. These captures cover the menu and staged draft. Physical New 3DS acceptance remains pending.

The persistence replay launched offline at 1× with a fresh virtual SD card, selected 0.25× with SELECT+L, and closed Azahar. A new Azahar process used the same card to join the stock server. Its first world frame was already at 0.25×. Reproduce with `--zoom-persistence-only --server <server-release.jar>` and a fresh output directory.

World Tools reopens on its first page. Pilot fire stays inactive in the map and Session, and leaving the Pilot weapon route releases boost. The grouped replay checks for fire leaking into either panel and verifies that Camera still preserves the staged build.
