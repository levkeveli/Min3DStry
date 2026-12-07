#!/usr/bin/env python3
"""Capture real resource sprites and a stock construction HUD on New 3DS Azahar."""

import argparse
from pathlib import Path
import shutil
import time

import verify_upstream_singleplayer as sp
from verify_native_linked_camera import capture
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import start_server, stock_command, write_movie
from verify_upstream_live_net import stop, wait_for

FIXTURE = (
    "const rules = Vars.state.rules, team = rules.defaultTeam, core = team.core(); "
    "rules.waves = false; rules.infiniteResources = false; "
    "core.items.clear(); core.items.set(Items.copper, 500); core.items.set(Items.lead, 310); "
    "core.items.set(Items.graphite, 125); "
    "for (let x = 3; x <= 8; x++) for (let y = -3; y <= 3; y++) { "
    "const tile = Vars.world.tile(core.tileX() + x, core.tileY() + y); "
    "tile.setBlock(Blocks.air); tile.setFloor(Blocks.stone); tile.setOverlay(Blocks.air); } "
    'return "NATIVE_RESOURCES_FIXTURE_READY";'
)
panel_fill = (38, 45, 52)


def stock_fixture(args):
    work = args.output / "stock-fixture"
    work.mkdir()
    log = work / "server.log"
    server = start_server(args, work, log)
    try:
        wait_for(log, server, r"Server loaded\.", 30)
        stock_command(server, log, f"config port {args.port}\nhost Glacier survival",
                      rf"Opened a server on port {args.port}\.")
        speed = 0.05 if args.kiln else 0.003
        fixture = f"Vars.state.rules.buildSpeedMultiplier = {speed}; " + FIXTURE
        stock_command(server, log, "js (() => { " + fixture + " })()", "NATIVE_RESOURCES_FIXTURE_READY")
        if args.all_items:
            seed = ("const items=Vars.content.items(), core=Vars.state.rules.defaultTeam.core(); "
                    "if(items.size!==22) throw 'Unexpected stock item catalog'; "
                    "for(let i=0;i<items.size;i++) core.items.set(items.get(i), 100+i); "
                    "return 'STOCK_FULL_RESOURCE_GRID items=22';")
            stock_command(server, log, "js (() => { " + seed + " })()", "STOCK_FULL_RESOURCE_GRID items=22")
        stock_command(server, log, "save native-resources", r"Saved to .*native-resources\.msav")
    finally:
        stop(server)
    return work / "config/saves/native-resources.msav"


def capture_hud(rpc, emulator, destination, visible, timeout, columns=1):
    occupied = tuple((6 + 72 * i, 213) for i in range(columns)) + ((6, 229),)
    unused = (6 + 72 * columns, 213)
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline and emulator.poll() is None:
        png = rpc.screenshot(res_scale=1)
        colors = sp.az.inspect_png(png, (*occupied, unused))
        if (colors["width"], colors["height"]) != (400, 480):
            raise AssertionError("Expected two native New 3DS displays in stacked layout")
        samples = colors["samples"]
        drawn = [samples[point] == panel_fill for point in occupied]
        if visible:
            expected = all(drawn) and samples[unused] != panel_fill
        else:
            expected = not any(drawn)
        if expected:
            destination.write_bytes(png)
            return
        time.sleep(0.2)
    raise AssertionError(f"Timed out waiting for construction HUD visible={visible}")


