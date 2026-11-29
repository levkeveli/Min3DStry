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
from verify_upstream_live_net import SERVER_SHA256, stop


# Paint a strip left of the corner map's region using stock sand. Centered
# at the Glacier core (81, 26), the corner map cannot contain this strip.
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
    return tuple((x, y) for x in range(left, right, 3) for y in range(82, 152, 4))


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


def verify(expected, log, proc, rpc, output):
    sp._wait_for_log(log, proc, r"UPSTREAM_MINIMAP_VIEW open=true", 55)
    # Let the corner minimap's normal every-other-frame refresh elapse.
    time.sleep(2)
    frame = capture(rpc, output, "full-map", strip_points(102, 125), expected)
    corner = tuple((x, y) for x in range(340, 389, 4) for y in range(12, 61, 4))
    colors = sp.az.inspect_png(frame, corner)["samples"].values()
    if sum(max(rgb) <= 55 for rgb in colors) < len(corner) * 0.85:
        raise AssertionError("The corner minimap still covers the full-world view")

    sp._wait_for_log(log, proc, r"UPSTREAM_MINIMAP_VIEW zoom=1\.5", 30)
    capture(rpc, output, "zoomed-map", strip_points(48, 64), expected)
    # The scheduled pan moves the strip rightwards. The current point-set
    # is outside its unpanned extent, so the old zoomed capture cannot pass.
    capture(rpc, output, "panned-map", strip_points(185, 204), expected, timeout=34)

    sp._wait_for_log(log, proc, r"UPSTREAM_MINIMAP_VIEW open=false", 35)
    time.sleep(1)
    frame = capture(rpc, output, "closed-map", strip_points(185, 204), expected, present=False)
    # This part of the corner texture sits past the gameplay viewport edge.
    restored = tuple((x, y) for x in range(368, 388, 3) for y in range(12, 61, 4))
    colors = sp.az.inspect_png(frame, restored)["samples"].values()
    if len(set(colors)) < 5:
        raise AssertionError("The regional minimap did not return on close")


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
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16695)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    with args.server.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != SERVER_SHA256:
            raise ValueError("Expected the unmodified v160.8 Java server")
    fixture, expected = create_fixture(args)
    buttons = {37: 1 << 8, 51: sp.KEY_Y, 85: sp.KEY_B, 94: sp.KEY_SELECT, 105: sp.KEY_START}
    replay(args, "new3ds", fixture, False, taps={}, buttons=buttons, circle={second: (-125, 0) for second in range(65, 68)},
           movie_seconds=122, verify_input=lambda *params: verify(expected, *params),
           read_stock=read_stock_minimap)
    print("UPSTREAM_FULLSCREEN_MINIMAP_PASS model=new3ds pan=ok zoom=ok close=ok", flush=True)


if __name__ == "__main__":
    main()
