#!/usr/bin/env python3
"""Check v160.8 minimap fog in both gameplay projections on New 3DS."""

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


TILES = ((90, 38), (55, 96), (110, 96))
STAGES = ("visible", "explored", "undiscovered")
FIXTURE = r"STOCK_MINIMAP_FOG_FIXTURE width=(\d+) height=(\d+) sand=(\d+)"
SETUP = """
const rules = Vars.state.rules, team = rules.defaultTeam, world = Vars.world;
const width = world.width(), height = world.height();
rules.waves = false;
rules.fog = true;
rules.staticFog = true;
rules.dynamicColor.set(0, 0, 0, 0.5);
const spots = [[90,38],[55,96],[110,96]];
for (let i = 0; i < spots.length; i++) {
    const spot = spots[i];
    for (let y = spot[1]-8; y <= spot[1]+8; y++) {
        for (let x = spot[0]-8; x <= spot[0]+8; x++) {
            const tile = world.tile(x,y);
            tile.setBlock(Blocks.air);
            tile.setOverlay(Blocks.air);
            tile.setFloor(Blocks.sand.asFloor());
        }
    }
}
const bytes = new java.io.ByteArrayOutputStream();
const data = new java.io.DataOutputStream(bytes);
data.writeByte(1);
data.writeShort(width);
data.writeShort(height);
data.writeByte(team.id);
const encode = (length, discovered) => {
    for (let left = length; left > 0; left -= 127) {
        data.writeByte((discovered ? 128 : 0) + Math.min(127, left));
    }
};
for (let y = 0; y < height; y++) {
    const discovered = y < 60 ? width : 77;
    encode(discovered, true);
    encode(width - discovered, false);
}
Vars.fogControl.read(new java.io.DataInputStream(new java.io.ByteArrayInputStream(bytes.toByteArray())));
return 'STOCK_MINIMAP_FOG_FIXTURE width='+width+' height='+height+' sand='+Blocks.sand.id;
"""


def create_fixture(args):
    output = args.output / "stock-fixture"
    server, log = stock_session(args, output)
    try:
        stock_command(server, log, "js (() => { " + " ".join(SETUP.splitlines()) + " })()", FIXTURE)
        stock_command(server, log, "save minimap-fog", r"Saved to .*minimap-fog\.msav")
        width, height, sand = map(int, re.search(FIXTURE, log.read_text(encoding="utf-8")).groups())
    finally:
        stop(server)
    point = (sand, 0)
    visible = sp.az.inspect_png(args.colors.read_bytes(), (point,))["samples"][point]
    return output / "config/saves/minimap-fog.msav", (width, height), visible


def read_back(server, log):
    query = (
        "const rules = Vars.state.rules, team = rules.defaultTeam; "
        "if (!rules.fog || !rules.staticFog || !Vars.fogControl.isDiscovered(team,55,96) "
        "|| Vars.fogControl.isDiscovered(team,110,96)) throw 'Stock fog changed after load'; "
        "return 'STOCK_MINIMAP_FOG_READBACK';"
    )
    stock_command(server, log, "js (() => { " + query + " })()", r"\bSTOCK_MINIMAP_FOG_READBACK\b")


def points(dimensions, fullscreen):
    width, height = dimensions
    x, y = 81.0, 26.0  # Original Glacier launch at (648,208) world units.
    if fullscreen:
        scale = min(5.0, 400 / width, 240 / height)
        return tuple((round(200 + (tx - x) * scale), round(120 - (ty - y) * scale)) for tx, ty in TILES)
    radius = min(64, min(width, height) / 2)
    left = max(radius, min(width - radius, x)) - radius
    bottom = max(radius, min(height - radius, y)) - radius
    scale = 56 / (radius * 2)
    return tuple((round(336 + (tx - left) * scale), round(64 - (ty - bottom) * scale)) for tx, ty in TILES)


def capture(rpc, output, name, centers, visible):
    expected = (visible, tuple(round(channel / 2) for channel in visible), (0, 0, 0))
    areas = [tuple((x + dx, y + dy) for dy in (-1, 0, 1) for dx in (-1, 0, 1)) for x, y in centers]
    deadline = time.monotonic() + 12
    while True:
        frame = rpc.screenshot(res_scale=1)
        colors = sp.az.inspect_png(frame, tuple(p for area in areas for p in area))["samples"]
        matches = [
            sum(max(abs(a - b) for a, b in zip(colors[p], color)) <= 10 for p in area)
            for area, color in zip(areas, expected, strict=True)
        ]
        if min(matches) >= 5:
            (output / f"{name}.png").write_bytes(frame)
            return
        if time.monotonic() >= deadline:
            (output / f"{name}-failed.png").write_bytes(frame)
            raise AssertionError(f"{name} fog sample matches {dict(zip(STAGES, matches, strict=True))}")
        time.sleep(0.2)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--colors", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16719)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--live", action="store_true")
    args = parser.parse_args()
    with args.server.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != SERVER_SHA256:
            raise ValueError("Expected the unmodified v160.8 Java server")
    fixture, dimensions, visible = create_fixture(args)

    def verify_input(log, proc, rpc, output):
        capture(rpc, output, "regional-fog", points(dimensions, False), visible)
        marker = "UPSTREAM_LIVE_MINIMAP" if args.live else "UPSTREAM_MINIMAP_VIEW"
        sp._wait_for_log(log, proc, rf"{marker} open=true", 85)
        capture(rpc, output, "fullscreen-fog", points(dimensions, True), visible)

    buttons = {0: sp.KEY_X, 78: sp.KEY_SELECT, 114: sp.KEY_B, 135: sp.KEY_START} if args.live else {
        61: 1 << 8, 103: sp.KEY_B, 120: sp.KEY_SELECT, 140: sp.KEY_START,
    }
    replay(args, "new3ds", fixture, args.live, taps={}, buttons=buttons,
           button_durations={when: 5 for when in buttons}, movie_seconds=160,
           verify_input=verify_input, read_stock=read_back)
    print(f"UPSTREAM_MINIMAP_FOG_PASS live={args.live} regional=ok fullscreen=ok stock=ok", flush=True)


if __name__ == "__main__":
    main()
