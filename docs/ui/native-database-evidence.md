# Native Session Core Database

[ARM11 build 47396109759](https://github.com/levkeveli/Min3DStry/actions/runs/47396109759) compiled runtime revision `be80100913d228c1b03689094b01a110d9be9269`. Both New 3DS Azahar replays used ROM SHA-256 `3afc01128948f8f8883f4e15dc49642fcbeb00ab7823ebb9861630176f6081fd`.

Each replay opened Session and selected Core database, opened the bottom keyboard with X, typed `copper` by stylus, and opened the stock Copper details with A. The Serpulo tab returned Copper, Copper Wall and Large Copper Wall. The Copper detail view reported eleven stock rows. Back returned to the filtered list, Session and gameplay.

Ground Zero paused inside Session and resumed on exit. In a live Glacier match with the unmodified v160.8 PC server, the Session stayed live throughout. The server recorded the client connection before the database opened.

| Offline keyboard | Offline filtered list | Live Copper details |
| --- | --- | --- |
| ![Bottom keyboard with Ground Zero visible above](evidence/native-core-database/offline-database-keyboard.png) | ![Three results for copper on Serpulo](evidence/native-core-database/offline-database-search.png) | ![Copper details below the live Glacier match](evidence/native-core-database/live-database-copper.png) |

Run `python3 tools/verify_native_session_database.py --rom <rom> --output <directory>` to reproduce offline. Pass `--server <server-release.jar>` for the live replay. Physical New 3DS verification remains pending.


## Current Session integration

The [New 3DS ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47531551438)
used runtime revision `d3e889ba7867d335885c5e578dc643320c150bb3` and ROM SHA-256
`ea11225100b3e30cd20c40aac4e89bcad5de5f397b6d4e1f7c3469e8eb984648`.
In a live Glacier session, the replay opened Core Database, captured
its keyboard, filtered to three Copper results, opened the item detail
with eleven rows, and returned to unpaused gameplay.

![Current live Session shared keyboard](evidence/native-core-database/current-live-keyboard.png)


## Title route

In native UI mode, **Database → Core Database** on the title opens the
same lower-screen catalog and keyboard as Session. Browse or search,
open an item's stock details, then press B to return through the catalog.
Use `--title` with the database replay to verify the title route.
