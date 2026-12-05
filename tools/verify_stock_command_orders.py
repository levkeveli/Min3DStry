"""Replay ARM11 unit orders and factory rally points with stock Mindustry v160.8."""

import argparse
from pathlib import Path
import shutil
import time

import verify_upstream_singleplayer as sp
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command, write_movie
from verify_upstream_live_net import stop, wait_for


SETUP = (
    'const rules=Vars.state.rules, team=rules.defaultTeam; rules.waves=false; rules.fog=false; '
    'for (let y=26; y<=30; y++) for (let x=74; x<=78; x++) Vars.world.tile(x,y).setBlock(Blocks.air); '
    'for (let x=75; x<=77; x+=2) { '
    'var unit=UnitTypes.dagger.create(team); unit.set(x*Vars.tilesize,27*Vars.tilesize); '
    'if (!unit.isCommandable()) throw "Expected original commandable Daggers"; unit.add(); } '
    'if (Groups.unit.count(u => u.team === team && u.type === UnitTypes.dagger) !== 2) throw "Expected two Daggers"; '
    'Vars.world.tile(78,22).setBlock(Blocks.groundFactory,team,0); '
    'return "COMMAND_FIXTURE_READY";'
)
RESULT = (
    'const team=Vars.state.rules.defaultTeam; '
    'const allied = u => u.team === team && u.type === UnitTypes.dagger; '
    'if (Groups.unit.count(allied) !== 2 || Groups.unit.count(u => allied(u) && u.y > 218) !== 2) '
    'throw "Expected both stock Daggers to move north"; '
    'const factory=Vars.world.build(78,22); '
    'if (factory.block !== Blocks.groundFactory || factory.commandPos === null || '
    'factory.commandPos.x !== 688 || factory.commandPos.y !== 192) throw "Wrong original factory rally point"; '
    'return "STOCK_COMMAND_RESULT daggers=2 rally=688,192";'
)
TAPS = {
    36: (305, 128), 42: (72, 120), 47: (104, 120), 53: (88, 88),
    62: (120, 200), 68: (248, 168),
}
QUEUE_ORDER = 1 << 8
NATIVE_TAPS = {
    62: (280, 228), 69: (80, 146), 104: (160, 58), 111: (160, 112), 118: (160, 58),
    125: (64, 72), 140: (112, 184), 161: (160, 58), 168: (160, 86), 175: (240, 152),
    202: (160, 164), 209: (240, 125),
}
NATIVE_BUTTONS = {
    0: sp.KEY_X, 55: sp.KEY_Y, 76: sp.KEY_X, 83: sp.KEY_RIGHT, 90: sp.KEY_DOWN, 97: sp.KEY_A,
    100: 1 << 5,
    132: sp.KEY_A, 147: sp.KEY_A, 154: sp.KEY_X, 182: sp.KEY_A, 188: sp.KEY_B, 195: sp.KEY_START,
}


def create_fixture(args, output):
    server, log = stock_session(args, output)
    try:
        stock_command(server, log, "js (() => { " + SETUP + " })()", "COMMAND_FIXTURE_READY")
        stock_command(server, log, "save commands", r"Saved to .*commands\.msav")
    finally:
        stop(server)
    return output / "config/saves/commands.msav"


def read_stock_orders(server, log):
    stock_command(server, log, "js (() => { " + RESULT + " })()", "STOCK_COMMAND_RESULT daggers=2 rally=688,192")


def verify_commands(log, proc, rpc, output):
    sp._wait_for_log(log, proc, r"UPSTREAM_COMMAND_SELECTION units=2 buildings=0", 100)
    (output / "selected-daggers.png").write_bytes(rpc.screenshot())
    sp._wait_for_log(log, proc, r"UPSTREAM_COMMAND_ORDER kind=move units=2 queued=true x=608\.0 y=232\.0", 45)
    sp._wait_for_log(log, proc, r"UPSTREAM_COMMAND_RALLY buildings=1 x=688\.0 y=192\.0", 55)


def verify_native_commands(log, proc, rpc, output):
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_COMMAND open=true", 110)
    sp._wait_for_log(log, proc, r"UPSTREAM_COMMAND_ORDER kind=move units=2 queued=true x=600\.0 y=232\.0", 90)
    (output / "native-command-destination.png").write_bytes(rpc.screenshot())
    sp._wait_for_log(log, proc, r"UPSTREAM_COMMAND_RALLY buildings=1 x=688\.0 y=192\.0", 80)


