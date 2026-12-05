# Native World Command

Open World Tools, then More tools and Command. Move the D-pad cursor or tap the world to choose a tile. Select with A or the labelled footer. Press X or tap Command menu for Orders, Stances, Groups and selection actions. B cancels a staged rectangle or destination. A second B returns to Inspect.

The Command menu supports replacing, adding and removing selections. A rectangle can be set with two button presses or staged with a stylus drag and confirmed afterward. Select Same Type uses the first selected unit's type. Visible and All select commandable allies in the linked view or across the map. Factories can be selected individually. Groups keep the selected unit and building identities for the current world. Recalling skips missing or ineligible entities.

Orders presents the stock actions supported by the selection, including those available to payload units. Position-based orders are sent after confirming a destination. Queue preserves existing unit orders according to the stock rules. Cancel unit orders invokes the stock Stop stance. Factory rally targets only the selected factories. Stances shows the applicable choices from the current units and calls the original command helpers. Multiplayer continues to use the original chunked calls and server validation.

The grouped host fixture checks selection, staged rectangles, canceled destinations, actual move and queue state, Stop, group identity and factory rally against the pinned stock runtime.

The [New 3DS live Command replay](https://github.com/levkeveli/Min3DStry/actions/runs/47517600978)
used revision `193eb9a741983349c01ba7b418bb8e95823b43fd` and ROM SHA-256
`354746244AFAA049B6661EFA92DF12F16B35B5E313823F5157AD3A6D8A63F67D`.
The client selected two Daggers, queued a move to tile (75, 29), and set a
ground factory's rally point. The unmodified Mindustry v160.8 server
verified both Daggers moved north and the factory rally was set at world
coordinates (688, 192) before disconnect. Reproduce on New 3DS Azahar with the
verified ROM and the unmodified v160.8 server JAR.

```sh
python3 tools/verify_stock_command_orders.py --native-live \
  --rom upstream-probe.3dsx --server server-release.jar --output command-evidence
```

![Two Daggers selected with the Command destination on the New 3DS bottom screen](evidence/native-command/live-command-destination.png)

## Offline control group saves

The Groups panel exposes all ten stock unit groups. Create a group from the
current selection and recall it by row using D-pad and A or the stylus. A
new map or connection clears the old selection. Reloading an offline save
restores its original `controlGroups` tag. The existing factory component
of a selection remains available within the current session.

The JVM replay saved Group 10, recalled the original unit after restoring
the stock tag, and checked that the stock **Limit One Control Group Per
Unit** preference controls whether the unit can also join Group 1. It
confirmed that a new world started empty. The stock Custom Game reader
also reopened Group 10 and the same unit ID from the newly written .msav.

The [combined ARM11 artifact](https://github.com/levkeveli/Min3DStry/actions/runs/47573953012)
used revision `8c50cfa3` and ROM SHA-256
`d18d6661dbd85484ba26b32f9363bca0f79924618a91aaeceeb718721bb044bb`.
New 3DS Azahar saved two allied Daggers in Group 10. Unmodified v160.8
Java reopened the save and resolved both IDs to the allied units
(`STOCK_COMMAND_GROUP_READBACK`). A fresh New 3DS instance loaded that
same file, recalled Group 10 and issued a move order without selecting
any units manually. Stock Java verified both IDs again after Save and Quit.

```text
UPSTREAM_COMMAND_ORDER kind=move units=2 queued=false x=600.0 y=232.0
UPSTREAM_SP_SAVED path=/3ds/min3dstry/singleplayer-save.msav bytes=14421 wave=1 copper=200
UPSTREAM_SP_EXIT
STOCK_COMMAND_GROUP_READBACK
```

```sh
python3 tools/verify_stock_command_orders.py --native-groups \
  --rom upstream-probe.3dsx --server server-release.jar --output group-evidence
```
