#!/usr/bin/env python3
"""Verify the native START menu with local gameplay or an unmodified PC server."""

import argparse
import re
import shutil
import time
from pathlib import Path

import verify_upstream_singleplayer as sp
from verify_native_linked_camera import capture
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command, write_movie
from verify_upstream_live_net import stop, wait_for


def stock_tick(server, log, marker):
    js = (
        "const player=Groups.player.find(p => String(p.name)==='Min3DStry ARM11'); "
        "if(Vars.state.isPaused() || player === null) throw 'Stock match is paused or client left'; "
        f"return '{marker}' + Math.floor(Vars.state.tick);"
    )
    stock_command(server, log, "js (() => {" + js + "})()", marker + r"\d+")
    lines = log.read_text(encoding="utf-8", errors="replace")
    return int(re.search(re.escape(marker) + r"(\d+)", lines).group(1))


def replay(args):
    output = args.output.resolve()
    sd = output / "sdmc"
    sp.stage_direct_startup(sd)
    app = sd / "3ds/min3dstry"
    (app / "native-view.txt").touch()
    live = args.server is not None
    buttons = {55: sp.KEY_START, 86: sp.KEY_B, 95: sp.KEY_START, 103: sp.KEY_UP,
               110: sp.KEY_A, 118: sp.KEY_A, 127: sp.KEY_A, 134: sp.KEY_RIGHT, 141: sp.KEY_A}
    taps = {66: (160, 112) if live else (160, 86)}
    durations = {}
    if live:
        (app / "server-endpoint.txt").write_text(f"127.0.0.1 {args.port}\n", encoding="ascii")
        buttons.update({0: sp.KEY_X, 76: sp.KEY_B})
        durations[0] = 22
    movie = output / "native-session.ctm"
    write_movie(movie, "new3ds", live=live, seconds=154, taps=taps, buttons=buttons, button_durations=durations)

    azahar = sp.az.resolve_azahar_bin(args.azahar)
    if args.portable_profile:
        config = args.portable_profile / "config/qt-config.ini"
        log = args.portable_profile / "log/azahar_log.txt"
    else:
        config, log = sp.az.resolve_azahar_paths(azahar)
    original = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    server = proc = rpc = None
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        storage = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.write_text(sp.az.patch_qt_config_text((original[config] or b"").decode("utf-8"), storage),
                          encoding="utf-8")
        if live:
            server, server_log = stock_session(args, output / "stock-server")
        proc, rpc = sp._launch_azahar("new3ds", args.rom, azahar, config, log, movie)
        sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_READY", 130)
        if live:
            wait_for(server_log, server, r"Min3DStry ARM11 has connected", 30)
            opened = r"UPSTREAM_NATIVE_SESSION open=true live=true paused=false"
        else:
            opened = r"UPSTREAM_NATIVE_SESSION open=true live=false paused=true"
        sp._wait_for_log(log, proc, opened, 85)
        capture(rpc, output / "session.png", (49, 271), 6)
        if live:
            first = stock_tick(server, server_log, "STOCK_START_MENU_FIRST_TICK=")
            time.sleep(12)
            following = stock_tick(server, server_log, "STOCK_START_MENU_SECOND_TICK=")
            if following <= first:
                raise AssertionError(f"Stock server did not advance while Session was open: {first} -> {following}")
            if re.search(r"UPSTREAM_NATIVE_SESSION open=false", log.read_text(encoding="utf-8", errors="replace")):
                raise AssertionError("Session closed before the stock tick samples")
        else:
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SESSION saved=true", 38)
        closed = rf"UPSTREAM_NATIVE_SESSION open=false live={str(live).lower()} paused=false"
        sp._wait_for_log(log, proc, closed, 50)
        marker = r"UPSTREAM_LIVE_CONTROLS_LEFT" if live else r"UPSTREAM_SP_EXIT\b"
        transcript = sp._wait_for_log(log, proc, marker, 90)
        if len(re.findall(opened, transcript)) != 2:
            raise AssertionError("Expected one visible resume before opening Session again to exit")
        print(f"UPSTREAM_NATIVE_SESSION_REPLAY live={str(live).lower()} "
              "open=verified closed=verified cancel=kept_session exit=confirmed", flush=True)
    finally:
        if rpc is not None:
            rpc.close()
        if proc is not None:
            sp._stop_proc(proc, azahar)
            if log.is_file():
                shutil.copyfile(log, output / "azahar.log")
        if server is not None:
            stop(server)
        for path, data in original.items():
            if data is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(data)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--server", type=Path, help="Use an unmodified stock PC server")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16675)
    parser.add_argument("--azahar")
    parser.add_argument("--portable-profile", type=Path)
    args = parser.parse_args()
    if args.server:
        args.server = args.server.resolve()
    replay(args)


if __name__ == "__main__":
    main()
