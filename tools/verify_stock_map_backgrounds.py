#!/usr/bin/env python3
"""Capture stock map backgrounds before and after camera movement on emulated New 3DS."""

import argparse
import hashlib
import math
from pathlib import Path
import re
import struct
import time
import zlib

import verify_upstream_singleplayer as sp
from verify_stock_command_orders import replay
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command
from verify_upstream_live_net import SERVER_SHA256, stop


TEXTURE = "/3ds/min3dstry/background-fixture.PNG"
SPAN = 2.25
SPEED = 104
OFFSET = (0.1875, -0.25)
PALETTE = ((214, 64, 82), (67, 207, 118), (72, 115, 223), (220, 184, 60))
# Avoid the persistent HUD along the left edge and the core at the center.
POINTS = tuple((x, y) for x in range(145, 348, 11) for y in range(75, 210, 11))
SETUP = (
    "const r=Vars.state.rules, core=r.defaultTeam.core(); "
    "r.waves=false; r.fog=false; r.lighting=false; r.weather.clear(); "
    "for (let y=9; y<=43; y++) for (let x=67; x<=130; x++) { "
    "const tile=Vars.world.tile(x,y); if (tile===null || tile.build===core) continue; "
    "tile.setBlock(Blocks.air); tile.setOverlay(Blocks.air); tile.setFloor(Blocks.empty.asFloor()); } "
)


def stock_rules(planet):
    if planet:
        return (
            "r.backgroundTexture=null; "
            "const p=new Packages.mindustry.graphics.g3d.PlanetParams(); "
            "p.planet=Planets.serpulo; p.zoom=1.15; p.drawSkybox=true; "
            "Vars.universe.updateGlobal(); "
            "p.camPos.set(Planets.sun.position).sub(p.planet.position).nor(); "
            "r.planetBackground=p; "
        )
    return (
        f'r.backgroundTexture="{TEXTURE}"; r.backgroundScl={SPAN}; r.backgroundSpeed={SPEED}; '
        f"r.backgroundOffsetX={OFFSET[0]}; r.backgroundOffsetY={OFFSET[1]}; r.planetBackground=null; "
    )


def create_fixture(args, output, planet):
    server, log = stock_session(args, output)
    try:
        stock_command(server, log, "js (() => { " + SETUP + stock_rules(planet)
                      + 'return "STOCK_MAP_BACKGROUND_READY"; })()', "STOCK_MAP_BACKGROUND_READY")
        stock_command(server, log, "save background", r"Saved to .*background\.msav")
    finally:
        stop(server)
    return output / "config/saves/background.msav"


def read_stock(server, log, planet):
    rules = (
        "r.planetBackground===null || r.planetBackground.planet!==Planets.serpulo || "
        "!r.planetBackground.drawSkybox || Math.abs(r.planetBackground.zoom-1.15)>0.00001"
        if planet else
        f'String(r.backgroundTexture)!=="{TEXTURE}" || r.backgroundScl!=={SPAN} || '
        f"r.backgroundSpeed!=={SPEED} || r.backgroundOffsetX!=={OFFSET[0]} || "
        f"r.backgroundOffsetY!=={OFFSET[1]}"
    )
    result = (
        "const r=Vars.state.rules; "
        f"if ({rules} || Vars.world.tile(75,22).floor()!==Blocks.empty) "
        'throw "Original background settings or transparent tiles changed"; '
        'return "STOCK_MAP_BACKGROUND_READBACK";'
    )
    stock_command(server, log, "js (() => { " + result + " })()", "STOCK_MAP_BACKGROUND_READBACK")


