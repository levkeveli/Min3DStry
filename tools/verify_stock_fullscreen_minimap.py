"""Verify the full-world and regional minimap on the New 3DS Glacier replay."""

import argparse
import hashlib
from pathlib import Path
import re
import time

import verify_upstream_singleplayer as sp
from verify_stock_command_orders import replay
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command
from verify_upstream_live_net import SERVER_SHA256, server_position, stop


# Paint a stock sand strip that starts west of the regional map's footprint.
# Glacier is 150 by 250 tiles, and the starting player is at (81, 26).
SETUP = (
    "Vars.state.rules.fog=false; Vars.state.rules.waves=false; "
    "var width=Vars.world.width(), height=Vars.world.height(); "
    "for (var x=Math.floor(width*0.06); x<=Math.floor(width*0.23); x++) { "
    "for (var y=Math.floor(height*0.23); y<=Math.floor(height*0.77); y++) { "
    "var tile=Vars.world.tile(x,y); tile.setBlock(Blocks.air); "
    "tile.setOverlay(Blocks.air); tile.setFloor(Blocks.sand.asFloor()); } } "
    "return 'STOCK_FULLSCREEN_MINIMAP id='+Blocks.sand.id;"
)
MARKER = r"STOCK_FULLSCREEN_MINIMAP id=(\d+)"


def create_fixture(args):
    output = args.output / "stock-fixture"
    server, log = stock_session(args, output)
    try:
        stock_command(server, log, "js (() => { " + SETUP + " })()", MARKER)
        stock_command(server, log, "save minimap", r"Saved to .*minimap\.msav")
        match = re.search(MARKER, log.read_text(encoding="utf-8"))
        block_id = int(match.group(1))
    finally:
        stop(server)
    point = (block_id, 0)
    color = sp.az.inspect_png(args.colors.read_bytes(), (point,))["samples"][point]
    if color == (0, 0, 0):
        raise AssertionError("Expected nonblack stock sand in block_colors.png")
    return output / "config/saves/minimap.msav", color


def strip_points(left, right):
    return tuple((x, y) for x in range(left, right, 3) for y in range(27, 59, 4))


def capture(rpc, output, name, points, expected, *, present=True, timeout=9):
    deadline = time.monotonic() + timeout
    while True:
        frame = rpc.screenshot(res_scale=1)
        colors = sp.az.inspect_png(frame, points)["samples"].values()
        matches = sum(max(abs(a - b) for a, b in zip(rgb, expected)) <= 18 for rgb in colors)
        if (matches >= len(points) * 0.75) == present:
            (output / f"{name}.png").write_bytes(frame)
            return frame
        if time.monotonic() >= deadline:
            (output / f"{name}-failed.png").write_bytes(frame)
            raise AssertionError(f"{name}: sand at {matches} of {len(points)} sampled pixels")
        time.sleep(0.2)


def sand_center(frame, expected):
    xs = tuple(range(36, 365, 3))
    ys = tuple(range(27, 59, 6))
    points = tuple((x, y) for x in xs for y in ys)
    colors = sp.az.inspect_png(frame, points)["samples"]
    columns = [x for x in xs if sum(max(abs(a - b) for a, b in zip(colors[x, y], expected)) <= 18
                                    for y in ys) >= len(ys) * 0.75]
    return sum(columns) / len(columns) if len(columns) >= 5 else None


