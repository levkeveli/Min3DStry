"""Exercise real linked world zoom and the bottom map in the native game."""

import argparse
from pathlib import Path
import re
import shutil
import time

import verify_upstream_singleplayer as sp
from linked_performance import RECORD as LINKED_PERF, read_windows
from verify_upstream_factory_plans import stock_command, write_movie
from verify_stock_inventory_transfer import stock_session
from verify_upstream_live_net import stop, wait_for


def capture(rpc, destination, panel_pixel=(277, 436), bottom_color_count=16, *,
            title_only=False, top_color_count=16, panel_color=(38, 45, 52)):
    world_samples = tuple((x, y) for y in range(16, 240, 24) for x in range(16, 400, 24))
    deadline = time.monotonic() + 5
    while True:
        png = rpc.screenshot(res_scale=1)
        colors = sp.az.inspect_png(png, (panel_pixel, *world_samples))
        if colors["samples"][panel_pixel] == panel_color or time.monotonic() >= deadline:
            destination.write_bytes(png)
            break
        time.sleep(0.15)
    if (colors["width"], colors["height"]) != (400, 480):
        raise AssertionError(f"Expected native stacked screens: {colors}")
    top_correct = (colors["top_distinct_colors"] <= 2 if title_only
                   else colors["top_distinct_colors"] >= top_color_count)
    if not top_correct or colors["bottom_distinct_colors"] < bottom_color_count:
        raise AssertionError(f"Unexpected top or bottom display content: {colors}")
    if colors["samples"][panel_pixel] != panel_color:
        raise AssertionError(f"Missing bottom panel at {panel_pixel}: {colors['samples'][panel_pixel]}")
    return tuple(colors["samples"][point] for point in world_samples)



def verify_pilot_camera(proc, rpc, log, output, live):
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_WORLD_TOOLS open=true page=primary", 95)
    capture(rpc, output / "world-tools-primary.png", (42, 294), 8, panel_color=(208, 170, 101))
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_TOOL name=PILOT", 100)
    fire = "UPSTREAM_NATIVE_PILOT_FIRE live=true" if live else "UPSTREAM_SP_FIRE"
    sp._wait_for_log(log, proc, rf"(?s){fire} shooting=true.*?{fire} shooting=false", 55)
    pilot_and_panels = sp._wait_for_log(log, proc,
        r"(?s)UPSTREAM_NATIVE_TOOL name=PILOT.*?UPSTREAM_LINKED_MAP open=true.*?"
        r"UPSTREAM_LINKED_MAP_ZOOM factor=1\.5.*?UPSTREAM_LINKED_MAP open=false.*?"
        r"UPSTREAM_NATIVE_SESSION open=true.*?UPSTREAM_NATIVE_SESSION open=false.*?"
        r"UPSTREAM_NATIVE_RECIPE name=conveyor staged=false", 90)
    if re.findall(rf"{fire} shooting=(true|false)", pilot_and_panels) != ["true", "false"]:
        raise AssertionError("A shoulder press in the map or Session leaked into Pilot fire")
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_DRAFT release=staged", 25)

    actions = (
        ("ZOOM_OUT", "0.5", None),
        ("ZOOM_OUT", "0.25", None),
        ("CORE", "0.25", False),
        ("RESET", "1.0", None),
        ("FOLLOW", "1.0", True),
        ("ZOOM_IN", "2.0", None),
        ("RESET", "1.0", None),
    )
    stages = []
    sequence = "(?s)"
    for action, factor, following in actions:
        active = re.escape(factor)
        follow = "(?:true|false)" if following is None else str(following).lower()
        event = rf"UPSTREAM_NATIVE_CAMERA action={action} factor={active} follow={follow} draft="
        pattern = sequence + event + r"([^\s]+)"
        history = sp._wait_for_log(log, proc, pattern, 55)
        stages.append(re.search(pattern, history).group(1))
        sequence += event + r"[^\s]+.*?"
        if action == "ZOOM_OUT" or factor == "2.0":
            sp._wait_for_log(log, proc, rf"UPSTREAM_LINKED_WORLD_PRESENT factor={active}\b", 15)
            capture(rpc, output / f"camera-{factor}x.png", (49, 271), 6)
    if stages[0] == "none" or len(set(stages)) != 1:
        raise AssertionError(f"Camera actions changed the staged tiles: {stages}")
    if "UPSTREAM_TOUCH_PLAN " in history:
        raise AssertionError("Pilot or Camera committed a staged build")
    print(f"UPSTREAM_NATIVE_PILOT_CAMERA_REPLAY live={str(live).lower()} "
          f"fire=started_stopped panels=isolated zoom=0.25,0.5,1,2 draft={stages[0]}", flush=True)


