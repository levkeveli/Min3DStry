# Native Session Core Database

[ARM11 build 47396109759](https://github.com/levkeveli/Min3DStry/actions/runs/47396109759) compiled runtime revision `be80100913d228c1b03689094b01a110d9be9269`. Both New 3DS Azahar replays used ROM SHA-256 `3afc01128948f8f8883f4e15dc49642fcbeb00ab7823ebb9861630176f6081fd`.

Each replay opened Session and selected Core database, opened the bottom keyboard with X, typed `copper` by stylus, and opened the stock Copper details with A. The Serpulo tab returned Copper, Copper Wall and Large Copper Wall. The Copper detail view reported eleven stock rows. Back returned to the filtered list, Session and gameplay.

Ground Zero paused inside Session and resumed on exit. In a live Glacier match with the unmodified v160.8 PC server, the Session stayed live throughout. The server recorded the client connection before the database opened.

| Offline keyboard | Offline filtered list | Live Copper details |
| --- | --- | --- |
| ![Bottom keyboard with Ground Zero visible above](evidence/native-core-database/offline-database-keyboard.png) | ![Three results for copper on Serpulo](evidence/native-core-database/offline-database-search.png) | ![Copper details below the live Glacier match](evidence/native-core-database/live-database-copper.png) |

Run `python3 tools/verify_native_session_database.py --rom <rom> --output <directory>` to reproduce offline. Pass `--server <server-release.jar>` for the live replay. Physical New 3DS verification remains pending.
