# Native Session settings, Waves and Alerts

The [first offline Glacier replay](https://github.com/levkeveli/Min3DStry/actions/runs/47401148292)
used Azahar in New Nintendo 3DS mode and runtime revision `82d62bc3`
with ROM SHA-256 `802395e81c4c93f9bae05cdee9d64f39f84a81828bbeae4112fbe3f366c8c4af`.
The grouped build below repeated this workflow on the current Session stack.

The replay changed Music Volume to 50 percent by stylus and resumed the
game. Status opened Waves and sent the next wave using the stock offline
action. It opened Alerts and displayed the guardian warning in the lower
screen's history. Stock v160.8 created the manual-waves Glacier fixture
and reopened the exported client settings with `musicvol=50`.

| Music Volume | Guardian alert history |
| --- | --- |
| ![Music Volume at 50 percent on the bottom screen](evidence/native-session-settings-status/session-settings-volume.png) | ![Guardian warning in the bottom-screen alert history](evidence/native-session-settings-status/status-alerts.png) |

The [grouped ARM11 replay](https://github.com/levkeveli/Min3DStry/actions/runs/47543920857)
used runtime revision `aa6a24785fae806d29dd19a5c0f6c9da39a78831` and ROM SHA-256
`2985b9aefe99a81ab8d813574f74b1c353105f59180baf3d3e573a8a3e63bbc7`.
In the live Glacier match, New 3DS Azahar reopened the stock Core Database,
changed Music Volume to 50 percent and returned to gameplay. The stock
v160.8 PC server stayed live. A separate invocation of the original Java
reader reopened the client settings file and confirmed `musicvol=50`.
[Live slider capture](evidence/native-session-settings-status/live-session-settings-volume.png).

From the same ROM, the title replay opened the Core Database, searched for
Copper, displayed the stock detail panel on the lower screen and returned to
the title. The upper screen stayed clear throughout the database flow.

Use `--verify-settings --server <server-release.jar>` for live play or `--verify-settings --status-server <server-release.jar>` for the offline Status fixture. These options have stock Java read back the saved volume. The physical audio cue and physical frame pacing remain pending.