def verify_zoom_persistence(args, azahar, config, log, server, server_log):
    for stage in ("set", "reopen"):
        selecting = stage == "set"
        live = not selecting and server is not None
        movie = args.output / f"zoom-{stage}.ctm"
        buttons = {55: sp.KEY_SELECT | (1 << 9), 63: sp.KEY_SELECT | (1 << 9)} if selecting else {}
        if live:
            buttons[0] = sp.KEY_X
        write_movie(movie, "new3ds", live=live, taps={}, buttons=buttons, seconds=75,
                    button_durations={0: 22})
        proc, rpc = sp._launch_azahar("new3ds", args.rom, azahar, config, log, movie)
        try:
            factor = "1.0" if selecting else "0.25"
            first_frame = r"UPSTREAM_LINKED_WORLD_READY top=400x240 bottom=320x192 factor="
            output = sp._wait_for_log(log, proc, first_frame + r"[\d.]+", 130)
            actual = re.search(first_frame + r"([\d.]+)", output).group(1)
            if actual != factor:
                raise AssertionError(f"{stage}: expected first frame at {factor}x, got {actual}x")
            if selecting:
                sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_PRESENT factor=0\.25\b", 90)
            if live:
                wait_for(server_log, server, r"Min3DStry ARM11 has connected", 30)
        finally:
            rpc.close()
            sp._stop_proc(proc, azahar)
            if log.is_file():
                shutil.copyfile(log, args.output / f"zoom-{stage}.log")
    print(f"UPSTREAM_NATIVE_ZOOM_PERSISTED original=1.0 restored=0.25 live={live}", flush=True)


def verify_small_world(args, azahar, config, log, app_data):
    work = args.output / "stock-small-map"
    server, stock_log = stock_session(args, work)
    try:
        script = """
            const world=Vars.world, rules=Vars.state.rules;
            const Tile=Packages.mindustry.world.Tile;
            rules.waves=false;
            rules.weather.clear();
            world.beginMapLoad();
            const tiles=world.resize(32,24);
            for(let y=0;y<24;y++){
                for(let x=0;x<32;x++) tiles.set(x,y,new Tile(x,y,Blocks.stone.id,Blocks.air.id,Blocks.air.id));
            }
            world.tile(12,12).setBlock(Blocks.coreShard,rules.defaultTeam,0);
            world.endMapLoad();
            return 'STOCK_SMALL_CAMERA_FIXTURE';
        """
        stock_command(server, stock_log, "js (()=>{" + " ".join(script.splitlines()) + "})()", "STOCK_SMALL_CAMERA_FIXTURE")
        stock_command(server, stock_log, "save small-camera", r"Saved to .*small-camera\.msav")
    finally:
        stop(server)
    shutil.copyfile(work / "config/saves/small-camera.msav", app_data / "singleplayer-save.msav")

    movie = args.output / "small-camera.ctm"
    write_movie(movie, "new3ds", seconds=177, button_durations={159: 0.21},
                buttons={83: sp.KEY_B, 90: sp.KEY_SELECT | (1 << 9), 98: sp.KEY_SELECT | (1 << 9), 159: sp.KEY_RIGHT},
                taps={55: (160, 225), 69: (80, 192), 76: (160, 195),
                      108: (100, 120), 114: (246, 120), 120: (160, 66), 126: (160, 182),
                      132: (112, 168), 139: (236, 168), 146: (236, 76), 153: (112, 76)})
    proc, rpc = sp._launch_azahar("new3ds", args.rom, azahar, config, log, movie)
    try:
        sp._wait_for_log(log, proc, r"UPSTREAM_SP_LOADED source=save map=Glacier size=32x24", 130)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_CAMERA action=CORE factor=1\.0 follow=false", 85)
        sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_ZOOM factor=0\.25 span=80\.0x48\.0", 40)
        sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_PRESENT factor=0\.25\b", 20)
        png = rpc.screenshot(res_scale=1)
        (args.output / "small-map-at-quarter.png").write_bytes(png)
        # Count the visible rectangle along one horizontal and vertical line on each display.
        traces = (tuple((x, 132) for x in range(400)), tuple((205, y) for y in range(240)),
                  tuple((x, 370) for x in range(40, 360)), tuple((205, y) for y in range(264, 432)))
        pixels = sp.az.inspect_png(png, sum(traces, ()))["samples"]
        for trace, background, expected in zip(traces, ((24, 27, 32), (24, 27, 32), (21, 25, 29), (21, 25, 29)),
                                               ((138, 297), (63, 182), (150, 277), (314, 409))):
            visible = [point for point in trace if pixels[point] != background]
            axis = int(trace[0][0] == trace[1][0])
            actual = (visible[0][axis], visible[-1][axis]) if visible else ()
            if len(actual) != 2 or any(abs(a - b) > 1 for a, b in zip(actual, expected)):
                raise AssertionError(f"Incorrect rendered small-map extent: {actual}, expected {expected}")

        target = r"UPSTREAM_LINKED_WORLD_CURSOR x=1 y=23 factor=0\.25\b"
        history = sp._wait_for_log(log, proc, target, 85)
        after_zoom = history.split("UPSTREAM_LINKED_WORLD_PRESENT factor=0.25", 1)[1]
        picks = [(int(x), int(y)) for x, y in re.findall(
            r"UPSTREAM_LINKED_WORLD_CURSOR x=(\d+) y=(\d+) factor=0\.25", after_zoom)]
        if picks != [(0, 0), (31, 0), (31, 23), (0, 23), (1, 23)]:
            raise AssertionError(f"Unexpected small-map cursor sequence: {picks}")
        print(f"UPSTREAM_NATIVE_SMALL_MAP_REPLAY size=32x24 span=80x48 picks={picks}", flush=True)
    finally:
        rpc.close()
        sp._stop_proc(proc, azahar)
        if log.is_file():
            shutil.copyfile(log, args.output / "azahar.log")


