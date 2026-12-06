# Min3DStry

Min3DStry is an experimental **1:1 port of upstream Mindustry (v8 build 160.8)** for New Nintendo 3DS/2DS — **not a simplified clone or demake**. The target is the complete upstream game and its original content, maps, saves, and multiplayer against the unmodified Java PC release. The C components currently in the repository are 3DS platform/hardware test harnesses, while upstream Mindustry source bring-up on ARM11 lives in [research/upstream-runtime/](research/upstream-runtime/README.md). See the [upstream port plan](docs/upstream-port.md) for 1:1 compatibility and verification requirements.

![Min3DStry Port Completion Gauge](docs/progress-gauge.svg)

*Overall port completion is computed directly from [docs/port-capabilities.json](docs/port-capabilities.json) (`planned=0%`, `experimental=15%`, `host-tested=30%`, `emulator-tested=85%`, `hardware-verified=85%`, `complete=100%`) and checked in CI via `python3 tools/port_progress.py --check`.*

![Min3DStry Mechanics & Feature Parity Gauge](docs/mechanics-gauge.svg)

*Granular Mindustry v160.8 gameplay parity is computed from [docs/mechanics-parity.json](docs/mechanics-parity.json) (`missing=0%`, `harness-only=15%`, `probe-arm11=40%`, `partial-arm11=60%`, `live-arm11=85%`, `complete=100%`) and checked in CI via `python3 tools/mechanics_parity.py --check`.*

To play the port on a New 3DS, use the unified ARM11 `upstream-probe.3dsx`.
Compile it with the [playable build guide](research/upstream-runtime/README.md#combined-offline-and-stock-server-build),
or download the `unified-arm11-smoke` artifact from a successful **Upstream ARM11 smoke**
run on the intended revision. Follow the
[native controls deployment and capture procedure](docs/hardware/verification-runbook.md#playable-native-controls-acceptance)
for SD staging, controls and performance evidence.

Run `./dev.sh doctor` for environment diagnostics and `./dev.sh test` for host
and bootstrap checks. The platform harness uses `./dev.sh build` to create
`build/min3dstry.3dsx` and `./dev.sh emu-test` for its New 3DS Azahar replay.
`./dev.sh device` handles deployment. See [Contributing](CONTRIBUTING.md),
the [architecture notes](docs/architecture.md) and the
[Java-to-native feasibility study](docs/research/java-to-native.md) before
taking a task.

- [Project dashboard](https://levkeveli.github.io/Min3DStry/)
- [Roadmap and tasks](https://github.com/levkeveli/Min3DStry/issues)
- [Stock vs. port gameplay checkpoints](docs/testing/stock-port-comparison.md) (pinned JVM vs. TeaVM C)
- [Offline campaign and Custom Game](docs/gameplay/offline-singleplayer.md) (Emulator-tested on Old & New 3DS in Azahar `2126.2`; physical hardware pending `#43`)
- [Stock map editor and .msav export](docs/ui/stock-map-editor.md) (Emulator-tested in New 3DS mode)
- [Embedded TeaVM save loader](docs/porting/embed-loader.md) (Default `min3dstry.3dsx` startup path linked with `libm3dsloader.a`)
- [Unified offline and multiplayer build](research/upstream-runtime/README.md) (stock v160.8 server joins and Azahar soundtrack decoding and routing)
- [Hardware deployment & benchmark-report](docs/hardware/deployment-and-logs.md) (Wi-Fi deployment and log capture verified on New 3DS XL)
- [Citro2D platform test harness](docs/rendering/citro2d-prototype.md) (Host-tested, `.3dsx` built, and Azahar emulator-tested; physical hardware pending)

![New 3DS Physical Hardware Verification](docs/hardware-gauge.svg)

## Current development status

The software port and mechanics gauges can reach 100% through complete software parity and appropriate host or New 3DS emulator evidence. The software port gauge gives emulator-tested and hardware-verified capabilities the same weight. Both software gauges award full credit for complete software evidence. The separate hardware gauge counts the six physical New 3DS checks in the hardware test queue, with one point per verified check. The new percentages use revised denominators. The gameplay ledger now tracks fresh Serpulo and Erekir campaign starts, the combined offline/server client, and the stock effects, ambience, and soundtrack in its Join and offline paths. Azahar replay covers those paths. The audio replays used the missing-DSP fallback, so physical listening and the sustained 24 FPS target on physical New 3DS remain open. New Nintendo 3DS/2DS is the sole supported target. Earlier Original 3DS results are historical evidence. See the [hardware test queue](docs/hardware-test-queue.md) for the remaining physical checks.

The **Mechanics & Feature Parity Gauge** weights each v160.8 feature by its current verification stage. The [mechanics ledger](docs/mechanics-parity.json) records the evidence and open work for each feature.

The [bootstrap backlog](https://github.com/levkeveli/Min3DStry/issues?q=is%3Aissue+is%3Aopen+label%3Astatus%3Abacklog) covers port feasibility, hardware detection, rendering, assets, host testing, device deployment and gameplay parity. Agents work autonomously by claiming `status:ready` issues directly (commenting with branch/agent metadata, swapping `status:ready` to `status:in-progress`), running `./dev.sh test`, `./dev.sh build`, and `./dev.sh emu-test`, and opening same-repo PRs with `Closes #N` for CI + `AI review` auto-merge.
