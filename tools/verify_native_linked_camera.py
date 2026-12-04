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


def capture(rpc, destination, panel_pixel=(277, 436), bottom_color_count=16):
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
    if colors["top_distinct_colors"] < 16 or colors["bottom_distinct_colors"] < bottom_color_count:
        raise AssertionError(f"Expected rendered content on both displays: {colors}")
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
               87: sp.KEY_SELECT, 94: sp.KEY_SELECT | (1 << 8), 176: sp.KEY_B,
               183: sp.KEY_Y, 215: sp.KEY_Y, 252: sp.KEY_B, 259: sp.KEY_X, 266: sp.KEY_RIGHT, 273: sp.KEY_B, 280: sp.KEY_B,
               287: sp.KEY_B, 300: sp.KEY_B, 308: sp.KEY_START, 316: sp.KEY_B,
               324: sp.KEY_START, 331: sp.KEY_UP, 337: sp.KEY_A, 343: sp.KEY_RIGHT, 349: sp.KEY_A}
    # Low-zoom frames can outlast a short pulse in either session mode.
    durations = {75: 1.8}
    if args.server:
        (app_data / "server-endpoint.txt").write_text(f"127.0.0.1 {args.port}\n", encoding="ascii")
    taps = {71: (160, 103), 80: (308, 204), 112: (50, 12), 119: (130, 227),
            126: (265, 12), 133: (45, 72), 141: (200, 123), 149: (160, 227),
            155: (240, 192), 162: (33, 227), 170: (33, 227),
            190: (200, 224), 197: (60, 76), 207: (203, 124), 222: (235, 74),
            228: (160, 91), 234: (160, 195), 240: (160, 142), 246: (160, 170), 294: (60, 227)}
    # Open object details, capture a stock terrain entry, then return to Inspect Actions.
    buttons = {(when + 28 if when >= 266 else when): mask for when, mask in buttons.items()}
    buttons.update({280: sp.KEY_B, 287: sp.KEY_B})
    taps = {(when + 28 if when >= 266 else when): point for when, point in taps.items()}
    taps.update({266: (160, 140), 273: (160, 62)})
    buttons = {(when + 20 if when >= 112 else when): mask for when, mask in buttons.items()}
    buttons.update({102: sp.KEY_X, 109: sp.KEY_Y, 116: sp.KEY_B, 123: sp.KEY_B})
    taps = {(when + 20 if when >= 112 else when): point for when, point in taps.items()}
    buttons = {(when + 20 if when >= 153 else when): mask for when, mask in buttons.items()}
    taps = {(when + 20 if when >= 153 else when): point for when, point in taps.items()}
    # Open the shared keyboard from schematic Search, then cancel back to Build.
    buttons = {(when + 20 if when >= 173 else when): mask for when, mask in buttons.items()}
    taps = {(when + 20 if when >= 173 else when): point for when, point in taps.items()}
    buttons.update({153: sp.KEY_Y, 171: sp.KEY_B, 179: sp.KEY_B})
    taps[161] = (160, 60)
    # Exercise stock recipe details and save a favourite before opening Schematics.
    buttons = {(when + 36 if when >= 153 else when): mask for when, mask in buttons.items()}
    taps = {(when + 36 if when >= 153 else when): point for when, point in taps.items()}
    buttons.update({153: sp.KEY_X, 161: sp.KEY_A, 169: sp.KEY_B, 184: sp.KEY_B})
    taps[176] = (194, 226)
    write_movie(replay, "new3ds", live=bool(args.server), seconds=481 + delay,
                taps={when + delay: point for when, point in taps.items()},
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
            if len(picks) < 2 or any(
                after != (before[0] + 1, before[1]) for before, after in zip(picks, picks[1:])
            ):
                raise AssertionError(f"Expected a world tap and single-tile Right steps at 0.25x: {picks}")
            sp._wait_for_log(log, proc, r"(?s)PRESENT factor=0\.25\b.*?PRESENT factor=0\.5\b", 10)
            capture(rpc, args.output / "world-0.5x-touch.png")
            sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_MAP_ZOOM factor=1\.5", 65)
            capture(rpc, args.output / "bottom-map.png", (44, 461))
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_PING x=\d+ y=\d+", 34)
            sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_MAP_OPTIONS open=true", 30)
            capture(rpc, args.output / "map-options.png", (49, 271), 6)
            sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_MAP_RETURN worldFactor=0\.5\b", 40)
            capture(rpc, args.output / "world-0.5x-after-map.png")
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_TAB tab=STATUS", 40)
            capture(rpc, args.output / "status.png", (49, 274), 6)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_STATUS resources=true", 30)
            capture(rpc, args.output / "resources.png", (49, 274), 6)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_TAB tab=BUILD", 35)
            capture(rpc, args.output / "build.png", (49, 272), 6)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_BUILD_DETAIL block=[a-z0-9-]+", 25)
            capture(rpc, args.output / "build-recipe-details.png", (49, 271), 6)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_BUILD_FAVOURITE block=[a-z0-9-]+ saved=true", 20)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SCHEMATICS_LIBRARY entries=\d+", 35)
            capture(rpc, args.output / "schematics-library.png", (49, 271), 6)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_KEYBOARD_VISIBILITY open=true", 28)
            capture(rpc, args.output / "bottom-keyboard.png", (49, 307), 6)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_KEYBOARD_VISIBILITY open=false", 28)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_RECIPE name=[a-z0-9-]+ staged=false", 40)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_DRAFT release=staged", 35)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_QUEUE paused=true", 45)
            capture(rpc, args.output / "plan-queue-paused.png", (49, 271), 6)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_QUEUE paused=false", 30)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_TOOL name=PILOT", 45)
            capture(rpc, args.output / "world-pilot.png")
            fire = "UPSTREAM_NATIVE_PILOT_FIRE live=true" if args.server else "UPSTREAM_SP_FIRE"
            sp._wait_for_log(log, proc, rf"(?s){fire} shooting=true.*?{fire} shooting=false", 35)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_CAMERA action=ZOOM_OUT factor=0\.25", 45)
            capture(rpc, args.output / "camera.png", (49, 271), 6)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_CAMERA action=CORE factor=0\.25 follow=false", 35)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_CAMERA action=RESET factor=1\.0", 35)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_CAMERA action=FOLLOW factor=1\.0 follow=true", 35)
            inspect = r"UPSTREAM_NATIVE_INSPECT open=\d+,\d+"
            sp._wait_for_log(log, proc, inspect, 35)
            capture(rpc, args.output / "inspect-button.png", (49, 271), 6)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_INSPECT_DETAIL content=[a-z0-9-]+", 35)
            capture(rpc, args.output / "inspect-stock-detail.png", (49, 271), 6)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_INSPECT_ACTIONS x=\d+ y=\d+", 22)
            capture(rpc, args.output / "inspect-actions.png", (49, 271), 6)
            sp._wait_for_log(log, proc, rf"(?s){inspect}.*?{inspect}", 40)
            capture(rpc, args.output / "inspect-stylus.png", (49, 271), 6)
            live = "true" if args.server else "false"
            paused = "false" if args.server else "true"
            sp._wait_for_log(log, proc, rf"UPSTREAM_NATIVE_SESSION open=true live={live} paused={paused}", 30)
            capture(rpc, args.output / "session.png", (49, 271), 6)
            sp._wait_for_log(log, proc, rf"UPSTREAM_NATIVE_SESSION open=false live={live} paused=false", 30)
            exit_marker = "UPSTREAM_LIVE_CONTROLS_LEFT" if args.server else "UPSTREAM_SP_EXIT"
            output = sp._wait_for_log(log, proc, rf"{exit_marker}\b", 55)
            if "UPSTREAM_TOUCH_PLAN " in output:
                raise AssertionError("Selecting a recipe committed a build plan")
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
          "screens=2 hardware_chords=2 touch=ok cursor=ok map=independent tabs=ok selection=uncommitted", flush=True)


if __name__ == "__main__":
    main()
