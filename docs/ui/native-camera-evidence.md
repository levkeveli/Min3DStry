# Native Camera replay

The [combined Pilot and Camera ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47427708296) compiled revision `d836a314706f0ab75d28efc588f716a04a573012`. Both New 3DS Azahar replays used ROM SHA-256 `D6A3C51731DD7ABA8107B3DA9DE0B68CC12860D3110A2D8F2E574F27D0060929`. The live replay joined Glacier on the unmodified Mindustry v160.8 Java server.

Both replays used the bottom Camera menu to zoom to 0.5× and 0.25×, centre on the core, reset to 1×, follow the player, zoom to 2×, and reset to 1× again. The 0.25×, 0.5× and 2× world spans were 80 by 48, 40 by 24 and 10 by 6 tiles respectively. The staged conveyor draft held the same coordinates across all seven actions in each mode. Neither replay submitted the draft.

| Live Glacier at 0.25× | Live Glacier at 2× |
| --- | --- |
| ![Wide world view and bottom Camera menu](evidence/native-camera/live-0.25x.png) | ![Close world view and bottom Camera menu](evidence/native-camera/live-2.0x.png) |

Run `python3 tools/verify_native_linked_camera.py --pilot-camera-only --rom <rom> --output <directory>` and add `--server <server-release.jar>` for the live run. These captures cover the menu and staged draft. Physical New 3DS acceptance remains pending.

The persistence replay launched offline at 1× with a fresh virtual SD card, selected 0.25× with SELECT+L, and closed Azahar. A new Azahar process used the same card to join the stock server. Its first world frame was already at 0.25×. Reproduce with `--zoom-persistence-only --server <server-release.jar>` and a fresh output directory.

World Tools reopens on its first page. Pilot fire stays inactive in the map and Session, and leaving the Pilot weapon route releases boost. The grouped replay checks for fire leaking into either panel and verifies that Camera still preserves the staged build.

The [review-fix ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47438491961), revision `548b7ea7` and ROM SHA-256 `4789573CE668CE70A7B21C1BC3319FD27F6C467C08269D95B2DC43D867D50C56`, passed `--pilot-camera-only` offline and against the stock Java server. During each replay, Right Shoulder zoomed the overview, and opening and closing Session added no firing transitions. The same staged tile remained selected across all seven camera actions.

The same [Pilot and Camera build](https://github.com/levkeveli/Min3DStry/actions/runs/47427708296) opened a 32×24 save created in stock Java v160.8. At 0.25× it rendered the 80×48 span with outside-map background on both screens. Four outside taps left the cursor unchanged. The four corner taps selected (0, 0), (31, 0), (31, 23) and (0, 23), and D-pad Right then selected (1, 23). Run `--small-map-only --server <server-release.jar>` to reproduce the fixture and replay.

![A 32 by 24 stock map displayed at 0.25× on the two New 3DS screens](evidence/native-camera/small-map-at-quarter.png)

The [combined ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47575657280)
repeated the 32×24 replay at 0.25×. Both screens rendered the same
80×48-tile view. The four outside taps left the cursor unchanged, the four
inside taps selected the corners, and D-pad Right moved one tile.

![The combined ROM shows the complete small map and the same outside-map area on both screens](evidence/native-camera/combined-small-map-at-quarter.png)

The same ROM started offline at 1× and selected 0.5× and 0.25× with
SELECT+L. It then closed Azahar and reused the same virtual SD card in
a fresh stock-server session. The first displayed frame was already
at 0.25×. Both checks used ROM SHA-256
`4e7dc911db63f4c4e1da12f30a7df992c902ad4940e398ac443ad70f18e41fad`.

The [World Tools ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47593289362)
ran the updated first page in New 3DS Azahar. D-pad and A selected Pilot.
A tap selected Camera while a conveyor placement was staged. The replay
exercised 0.25x, 0.5x, 1x and 2x and verified the staged tile remained
(132, 55). Map and Session inputs produced no Pilot firing transitions.
[Exact run and markers](evidence/native-camera/world-tools-readback.txt).

![The eight primary World Tools below the running stock world](evidence/native-camera/world-tools-primary.png)
