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

## Named PC saves

A separate replay on the same ROM started in Glacier with 17 copper, opened
Load Game, canceled the first prompt, and confirmed loading the newest save,
Caldera Test. The list showed the two valid named PC saves and the current
quick save. The selected world reopened with 41 copper, and Session Save
wrote back to Caldera Test. The original PC file became its backup. The other
regular save, quick save and campaign file were unchanged. Stock v160.8
reopened the new Caldera save and confirmed its survival rules and inventory.

![The bottom-screen save picker shows the two named PC saves and the current quick save](evidence/native-session-load/named-save-list.png)

The grouped JVM fixture also covers paging and unavailable entries.
Physical New 3DS verification remains pending.

The updated branch passed the grouped JVM tests with the current Session
research menu. The tests confirmed named-slot selection, rejection of
corrupt entries, and selection of the original active sector file.
Touching the hidden footer leaves a confirmation open.

Run the campaign replay with the stock Serpulo and Erekir campaign fixtures, a v160.8
server JAR and the corresponding ARM11 ROM.

```sh
python3 tools/verify_upstream_campaign_research.py \
  --native-session --reload-sector --rom <rom> --fixtures <fixture-directory> \
  --server <server-release.jar> --output-dir <directory>
```

Run the named-save replay with the original default map directory.

```sh
python3 tools/verify_stock_custom_save_slots.py   --native-session --rom <rom> --maps <default-map-directory>   --server <server-release.jar> --output <directory>
```

## Create a named offline save

Use **New named save** in the offline Session menu. Enter up to 30
characters with the shared keyboard and select **Done**. The game uses
the next stock numbered slot, and subsequent saves target that slot.

On the [integrated ARM11 artifact](https://github.com/levkeveli/Min3DStry/actions/runs/47572180122),
New 3DS Azahar canceled the first draft, entered `ore`, and saved to
`1.msav`. Save and quit wrote back to the same file. Stock Java read the
name from settings and reopened the Glacier save. The original slot and
quick save were byte-for-byte identical to their seeded files.

![New save name keyboard on the New 3DS bottom screen](evidence/native-session-load/save-name-keyboard.png)

```sh
python3 tools/verify_native_session_menu.py --native-named-save \
  --rom upstream-probe.3dsx --server server-release.jar --output named-save-evidence
```
