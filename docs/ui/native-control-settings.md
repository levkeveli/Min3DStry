# Native controls settings

Open START, then Controls in either an offline or live session. D-pad and A
activate the labelled rows. The stylus can activate the same rows. The page
stores the preset, camera pan dead zone and cursor repeat in the existing
settings file. Restore defaults returns all three options to their original
values.

Standard keeps Circle Pad movement and the usual face-button actions.
Left-handed stylus mode gives X, B, Y and A to up, down, left and right
movement in World. These are digital directions. Circle Pad analog movement
continues when no digital movement key is held. Use the stylus for labelled
World actions and tabs. World Tools → More tools → Inspect here opens the
cursor's details while keeping the active tool and draft. The D-pad still
moves the separate world cursor.

Build, Status, the map and modal panels keep their normal face-button roles.
A button held across a role change must be released before it can perform
the new action. For example, A held while opening a panel cannot confirm a
row, and A held when closing it cannot move the player.

The offline and multiplayer native input packets use different fields for
face buttons. The host fixture checks both layouts for World button
ownership, Standard bindings, and positive Y for north. The replay uses the
stock server to check that the player moves east, north and south in order.

The pan dead zone applies to the C-stick camera. The repeat setting changes
held D-pad cursor timing while keeping a single-tile initial press. Custom
per-action assignments and a complete audit of the touch paths are still
pending. Native sizes and physical hand comfort require a New 3DS check.

Replay the Controls page and face-button movement against the stock v160.8
server with the New 3DS build.

```sh
python3 tools/verify_native_session_menu.py --native-controls \
  --rom upstream-probe.3dsx --server server-release.jar --output controls-evidence
```

## New 3DS replay

[ARM11 build 47544637322](https://github.com/levkeveli/Min3DStry/actions/runs/47544637322)
used revision `1bfefb0726f4851e89958170ed94c231413f5951` and ROM SHA-256
`fd03df4b4ffb20041bba3325e13866975e3e692eab4e37da76c5c95294bfeedb`.
In New 3DS Azahar, the replay enabled the preset with A in Controls. After
returning to World, a short A hold moved the player east. The unmodified
v160.8 server read back position (755.74, 208.11). A then acted as menu
confirm again in Session, and the client disconnected cleanly.

A second replay on the same ROM edited the stock world processor name.
The server received one rename, the canceled draft stayed local, and
the original program source was preserved.

[ARM11 build 47557540254](https://github.com/levkeveli/Min3DStry/actions/runs/47557540254)
used runtime revision `2ea3c1eb941d69123d974be5582ed36138a1a0c9`
and ROM SHA-256
`f9bbefdb6f11da46cf21a0e76f4350142bef90b7ab5d76bec0558a4169df0ab4`.
The stock v160.8 server recorded east, north and south movement in order
from A, X and B. A then confirmed the Session action and the client
disconnected cleanly. The capture below is from that run.

![Left-handed stylus preset in the lower-screen Controls menu](evidence/native-control-settings/left-handed-controls.png)