def check_full_grid(png):
    swatches = []
    points = []
    for i in range(24):
        x, y = int(48 + (i % 6) * 304 / 6), 293 + (i // 6) * 40
        fill = (x + 4, y + 4)
        icon = tuple((px, py) for px in range(x + 15, x + 33) for py in range(y + 5, y + 22))
        amount = tuple((px, py) for px in range(x + 12, x + 38) for py in range(y + 24, y + 37))
        swatches.append((fill, icon, amount))
        points.extend((fill, *icon, *amount))
    frame = sp.az.inspect_png(png, points)
    if (frame["width"], frame["height"]) != (400, 480):
        raise AssertionError("Expected a native stacked-screen screenshot")
    pixels = frame["samples"]
    icons = set()
    for i, (fill, icon, amount) in enumerate(swatches):
        if i >= 22:
            if pixels[fill] == panel_fill:
                raise AssertionError(f"An unused resource slot was drawn at {i}")
            continue
        if pixels[fill] != panel_fill:
            raise AssertionError(f"Stock resource {i} has no visible cell")
        pattern = tuple(pixels[point] for point in icon)
        if len(set(pattern)) < 4 or not any(min(pixels[point]) >= 175 for point in amount):
            raise AssertionError(f"Stock resource {i} is missing its sprite or stock count")
        icons.add(pattern)
    if len(icons) != 22:
        raise AssertionError(f"Expected 22 distinct rendered stock sprites, saw {len(icons)}")


def set_stock_lead(server, log, count):
    command = ("js (() => { const core=Vars.state.rules.defaultTeam.core(); "
               f"core.items.set(Items.lead,{count}); "
               "return 'STOCK_CONSTRUCTION_LEAD count=' + core.items.get(Items.lead); })()")
    stock_command(server, log, command, rf"STOCK_CONSTRUCTION_LEAD count={count}\b")


def replay(args, fixture=None):
    sd = (args.output / "sdmc").resolve()
    app = sd / "3ds/min3dstry"
    app.mkdir(parents=True)
    sp.stage_direct_startup(sd)
    (app / "native-view.txt").touch()
    if args.live_depletion:
        (app / "server-endpoint.txt").write_text(f"127.0.0.1 {args.port}\n", encoding="ascii")
    else:
        shutil.copyfile(fixture, app / "singleplayer-save.msav")
    movie = args.output / "resource-hud.ctm"
    if args.kiln or args.live_depletion:
        block, columns = "kiln", 3
        taps = {55: (50, 12), 63: (138, 227), 76: (265, 12),
                83: (290, 38), 89: (290, 38), 95: (290, 38), 101: (290, 38),
                109: (45, 108), 116: (45, 108), 123: (240, 120)}
        buttons = {132: sp.KEY_A}
        if args.live_depletion:
            buttons.update({0: sp.KEY_X, 240: sp.KEY_START, 245: sp.KEY_UP, 250: sp.KEY_A})
            taps[255] = (240, 125)
        write_movie(movie, "new3ds", live=args.live_depletion, seconds=270 if args.live_depletion else 245,
                    taps=taps, buttons=buttons, button_durations={0: 22} if args.live_depletion else None)
    else:
        block, columns = "conveyor", 1
        write_movie(movie, "new3ds", seconds=180, taps={
            55: (50, 12), 63: (138, 227), 76: (265, 12), 83: (45, 72), 92: (240, 120),
        }, buttons={100: sp.KEY_A})

    azahar = sp.az.resolve_azahar_bin(args.azahar)
    if args.portable_profile is not None:
        config = args.portable_profile / "config/qt-config.ini"
        log = args.portable_profile / "log/azahar_log.txt"
    else:
        config, log = sp.az.resolve_azahar_paths(azahar)
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    emulator = None
    rpc = None
    server = None
    try:
        if args.live_depletion:
            server, server_log = stock_session(args, args.output / "live-stock")
            setup = "Vars.state.rules.buildSpeedMultiplier = 0.05; " + FIXTURE
            stock_command(server, server_log, "js (() => { " + setup + " })()", "NATIVE_RESOURCES_FIXTURE_READY")
        config.parent.mkdir(parents=True, exist_ok=True)
        storage = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.write_text(sp.az.patch_qt_config_text((originals[config] or b"").decode("utf-8"), storage),
                          encoding="utf-8")
        emulator, rpc = sp._launch_azahar("new3ds", args.rom, azahar, config, log, movie)
        if args.live_depletion:
            wait_for(server_log, server, r"Min3DStry ARM11 has connected", 80)
        else:
            sp._wait_for_log(log, emulator, r"UPSTREAM_SP_LOADED source=save map=Glacier", 130)
        sp._wait_for_log(log, emulator, r"UPSTREAM_LINKED_WORLD_READY", 100)
        sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_STATUS resources=true", 75)
        grid_image = args.output / "stocked-resources.png"
        capture(rpc, grid_image, (49, 273), 30)
        if args.all_items:
            check_full_grid(grid_image.read_bytes())
            print("UPSTREAM_NATIVE_RESOURCE_REPLAY model=new3ds grid=22 sprites=22 counts=22 empty_slots=hidden",
                  flush=True)
            return
        stocked_cells = ((50, 296), (101, 296), (151, 296))
        empty_cell = (202, 296)
        pixels = sp.az.inspect_png(grid_image.read_bytes(), (*stocked_cells, empty_cell))["samples"]
        if any(pixels[cell] != panel_fill for cell in stocked_cells) or pixels[empty_cell] == panel_fill:
            raise AssertionError("Expected exactly three stocked resource cells in the fixture")
        sp._wait_for_log(log, emulator, rf"UPSTREAM_NATIVE_RECIPE name={block} staged=false", 70)
        sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_DRAFT release=staged", 24)
        capture_hud(rpc, emulator, args.output / "construction-before.png", False, 6, columns)
        sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_DRAFT submit=SINGLE plans=1", 30)
        capture_hud(rpc, emulator, args.output / "construction-active.png", True, 28, columns)
        if args.live_depletion:
            set_stock_lead(server, server_log, 0)
            capture_hud(rpc, emulator, args.output / "construction-lead-zero.png", True, 25, 2)
            set_stock_lead(server, server_log, 310)
            capture_hud(rpc, emulator, args.output / "construction-lead-restored.png", True, 25, 3)
        built = "UPSTREAM_LIVE_BUILD" if args.live_depletion else "UPSTREAM_SP_BUILT"
        sp._wait_for_log(log, emulator, rf"{built} block={block}\b", 105)
        capture_hud(rpc, emulator, args.output / "construction-finished.png", False, 6, columns)
        print("UPSTREAM_NATIVE_RESOURCE_REPLAY model=new3ds grid=three-stocked hud=active_then_hidden")
        if args.live_depletion:
            stock_command(server, server_log, "js (() => { if(Vars.world.tile(86,26).block()!==Blocks.kiln) "
                          "throw 'Stock world has no completed Kiln'; return 'STOCK_CONSTRUCTION_KILN_BUILT'; })()",
                          "STOCK_CONSTRUCTION_KILN_BUILT")
            sp._wait_for_log(log, emulator, r"UPSTREAM_LIVE_CONTROLS_LEFT\b", 105)
            wait_for(server_log, server, r"Min3DStry ARM11 has disconnected[^\r\n]*\(closed\)", 15)
            print("STOCK_CONSTRUCTION_RESOURCE_REPLAY lead=zero_hidden restored=visible kiln=stock", flush=True)
        if args.kiln:
            print("UPSTREAM_NATIVE_CONSTRUCTION_HUD block=kiln positive_counts=3 visible_only_while_building=true",
                  flush=True)
    finally:
        if rpc is not None:
            rpc.close()
        if emulator is not None:
            sp._stop_proc(emulator, azahar)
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
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--azahar")
    parser.add_argument("--portable-profile", type=Path)
    parser.add_argument("--port", type=int, default=16732)
    parser.add_argument("--output", type=Path, required=True)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--all-items", action="store_true", help="Verify all 22 stock resource sprites and counts in one view")
    mode.add_argument("--kiln", action="store_true", help="Verify copper, lead and graphite while building a stock Kiln")
    mode.add_argument("--live-depletion", action="store_true", help="Verify disappearing and returning lead on a stock server")
    args = parser.parse_args()
    args.output.mkdir(parents=True)
    fixture = stock_fixture(args) if not args.live_depletion else None
    replay(args, fixture)


if __name__ == "__main__":
    main()
