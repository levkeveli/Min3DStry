#!/usr/bin/env python3
"""Capture the native Session Core Database and its shared keyboard in Azahar."""

import argparse
from pathlib import Path
import shutil

import verify_upstream_singleplayer as sp
from verify_native_linked_camera import capture
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import write_movie
from verify_upstream_live_net import stop, wait_for


def record_movie(args, movie):
    # Allow the stock world and linked renderer to initialize before opening Session.
    start = 75 if args.server else 55
    buttons = {start: sp.KEY_START, start + 14: sp.KEY_X, start + 58: sp.KEY_A,
               start + 66: sp.KEY_B, start + 74: sp.KEY_B, start + 82: sp.KEY_B}
    if args.server:
        buttons[0] = sp.KEY_X
    taps = {
        start + 7: (160, 192 if args.server else 166),  # Core database in Session
        start + 22: (80, 190),   # c
        start + 27: (272, 117),  # o
        start + 32: (304, 117),  # p
        start + 37: (304, 117),  # p
        start + 42: (80, 117),   # e
        start + 47: (112, 117),  # r
        start + 52: (260, 225),  # Done
    }
    length = start + 95
    if args.verify_settings:
        buttons.update({start + 93: sp.KEY_START, start + 141: sp.KEY_B, start + 148: sp.KEY_B,
                        start + 155: sp.KEY_B, start + 162: sp.KEY_B})
        if args.server:
            taps[start + 100] = (274, 225)  # Second live Session page
        taps.update({start + 107: (160, 62 if args.server else 137),  # Settings
                     start + 115: (160, 112),  # Sound
                     start + 123: (160, 86),   # Music volume
                     start + 132: (160, 98)})  # Half volume
        length = start + 175
    write_movie(movie, "new3ds", live=bool(args.server), seconds=length, taps=taps, buttons=buttons)


def replay(args):
    sd = (args.output / "sdmc").resolve()
    sp.stage_direct_startup(sd)
    app = sd / "3ds/min3dstry"
    (app / "native-view.txt").touch()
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
        sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_READY", 130)
        if server is not None:
            wait_for(server_log, server, r"Min3DStry ARM11 has connected", 30)
        live = "true" if args.server else "false"
        paused = "false" if args.server else "true"
        sp._wait_for_log(log, proc, rf"UPSTREAM_NATIVE_SESSION open=true live={live} paused={paused}", 90)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_DATABASE open=true tab=[a-z0-9-]+", 25)
        capture(rpc, args.output / "database.png", (49, 271), 6)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_KEYBOARD_VISIBILITY open=true", 25)
        capture(rpc, args.output / "database-keyboard.png", (49, 307), 6)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_DATABASE search results=[1-9]\d*", 60)
        capture(rpc, args.output / "database-search.png", (49, 271), 6)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_DATABASE detail=copper rows=[1-9]\d*", 25)
        capture(rpc, args.output / "database-copper.png", (49, 271), 6)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_DATABASE open=false", 35)
        sp._wait_for_log(log, proc, rf"UPSTREAM_NATIVE_SESSION open=false live={live} paused=false", 25)
        if args.verify_settings:
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SETTINGS open=true", 40)
            capture(rpc, args.output / "session-settings.png", (49, 271), 6)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SETTINGS key=musicvol value=50", 40)
            capture(rpc, args.output / "session-settings-volume.png", (49, 271), 6)
            sp._wait_for_log(log, proc,
                rf"(?s)UPSTREAM_NATIVE_SETTINGS open=false.*?UPSTREAM_NATIVE_SESSION open=false live={live} paused=false", 38)
        if server is not None and server.poll() is not None:
            raise AssertionError("The stock server exited during the live database replay")
        print(f"UPSTREAM_NATIVE_DATABASE_REPLAY model=new3ds live={live} list=visible keyboard=visible copper=visible resumed=true")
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


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--portable-profile", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--server", type=Path, help="Use the stock v160.8 PC server for a live Glacier replay")
    parser.add_argument("--java", default="java")
    parser.add_argument("--verify-settings", action="store_true", help="Also exercise the native Session Settings editor")
    parser.add_argument("--port", type=int, default=16733)
    args = parser.parse_args()
    args.output.mkdir(parents=True)
    replay(args)


if __name__ == "__main__":
    main()
