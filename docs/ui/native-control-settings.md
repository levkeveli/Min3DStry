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
their assigned roles. Editor bindings and native replay verification are
tracked in [#1013](https://github.com/levkeveli/Min3DStry/issues/1013).
Use `tools/verify_native_linked_camera.py --bindings-only` for the native
replay. Physical hand comfort still requires a New 3DS check.
