#!/usr/bin/env python3
"""Capture stock map backgrounds before and after camera movement on emulated New 3DS."""

import argparse
import hashlib
import math
import os
from pathlib import Path
import re
import struct
import subprocess
import time
import zlib

import verify_upstream_singleplayer as sp
from verify_stock_command_orders import replay
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command
from verify_upstream_hosted_world import DESKTOP_SHA256
from verify_upstream_live_net import SERVER_SHA256, stop


TEXTURE = "/3ds/min3dstry/background-fixture.PNG"
SPAN = 2.25
SPEED = 104
OFFSET = (0.1875, -0.25)
PALETTE = ((214, 64, 82), (67, 207, 118), (72, 115, 223), (220, 184, 60))
# Avoid the persistent HUD along the left edge and the core at the center.
POINTS = tuple((x, y) for x in range(145, 348, 11) for y in range(47, 210, 11))
SETUP = (
    "const r=Vars.state.rules; "
    "r.waves=false; r.fog=false; r.lighting=false; r.weather.clear(); "
    "var changed=0; "
    "for (var y=9; y<=43; y++) { for (var x=67; x<=130; x++) { "
    "var tile=Vars.world.tile(x,y); "
    "if (tile!==null && tile.block()!==Blocks.coreNucleus) { "
    "tile.setBlock(Blocks.air); tile.setOverlay(Blocks.air); tile.setFloor(Blocks.empty.asFloor()); changed++; "
    "} } } "
    "if (changed<2100 || Vars.world.tile(75,22).floorID()!==Blocks.empty.id || "
    "Vars.world.tile(81,26).block()!==Blocks.coreNucleus) "
    "throw 'Expected a transparent floor patch around the intact Glacier core, changed='+changed; "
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
        ready = "STOCK_MAP_BACKGROUND_READY"
        result = 'return "' + ready + '";'
        if planet:
            result = ('return "' + ready + ' camera=" + [r.planetBackground.camPos.x, '
                      'r.planetBackground.camPos.y, r.planetBackground.camPos.z].join(",");')
        stock_command(server, log, "js (() => { " + SETUP + stock_rules(planet)
                      + result + " })()", ready)
        stock_command(server, log, "save background", r"Saved to .*background\.msav")
    finally:
        stop(server)
    camera = None
    if planet:
        marker = re.search(r"STOCK_MAP_BACKGROUND_READY camera=([-+0-9.eE,]+)", log.read_text(encoding="utf-8"))
        if marker is None:
            raise AssertionError("Missing the original stock planet camera")
        camera = tuple(float(axis) for axis in marker.group(1).split(","))
        if len(camera) != 3:
            raise AssertionError("Expected three axes for the stock planet camera")
    return output / "config/saves/background.msav", camera


def read_stock(server, log, planet, camera):
    rules = (
        "r.planetBackground===null || r.planetBackground.planet!==Planets.serpulo || "
        "!r.planetBackground.drawSkybox || Math.abs(r.planetBackground.zoom-1.15)>0.00001"
        if planet else
        f'String(r.backgroundTexture)!=="{TEXTURE}" || r.backgroundScl!=={SPAN} || '
        f"r.backgroundSpeed!=={SPEED} || r.backgroundOffsetX!=={OFFSET[0]} || "
        f"r.backgroundOffsetY!=={OFFSET[1]}"
    )
    if planet:
        rules += " || " + " || ".join(
            f"Math.abs(r.planetBackground.camPos.{axis}-({value!r}))>0.00001"
            for axis, value in zip("xyz", camera, strict=True)
        )
    result = (
        "const r=Vars.state.rules; "
        f"if ({rules} || Vars.world.tile(75,22).floor()!==Blocks.empty) "
        'throw "Original background settings or transparent tiles changed: " + '
        'Packages.mindustry.io.JsonIO.write(r.planetBackground); '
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


def background_visible(point, left, bottom):
    x, y = point
    if (x <= 166 and y < 114) or (x >= 332 and y < 66):
        return False
    core_x = 40 + (81 - left + 0.5) * 20
    core_y = 240 - (26 - bottom + 0.5) * 20
    return abs(x - core_x) > 61 or abs(y - core_y) > 61


def expected_colors(left, bottom):
    u0 = math.fmod((left + 7.5) * 8 / SPEED + OFFSET[0], 1)
    v0 = math.fmod(-(bottom + 5.5) * 8 / SPEED + OFFSET[1], 1)
    result = {}
    for x, y in POINTS:
        if not background_visible((x, y), left, bottom):
            continue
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
        frame = rpc.screenshot(res_scale=1)
        samples = sp.az.inspect_png(frame, POINTS)["samples"]
        if planet:
            visible = [p for p in POINTS if background_visible(p, left, bottom)]
            body = sum(max(samples[x, y]) > 52 for x, y in visible if (x - 200)**2 + (y - 120)**2 < 73**2)
            space = sum(max(samples[x, y]) < 38 for x, y in visible if x >= 310 or y >= 195)
            ok = body >= 5 and space >= 20
        else:
            expected = expected_colors(left, bottom)
            matching = sum(max(abs(a - b) for a, b in zip(samples[p], rgb)) <= 24 for p, rgb in expected.items())
            ok = len(expected) >= 90 and matching >= 0.9 * len(expected)
        if ok:
            (output / ("panned.png" if moved else "initial.png")).write_bytes(frame)
            return left, bottom
        time.sleep(0.2)
    (output / ("panned-failed.png" if moved else "initial-failed.png")).write_bytes(frame)
    raise AssertionError(f"Wrong {'planet' if planet else 'mirrored PNG'} pixels at viewport {(left, bottom)} in {output}")


def run_case(args, planet, live, fixture, camera):
    captures = []

    def verify(log, proc, rpc, output):
        if planet:
            sp._wait_for_log(log, proc, r"UPSTREAM_PLANET_BACKGROUND_CAPTURE square=512", 30)
            sp._wait_for_log(log, proc, r"UPSTREAM_CAMPAIGN_ATMOSPHERE_DRAW planet=0 ", 12)
        before = check_frame(log, proc, rpc, output, planet, False)
        after = check_frame(log, proc, rpc, output, planet, True)
        if after[0] <= before[0]:
            raise AssertionError(f"Expected the camera to move right, read {before} and {after}")
        captures.extend([(before, output / "initial.png"), (after, output / "panned.png")])

    buttons = {0: sp.KEY_X, 112: sp.KEY_START} if live else {101: sp.KEY_SELECT, 112: sp.KEY_START}
    replay(args, "new3ds", fixture, live, taps={}, buttons=buttons, button_durations={112: 5},
           circle={70: (80, 0)}, movie_seconds=130, prepare_sd=None if planet else prepare_texture,
           verify_input=verify, read_stock=lambda server, log: read_stock(server, log, planet, camera))
    return captures


def compare_stock_desktop(args, fixture, planet, captures):
    output = (args.output / "stock-desktop").resolve()
    output.mkdir()
    prepare_texture(output)
    code = Path(__file__).with_name("VerifyStockMapBackgroundDesktop.java").resolve()
    desktop = args.desktop.resolve()
    subprocess.run([args.javac, "-cp", str(desktop), "-d", str(output), str(code)], check=True)
    command = [args.java, f"-Dmindustry.data.dir={output / 'userdata'}", "-cp",
               f"{output}{os.pathsep}{desktop}", "VerifyStockMapBackgroundDesktop",
               str(fixture.resolve()), str(output / Path(TEXTURE).name)]
    reference_paths = []
    for (left, bottom), actual in captures:
        reference = output / f"{actual.parent.name}-{actual.stem}.png"
        command.extend((str(left), str(bottom), str(reference)))
        reference_paths.append(reference)
    with (output / "desktop.log").open("wb") as log:
        subprocess.run(command, stdout=log, stderr=subprocess.STDOUT, timeout=80, check=True)

    stock_points = tuple((x - 40, y) for x, y in POINTS)
    for (position, actual), reference in zip(captures, reference_paths):
        desktop_colors = sp.az.inspect_png(reference.read_bytes(), stock_points)["samples"]
        actual_colors = sp.az.inspect_png(actual.read_bytes(), POINTS)["samples"]
        if planet:
            # Exclude the core and HUD. Check the shape of the bright stock
            # planet separately so matching the dark sky alone cannot pass.
            region = [(x, y) for x, y in POINTS if background_visible((x, y), *position)
                      and 115 <= x <= 285 and 42 <= y <= 198]
            stock_body = {p for p in region if max(desktop_colors[p[0] - 40, p[1]]) > 54}
            arm_body = {p for p in region if max(actual_colors[p]) > 54}
            overlap = len(stock_body & arm_body)
            if len(stock_body) < 5 or overlap < 0.62 * max(len(stock_body), len(arm_body)):
                raise AssertionError(f"Stock planet silhouette differs at {position}: {reference} {actual}")
        else:
            interior = expected_colors(*position)
            match = sum(max(abs(a - b) for a, b in zip(actual_colors[x, y], desktop_colors[x - 40, y])) <= 24
                        for x, y in interior)
            if len(interior) < 90 or match < 0.9 * len(interior):
                raise AssertionError(f"Stock mirrored PNG differs at {position}: {reference} {actual}")
        print(f"UPSTREAM_MAP_BACKGROUND_DESKTOP_MATCH position={position} frame={reference.name}", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--desktop", type=Path, required=True)
    parser.add_argument("--javac", default="javac")
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16692)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    with args.server.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != SERVER_SHA256:
            raise ValueError("Expected the unmodified v160.8 Java server")
    with args.desktop.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != DESKTOP_SHA256:
            raise ValueError("Expected the unmodified v160.8 graphical release")
    output = args.output
    for kind in ("png", "planet"):
        args.output = output / kind
        planet = kind == "planet"
        fixture, camera = create_fixture(args, args.output / "stock-fixture", planet)
        captures = []
        for live in (False, True):
            captures.extend(run_case(args, planet, live, fixture, camera))
        compare_stock_desktop(args, fixture, planet, captures)
        print(f"UPSTREAM_MAP_BACKGROUND_PASS model=new3ds kind={kind} modes=offline,live pan=ok desktop=ok", flush=True)


if __name__ == "__main__":
    main()
