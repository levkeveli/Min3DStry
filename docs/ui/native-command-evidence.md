# Native World Command

Open World Tools, then More tools and Command. Move the D-pad cursor or tap the world to choose a tile. Select with A or the labelled footer. Press X or tap Command menu for Orders, Stances, Groups and selection actions. B cancels a staged rectangle or destination. A second B returns to Inspect.

The Command menu supports replacing, adding and removing selections. A rectangle can be set with two button presses or staged with a stylus drag and confirmed afterward. Select Same Type uses the first selected unit's type. Visible and All select commandable allies in the linked view or across the map. Factories can be selected individually. Groups keep the selected unit and building identities for the current world. Recalling skips missing or ineligible entities.

Orders presents the stock actions supported by the selection, including those available to payload units. Position-based orders are sent after confirming a destination. Queue preserves existing unit orders according to the stock rules. Cancel unit orders invokes the stock Stop stance. Factory rally targets only the selected factories. Stances shows the applicable choices from the current units and calls the original command helpers. Multiplayer continues to use the original chunked calls and server validation.

The grouped host fixture checks selection, staged rectangles, canceled destinations, actual move and queue state, Stop, group identity and factory rally against the pinned stock runtime. Native renderer and stock-server input replay for this revision remain pending.

Use `tools/verify_stock_command_orders.py --native-live` with the unmodified
v160.8 server to replay the native Command route. The replay selects two
Daggers, queues a destination, and sets a factory rally. The stock server
checks the actual unit movement and exact rally coordinates before
disconnect.
