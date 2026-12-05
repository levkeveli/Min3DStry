"""Replay original power blocks and a connected Erekir beam on Azahar in New 3DS mode."""

import argparse
from pathlib import Path
import shutil
import struct
import time

import verify_upstream_singleplayer as singleplayer
from verify_offline_material_buildings import capture, changed_pixels
from verify_upstream_factory_plans import start_server, stock_command, write_movie
from verify_upstream_live_net import stop, wait_for, write_controls_replay
from verify_upstream_singleplayer import az


REACTOR = ("thoriumReactor", "thorium-reactor", 86, 29, 3)
BUILDINGS = (
    ("solarPanel", "solar-panel", 76, 23, 1),
    ("batteryLarge", "battery-large", 85, 23, 3),
    REACTOR,
    ("turbineCondenser", "turbine-condenser", 79, 30, 3),
    ("chemicalCombustionChamber", "chemical-combustion-chamber", 86, 26, 3),
    ("beamNode", "beam-node-south", 74, 22, 1),
    ("beamNode", "beam-node-north", 74, 27, 1),
)
SAMPLES = BUILDINGS + ((None, "beam-between-nodes", 74, 24, 1),)


def create_fixtures(args, output):
    output.mkdir()
    log = output / "server.log"
    server = start_server(args, output, log)
    try:
        wait_for(log, server, r"Server loaded\.", 30)
        stock_command(server, log, f"config port {args.port}\nhost Glacier survival",
                      rf"Opened a server on port {args.port}\.")
        stock_command(server, log, 'js Vars.state.rules.waves=false; "POWER_TERRAIN_READY"',
                      "POWER_TERRAIN_READY")
        stock_command(server, log, "save terrain", r"Saved to .*terrain\.msav")
        placements = " ".join(
            f"Vars.world.tile({x},{y}).setBlock(Blocks.{field},team,0);"
            for field, _, x, y, _ in BUILDINGS
        )
        stock_command(
            server, log,
            'js (() => { const team=Vars.state.rules.defaultTeam; ' + placements +
            ' const beam=Vars.world.tile(74,22).build; beam.updateDirections(); '
            'if (beam.links[1] !== Vars.world.tile(74,27).build) throw "Missing north beam link"; '
            'return "POWER_BUILDINGS_READY"; })()',
            "POWER_BUILDINGS_READY",
        )
        stock_command(server, log, "save stock", r"Saved to .*stock\.msav")
        stock_command(
            server, log,
            'js (() => { Vars.world.tile(86,29).build.heat=0.95; return "POWER_REACTOR_HEATED"; })()',
            "POWER_REACTOR_HEATED",
        )
        stock_command(server, log, "save heated", r"Saved to .*heated\.msav")
    finally:
        stop(server)
    return output / "config/saves"


def check_pixels(model, before, after, samples):
    counts = changed_pixels(before, after, samples)
    for name, changed in counts.items():
        print(f"UPSTREAM_OFFLINE_POWER_PIXELS model={model} sample={name} changed={changed}/25", flush=True)
    if min(counts.values()) < 12:
        raise AssertionError(f"{model}: power graphics did not cover their expected sample points")


def verify_live(args, model, azahar, fixture, terrain, output, samples=SAMPLES, min_changed=12):
    server_dir = output / "server"
    save = server_dir / "config/saves/world.msav"
    save.parent.mkdir(parents=True)
    shutil.copyfile(fixture, save)
    server_log = output / "server.log"
    sd = (output / "sdmc").resolve()
    endpoint = sd / "3ds/min3dstry/server-endpoint.txt"
    endpoint.parent.mkdir(parents=True)
    singleplayer.stage_direct_startup(sd, legacy_controls=True)
    endpoint.write_text(f"127.0.0.1 {args.port}\n", encoding="ascii")
    movie = output / "join.ctm"
    write_controls_replay(movie, first_move=90, model=model, unified_boot=True)
    config, log = az.resolve_azahar_paths(azahar)
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    server = start_server(args, server_dir, server_log)
    try:
        wait_for(server_log, server, r"Server loaded\.", 30)
        stock_command(server, server_log, f"config port {args.port}\nload world",
                      rf"Opened a server on port {args.port}\.")
        isolated = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.parent.mkdir(parents=True, exist_ok=True)
        initial = (originals[config] or b"").decode("utf-8")
        config.write_text(az.patch_qt_config_text(initial, isolated), encoding="utf-8")
        proc, rpc = singleplayer._launch_azahar(model, args.rom, azahar, config, log, movie)
        try:
            singleplayer._wait_for_log(log, proc, r"UPSTREAM_NETWORK_FRAME .*left=73 bottom=20 sprites=1", 120)
            wait_for(server_log, server, r"Min3DStry ARM11 has connected", 20)
            deadline = time.monotonic() + 25
            counts = {}
            while time.monotonic() < deadline:
                try:
                    frame = rpc.screenshot()
                    (output / "world.png").write_bytes(frame)
                    if terrain is None:
                        if az.inspect_png(frame)["top_distinct_colors"] >= 8:
                            return frame
                    else:
                        counts = changed_pixels(terrain, frame, samples)
                        if min(counts.values()) >= min_changed:
                            return counts
                except (RuntimeError, TimeoutError):
                    if proc.poll() is not None:
                        raise
                time.sleep(0.25)
            raise AssertionError(f"{model}: missing expected world sprites from the original Java server ({counts})")
        finally:
            rpc.close()
            singleplayer._stop_proc(proc, azahar)
            if log.is_file():
                shutil.copyfile(log, output / "azahar.log")
    finally:
        stop(server)
        for path, data in originals.items():
            if data is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(data)