def verify_inspect(proc, rpc, log, output, live):
    inspect = r"UPSTREAM_NATIVE_INSPECT open=(\d+,\d+)"
    opened = sp._wait_for_log(log, proc, inspect, 60)
    first = re.search(inspect, opened).group(1)
    capture(rpc, output / "inspect-button.png", (49, 271), 6)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_INSPECT_DETAIL content=[a-z0-9-]+", 35)
    capture(rpc, output / "inspect-stock-detail.png", (49, 271), 6)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_INSPECT_ACTIONS x=\d+ y=\d+", 30)
    capture(rpc, output / "inspect-actions.png", (49, 271), 6)
    reopened = sp._wait_for_log(log, proc, rf"(?s){inspect}.*?{inspect}", 40)
    if re.findall(inspect, reopened)[:2] != [first, first]:
        raise AssertionError("Button and stylus Inspect must open the same tile")
    capture(rpc, output / "inspect-stylus.png", (49, 271), 6)
    print(f"[PASS] New 3DS {'stock-server' if live else 'offline'} Inspect at {first}: button, detail, Actions, touch",
          flush=True)


def verify_inspect_draft(proc, rpc, log, output):
    stage = r"UPSTREAM_LINKED_WORLD_CURSOR x=(\d+) y=(\d+) factor=1\.0"
    stage += r".*?UPSTREAM_NATIVE_DRAFT capture=SINGLE.*?UPSTREAM_NATIVE_DRAFT release=staged"
    target = r"UPSTREAM_NATIVE_INSPECT open=(\d+,\d+)"
    camera = r"UPSTREAM_NATIVE_CAMERA action=ZOOM_OUT factor=0\.5 follow=\w+ draft=(\S+)"
    sequence = rf"(?s){stage}.*?{target}.*?{target}.*?{camera}"
    sp._wait_for_log(log, proc, rf"(?s){stage}.*?{target}", 110)
    capture(rpc, output / "draft-inspect-button.png", (49, 271), 6)
    sp._wait_for_log(log, proc, rf"(?s){stage}.*?{target}.*?{target}", 50)
    capture(rpc, output / "draft-inspect-tools.png", (49, 271), 6)
    history = sp._wait_for_log(log, proc, sequence, 60)
    match = re.search(sequence, history)
    x, y, button, stylus, endpoints = match.groups()
    tile = f"{x},{y}"
    if button != tile or stylus != tile or endpoints != f"{tile}-{tile}":
        raise AssertionError(f"Inspect changed the selected tile or draft: {match.groups()}")
    if "UPSTREAM_NATIVE_DRAFT submit=" in match.group():
        raise AssertionError("Inspect submitted the staged placement")
    print(f"[PASS] Inspect at {tile} via X and Tools preserved the unsubmitted draft {endpoints}", flush=True)