def prepare_texture(directory):
    # A non-power-of-two PNG with four corners makes mirrored wrap, axis
    # orientation, and the source period visible in the captured image.
    width, height = 29, 21
    raw = bytearray()
    for y in range(height):
        raw.append(0)
        for x in range(width):
            raw.extend(PALETTE[(x >= width // 2) + 2 * (y >= height // 2)])

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    header = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    (directory / Path(TEXTURE).name).write_bytes(
        b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header)
        + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")
    )


def mirror(value):
    return 1 - abs(value % 2 - 1)


def expected_colors(left, bottom):
    u0 = math.fmod((left + 7.5) * 8 / SPEED + OFFSET[0], 1)
    v0 = math.fmod(-(bottom + 5.5) * 8 / SPEED + OFFSET[1], 1)
    result = {}
    for x, y in POINTS:
        u = mirror(u0 + SPAN * (x + 0.5 - 40) / 320)
        v = mirror(v0 + SPAN * (y + 0.5) / 320)
        # Skip samples on the bilinear boundary between quadrant colors.
        if abs(u - 14 / 29) < 0.045 or abs(v - 10 / 21) < 0.065:
            continue
        result[x, y] = PALETTE[(u >= 14 / 29) + 2 * (v >= 10 / 21)]
    return result


def check_frame(log, proc, rpc, output, planet, moved):
    # A brief rightward input moves the world viewport; wait for the camera log,
    # then use the currently rendered tile origin when checking the PNG.
    mode = r"UPSTREAM_(?:NETWORK|SP)_FRAME unit=\d+ left="
    origin = re.compile(mode + r"(\d+) bottom=(\d+)")
    if moved:
        sp._wait_for_log(log, proc, mode + r"(?:7[4-9]|[89]\d|1\d\d) bottom=20", 65)
    deadline = time.monotonic() + 12
    while time.monotonic() < deadline:
        positions = origin.findall(log.read_text(encoding="utf-8", errors="replace"))
        left, bottom = map(int, positions[-1]) if positions else (73, 20)
        frame = rpc.screenshot()
        samples = sp.az.inspect_png(frame, POINTS)["samples"]
        if planet:
            body = sum(max(samples[x, y]) > 52 for x, y in POINTS if 167 <= x <= 233 and y < 110)
            space = sum(max(samples[x, y]) < 38 for x, y in POINTS if x >= 310 or y >= 195)
            ok = body >= 7 and space >= 20
        else:
            expected = expected_colors(left, bottom)
            matching = sum(max(abs(a - b) for a, b in zip(samples[p], rgb)) <= 24 for p, rgb in expected.items())
            ok = matching >= 0.72 * len(expected)
        if ok:
            (output / ("panned.png" if moved else "initial.png")).write_bytes(frame)
            return left, bottom
        time.sleep(0.2)
    (output / ("panned-failed.png" if moved else "initial-failed.png")).write_bytes(frame)
    raise AssertionError(f"Wrong {'planet' if planet else 'mirrored PNG'} pixels at viewport {(left, bottom)} in {output}")


def run_case(args, planet, live, fixture):
    def verify(log, proc, rpc, output):
        if planet:
            sp._wait_for_log(log, proc, r"UPSTREAM_PLANET_BACKGROUND_CAPTURE square=512", 30)
            sp._wait_for_log(log, proc, r"UPSTREAM_CAMPAIGN_ATMOSPHERE_DRAW planet=0 ", 12)
        before = check_frame(log, proc, rpc, output, planet, False)
        after = check_frame(log, proc, rpc, output, planet, True)
        if after[0] <= before[0]:
            raise AssertionError(f"Expected the camera to move right, read {before} and {after}")

    buttons = {0: sp.KEY_X, 112: sp.KEY_START} if live else {101: sp.KEY_SELECT, 112: sp.KEY_START}
    replay(args, "new3ds", fixture, live, taps={}, buttons=buttons, button_durations={112: 5},
           circle={70: (80, 0)}, movie_seconds=130, prepare_sd=None if planet else prepare_texture,
           verify_input=verify, read_stock=lambda server, log: read_stock(server, log, planet))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16692)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    with args.server.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != SERVER_SHA256:
            raise ValueError("Expected the unmodified v160.8 Java server")
    output = args.output
    for kind in ("png", "planet"):
        args.output = output / kind
        planet = kind == "planet"
        fixture = create_fixture(args, args.output / "stock-fixture", planet)
        for live in (False, True):
            run_case(args, planet, live, fixture)
            print(f"UPSTREAM_MAP_BACKGROUND_PASS model=new3ds kind={kind} live={live} pan=ok", flush=True)


if __name__ == "__main__":
    main()

