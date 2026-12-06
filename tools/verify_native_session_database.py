#!/usr/bin/env python3
"""Capture the native Session Core Database and its shared keyboard in Azahar."""

import argparse
from functools import partial
from pathlib import Path
import shutil
import tempfile
import time

import verify_upstream_singleplayer as sp
from campaign_settings_fixture import stock_console
from verify_native_linked_camera import capture
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import start_server, stock_command, write_movie
from verify_upstream_live_net import stop, wait_for


def record_movie(args, movie):
    # Allow the stock world and linked renderer to initialize before opening Session.
    start = 75 if args.server else 55
    buttons = {start: sp.KEY_START, start + 14: sp.KEY_X, start + 58: sp.KEY_A,
               start + 66: sp.KEY_B, start + 74: sp.KEY_B, start + 82: sp.KEY_B}
    if args.server:
        buttons[0] = sp.KEY_X
    if args.title:
        del buttons[start]
        buttons.update({27: sp.KEY_DOWN, 35: sp.KEY_A, 44: sp.KEY_A})
    taps = {
        start + 7: (160, 166),  # Core database in Session
        start + 22: (80, 190),   # c
        start + 27: (272, 117),  # o
        start + 32: (304, 117),  # p
        start + 37: (304, 117),  # p
        start + 42: (80, 117),   # e
        start + 47: (112, 117),  # r
        start + 52: (260, 225),  # Done
    }
    if args.title:
        del taps[start + 7]
    length = start + 95
    if args.verify_settings:
        buttons.update({start + 93: sp.KEY_START, start + 141: sp.KEY_B, start + 148: sp.KEY_B,
                        start + 155: sp.KEY_B, start + 162: sp.KEY_B})
        taps.update({start + 107: (160, 190 if args.server else 137),  # Settings
                     start + 115: (160, 112),  # Sound
                     start + 123: (160, 86),   # Music volume
                     start + 132: (160, 98)})  # Half volume
        length = start + 175
    if args.status_server:
        taps[length] = (55, 12)  # Status
        buttons.update({length + 8: sp.KEY_X, length + 16: sp.KEY_A,
                        length + 25: sp.KEY_B, length + 32: sp.KEY_UP, length + 37: sp.KEY_A, length + 46: sp.KEY_B})
        length += 55
    if args.verify_dashboard:
        taps.update({length: (55, 12), length + 31: (160, 138), length + 49: (160, 60)})
        buttons.update({length + 8: sp.KEY_Y, length + 15: sp.KEY_DOWN, length + 22: sp.KEY_A,
                        length + 40: sp.KEY_B, length + 56: sp.KEY_B, length + 63: sp.KEY_B})
        length += 75
    write_movie(movie, "new3ds", live=bool(args.server), seconds=length, taps=taps, buttons=buttons)


def create_status_save(args):
    """Use the stock server to seed a manual-wave match with a future guardian."""
    work = args.output / "status-fixture"
    work.mkdir(exist_ok=True)
    args_for_server = argparse.Namespace(server=args.status_server, java=args.java, port=args.port)
    log = work / "server.log"
    server = start_server(args_for_server, work, log)
    try:
        wait_for(log, server, r"Server loaded\.", 30)
        stock_command(server, log, f"config port {args.port}\nhost Glacier survival",
                      rf"Opened a server on port {args.port}\.")
        script = (
            "js (() => { const rules = Vars.state.rules; Vars.state.wave = 1; "
            # It is possible for a server to inherit a zero countdown from the hosted sector.
            "Vars.state.wavetime = Math.max(rules.waveSpacing, 3600); "
            "rules.waves = true; rules.waveSending = true; rules.waveTimer = false; rules.spawns.clear(); "
            "const guardian = new Packages.mindustry.game.SpawnGroup(UnitTypes.dagger); "
            "guardian.begin = 5; guardian.end = 5; guardian.unitAmount = 1; guardian.effect = StatusEffects.boss; "
            "rules.spawns.add(guardian); return 'NATIVE_STATUS_FIXTURE_READY'; })()"
        )
        stock_command(server, log, script, "NATIVE_STATUS_FIXTURE_READY")
        stock_command(server, log, "save native-status", r"Saved to .*native-status\.msav")
        stock_command(server, log, "stop", r"Stopped server")
        stock_command(server, log, "load native-status", r"Save loaded\.")
        stock_command(server, log,
                      "js (() => { if (Vars.state.wave !== 1 || Vars.state.wavetime <= 0 "
                      "|| Vars.state.rules.waveTimer || Vars.state.enemies !== 0) "
                      "throw 'Manual-wave fixture drifted before the test'; "
                      "return 'NATIVE_STATUS_FIXTURE_STABLE'; })()",
                      "NATIVE_STATUS_FIXTURE_STABLE")
    finally:
        stop(server)
    return work / "config/saves/native-status.msav"


