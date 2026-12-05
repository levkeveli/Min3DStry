# Native START menu on New 3DS

The offline and live Azahar replays used [ARM11 build 47425660336](https://github.com/levkeveli/Min3DStry/actions/runs/47425660336),
runtime revision `4881f6d23ee30f42164864da94dffe8036bbc8f2` and ROM SHA-256
`e8a129187cac44d6374457016e9674186566404e28373e80dcab875cfa0f9ead`.

| Offline | Unmodified Mindustry v160.8 PC server |
| --- | --- |
| ![The offline Session menu pauses gameplay on the lower screen](evidence/native-start-menu/offline-session.png) | ![The live Session menu keeps multiplayer running](evidence/native-start-menu/live-session.png) |

START paused the local world, the Save game row performed a real save,
and Back resumed gameplay. In the live match the stock PC server remained
unpaused with the New 3DS client connected. Its simulation advanced from
tick 3423 to 4152 while the Session menu remained open. Both replays canceled
the first exit prompt and then confirmed the exit. The live client left
the match after the second confirmation.

Run `python3 tools/verify_native_session_menu.py --rom <rom> --output <directory>`
to reproduce the offline check. Add `--server <server-release.jar>` and use a
fresh output directory for the stock-server check. Physical verification
remains pending.
