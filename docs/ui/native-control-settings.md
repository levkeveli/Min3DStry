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

The pan dead zone applies to the C-stick camera. The repeat setting changes
held D-pad cursor timing while keeping a single-tile initial press.

From Controls → Button bindings, choose World, Build, Map, or Status.
A or touch cycles the physical face button for a logical action. If that
button is already assigned, the two actions swap. For example, moving Build
Details from X to Y assigns Schematics to X. The active view displays the
changed binding, and the setting is stored on the SD card.

Restore this context resets the selected view. The physical SELECT and
shoulder zoom chord and the left-handed preset's digital movement keep
their assigned roles. Standalone editor bindings are tracked in
[#1013](https://github.com/levkeveli/Min3DStry/issues/1013).

The [New 3DS binding replay](https://github.com/levkeveli/Min3DStry/actions/runs/47516031252)
used revision `32ee219d68d8fcd004d4b8a88454fc37851d9ddb` and ROM SHA-256
`9F9242BDCBE066A75F3D3F05864548DDD944174A2264FE7BFFCA3D3D2865D66C`.
In a live match with unmodified Mindustry v160.8, physical Y opened Build
Details after the swap, while Y still opened Map Options in the map view.
Use `tools/verify_native_linked_camera.py --bindings-only` to reproduce.
Physical hand comfort still requires a New 3DS check.

![Live Build screen showing the swapped Y Details and X Schematics hints](evidence/native-controls/remapped-build.png)

## Left-handed preset replay

Run the replay against the stock Java server.

~~~sh
python3 tools/verify_native_session_menu.py --native-controls --rom <rom> --server <server-release.jar> --output <directory>
~~~

[ARM11 build 47542317367](https://github.com/levkeveli/Min3DStry/actions/runs/47542317367)
used revision `10b4f0c7be8962a716900736f29e61fe18c480f0` and ROM SHA-256
`b422862b3fcd51c94e095eddd0100877cb2ffdb11a64d4233362e410cf380e34`.
In New 3DS Azahar, the replay opened the Controls page and enabled the preset
with A. After returning to World, a short A hold moved the player east.
The unmodified v160.8 server read back position (755.74, 208.13).
A then acted as menu confirm again in Session, and the client disconnected
cleanly. The screenshot shows the preset and movement hint on the lower screen.

![Left-handed stylus preset in the lower-screen Controls menu](evidence/native-control-settings/left-handed-controls.png)