def verify_status_panels(rpc, proc, log, output):
    sp._wait_for_log(log, proc, r"UPSTREAM_SP_LOADED source=save map=Glacier .*wave=1\b", 10)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_WAVES open=true", 36)
    capture(rpc, output / "status-waves.png", (49, 271), 6)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_WAVES sent=true live=false", 25)
    # One manual send advances to wave 2. The zero-based guardian begin index is 5.
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_ALERT Guardian approaching in 5 waves\.", 15)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_WAVES open=false", 22)
    # The fixture yields just one alert. The first history row is filled and the next is absent.
    sample_points = ((50, 297), (50, 323))
    row_fill = (38, 45, 52)
    deadline = time.monotonic() + 18
    while time.monotonic() < deadline and proc.poll() is None:
        screenshot = rpc.screenshot(res_scale=1)
        info = sp.az.inspect_png(screenshot, sample_points)
        if (info["width"], info["height"]) != (400, 480):
            raise AssertionError("Expected native stacked New 3DS screens")
        if info["samples"][sample_points[0]] == row_fill and info["samples"][sample_points[1]] != row_fill:
            (output / "status-alerts.png").write_bytes(screenshot)
            print("UPSTREAM_NATIVE_STATUS_REPLAY model=new3ds wave=sent guardian=history", flush=True)
            return
        time.sleep(0.2)
    raise AssertionError("The bottom alert history did not show the guardian warning")


def verify_dashboard(rpc, proc, log, output):
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_STATUS_TOOLS open=true", 36)
    capture(rpc, output / "status-tools.png", (49, 271), 6)
    path = (r"(?s)UPSTREAM_NATIVE_STATUS_LINK action=DATABASE.*?UPSTREAM_NATIVE_DATABASE open=true"
            r".*?UPSTREAM_NATIVE_DATABASE open=false.*?UPSTREAM_NATIVE_STATUS_TOOLS open=true"
            r".*?UPSTREAM_NATIVE_STATUS_LINK action=MAP.*?UPSTREAM_LINKED_MAP open=true"
            r".*?UPSTREAM_NATIVE_STATUS_TOOLS open=true.*?UPSTREAM_LINKED_MAP_RETURN")
    trace = sp._wait_for_log(log, proc, path, 80)
    if "UPSTREAM_NATIVE_STATUS_LINK action=RESEARCH" in trace:
        raise AssertionError("An unavailable research link escaped the offline or joined sandbox")
    print("UPSTREAM_NATIVE_STATUS_DASHBOARD_REPLAY model=new3ds database=stock map=stock return=tools", flush=True)



def verify_settings_readback(java, server, settings):
    with tempfile.TemporaryDirectory(prefix="m3ds-native-settings-readback-") as temporary:
        root = Path(temporary)
        target = root / "config/settings.bin"
        target.parent.mkdir()
        shutil.copyfile(settings, target)
        command = (
            'const volume = Packages.arc.Core.settings.getInt("musicvol", -1); '
            'if (volume !== 50) throw new Error("Expected musicvol=50, found " + volume); '
            'return "STOCK_SESSION_SETTINGS_READBACK musicvol=" + volume;'
        )
        stock_console(java, server, root, command, "STOCK_SESSION_SETTINGS_READBACK musicvol=50")
    print("STOCK_SESSION_SETTINGS_READBACK musicvol=50", flush=True)

