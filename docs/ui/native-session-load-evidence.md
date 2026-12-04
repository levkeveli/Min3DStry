# Native Session load picker

The New 3DS Azahar replay used [ARM11 build 47417468729](https://github.com/levkeveli/Min3DStry/actions/runs/47417468729),
runtime revision `07dcda22989e72f684f5065cac41270ed299bcc1` and ROM SHA-256
`c4a681063da15f3bfa0dce3890c6ff0bfe58fd0e5369246196c4a9b98bcbc7c4`.

The replay opened the bottom-screen Load Game picker in Ground Zero on
Serpulo and Onset on Erekir. Each run canceled the first prompt, confirmed
the second prompt, and recorded exactly one reload of the active sector file.
The unmodified Mindustry v160.8 server reopened both saves and checked their
inventory and research state. The larger Onset world reopened about 46 seconds
after confirmation in this replay, with Azahar still running.

| Sector | Load Game | Confirmation |
| --- | --- | --- |
| Ground Zero | ![Ground Zero with the bottom Load Game picker](evidence/native-session-load/serpulo-picker.png) | ![Ground Zero reload confirmation with Back focused](evidence/native-session-load/serpulo-confirm.png) |
| Onset | ![Onset with the bottom Load Game picker](evidence/native-session-load/erekir-picker.png) | ![Onset reload confirmation with Back focused](evidence/native-session-load/erekir-confirm.png) |

The grouped JVM fixture separately covers listing, paging and confirming
regular stock saves, including unavailable entries. The campaign replay
does not exercise regular saves on New 3DS. Physical verification remains
pending.

Run the replay with the stock Serpulo and Erekir campaign fixtures, a v160.8
server JAR and the corresponding ARM11 ROM.

```sh
python3 tools/verify_upstream_campaign_research.py \
  --native-session --reload-sector --rom <rom> --fixtures <fixture-directory> \
  --server <server-release.jar> --output-dir <directory>
```
