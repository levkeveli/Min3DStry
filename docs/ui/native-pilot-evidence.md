# Native Pilot replay

The offline Glacier replay in New 3DS Azahar recorded four stock Alpha shots while a world contact was held. Releasing the stylus cleared shooting. The live Glacier replay against the unmodified Mindustry v160.8 server recorded the same start and stop transitions and intermittent visible effects during the held contact. The live trace did not identify projectile ownership or verify damage on the server.

The host reference exercised stock aim and boost handling, independent C-stick aim, contact ownership and release, and the stock multiplayer snapshot controls. The [Pilot ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47426655999) compiled revision `aead6f4e8b1815388d7dff584257e43e080147aa`. Its runtime files are unchanged in the rebased Pilot branch. The combined [Pilot and Camera ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47427708296) supplied the ROM for both replays. Its revision was `d836a314706f0ab75d28efc588f716a04a573012` and its ROM SHA-256 was `D6A3C51731DD7ABA8107B3DA9DE0B68CC12860D3110A2D8F2E574F27D0060929`.

Reproduce with `tools/verify_native_linked_camera.py --pilot-camera-only` on the combined revision. Add `--server` and the stock v160.8 server JAR for the live run. Physical New 3DS verification is pending.