def replay(args):
    sd = (args.output / "sdmc").resolve()
    if not args.title:
        sp.stage_direct_startup(sd)
    app = sd / "3ds/min3dstry"
    app.mkdir(parents=True, exist_ok=True)
    (app / "native-view.txt").touch()
    if args.status_server:
        shutil.copyfile(create_status_save(args), app / "singleplayer-save.msav")
    if args.server:
        (app / "server-endpoint.txt").write_text(f"127.0.0.1 {args.port}\n", encoding="ascii")
    movie = args.output / "session-database.ctm"
    record_movie(args, movie)

    azahar = sp.az.resolve_azahar_bin(args.azahar)
    if args.portable_profile:
        config = args.portable_profile / "config/qt-config.ini"
        log = args.portable_profile / "log/azahar_log.txt"
    else:
        config, log = sp.az.resolve_azahar_paths(azahar)
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    proc = rpc = server = None
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        isolated = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.write_text(sp.az.patch_qt_config_text((originals[config] or b"").decode("utf-8"), isolated),
                          encoding="utf-8")
        if args.server:
            server, server_log = stock_session(args, args.output / "stock-server")
        proc, rpc = sp._launch_azahar("new3ds", args.rom, azahar, config, log, movie)
        live = "true" if args.server else "false"
        if args.title:
            sp._wait_for_log(log, proc, r"UPSTREAM_BOOT mode=title\b", 90)
        else:
            sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_READY", 130)
            if server is not None:
                wait_for(server_log, server, r"Min3DStry ARM11 has connected", 30)
            paused = "false" if args.server else "true"
            sp._wait_for_log(log, proc, rf"UPSTREAM_NATIVE_SESSION open=true live={live} paused={paused}", 90)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_DATABASE open=true tab=[a-z0-9-]+", 75 if args.title else 25)
        capture_view = partial(capture, title_only=args.title)
        capture_view(rpc, args.output / "database.png", (49, 271), 6)
        # Allow the movie to press X. A key at the left edge is outside the catalog panel.
        time.sleep(22 if args.title else 4)
        capture_view(rpc, args.output / "database-keyboard.png", (45, 315), 6)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_DATABASE search results=[1-9]\d*", 60)
        capture_view(rpc, args.output / "database-search.png", (49, 271), 6)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_DATABASE detail=copper rows=[1-9]\d*", 25)
        # The selected Copper catalog row is amber. The detail pane has no selected row.
        capture_view(rpc, args.output / "database-copper.png", (49, 323), 6)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_DATABASE open=false", 35)
        if args.title:
            sp._wait_for_log(log, proc, r"UPSTREAM_SP_EXIT\b", 25)
        else:
            sp._wait_for_log(log, proc, rf"UPSTREAM_NATIVE_SESSION open=false live={live} paused=false", 25)
        if args.verify_settings:
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SETTINGS open=true", 40)
            capture(rpc, args.output / "session-settings.png", (49, 271), 6)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SETTINGS key=musicvol value=50", 40)
            capture(rpc, args.output / "session-settings-volume.png", (49, 271), 6)
            sp._wait_for_log(log, proc,
                rf"(?s)UPSTREAM_NATIVE_SETTINGS open=false.*?UPSTREAM_NATIVE_SESSION open=false live={live} paused=false", 38)
        if args.status_server:
            verify_status_panels(rpc, proc, log, args.output)
        if args.verify_dashboard:
            verify_dashboard(rpc, proc, log, args.output)
        if server is not None and server.poll() is not None:
            raise AssertionError("The stock server exited during the live database replay")
        print(f"UPSTREAM_NATIVE_DATABASE_REPLAY model=new3ds live={live} title={args.title} "
              "list=visible keyboard=visible copper=visible returned=true")
    finally:
        if rpc is not None:
            rpc.close()
        if proc is not None:
            sp._stop_proc(proc, azahar)
        if server is not None:
            stop(server)
        if log.is_file():
            shutil.copyfile(log, args.output / "azahar.log")
        for path, data in originals.items():
            if data is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(data)


    if args.verify_settings and (args.server or args.status_server):
        verify_settings_readback(args.java, args.server or args.status_server, app / "settings.bin")

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--portable-profile", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--server", type=Path, help="Use the stock v160.8 PC server for a live Glacier replay")
    mode.add_argument("--status-server", type=Path, help="Use the stock server to create an offline Waves/Alerts fixture")
    mode.add_argument("--title", action="store_true", help="Open the native database from the title screen")
    parser.add_argument("--java", default="java")
    parser.add_argument("--verify-settings", action="store_true", help="Also exercise the native Session Settings editor")
    parser.add_argument("--port", type=int, default=16733)
    parser.add_argument("--verify-dashboard", action="store_true", help="Exercise native Status tools")
    args = parser.parse_args()
    if args.title and args.verify_dashboard:
        parser.error("--verify-dashboard requires a gameplay session")
    if args.title and args.verify_settings:
        parser.error("--verify-settings requires a Session replay")
    args.output.mkdir(parents=True)
    replay(args)


if __name__ == "__main__":
    main()