def read_stock_group(server, log):
    script = (
        'const save = Vars.saveDirectory.child("inventory.msav"); '
        'const meta = Packages.mindustry.io.SaveIO.getMeta(save); '
        'const type = Packages.java.lang.Class.forName("[Larc.struct.IntSeq;"); '
        'const groups = Packages.mindustry.io.JsonIO.read(type, meta.tags.get("controlGroups")); '
        'if (groups == null || groups.length !== 10 || groups[9] == null || groups[9].size !== 2 '
        '|| groups[9].get(0) === groups[9].get(1)) '
        'throw "Expected two distinct units in Group 10"; '
        'Packages.mindustry.io.SaveIO.load(save); '
        'for (let i = 0; i < groups[9].size; i++) { '
        'const unit = Groups.unit.getByID(groups[9].get(i)); '
        'if (unit == null || unit.type !== UnitTypes.dagger || unit.team !== Vars.state.rules.defaultTeam) '
        'throw "Saved group ID did not resolve to a stock allied Dagger"; } '
        'return "STOCK_COMMAND_GROUP_READBACK";'
    )
    stock_command(server, log, "js (() => { " + script + " })()", "STOCK_COMMAND_GROUP_READBACK")


def replay_control_groups(args, fixture):
    # Use the same World Tools route as the live Command replay.
    open_command = {55: sp.KEY_Y, 76: sp.KEY_X}
    tool_taps = {62: (280, 228), 69: (80, 146)}

    def verify_group_menu(log, proc):
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_COMMAND open=true", 110)

    def verify_group_save(log, proc, rpc, evidence):
        verify_group_menu(log, proc)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SESSION open=true live=false", 115)

    saved_run = argparse.Namespace(**{**vars(args), "output": args.output / "save"})
    # Select the allied Daggers, switch Groups to Save, page to Group 10, then save and quit.
    replay(saved_run, "new3ds", fixture, False, native_layout=True,
           taps={**tool_taps, 104: (160, 110), 111: (160, 64), 125: (160, 168)},
           buttons={**open_command, 83: sp.KEY_RIGHT, 90: sp.KEY_DOWN, 97: sp.KEY_A,
                    100: sp.KEY_LEFT, 118: sp.KEY_RIGHT, 132: sp.KEY_B, 139: sp.KEY_B, 146: sp.KEY_B,
                    153: sp.KEY_START, 160: sp.KEY_UP, 167: sp.KEY_A, 174: sp.KEY_RIGHT, 181: sp.KEY_A},
           movie_seconds=195, offline_ready=r"UPSTREAM_LINKED_WORLD_READY",
           verify_input=verify_group_save, read_stock=read_stock_group)

    def verify_recall(log, proc, rpc, evidence):
        verify_group_menu(log, proc)
        sp._wait_for_log(log, proc, r"UPSTREAM_COMMAND_ORDER kind=move units=2 queued=false\b", 105)

    # After reboot, issue a move order using only the recalled group.
    saved = saved_run.output / "new3ds/offline/sdmc/3ds/min3dstry/singleplayer-save.msav"
    reload_run = argparse.Namespace(**{**vars(args), "output": args.output / "reload"})
    replay(reload_run, "new3ds", saved, False, native_layout=True,
           taps={**tool_taps, 83: (160, 110), 97: (160, 168), 111: (160, 64),
                 118: (160, 64), 125: (64, 72)},
           buttons={**open_command, 90: sp.KEY_RIGHT, 104: sp.KEY_B, 132: sp.KEY_A,
                    139: sp.KEY_B, 146: sp.KEY_START, 153: sp.KEY_UP, 160: sp.KEY_A,
                    167: sp.KEY_RIGHT, 174: sp.KEY_A},
           movie_seconds=188, offline_ready=r"UPSTREAM_LINKED_WORLD_READY",
           verify_input=verify_recall, read_stock=read_stock_group)
    print("[PASS] New 3DS saved Group 10, stock Java reopened its unit IDs, and New 3DS recalled both units", flush=True)


