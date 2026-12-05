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
