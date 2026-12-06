# Native World Inspect

In the experimental linked World view, place the cursor over a tile and press X. The Inspect footer opens the same drawer from the Inspect tool. Both open a bottom-screen drawer with tile coordinates, discovered terrain and ore, and the visible building's name, team and health. B and the Back bar return to the current World tool. Tab switching is disabled while the drawer is open.

A or the Mine row targets the selected ore through the stock unit mining field. The same row stops mining that tile. The live client transmits the selected tile through its existing v160.8 snapshot field. The drawer shows why mining is unavailable when the unit is out of range, cannot carry the ore, or has no vision of the tile.

D-pad Up/Down and A choose Mine or Pick recipe. The Pick recipe row also accepts a tap. Picking follows the v160.8 placement eyedropper, preferring the player's queued plan at the cursor over the visible building and respecting the recipe's research and environment restrictions. Place opens with the compatible configuration and waits for an explicit placement. Finish or cancel a staged draft before picking a different recipe.

D-pad Right or Next opens the Actions page. Choose Rotate left or Rotate right with D-pad/A or the corresponding row. These commands target a visible, interactable building only when its block supports stock in-place rotation. The live client requests rotation with the generated v160.8 call and updates the building on the server's reply. The active placement draft is preserved. B or Back returns to Inspect details first.

Choose Configure from the Actions page to edit available stock values. D-pad or the touch rows select a value, while Apply writes it through the building's stock configuration callback. Previous/Next or D-pad Left/Right page through the choices. Use Cancel or B to leave the form, with a confirmation if it contains changes. Switches, item and liquid selectors, supported payload choices, factory plans and commands, and message text use this form. The message keyboard stages its result for Apply and uses the live connection's existing keepalive path.

Choose Link in Actions to start with the inspected source. Move the World cursor with the D-pad or tap a destination. The bottom footer shows the selected endpoints or the stock eligibility restriction. Press A or tap Link, Unlink or Reverse link to use the stock callback. B or Cancel returns to Inspect without a change. The link cursor leaves the placement draft intact. Power nodes, item and liquid bridges, mass drivers, payload drivers and processors use their stock validation and configuration.

Choose Inventory in Actions to see the accessible building's stored items and your carried stack. Select an item, adjust the amount, then choose Take. Deposit uses the stock accepting-target rules and cooldown. Discard asks before clearing the carried stack through Mindustry's stock action and cancels if the stack changed while the prompt was open.

Open the next page from Actions to reach Control. Possess selects the allied AI unit or controllable turret at the World cursor. Leave possession clears the control assignment through the stock unit-control call and leaves respawn timing to the game. A separate Respawn action in the START menu asks for confirmation before requesting the stock core spawn or dock workflow.

Choose Payloads from Control. A payload-capable controlled unit can pick an eligible building, its contained cargo, or a grounded allied AI unit at the cursor. Inspect cargo lists the actual carried stack. Choose drop location opens the shared World cursor with a separate Drop confirmation. The server applies stock range, capacity, terrain and permission rules. Eligible payload structures use the stock Enter action.

Ping tile and Ping with text in Control target the selected World tile. The independent map also has an X/Ping action. Both use the v160.8 ping call. The linked view shows pings on the bottom World view and map, respecting the stock visibility setting. Map Options offers independent zoom, recentering, a ping visibility toggle and text pings.

Stats and contents lets you choose the visible unit, building or terrain at the cursor. Live rows include health, shields, status effects and accessible allied inventories. Stock descriptions and stat sections use the same formatter as the Core Database. Left/Right or the Previous/Next footer pages the list. B returns to object selection, then Inspect. An object that vanishes or enters fog loses its live detail view.

Configure on an eligible processor opens the bottom logic editor. Page through instructions to add, edit operands, select jump destinations, duplicate, move or delete. Long values are split into editable rows. Variables shows the live executor and the stock globals help. Links lists the processor's actual connections and opens the World target picker. Apply changes the original processor through its stock configuration call. The editor asks before discarding a draft or replacing an exported file.

