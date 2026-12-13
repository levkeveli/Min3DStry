# Native Status, Waves and Alerts

In Status, focus Waves or Alerts with the D-pad and press A or X. The stylus
opens the same rows. An authorized live client sends the original admin
request. The offline game and local host use the stock early-wave action.
Open More with Y or touch to reach the map, available campaign actions, the
Core Database and the live Players roster. The dashboard shows the reason
when a link is unavailable.

Pass `--verify-dashboard` to `tools/verify_native_session_database.py` with
`--status-server <server-release.jar>` or `--server <server-release.jar>`
to exercise these links and the return to Status tools. The grouped host
suite covers focus restoration and the restricted research and roster routes.

## Dashboard replay

The [ARM11 artifact](https://github.com/levkeveli/Min3DStry/actions/runs/47566031340)
used runtime revision `060d8c33da639d05bdfa9b11d0ed555992d1464f` and ROM SHA-256
`e7d0e42a7bc4d7258c489991569a5e1c531ad6f329cdf347b29bd7e6412d3782`.
Both New 3DS Azahar sessions opened the original Core Database and the map
through More, then returned to Status tools. The offline session also sent
an early wave and reopened the guardian warning in the alert history.
The live session joined an unmodified Mindustry v160.8 server.

| Offline tools | Live tools |
| --- | --- |
| ![Status tools in an offline custom match](evidence/native-status/dashboard-offline-tools.png) | ![Status tools in a live match with Players available](evidence/native-status/dashboard-live-tools.png) |

| Focused Waves action | Guardian warning history |
| --- | --- |
| ![Offline wave panel with Send next wave](evidence/native-status/dashboard-waves.png) | ![Guardian warning in the offline alert history](evidence/native-status/dashboard-alerts.png) |

## Earlier Waves and Alerts replay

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