def verify_frame_pacing(proc, rpc, log, output, live):
    mode = "client" if live else "offline"
    normal = rf"{LINKED_PERF} mode={mode} zoom=1\.0\b"
    wide = rf"{LINKED_PERF} mode={mode} zoom=0\.25\b"
    map_open = "UPSTREAM_LINKED_MAP open=true"
    map_closed = "UPSTREAM_LINKED_MAP open=false"
    status = "UPSTREAM_NATIVE_TAB tab=STATUS"
    world = "UPSTREAM_NATIVE_TAB tab=WORLD"
    sp._wait_for_log(log, proc, normal, 60)
    capture(rpc, output / "pacing-world-1x.png")
    sp._wait_for_log(log, proc, wide, 150)
    capture(rpc, output / "pacing-world-quarter.png")
    sp._wait_for_log(log, proc, rf"(?s){map_open}.*?{map_closed}.*?{wide}", 185)
    trace = sp._wait_for_log(log, proc, rf"(?s){status}.*?{world}.*?{normal}", 115)
    for opened, closed in ((map_open, map_closed), (status, world)):
        hidden = re.search(rf"(?s){opened}.*?{closed}", trace)
        if hidden is None or LINKED_PERF in hidden.group():
            raise AssertionError("A gameplay cadence window included a hidden World view")
    windows = read_windows(trace)
    if any(window.min_linear_free <= 0 or window.mode != mode for window in windows):
        raise AssertionError("Invalid frame timing memory or mode")
    print(f"[PASS] New 3DS emulator {mode}: frame windows at 1× and 0.25×, Map and Status excluded", flush=True)


def verify_frame_pacing_menu(proc, rpc, log, output, app_data, live):
    mode = "client" if live else "offline"
    record = rf"{LINKED_PERF} mode={mode} zoom=1\.0\b"
    log_file = app_data / "linked-frame-perf.log"
    flag = app_data / "linked-frame-perf.txt"
    advanced = sp._wait_for_log(log, proc, "UPSTREAM_NATIVE_ADVANCED frame_cadence=false", 105)
    if LINKED_PERF + " " in advanced or log_file.exists() or flag.exists():
        raise AssertionError("Cadence logged before it was enabled")
    (output / "pacing-advanced-off.png").write_bytes(rpc.screenshot(res_scale=1))
    sp._wait_for_log(log, proc, "UPSTREAM_LINKED_PERF_OPTION enabled=true", 30)
    (output / "pacing-advanced-on.png").write_bytes(rpc.screenshot(res_scale=1))
    trace = sp._wait_for_log(log, proc, record, 75)
    deadline = time.monotonic() + 6
    while not log_file.is_file() or not log_file.stat().st_size:
        if time.monotonic() >= deadline:
            raise AssertionError("The debug cadence record did not reach SD storage")
        time.sleep(0.15)
    if not flag.is_file() or read_windows(log_file.read_text(encoding="ascii"))[0] != read_windows(trace)[0]:
        raise AssertionError("The first SD cadence record disagrees with the debug log")
    disabled = "UPSTREAM_LINKED_PERF_OPTION enabled=false"
    history = sp._wait_for_log(log, proc, disabled, 95)
    snapshot = log_file.read_bytes()
    if read_windows(snapshot.decode("ascii")) != read_windows(history) or flag.exists():
        raise AssertionError("Complete cadence records were lost or disable failed to clear the flag")
    sp._wait_for_log(log, proc, rf"(?s){disabled}.*?UPSTREAM_NATIVE_SESSION open=false", 35)
    time.sleep(15)
    if log_file.read_bytes() != snapshot or LINKED_PERF + " " in log.read_text(encoding="utf-8").split(disabled, 1)[1]:
        raise AssertionError("Cadence continued after disable and resume")
    shutil.copyfile(log_file, output / log_file.name)
    print(f"[PASS] New 3DS emulator {mode}: Advanced cadence toggle and matching SD records", flush=True)


def verify_stock_workload(proc, rpc, output, app_data, zoom):
    sd_log = app_data / "linked-frame-perf.log"
    deadline = time.monotonic() + (150 if zoom == 1.0 else 550)
    while proc.poll() is None and time.monotonic() < deadline:
        if sd_log.is_file():
            records = sd_log.read_text(encoding="ascii").rpartition("\n")[0]
            if records:
                windows = read_windows(records)
                loaded = next((window for window in windows if window.mode == "offline" and window.zoom == zoom
                               and window.enemies >= 20 and window.turrets >= 15 and window.loaded_belts >= 400), None)
                if loaded is not None:
                    capture(rpc, output / "stock-workload-world.png")
                    (output / sd_log.name).write_bytes((records + "\n").encode("ascii"))
                    print(f"[PASS] New 3DS emulator captured a complete {zoom:g}x Glacier SD window "
                          f"with {loaded.enemies} enemies, {loaded.turrets} turrets, and {loaded.loaded_belts} loaded belts",
                          flush=True)
                    return
        time.sleep(0.5)
    raise AssertionError(f"No complete {zoom:g}x high-load window from the stock Glacier hardware fixture")