def create_display_fixture(args):
    work = args.output / "stock-overlay-fixture"
    work.mkdir()
    log = work / "server.log"
    server = start_server(args, work, log)
    try:
        wait_for(log, server, r"Server loaded\.", 30)
        stock_command(server, log, f"config port {args.port}\nhost Glacier survival",
                      rf"Opened a server on port {args.port}\.")
        script = """
            const rules=Vars.state.rules, team=rules.defaultTeam, core=team.core();
            if (!core) throw 'Original allied core missing';
            rules.waves=false;
            rules.weather.clear();
            const a=Vars.world.tile(75,22), b=Vars.world.tile(75,27);
            a.setBlock(Blocks.powerNode,team,0); b.setBlock(Blocks.powerNode,team,0);
            if (!a.build.power.links.contains(b.pos())) {
                a.build.configured(null, new Packages.java.lang.Integer(b.pos()));
            }
            if (!a.build.power.links.contains(b.pos())) throw 'Stock node link missing';
            Vars.world.tile(77,23).setBlock(Blocks.graphitePress,team,0);
            Vars.world.tile(78,25).setBlock(Blocks.duo,team,0);
            if (team.core() !== core) throw 'Overlay fixture replaced the allied core';
            if (Blocks.duo.range !== 160) throw 'Stock Duo range changed';
            return 'STOCK_DISPLAY_OVERLAY_FIXTURE';
        """
        stock_command(server, log, 'js (()=>{' + ' '.join(script.splitlines()) + '})()',
                      'STOCK_DISPLAY_OVERLAY_FIXTURE')
        stock_command(server, log, 'save overlays', r"Saved to .*overlays\.msav")
    finally:
        stop(server)

    return work / "config/saves/overlays.msav"


def verify_display_overlays(args, azahar, save, paths):
    # v160.8 Arc Settings writes a count, UTF keys, then typed values.
    def preferences(show):
        return (struct.pack(">IH", 2, len("blockstatus")) + b"blockstatus"
                + struct.pack(">BBH", 0, int(show), len("lasersopacity")) + b"lasersopacity"
                + struct.pack(">Bi", 1, 100 if show else 0))

    ready = r"UPSTREAM_LINKED_WORLD_READY top=400x240 bottom=320x192 factor=1\.0"
    before = capture(args.output / "hidden", "new3ds", save, args.rom, azahar,
                     frame_pattern=ready, settings=preferences(False), paths=paths, native=True)
    after = capture(args.output / "shown", "new3ds", save, args.rom, azahar,
                    frame_pattern=ready, settings=preferences(True), paths=paths, native=True)
    regions = {"status": (140, 180), "power": (80, 150)}
    for name, (x, y) in regions.items():
        points = tuple((x + dx, y + dy) for dx in range(-5, 6) for dy in range(-5, 6))
        hidden = az.inspect_png(before, points)["samples"]
        shown = az.inspect_png(after, points)["samples"]
        changed = sum(hidden[point] != shown[point] for point in points)
        if changed < 6:
            raise AssertionError(f"The original {name} overlay did not appear at the stock fixture coordinates")
        print(f"UPSTREAM_STOCK_GRAPHICS_OVERLAY_PIXELS {name}={changed}", flush=True)


