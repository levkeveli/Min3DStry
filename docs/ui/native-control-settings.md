# Native controls settings

Open START, then Controls in either an offline or live session. D-pad and A
activate the labelled rows. The stylus can activate the same rows. The page
stores the preset, camera pan dead zone and cursor repeat in the existing
settings file. Restore defaults resets the preset, tuning, and face-button
mappings.

Standard keeps Circle Pad movement and the usual face-button actions.
Left-handed stylus mode gives X, B, Y and A to up, down, left and right
movement in World. These are digital directions. Circle Pad analog movement
continues when no digital movement key is held. Use the stylus for labelled
World actions and tabs. World Tools → More tools → Inspect here opens the
cursor's details while keeping the active tool and draft. The D-pad still
moves the separate world cursor.

Build, Status, and the map use their configured face-button roles. Modal
panels use ordinary face-button navigation.
A button held across a role change must be released before it can perform
the new action. For example, A held while opening a panel cannot confirm a
row, and A held when closing it cannot move the player.

The offline and multiplayer native input packets use different fields for
face buttons. The host fixture checks both layouts for World button
ownership, Standard bindings, and positive Y for north. The replay uses the
stock server to check that the player moves east, north and south in order.

The pan dead zone applies to the C-stick camera. The repeat setting changes
held D-pad cursor timing while keeping a single-tile initial press.

From Controls → Button bindings, choose World, Build, Map, or Status.
A or touch cycles the physical face button for a logical action. If that
button is already assigned, the two actions swap. For example, moving Build
Details from X to Y assigns Schematics to X. The active view displays the
changed binding, and the setting is stored on the SD card.

Restore this context resets the selected view. The physical SELECT and
shoulder zoom chord and the left-handed preset's digital movement keep
their assigned roles.

The [New 3DS binding replay](https://github.com/levkeveli/Min3DStry/actions/runs/47516031252)
used revision `32ee219d68d8fcd004d4b8a88454fc37851d9ddb` and ROM SHA-256
`9F9242BDCBE066A75F3D3F05864548DDD944174A2264FE7BFFCA3D3D2865D66C`.
In a live match with unmodified Mindustry v160.8, physical Y opened Build
Details after the swap, while Y still opened Map Options in the map view.
Use `tools/verify_native_linked_camera.py --bindings-only` to reproduce.
Physical hand comfort still requires a New 3DS check.

![Live Build screen showing the swapped Y Details and X Schematics hints](evidence/native-controls/remapped-build.png)

### Integrated editor controls replay

The [combined ARM11 artifact](https://github.com/levkeveli/Min3DStry/actions/runs/47570031099)
used revision `93c4950acd6ec070ff56f61fd2e52657c45f1001` and ROM SHA-256
`df53b3ed6fdd8ffb1e98d42b37e079987e584486aff732c8350e9cc67a239d92`.
The live Build replay repeated the Y Details and Y Map Options checks.
In the standalone Glacier editor, the replay swapped Undo to Y and Redo
to X, restored the original floor with Y, applied the edit again with X,
and reopened the exported map in stock Java. The editor code is staged
with the overview and map settings integration under
[#1013](https://github.com/levkeveli/Min3DStry/issues/1013).

![Standalone editor screen showing the swapped Y Undo and X Redo actions](evidence/native-controls/editor-bindings.png)

## Left-handed preset replay

Run the replay against the stock Java server.

~~~sh
python3 tools/verify_native_session_menu.py --native-controls --rom <rom> --server <server-release.jar> --output <directory>
~~~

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