def verify_tab_routing(proc, rpc, log, output, server, server_log):
    waves_open = r"UPSTREAM_NATIVE_WAVES open=true"
    sp._wait_for_log(log, proc, waves_open, 125)
    capture(rpc, output / "waves-modal.png", (49, 271), 6)
    detail = r"UPSTREAM_NATIVE_BUILD_DETAIL block=[a-z0-9-]+"
    sp._wait_for_log(log, proc, rf"(?s)UPSTREAM_NATIVE_WAVES open=false.*?{detail}", 85)
    capture(rpc, output / "build-details-modal.png", (49, 271), 6)
    history = sp._wait_for_log(log, proc, r"UPSTREAM_LIVE_CONTROLS_LEFT\b", 125)
    wait_for(server_log, server, r"Min3DStry ARM11 has disconnected[^\r\n]*\(closed\)", 15)
    sequence = re.findall(r"UPSTREAM_NATIVE_TAB tab=(STATUS|WORLD|BUILD)|"
                          r"UPSTREAM_NATIVE_WAVES (open=(?:true|false))|"
                          r"UPSTREAM_NATIVE_BUILD_(DETAIL) block=[a-z0-9-]+", history)
    actual = [tab or wave_state or detail.lower() for tab, wave_state, detail in sequence]
    expected = ["STATUS", "BUILD", "STATUS", "WORLD", "BUILD", "WORLD", "STATUS",
                "open=true", "open=false", "BUILD", "detail", "WORLD"]
    if actual != expected:
        raise AssertionError(f"Unexpected tab routing across button wrap, touch and modal input: {actual}")
    if "UPSTREAM_LINKED_WORLD_CURSOR x=85 y=26 factor=1.0" not in history:
        raise AssertionError("The first World tap after the modal did not reach the shared cursor")
    if re.search(r"UPSTREAM_(?:TOUCH_PLAN|NATIVE_DRAFT submit|NATIVE_RECIPE|NATIVE_WAVES sent=true|LINKED_MAP open=true)", history):
        raise AssertionError("Navigation or modal input triggered a build, recipe selection, wave or map")
    print("UPSTREAM_NATIVE_TAB_REPLAY button_wrap=both touch=direct waves=owned details=owned world_cursor=restored",
          flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--portable-profile", type=Path, help="Use the specified Azahar user directory")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--pilot-camera-only", action="store_true", help="Exercise Pilot and all native Camera stops")
    mode.add_argument("--inspect-only", action="store_true", help="Exercise both Inspect routes and read stock details")
    mode.add_argument("--inspect-draft-only", action="store_true", help="Inspect via X and More tools with a staged draft")
    mode.add_argument("--build-only", action="store_true", help="Exercise both Build Details routes and favourites")
    mode.add_argument("--tabs-only", action="store_true", help="Verify tab wrapping and modal ownership on stock Glacier")
    mode.add_argument("--bindings-only", action="store_true", help="Swap Build face buttons and verify Map isolation")
    mode.add_argument("--zoom-persistence-only", action="store_true",
                      help="Set the world zoom offline and verify it after relaunch, live if a server is provided")
    mode.add_argument("--small-map-only", action="store_true", help="Verify small-map edges using a stock Java fixture")
    mode.add_argument("--pacing-only", action="store_true", help="Verify linked gameplay cadence and overlay isolation")
    mode.add_argument("--pacing-menu-only", action="store_true", help="Verify the cadence toggle and persisted SD log")
    mode.add_argument("--workload-only", action="store_true", help="Open the stock Glacier hardware fixture and verify its SD records")
    parser.add_argument("--workload-zoom", type=float, choices=(1.0, 0.25),
                        help="Run --workload-only at the specified world magnification (default: 1.0)")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--server", type=Path, help="Stock v160.8 server JAR for the live match or small-map fixture")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16672)
    args = parser.parse_args()
    if args.tabs_only and args.server is None:
        parser.error("--tabs-only requires the stock Glacier server via --server")
    if args.small_map_only and args.server is None:
        parser.error("--small-map-only requires --server to prepare its stock fixture")
    if args.workload_only and args.server is not None:
        parser.error("--workload-only runs the archived offline hardware fixture")
    if args.workload_zoom is not None and not args.workload_only:
        parser.error("--workload-zoom requires --workload-only")
    workload_zoom = args.workload_zoom if args.workload_zoom is not None else 1.0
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
               183: sp.KEY_Y, 215: sp.KEY_Y, 240: sp.KEY_Y, 294: sp.KEY_B,
               301: sp.KEY_X, 322: sp.KEY_B, 329: sp.KEY_B, 336: sp.KEY_RIGHT, 343: sp.KEY_B,
               350: sp.KEY_B, 357: sp.KEY_B, 371: sp.KEY_B, 379: sp.KEY_START, 387: sp.KEY_B,
               395: sp.KEY_START, 402: sp.KEY_UP, 408: sp.KEY_A, 414: sp.KEY_RIGHT, 420: sp.KEY_A}
    # A frame at 0.25x can outlast a short button pulse in either session mode.
    durations = {75: 1.8}
    if args.server and not args.small_map_only:
        (app_data / "server-endpoint.txt").write_text(f"127.0.0.1 {args.port}\n", encoding="ascii")
    taps = {71: (160, 103), 80: (308, 204), 112: (50, 12), 119: (130, 227),
            126: (265, 12), 133: (45, 72), 141: (200, 123), 149: (160, 227),
            155: (240, 192), 162: (33, 227), 170: (33, 227),
            197: (240, 152), 207: (203, 124),
            228: (240, 76), 234: (200, 123),
            252: (80, 192), 258: (160, 91),
            264: (160, 195), 270: (160, 142), 276: (160, 170),
            282: (160, 116), 288: (160, 142),
            308: (160, 140), 315: (160, 62), 364: (60, 227)}
    # Exercise map ping/options before returning to the existing camera and Inspect sequence.
    buttons = {(when + 20 if when >= 112 else when): mask for when, mask in buttons.items()}
    buttons.update({102: sp.KEY_X, 109: sp.KEY_Y, 116: sp.KEY_B, 123: sp.KEY_B})
    taps = {(when + 20 if when >= 112 else when): point for when, point in taps.items()}
    # Check Build details and the saved favourite before visiting the schematic search.
    buttons = {(when + 72 if when >= 153 else when): mask for when, mask in buttons.items()}
    taps = {(when + 72 if when >= 153 else when): point for when, point in taps.items()}
    buttons.update({153: sp.KEY_X, 161: sp.KEY_A, 169: sp.KEY_B, 184: sp.KEY_B,
                    191: sp.KEY_Y, 209: sp.KEY_B, 217: sp.KEY_B})
    taps.update({176: (194, 226), 199: (160, 60)})
    seconds = 522
    if args.pilot_camera_only:
        delay = 0
        seconds = 238
        # From Inspect, move down two rows and right to Pilot, then select it with A.
        buttons = {59: sp.KEY_DOWN, 63: sp.KEY_DOWN, 66: sp.KEY_RIGHT, 70: sp.KEY_A,
                   84: sp.KEY_SELECT, 90: 1 << 8, 96: (1 << 8) | sp.KEY_B,
                   103: sp.KEY_START, 110: 1 << 8, 116: (1 << 8) | sp.KEY_B, 152: sp.KEY_Y}
        durations = {90: 6, 110: 6}
        taps = {55: (160, 225), 76: (200, 112),
                130: (265, 12), 137: (45, 72), 144: (200, 123),
                166: (80, 192), 174: (160, 91), 182: (160, 91), 190: (160, 195),
                197: (160, 142), 204: (160, 170), 211: (160, 116), 219: (160, 142)}
    if args.inspect_only:
        # Both launch routes are ready before the first Inspect-only input.
        delay = 0
        seconds = 155
        buttons = {65: sp.KEY_X, 90: sp.KEY_B, 97: sp.KEY_B, 104: sp.KEY_RIGHT,
                   114: sp.KEY_B, 122: sp.KEY_B, 140: sp.KEY_B}
        taps = {56: (160, 120), 74: (160, 140), 82: (160, 62), 130: (60, 227)}
        durations = {}
    if args.inspect_draft_only:
        delay = 0
        seconds = 176
        buttons = {86: sp.KEY_X, 96: sp.KEY_B, 130: sp.KEY_B, 140: sp.KEY_Y}
        taps = {55: (265, 12), 62: (45, 72), 69: (200, 123),
                104: (160, 227), 111: (200, 224), 119: (235, 151),
                147: (200, 224), 154: (235, 74), 161: (160, 91)}
        durations = {}
    if args.build_only:
        seconds = 133
        buttons = {62: sp.KEY_X, 78: sp.KEY_B, 101: sp.KEY_B, 117: sp.KEY_B}
        taps = {55: (278, 12), 70: (160, 60), 86: (194, 226), 94: (257, 226), 109: (126, 226)}
        durations = {}
    if args.tabs_only:
        delay = 0
        seconds = 228
        zl, zr = 1 << 14, 1 << 15
        buttons = {50: zl, 56: zl, 62: zr, 68: zr, 74: zr, 80: zl,
                   108: zr, 126: sp.KEY_B, 142: sp.KEY_X, 150: zl, 166: sp.KEY_B,
                   192: sp.KEY_START, 197: sp.KEY_UP, 202: sp.KEY_A}
        taps = {90: (50, 12), 98: (160, 60), 116: (265, 12),
                134: (265, 12), 158: (160, 12), 174: (160, 12), 182: (224, 120),
                207: (240, 125)}
        durations = {}
    if args.bindings_only:
        seconds = 170
        buttons = {49: sp.KEY_START, 56: sp.KEY_RIGHT, 69: sp.KEY_A,
                   98: sp.KEY_B, 104: sp.KEY_B, 110: sp.KEY_B, 116: sp.KEY_B,
                   131: sp.KEY_Y, 139: sp.KEY_B, 148: sp.KEY_SELECT, 156: sp.KEY_Y}
        taps = {77: (160, 164), 84: (160, 86), 91: (160, 112), 124: (278, 12)}
        durations = {}
    if args.pacing_only:
        (app_data / "linked-frame-perf.txt").touch()
        # The wide Ground Zero view is expensive under Azahar. Leave time to
        # render a complete 120-frame window before and after the Map overlay.
        seconds = 465
        buttons = {54: sp.KEY_SELECT | (1 << 9), 64: sp.KEY_SELECT | (1 << 9),
                   192: sp.KEY_SELECT, 224: sp.KEY_SELECT,
                   360: sp.KEY_SELECT | (1 << 8), 370: sp.KEY_SELECT | (1 << 8)}
        taps = {388: (50, 12), 415: (160, 12)}
        durations = {}
    if args.pacing_menu_only:
        for name in ("linked-frame-perf.txt", "linked-frame-perf.log"):
            if (app_data / name).exists():
                parser.error("--pacing-menu-only requires an output without previous cadence files")
        seconds = 198
        buttons = {55: sp.KEY_START, 62: sp.KEY_UP, 69: sp.KEY_UP, 76: sp.KEY_A,
                   90: sp.KEY_B, 97: sp.KEY_B,
                   125: sp.KEY_START, 132: sp.KEY_UP, 139: sp.KEY_UP, 146: sp.KEY_A,
                   160: sp.KEY_B, 167: sp.KEY_B}
        taps = {83: (160, 65), 153: (160, 65)}
        durations = {}
    if args.workload_only:
        fixture = (Path(__file__).resolve().parents[1] /
                   "docs/hardware/evidence/linked-world-load/linked-load.msav")
        if (app_data / "linked-frame-perf.log").exists():
            parser.error("--workload-only requires a fresh output directory")
        shutil.copyfile(fixture, app_data / "singleplayer-save.msav")
        (app_data / "linked-frame-perf.txt").touch()
        seconds, buttons, taps, durations = 210, {}, {}, {}
        if workload_zoom == 0.25:
            # A high-load frame can outlast a short pulse in Azahar.
            seconds = 640
            buttons = {65: sp.KEY_SELECT | (1 << 9), 89: sp.KEY_SELECT | (1 << 9)}
            durations = {65: 6, 89: 6}
    if not args.zoom_persistence_only and not args.small_map_only:
        write_movie(replay, "new3ds", live=bool(args.server), seconds=seconds + delay,
                    taps={when + delay: point for when, point in taps.items()},
                    buttons={when + delay: mask for when, mask in buttons.items()} |
                            ({0: sp.KEY_X} if args.server else {}),
                    button_durations={when + delay: length for when, length in durations.items()})
    azahar = sp.az.resolve_azahar_bin(args.azahar)
    if args.portable_profile:
        config = args.portable_profile / "config/qt-config.ini"
        log = args.portable_profile / "log/azahar_log.txt"
    else:
        config, log = sp.az.resolve_azahar_paths(azahar)
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    isolated = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
    server = server_log = None
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        initial = (originals[config] or b"").decode("utf-8")
        config.write_text(sp.az.patch_qt_config_text(initial, isolated), encoding="utf-8")
        if args.small_map_only:
            verify_small_world(args, azahar, config, log, app_data)
            return
        if args.server:
            server, server_log = stock_session(args, args.output / "stock-server")
        if args.zoom_persistence_only:
            verify_zoom_persistence(args, azahar, config, log, server, server_log)
            return
        proc, rpc = sp._launch_azahar("new3ds", args.rom, azahar, config, log, replay)
        try:
            sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_READY top=400x240 bottom=320x192 factor=1\.0", 130)
            if server is not None:
                wait_for(server_log, server, r"Min3DStry ARM11 has connected", 30)
            if args.pilot_camera_only:
                verify_pilot_camera(proc, rpc, log, args.output, server is not None)
                return
            if args.inspect_only:
                verify_inspect(proc, rpc, log, args.output, server is not None)
                return
            if args.inspect_draft_only:
                verify_inspect_draft(proc, rpc, log, args.output)
                return
            if args.build_only:
                details = r"UPSTREAM_NATIVE_BUILD_DETAIL block=([a-z0-9-]+)"
                started = sp._wait_for_log(log, proc, details, 85)
                block = re.search(details, started).group(1)
                capture(rpc, args.output / "build-recipe-details.png", (49, 271), 6)
                favourite = rf"UPSTREAM_NATIVE_BUILD_FAVOURITE block={re.escape(block)} saved=true"
                sp._wait_for_log(log, proc, favourite, 22)
                checked = sp._wait_for_log(log, proc, rf"(?s){favourite}.*?{details}", 38)
                if re.findall(details, checked) != [block, block]:
                    raise AssertionError("The favourites page did not reopen the same stock recipe")
                checked = sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SCHEMATICS_LIBRARY entries=\d+", 28)
                if checked.count("UPSTREAM_NATIVE_BUILD_FAVOURITE ") != 1:
                    raise AssertionError("One held Details touch must change the favourite only once")
                if re.search(r"UPSTREAM_NATIVE_RECIPE|UPSTREAM_LIVE_BUILD_PLAN|UPSTREAM_SP_BUILT", checked):
                    raise AssertionError("Browsing details or the local selectors queued a build")
                capture(rpc, args.output / "build-schematics.png", (49, 271), 6)
                print(f"[PASS] Build button and touch Details reopened {block} from Favourites; library opened", flush=True)
                return
            if args.tabs_only:
                verify_tab_routing(proc, rpc, log, args.output, server, server_log)
                return
            if args.bindings_only:
                sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_BINDING context=BUILD mapping=180", 110)
                capture(rpc, args.output / "button-bindings.png", (49, 271), 6)
                sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_TAB tab=BUILD", 50)
                capture(rpc, args.output / "remapped-build.png", (49, 272), 6)
                checked = sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_BUILD_DETAIL block=[a-z0-9-]+", 28)
                if "UPSTREAM_NATIVE_SCHEMATICS_LIBRARY" in checked:
                    raise AssertionError("Physical Y opened the old Build action")
                sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_MAP_OPTIONS open=true", 70)
                print("[PASS] Physical Y opened remapped Build Details and retained Map options", flush=True)
                return
            if args.pacing_only:
                verify_frame_pacing(proc, rpc, log, args.output, server is not None)
                return
            if args.pacing_menu_only:
                verify_frame_pacing_menu(proc, rpc, log, args.output, app_data, server is not None)
                return
            if args.workload_only:
                verify_stock_workload(proc, rpc, args.output, app_data, workload_zoom)
                return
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
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_RECIPE name=[a-z0-9-]+ staged=false", 40)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_DRAFT release=staged", 35)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_QUEUE paused=true", 45)
            capture(rpc, args.output / "plan-queue-paused.png", (49, 271), 6)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_QUEUE paused=false", 30)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_TOOL name=PILOT", 45)
            capture(rpc, args.output / "world-pilot.png")
            fire = "UPSTREAM_NATIVE_PILOT_FIRE live=true" if args.server else "UPSTREAM_SP_FIRE"
            sp._wait_for_log(log, proc, rf"(?s){fire} shooting=true.*?{fire} shooting=false", 35)
            sp._wait_for_log(log, proc,
                r"(?s)UPSTREAM_NATIVE_TOOL name=PILOT.*?UPSTREAM_NATIVE_DRAFT capture=SINGLE"
                r".*?UPSTREAM_NATIVE_DRAFT release=staged", 55)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_CAMERA action=ZOOM_OUT factor=0\.25", 40)
            capture(rpc, args.output / "camera.png", (49, 271), 6)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_CAMERA action=CORE factor=0\.25 follow=false", 35)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_CAMERA action=RESET factor=1\.0", 35)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_CAMERA action=FOLLOW factor=1\.0 follow=true", 35)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_CAMERA action=ZOOM_IN factor=2\.0", 25)
            sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_PRESENT factor=2\.0\b", 10)
            capture(rpc, args.output / "camera-2x.png", (49, 271), 6)
            camera_log = sp._wait_for_log(log, proc,
                r"(?s)UPSTREAM_NATIVE_CAMERA action=ZOOM_IN factor=2\.0.*?"
                r"UPSTREAM_NATIVE_CAMERA action=RESET factor=1\.0", 25)
            stages = re.findall(r"UPSTREAM_NATIVE_CAMERA action=[^\r\n]* draft=([^\s]+)", camera_log)
            if len(stages) != 6 or stages[0] == "none" or len(set(stages)) != 1:
                raise AssertionError(f"Camera actions changed the staged tiles: {stages}")
            verify_inspect(proc, rpc, log, args.output, server is not None)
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