def verify_range_options(args, azahar, save, paths):
    out = args.output / "range-options"
    sd = (out / "sdmc").resolve()
    app = sd / "3ds/min3dstry"
    app.mkdir(parents=True)
    singleplayer.stage_direct_startup(sd)
    (app / "native-view.txt").touch()
    shutil.copyfile(save, app / "singleplayer-save.msav")
    movie = out / "range-options.ctm"
    write_movie(movie, "new3ds", seconds=140, buttons={
        55: singleplayer.KEY_SELECT | (1 << 9), 80: singleplayer.KEY_SELECT,
        89: singleplayer.KEY_Y, 108: singleplayer.KEY_B, 117: singleplayer.KEY_B,
    }, taps={67: (136, 128), 98: (160, 195)})
    config, log = paths
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    proc = rpc = None
    try:
        storage = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.parent.mkdir(parents=True, exist_ok=True)
        config.write_text(az.patch_qt_config_text((originals[config] or b"").decode("utf-8"), storage),
                          encoding="utf-8")
        proc, rpc = singleplayer._launch_azahar("new3ds", args.rom, azahar, config, log, movie)
        singleplayer._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_CURSOR x=78 y=25 factor=0\.5", 135)
        time.sleep(1.2)
        shown = out / "range-shown.png"
        shown.write_bytes(rpc.screenshot(res_scale=1))
        singleplayer._wait_for_log(log, proc, r"UPSTREAM_NATIVE_TURRET_RANGES enabled=false", 70)
        singleplayer._wait_for_log(log, proc, r"UPSTREAM_LINKED_MAP open=false", 45)
        time.sleep(1.2)
        hidden = out / "range-hidden.png"
        hidden.write_bytes(rpc.screenshot(res_scale=1))
        # The upper camera projects the Duo at (170, 130) with a 200px range.
        # Its right-hand arc stays clear of the fixture's other overlays.
        points = tuple((x, y) for x in range(250, 390) for y in range(15, 225)
                       if 195 ** 2 <= (x - 170) ** 2 + (y - 130) ** 2 <= 205 ** 2)
        frames = [az.inspect_png(image.read_bytes(), points) for image in (shown, hidden)]
        if any((frame["width"], frame["height"]) != (400, 480) for frame in frames):
            raise AssertionError("Expected native stacked New 3DS screens")
        on, off = (frame["samples"] for frame in frames)
        changed = sum(on[point] != off[point] for point in points)
        if changed < 30:
            raise AssertionError(f"Expected a visible stock Duo range outline, only {changed} changed pixels")
        print(f"UPSTREAM_STOCK_TURRET_RANGE_PIXELS changed={changed} toggle=verified", flush=True)
    finally:
        if rpc is not None:
            rpc.close()
        if proc is not None:
            singleplayer._stop_proc(proc, azahar)
        if log.exists():
            shutil.copyfile(log, out / "azahar.log")
        for path, data in originals.items():
            if data is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(data)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--server", type=Path, required=True, help="Unmodified Mindustry v160.8 server JAR")
    parser.add_argument("--java", default="java")
    parser.add_argument("--azahar")
    parser.add_argument("--port", type=int, default=16590)
    parser.add_argument("--fixture", type=Path, help="An existing directory of stock fixture saves")
    parser.add_argument("--live", action="store_true", help="Also verify power graphics in a stock-server session")
    parser.add_argument("--overlays", action="store_true", help="Compare stock status and connection settings")
    parser.add_argument("--portable-profile", type=Path, help="Azahar portable user directory for overlay replays")
    parser.add_argument("--ranges", action="store_true", help="Compare the stock Duo range before and after Map options")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    azahar = az.resolve_azahar_bin(args.azahar)
    args.output.mkdir(parents=True)
    if args.overlays or args.ranges:
        paths = az.resolve_azahar_paths(azahar)
        if args.portable_profile is not None:
            paths = (args.portable_profile / "config/qt-config.ini", args.portable_profile / "log/azahar_log.txt")
        save = create_display_fixture(args)
        if args.overlays:
            verify_display_overlays(args, azahar, save, paths)
        if args.ranges:
            verify_range_options(args, azahar, save, paths)
        return
    fixture = args.fixture or create_fixtures(args, args.output / "stock-server")
    for model in ("new3ds",):
        out = args.output / model
        terrain = capture(out / "terrain", model, fixture / "terrain.msav", args.rom, azahar)
        stock = capture(out / "stock", model, fixture / "stock.msav", args.rom, azahar, terrain, SAMPLES)
        check_pixels(model, terrain, stock, SAMPLES)
        heated = capture(out / "heated", model, fixture / "heated.msav", args.rom, azahar, stock, (REACTOR,))
        check_pixels(model, stock, heated, (REACTOR,))
        if args.live:
            counts = verify_live(args, model, azahar, fixture / "stock.msav", terrain, out / "live")
            print(f"UPSTREAM_LIVE_POWER_PIXELS model={model} beam={counts['beam-between-nodes']}/25", flush=True)


if __name__ == "__main__":
    main()