def replay(args, model, fixture, live, *, taps=TAPS, buttons=None,
           verify_input=verify_commands, read_stock=read_stock_orders, prepare_server=None, prepare_sd=None,
           button_durations=None, circle=None, offline_ready=r"UPSTREAM_SP_READY .*x=648\.0 y=208\.0",
           movie_seconds=102, live_ready=r"UPSTREAM_NETWORK_FRAME .*left=73 bottom=20 sprites=1",
           verify_join=None, native_layout=False, title_startup=False):
    azahar = sp.az.resolve_azahar_bin(args.azahar)
    profile = getattr(args, "portable_profile", None)
    if profile is None:
        config, log = sp.az.resolve_azahar_paths(azahar)
    else:
        config, log = profile / "config/qt-config.ini", profile / "log/azahar_log.txt"
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    output = args.output / model / ("live" if live else "offline")
    sd = (output / "sdmc").resolve()
    save = sd / "3ds/min3dstry/singleplayer-save.msav"
    save.parent.mkdir(parents=True, exist_ok=True)
    startup_overrides = ("legacy-view.txt", "native-view.txt", "startup.txt", "server-endpoint.txt")
    if native_layout and any((save.parent / filename).exists() for filename in startup_overrides):
        raise ValueError("The default layout replay requires a virtual SD without startup overrides")
    if verify_join is None and not title_startup:
        sp.stage_direct_startup(sd)
    shutil.copyfile(fixture, save)
    if prepare_sd is not None:
        prepare_sd(save.parent)
    if not native_layout and not (save.parent / "native-view.txt").is_file():
        sp.az.stage_legacy_controls(sd)
    movie = output / "commands.ctm"
    if buttons is None:
        buttons = {0: sp.KEY_X, 94: sp.KEY_START} if live else {84: sp.KEY_SELECT, 94: sp.KEY_START}
    write_movie(movie, model, live=live, taps=taps, buttons=buttons, seconds=movie_seconds,
                button_durations=button_durations, circle=circle)
    if live and verify_join is None:
        (save.parent / "server-endpoint.txt").write_text(f"127.0.0.1 {args.port}\n", encoding="ascii")
    isolated = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
    server = None
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        initial = (originals[config] or b"").decode("utf-8")
        config.write_text(sp.az.patch_qt_config_text(initial, isolated), encoding="utf-8")
        if live:
            server, server_log = stock_session(args, output / "live-server", fixture)
            if prepare_server is not None:
                prepare_server(server, server_log)
        proc, rpc = sp._launch_azahar(model, args.rom, azahar, config, log, movie)
        try:
            if live:
                if verify_join is not None:
                    verify_join(log, proc, rpc, output)
                sp._wait_for_log(log, proc, live_ready, 130)
                wait_for(server_log, server, r"Min3DStry ARM11 has connected", 20)
            else:
                sp._wait_for_log(log, proc, offline_ready, 120)
            verify_input(log, proc, rpc, output)
            if live:
                time.sleep(3)
                read_stock(server, server_log)
                sp._wait_for_log(log, proc, r"UPSTREAM_LIVE_CONTROLS_LEFT\b", 60)
            else:
                sp._wait_for_log(log, proc, r"UPSTREAM_SP_SAVED ", 65)
                sp._wait_for_log(log, proc, r"UPSTREAM_SP_EXIT\b", 45)
        finally:
            rpc.close()
            sp._stop_proc(proc, azahar)
            if log.is_file():
                shutil.copyfile(log, output / "azahar.log")
    finally:
        if server is not None:
            stop(server)
        for path, data in originals.items():
            if data is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(data)

    if not live:
        stock, stock_log = stock_session(args, output / "stock-result", save)
        try:
            read_stock(stock, stock_log)
        finally:
            stop(stock)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True, help="Unmodified Mindustry v160.8 server JAR")
    parser.add_argument("--java", default="java")
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--portable-profile", type=Path)
    parser.add_argument("--fixture", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--model", choices=("new3ds",), action="append")
    parser.add_argument("--port", type=int, default=16628)
    parser.add_argument("--live", action="store_true")
    parser.add_argument("--native-live", action="store_true", help="Use the native World Command workflow on stock Java")
    parser.add_argument("--native-groups", action="store_true", help="Reopen a native Command group save and recall its units")
    args = parser.parse_args()
    args.output.mkdir(parents=True)
    fixture = args.fixture or create_fixture(args, args.output / "stock-fixture")
    if args.native_groups:
        replay_control_groups(args, fixture)
        return
    for model in args.model or ("new3ds",):
        if args.native_live:
            replay(args, model, fixture, True, taps=NATIVE_TAPS, buttons=NATIVE_BUTTONS,
                   verify_input=verify_native_commands, prepare_sd=lambda app: (app / "native-view.txt").touch(),
                   live_ready=r"UPSTREAM_LINKED_WORLD_READY", movie_seconds=220)
            print(f"UPSTREAM_NATIVE_COMMAND_REPLAY model={model} live=True daggers=2 rally=ok", flush=True)
            continue
        replay(args, model, fixture, False, buttons={50: QUEUE_ORDER, 84: sp.KEY_SELECT, 94: sp.KEY_START})
        print(f"UPSTREAM_STOCK_COMMANDS model={model} live=False daggers=2 rally=ok", flush=True)
        if args.live:
            replay(args, model, fixture, True, buttons={0: sp.KEY_X, 50: QUEUE_ORDER, 94: sp.KEY_START})
            print(f"UPSTREAM_STOCK_COMMANDS model={model} live=True daggers=2 rally=ok", flush=True)


if __name__ == "__main__":
    main()
