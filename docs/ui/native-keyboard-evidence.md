# Shared bottom-screen keyboard

The linked gameplay view opens one keyboard for schematic search, names and metadata, the SD-card Save as field, message blocks, ping text, processor source and operands, and live chat composition. In native UI mode, the title browser also uses it for direct join and adding or editing saved server addresses. The keyboard owns D-pad, stylus and modifier input until Done or Cancel. Gameplay and multiplayer networking continue according to the current session state.

D-pad moves between keys. A activates the focused key, B cancels, X changes case, Y switches symbols, and L/R move the caret. The stylus can activate every key and footer action. Multiline fields expose Enter, and the text viewport follows the caret through long values. Done stages a form field in its existing dialog and leaves its Apply action in control of the underlying change. Sending live chat uses the existing stock chat packet path.

The unified Glacier host fixture verifies caret placement, uppercase stylus entry, button-only entry, masked text, cancellation and a logic program beyond the former system prompt limit. The live Session menu opens a bottom-screen Chat panel. Select All, Team or, when permitted by the server, Admin. Use Previous and Next to page through history and open any entry to read it. Compose opens the shared keyboard and Done sends the stock message. The host rule test covers the channel prefixes, canceled composition and returning from the history reader. Map-editor text fields are tracked in PR #954. New 3DS rendering and physical input remain to be verified.

## New 3DS emulator capture

The ARM11 build from a73571bdfa3aad12673696543845c04b6b6cb472 was replayed in
Azahar 2126.2 in New 3DS mode. Its ROM SHA-256 is
2e8a8b2fa635286462e65cb361ae58ec63d46bbf6d12fb0523bf70bbd30fa620.
The replay opened Build → Schematics → Search, captured the bottom keyboard
with the world still on top, and canceled with B. Open and close markers
were observed at 162.60 and 172.58 emulator seconds. The same offline replay
completed the camera and map sequence, all three tabs, staged placement,
plan queue pause and resume, Pilot, Inspect and session actions. This
capture and replay cover the earlier in-game keyboard build. The title
address uses a separate replay.

[Captured screens](evidence/new3ds-keyboard-a73571bd.png) · [ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47385628726)

## Schematic capture with the shared keyboard

A separate [New 3DS Azahar replay](https://github.com/levkeveli/Min3DStry/actions/runs/47520745557)
used the integrated ARM11 runtime at `47b5308f0a818bbb98b523b3da5e454399f09c73`
and ROM SHA-256 `0FE516D5AC66D9761E9D518050F0C6B0FD06B0EA91B55A4508AAC7B7859911C0`.
The client joined an unmodified Mindustry v160.8 server, dragged across a
3×1 stock transport line, reviewed the capture and named it `a` with the
bottom keyboard. Stock Java reopened the saved `.msch` and verified both
bridge conveyor tiles, the two-tile relative link, and the sorter's Lead
setting. The replay also verified a clean disconnect.

![Completed stylus selection with its schematic actions on the lower screen](evidence/native-schematics/stylus-copy-review.png)

```sh
python3 tools/verify_stock_schematics.py --native-copy \
  --rom upstream-probe.3dsx --server server-release.jar --output capture-evidence
```

## Live history and Team chat

The [New 3DS ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47525861018)
used revision `569e212621cd1355301696bc052d172912613f92` and ROM SHA-256
`709DA1163648611919F3C564F174688880E5199EB119927CB9B8C642F6F80144`.
In Azahar the client opened a notice sent by unmodified Mindustry v160.8.
It canceled the first Team draft, then sent `a` through the stock Team
channel. The server's stock filter received the message, the client
received the reply and disconnected cleanly. The client logged one send.

| Stock notice in history | Shared keyboard for Team chat |
| --- | --- |
| ![Stock notice opened on the lower screen](evidence/native-chat/history.png) | ![Team composition on the lower screen](evidence/native-chat/team-keyboard.png) |

```sh
python3 tools/verify_native_session_menu.py --native-chat \
  --rom upstream-probe.3dsx --server server-release.jar --output chat-evidence
```

## Address entry from the title screen

The [New 3DS ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47527090736)
used revision `3f3d772ded7acc0ffb97fe8d925d76e92647695a` and ROM SHA-256
`3918A54133A77534FB37C19C47A8565EAB9E2AE6BD57D42BA9683180D818A514`.
The lower keyboard rejected an empty address, canceled back to the
browser, and accepted a tapped IPv4 address with an explicit TCP port.
The unmodified v160.8 server confirmed the connection and the linked World
rendered. The replay then opened the live Session menu, confirmed
Disconnect, and verified that both the New 3DS client and stock server
closed the connection.

| Title address keyboard | Connected to stock PC |
| --- | --- |
| ![Title address keyboard with an empty upper screen](evidence/native-title-address/keyboard.png) | ![Linked World in the stock server session](evidence/native-title-address/connected.png) |

```sh
python3 tools/verify_native_session_menu.py --native-title-address \
  --rom upstream-probe.3dsx --server server-release.jar --output title-address-evidence
```
