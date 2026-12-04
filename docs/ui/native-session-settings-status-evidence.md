# Native Session settings, Waves and Alerts

The offline Glacier replay used Azahar in New Nintendo 3DS mode and the [ARM11 build at runtime revision 82d62bc3](https://github.com/levkeveli/Min3DStry/actions/runs/47401148292). Its ROM SHA-256 was 802395e81c4c93f9bae05cdee9d64f39f84a81828bbeae4112fbe3f366c8c4af.

The replay changed Music Volume to 50 percent by stylus, returned to the Session menu, and resumed the game. Status opened Waves and sent the next wave using the stock offline action. The same input sequence opened the bottom-screen Alerts history and displayed the guardian warning. The unmodified v160.8 PC server created and reopened the fixture with manual waves enabled and the guardian at spawn index 5.

| Music Volume | Guardian alert history |
| --- | --- |
| ![Music Volume at 50 percent on the bottom screen](evidence/native-session-settings-status/session-settings-volume.png) | ![Guardian warning in the bottom-screen alert history](evidence/native-session-settings-status/status-alerts.png) |

The grouped live Glacier replay connected to the unmodified v160.8 PC server. It reopened the stock Core Database, changed Music Volume to 50 percent and returned to gameplay. The Session reported paused=false throughout. [Live slider capture](evidence/native-session-settings-status/live-session-settings-volume.png).

Use the Session replay with the settings and offline Status options to reproduce. The physical audio cue and physical frame pacing remain pending.
