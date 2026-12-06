# Native Status, Waves and Alerts

In Status, press X or tap Waves to see the stock wave information. The
early-wave action follows the stock rules and permissions. The local game
runs the stock wave action and an authorized live client sends the stock
admin request. Use Y or tap Alerts for recent warnings.

The [New 3DS Azahar replay](https://github.com/levkeveli/Min3DStry/actions/runs/47532194311)
used runtime revision `8dea408cc6979d9bdb2e09a33a70595003558d09` and ROM SHA-256
`5bd2b4edf75f4543ecbb81e1694ad0f14b0596bd4a97105f2c4a09f68db587b3`.
The stock v160.8 server prepared an offline Glacier save with manual waves
and an upcoming guardian. The replay first searched the Core Database and
opened Copper, then sent an early wave and opened the resulting guardian
warning in Alerts. The upper screen kept the live world visible.

| Allowable early wave | Guardian history | Copper details |
| --- | --- | --- |
| ![Wave 1 and Send next wave](evidence/native-status/status-waves.png) | ![Stock guardian warning in Alerts](evidence/native-status/status-alerts.png) | ![Stock Copper details in the grouped replay](evidence/native-status/database-copper.png) |

The JVM suite also covers the live request, enemy and spawn restrictions,
allied core damage, duplicate alerts and the 24-entry history. Physical
sound and high-load measurements are still pending.

The replay fixture starts on wave 1 with a positive countdown and the
stock wave timer disabled. The stock server reopens the saved match and
checks that state before Azahar sends wave 1. The guardian at spawn index 5
then produces the stock five-wave warning when the counter reaches wave 2.
Use B or the Back row to return from Waves and Alerts to Status.