def verify(expected, log, proc, rpc, output, bookmark=None):
    marker = "UPSTREAM_LIVE_MINIMAP" if bookmark else "UPSTREAM_MINIMAP_VIEW"
    sp._wait_for_log(log, proc, rf"{marker} open=true", 80)
    # Let the corner minimap's normal every-other-frame refresh elapse.
    time.sleep(2)
    frame = capture(rpc, output, "full-map", strip_points(140, 152), expected)
    backdrop = tuple((x, y) for x in (10, 30, 340, 380, 390) for y in range(34, 172, 8))
    colors = sp.az.inspect_png(frame, backdrop)["samples"].values()
    if any(max(rgb) > 3 for rgb in colors):
        raise AssertionError("The fullscreen backdrop did not cover the world and corner minimap")

    if bookmark:
        baseline = bookmark("STOCK_MINIMAP_BEFORE_PAN").groups()

    sp._wait_for_log(log, proc, rf"{marker} zoom=1\.5", 45)
    zoomed = capture(rpc, output, "zoomed-map", strip_points(105, 120), expected)
    left = sand_center(zoomed, expected)
    deadline = time.monotonic() + 29
    while True:
        frame = rpc.screenshot(res_scale=1)
        center = sand_center(frame, expected)
        if center is not None and left is not None and center >= left + 30:
            (output / "panned-map.png").write_bytes(frame)
            print(f"UPSTREAM_FULLSCREEN_MINIMAP_PAN center={left:.1f}->{center:.1f}", flush=True)
            break
        if time.monotonic() >= deadline:
            (output / "panned-map-failed.png").write_bytes(frame)
            raise AssertionError(f"The sand strip did not move right: {left} to {center}")
        time.sleep(0.2)

    if bookmark:
        after_pan = bookmark("STOCK_MINIMAP_AFTER_PAN").groups()
        if (baseline[0] != after_pan[0] or int(after_pan[1]) <= int(baseline[1])
                or any(abs(float(baseline[i]) - float(after_pan[i])) > 0.05 for i in (2, 3))):
            raise AssertionError(f"Map panning moved the stock player's unit or froze snapshots: {baseline} to {after_pan}")

    sp._wait_for_log(log, proc, rf"{marker} open=false", 45)
    time.sleep(1)
    frame = capture(rpc, output, "closed-map", strip_points(185, 204), expected, present=False)
    # This part of the corner texture sits past the gameplay viewport edge.
    restored = tuple((x, y) for x in range(368, 388, 3) for y in range(12, 61, 4))
    colors = sp.az.inspect_png(frame, restored)["samples"].values()
    if len(set(colors)) < 5:
        raise AssertionError("The regional minimap did not return on close")
    if bookmark:
        sp._wait_for_log(log, proc, r"UPSTREAM_LIVE_CONTROLS_STOPPED unit=\d+ input=dpad", 45)
        time.sleep(0.4)
        resumed = bookmark("STOCK_MINIMAP_AFTER_MOVEMENT").groups()
        if (resumed[0] != baseline[0] or int(resumed[1]) <= int(after_pan[1])
                or float(resumed[2]) - float(after_pan[2]) <= 0.05):
            raise AssertionError(f"Normal movement did not resume on the stock server: {after_pan} to {resumed}")
        print("UPSTREAM_LIVE_MINIMAP_INPUT snapshots=active map_move=isolated normal_move=ok", flush=True)


def read_stock_minimap(server, log):
    stock_command(server, log,
                  "js (() => Vars.world.tile(15,75).floor() === Blocks.sand ? 'STOCK_MINIMAP_READBACK' : 'lost stock floor')()",
                  r"\bSTOCK_MINIMAP_READBACK\b")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--colors", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--live", action="store_true")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16695)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    with args.server.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != SERVER_SHA256:
            raise ValueError("Expected the unmodified v160.8 Java server")
    fixture, expected = create_fixture(args)
    if args.live:
        bookmark = None

        def prepare_server(server, log):
            nonlocal bookmark
            bookmark = lambda marker: server_position(log, server, marker)

        buttons = {0: sp.KEY_X, 67: sp.KEY_SELECT, 84: sp.KEY_Y, 100: 1 << 5,
                   122: sp.KEY_B, 138: 1 << 4, 158: sp.KEY_START}
        replay(args, "new3ds", fixture, True, taps={}, buttons=buttons,
               button_durations={100: 1, 138: 3}, movie_seconds=180,
               verify_input=lambda *params: verify(expected, *params, bookmark=bookmark),
               read_stock=read_stock_minimap, prepare_server=prepare_server)
    else:
        buttons = {37: 1 << 8, 51: sp.KEY_Y, 65: 1 << 5, 88: sp.KEY_B,
                   94: sp.KEY_SELECT, 105: sp.KEY_START}
        replay(args, "new3ds", fixture, False, taps={}, buttons=buttons, button_durations={65: 2},
               movie_seconds=122, verify_input=lambda *params: verify(expected, *params),
               read_stock=read_stock_minimap)
    mode = "live" if args.live else "offline"
    print(f"UPSTREAM_FULLSCREEN_MINIMAP_PASS model=new3ds mode={mode} layout=ok pan=ok zoom=ok close=ok",
          flush=True)


if __name__ == "__main__":
    main()
