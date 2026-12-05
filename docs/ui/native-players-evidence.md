# Native Players

In a live or hosted match, open **START → Players**. Select a player by
D-pad and A or touch, then choose an available action. View centers the
camera when the target is visible under stock rules. The stock server
authorizes live moderation. Kick and ban prompt for confirmation before
sending a request.

The [New 3DS Azahar replay](https://github.com/levkeveli/Min3DStry/actions/runs/47529639000)
used runtime revision `16fe5965` and ROM SHA-256
`8fe3c4a6e2811786c8384025c5813a7fbeddc53d7d6c59f1cd25196f8138dc1d`.
The unmodified v160.8 server created two disposable loopback peers. The
replay selected Fixture peer and canceled the vote-kick reason. After
the server granted admin, the client displayed the stock trace, canceled
one kick prompt, then confirmed the next. Stock Java recorded exactly
one trace and one kick for the fixture peer and received no vote message.

| Roster | Non-admin actions | Returned stock trace |
| --- | --- | --- |
| ![Players roster in the lower panel](evidence/native-players/roster.png) | ![Vote kick for the fixture peer](evidence/native-players/actions.png) | ![Trace data for the loopback fixture peer](evidence/native-players/trace.png) |

The grouped host suite also covers the vote and kick packets, role and
fog restrictions, stale player targets, and confirmed grant and revoke
using the stock hosted admin database.