Edit source text opens the native keyboard for short programs. Import and Export use \`/3ds/min3dstry/logic-clipboard.mlog\`. Import validates against the pinned parser before replacing the draft. An invalid source, a changed processor or a rejected Apply leaves the prior program intact. Offline editing uses the stock pause behavior, with live updates in the variables view. Live multiplayer stays running.

The stock Glacier JVM fixture in the upstream runtime tests checks tile and building data, touch Mine, A to stop, range and carrying restrictions, missing fog discovery, the stock multiplayer snapshot, both Back inputs, picking a sorter filter, pending-plan priority, and preservation of an existing draft. It also checks both rotation directions, the ownership check, the live request packet and dispatch of a stock rotation reply. It checks staged switch, item filter, liquid filter, factory plan and message editing, cancellation, and refusal to apply to an unavailable building. It checks power, bridge, mass-driver, payload-driver and processor links, including cancellation and invalid targets. Inventory checks a partial withdrawal, stock deposit and cooldown, discard confirmation and stale targets. Payload checks stock block and unit pickup, drop validation, entry and incoming packet dispatch. Possession checks unit and turret control, rule restrictions, release and a separately confirmed stock respawn. Ping checks cover World and map selection, text, lifetime, separate zoom and the live request packet. Detail checks cover real unit statuses, health and shields, allied storage, hidden enemy inventory, fog, and the stock descriptions of units, buildings and floor. Processor checks cover operand and jump editing, invalid import, export, cancellation and Apply with an existing link. The grouped New 3DS replay exercises opening the drawer from both inputs and captures the details and Actions pages.

Light colors remain part of the [native UI specification](native-controls-and-ui.md).

The focused New 3DS Azahar replay used [ARM11 build 47431819853](https://github.com/levkeveli/Min3DStry/actions/runs/47431819853),
revision `92a69bff`. ROM SHA-256 was `5615DAE0EB563EFEBCC9B519A6B6ED7ECA4C9DC8B72C3F903517E2DCE3C50A80`.
X opened Inspect at (129, 55), the stock reader displayed Snow, and D-pad
Right opened Actions for the Core Shard. After returning to the canvas, the
Inspect footer reopened the same tile. Reproduce with
`tools/verify_native_linked_camera.py --inspect-only` and the matching ROM.

![Stock terrain details on the lower screen](evidence/native-inspect/stock-terrain-detail.png)

![Core Shard actions and their availability on the lower screen](evidence/native-inspect/core-actions.png)

The [integrated ARM11 build](https://github.com/levkeveli/Min3DStry/actions/runs/47446862785)
used revision `1471d52a` and ROM SHA-256
`18D2FD3FC1EAE921C4E0D169F10ABE87AD7FB107C40091765D90F858926601E9`.
In a stock v160.8 Java server session, X and the touch footer both inspected
(81, 26). The lower screen showed the stock Ice reader and the Actions page.
Physical New 3DS verification is pending.

![Stock Glacier terrain details while connected to a Java server](evidence/native-inspect/live-glacier-detail.png)

## Inspect with a staged placement

The [combined ARM11 ROM](https://github.com/levkeveli/Min3DStry/actions/runs/47575657280)
at revision `b5f2669c` had SHA-256
`4e7dc911db63f4c4e1da12f30a7df992c902ad4940e398ac443ad70f18e41fad`.
New 3DS Azahar staged a Conveyor on Ground Zero at (132, 55). X and
Tools → More tools → Inspect here both opened that tile. The drawer kept
the staged-draft warning visible. The next Camera action reported the same
(132, 55) endpoints, with no draft submission in the trace.

![Inspect on the bottom screen with a staged Conveyor draft](evidence/native-inspect/draft-preserved.png)

The stock v160.8 Java server replay repeated the two routes on Glacier
at (84, 26). The lower screen reported Ice and kept the staged-draft
warning visible. Both routes preserved the (84, 26) endpoints without
submitting a plan.

Reproduce with `tools/verify_native_linked_camera.py --inspect-draft-only`
and the combined ROM. Add `--server <server-release.jar>` for the
stock-server run.

## Possession on a stock server

The [World Tools ARM11 ROM](https://github.com/levkeveli/Min3DStry/actions/runs/47593289362)
at revision `0537b5e46bdc6e39c0adca03d6b9016f081ecf45` had SHA-256
`B632FB975B1A7570B62F5B36A3E374C6A4DB8C80CCBE213B34D7E2DD95411D16`.
In New 3DS Azahar, X and the D-pad opened Control at the allied Dagger.
A took and then released control. The touch route opened the same Control
panel for the Duo. In Pilot, a stylus press aimed north and fired, and
lifting it stopped fire. Tapping Leave possession returned the player
to the original core-spawned Gamma.

The unmodified Mindustry v160.8 Java server independently checked that
the allied Dagger was uncontrolled, that the Duo had consumed copper
ammo, and that the released turret faced north. It also checked that
the connected player controlled the core-spawned Gamma again. The
[replay trace](evidence/native-inspect/live-possession.txt) covers both
handoffs. Run `tools/verify_stock_possession.py --native-live` with the
matching ROM and stock server JAR.

![The stock Duo available on the bottom-screen Control panel](evidence/native-inspect/live-possession-duo.png)

## Payload drops on a stock server

The [combined ARM11 package](https://github.com/levkeveli/Min3DStry/actions/runs/47594830222)
ran on New 3DS Azahar against the unmodified Mindustry v160.8 server.
The world camera centred on the allied core before selecting targets.
Inspect Payloads picked up the Sorter at (77, 26) by touch and confirmed
its placement at (78, 26) with A. The D-pad and A selected the allied
Dagger at (75, 29), and the touch Drop footer placed it near (76, 25).

Stock Java confirmed the original Sorter kept its Lead filter, the
original marked Dagger was placed at the chosen destination, and the
Mega carried no payload after the second drop. [Replay trace](evidence/native-inspect/live-payload-drops.txt).

## Entering a stock payload conveyor

A separate New 3DS Azahar session used the same ARM11 ROM. The stock Java
server stopped the fixture conveyor at (74, 24) before joining so that its
stock push would leave the staged Dagger in place during menu navigation.
It assigned the original rider to the player and synchronized its position
through the stock transport. The player opened Inspect, Actions, More
and Payloads, then tapped Enter payload structure. The stock server found
that exact Dagger inside the conveyor, and the player returned to Gamma
and disconnected cleanly.

Reproduce with `tools/verify_stock_native_payload.py --entry-only` and the
matching ARM11 ROM and unmodified v160.8 server JAR.
[Replay and stock readback](evidence/native-inspect/live-payload-entry.txt).

## Building rotation and map pings on a stock server

The [combined ARM11 package](https://github.com/levkeveli/Min3DStry/actions/runs/47594830222)
at revision `6b0319c0c1b4a9cc56e86284068d9edb2a5a9b45` ran in New 3DS mode
on Azahar. X opened Inspect on Glacier at (84, 26). The D-pad and A
rotated the Conveyor left. Tapping Rotate Right restored it to rotation 1.
The unmodified Mindustry v160.8 server recorded both rotation requests
and independently read back the final Conveyor state.

The stylus sent a plain ping from Inspect Actions → More. In Map, X sent
another plain ping at the cursor. Map options → Ping with text opened the
bottom keyboard, and the stock server recorded the message `a` at that
same Map position. The server observed a clean disconnect.

Reproduce with `tools/verify_stock_native_inspect_actions.py --rom <rom>
--server <server-release.jar> --output <fresh-directory>`.
[Replay trace and package hashes](evidence/native-inspect/live-rotation-and-pings.txt).

![Ping with text focused on the bottom-screen Map options](evidence/native-inspect/map-ping-options.png)

## Native building links on a stock server

The [instrumented ARM11 integration build](https://github.com/levkeveli/Min3DStry/actions/runs/47601679315)
at revision `79835569f1c3d44b5877fa57b9dd442a9c87bb86` ran in New 3DS mode
on Azahar. The replay opened **Inspect → Actions → Link** and selected
the target on the bottom world view. It linked the Power Node to the
Battery with A, unlinked the Bridge Conveyor with the touch footer,
and linked the two Bridge Conduits. The stock v160.8 Java server verified
the original shared power graph and the exact item and liquid endpoints.

The replay opened the Micro Processor's link target twice. B canceled
the first attempt. A confirmed the second. The server recorded exactly
one configuration for each of the four confirmed sources and verified
that the original program was unchanged and the executor linked to
the selected Memory Cell.

Reproduce with `tools/verify_stock_building_links.py --native-live
--rom <rom> --server <server-release.jar> --output <fresh-directory>`.
[Stock readback and exact package hashes](evidence/native-inspect/live-building-links.txt).

![Bottom-screen prompt for selecting the second building](evidence/native-inspect/power-link-target.png)

## Editing stock processor instructions and reading live variables

The [instrumented integration ROM](https://github.com/levkeveli/Min3DStry/actions/runs/47601679315)
at revision `79835569f1c3d44b5877fa57b9dd442a9c87bb86` ran in Windows
New 3DS Azahar against an unmodified Mindustry v160.8 server. The replay
opened the Micro Processor at (84, 25), canceled the source editor, and
showed the running value `x = 7` in the bottom-screen Variables view.

The stylus opened the Set operands and the bottom keyboard changed the
value to 74. The Jump destination changed from instruction 0 to the
End instruction at index 2. Touching Apply sent both edits in one
stock configuration. The server checked the exact resulting program
and confirmed that the original Memory Cell link was still active.

[Stock readback and exact ROM hash](evidence/native-inspect/live-logic-edit.txt).

![The stock processor's live x variable on the bottom screen](evidence/native-inspect/live-logic-variables.png)
