"""Exercise real linked world zoom and the bottom map in the native game."""

import argparse
from pathlib import Path
import re
import shutil
import time

import verify_upstream_singleplayer as sp
from verify_upstream_factory_plans import write_movie
from verify_stock_inventory_transfer import stock_session
from verify_upstream_live_net import stop, wait_for


def capture(rpc, destination, panel_pixel=(277, 436)):
    world_samples = tuple((x, y) for y in range(16, 240, 24) for x in range(16, 400, 24))
    deadline = time.monotonic() + 5
    while True:
        png = rpc.screenshot(res_scale=1)
        colors = sp.az.inspect_png(png, (panel_pixel, *world_samples))
        if colors["samples"][panel_pixel] == (38, 45, 52) or time.monotonic() >= deadline:
            destination.write_bytes(png)
            break
        time.sleep(0.15)
    if (colors["width"], colors["height"]) != (400, 480):
        raise AssertionError(f"Expected native stacked screens: {colors}")
    if min(colors["top_distinct_colors"], colors["bottom_distinct_colors"]) < 16:
        raise AssertionError(f"Expected world art on both displays: {colors}")
    if colors["samples"][panel_pixel] != (38, 45, 52):
        raise AssertionError(f"Missing bottom panel at {panel_pixel}: {colors['samples'][panel_pixel]}")
    return tuple(colors["samples"][point] for point in world_samples)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--server", type=Path, help="Use the unmodified v160.8 server for a live Glacier match")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16672)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    sd = (args.output / "sdmc").resolve()
    (sd / "3ds/min3dstry").mkdir(parents=True, exist_ok=True)
    sp.stage_direct_startup(sd)
    app_data = sd / "3ds/min3dstry"
    (app_data / "native-view.txt").touch()
    replay = args.output / "linked-camera.ctm"
    delay = 18 if args.server else 0
    buttons = {54: sp.KEY_SELECT | (1 << 9), 64: sp.KEY_SELECT | (1 << 9), 75: sp.KEY_RIGHT,
               87: sp.KEY_SELECT, 94: sp.KEY_SELECT | (1 << 8), 103: sp.KEY_B, 114: sp.KEY_START}
    # A live dual-screen frame at 0.25x can outlast a short input pulse.
    # Allow stock cursor repeats while still checking that each step is exactly one tile.
    durations = {75: 1.8 if args.server else 0.22, 114: 4}
    if args.server:
        (app_data / "server-endpoint.txt").write_text(f"127.0.0.1 {args.port}\n", encoding="ascii")
    write_movie(replay, "new3ds", live=bool(args.server), seconds=122 + delay,
                taps={71 + delay: (160, 103), 80 + delay: (308, 204)},
                buttons={when + delay: mask for when, mask in buttons.items()} |
                        ({0: sp.KEY_X} if args.server else {}),
                button_durations={when + delay: length for when, length in durations.items()})
    azahar = sp.az.resolve_azahar_bin(args.azahar)
    config, log = sp.az.resolve_azahar_paths(azahar)
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    isolated = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
    server = None
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        initial = (originals[config] or b"").decode("utf-8")
        config.write_text(sp.az.patch_qt_config_text(initial, isolated), encoding="utf-8")
        if args.server:
            server, server_log = stock_session(args, args.output / "stock-server")
        proc, rpc = sp._launch_azahar("new3ds", args.rom, azahar, config, log, replay)
        try:
            sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_READY top=400x240 bottom=320x192 factor=1\.0", 130)
            if server is not None:
                wait_for(server_log, server, r"Min3DStry ARM11 has connected", 30)
            normal = capture(rpc, args.output / "world-1x.png")
            sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_ZOOM factor=0\.5 span=40\.0x24\.0", 60)
            sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_PRESENT factor=0\.5\b", 10)
            capture(rpc, args.output / "world-0.5x.png")
            sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_ZOOM factor=0\.25 span=80\.0x48\.0", 40)
            sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_PRESENT factor=0\.25\b", 10)
            low = capture(rpc, args.output / "world-0.25x.png")
            if sum(a != b for a, b in zip(low, normal)) < len(normal) // 4:
                raise AssertionError("Lowest stop did not change enough of the top world view")
            output = sp._wait_for_log(log, proc,
                r"(?s)factor=0\.25 span=80\.0x48\.0.*?factor=0\.5 span=40\.0x24\.0", 45)
            if "UPSTREAM_LINKED_MAP open=true" in output or "UPSTREAM_SP_SAVED " in output:
                raise AssertionError("The zoom chord leaked a map or save action")
            picks = [(int(x), int(y)) for x, y in re.findall(
                r"UPSTREAM_LINKED_WORLD_CURSOR x=(\d+) y=(\d+) factor=0\.25\b", output)]
            if len(picks) < 2 or (not args.server and len(picks) != 2) or any(
                after != (before[0] + 1, before[1]) for before, after in zip(picks, picks[1:])
            ):
                raise AssertionError(f"Expected a world tap and single-tile Right steps at 0.25x: {picks}")
            sp._wait_for_log(log, proc, r"(?s)PRESENT factor=0\.25\b.*?PRESENT factor=0\.5\b", 10)
            capture(rpc, args.output / "world-0.5x-touch.png")
            sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_MAP_ZOOM factor=1\.5", 65)
            capture(rpc, args.output / "bottom-map.png", (44, 461))
            sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_MAP_RETURN worldFactor=0\.5\b", 40)
            capture(rpc, args.output / "world-0.5x-after-map.png")
            exit_marker = "UPSTREAM_LIVE_CONTROLS_LEFT" if args.server else "UPSTREAM_SP_EXIT"
            sp._wait_for_log(log, proc, rf"{exit_marker}\b", 55)
        finally:
            rpc.close()
            sp._stop_proc(proc, azahar)
            if log.is_file():
                shutil.copyfile(log, args.output / "azahar.log")
    finally:
        if server is not None:
            stop(server)
        for path, data in originals.items():
            if data is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(data)
    print(f"UPSTREAM_LINKED_CAMERA_EMULATOR model=new3ds live={bool(args.server)} "
          "screens=2 hardware_chords=2 touch=ok cursor=ok map=independent", flush=True)


if __name__ == "__main__":
    main()
