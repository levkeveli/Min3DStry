#!/usr/bin/env python3
"""Replay a stocked Interplanetary Accelerator on New 3DS Azahar."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import time

from campaign_settings_fixture import stock_console
from verify_upstream_factory_plans import write_movie
from verify_upstream_hosted_world import DESKTOP_SHA256
import verify_upstream_singleplayer as sp


def start_stock_desktop(args, log):
    classes = args.output / "desktop-classes"
    classes.mkdir()
    source = Path(__file__).with_name("VerifyHostedDesktop.java")
    subprocess.run([args.javac, "-cp", str(args.desktop_jar), "-d", str(classes), str(source)], check=True)
    classpath = os.pathsep.join(map(str, (classes, args.desktop_jar)))
    with log.open("wb") as stream:
        return subprocess.Popen([args.java, f"-Dmindustry.data.dir={args.output / 'desktop-data'}",
                                 "-cp", classpath, "VerifyHostedDesktop",
                                 str(args.output / "desktop-landing.png"), "--accelerator"],
                                stdout=stream, stderr=subprocess.STDOUT)


def capture_flight(rpc, output, phase):
    png = rpc.screenshot(res_scale=1)
    (output / f"{phase}.png").write_bytes(png)
    return sp.az.inspect_png(png)


def wait_for_phase(log, emulator, rpc, output, phase):
    try:
        sp._wait_for_log(log, emulator, "UPSTREAM_ACCELERATOR_" + phase.upper(), 150)
    except TimeoutError:
        try:
            capture_flight(rpc, output, f"{phase}-timeout")
            stats = rpc.perf_stats(reset=False)
            (output / f"{phase}-emulator-perf.json").write_text(json.dumps(stats, indent=2), encoding="utf-8")
        except (RuntimeError, OSError, TimeoutError):
            pass
        raise
    if capture_flight(rpc, output, phase)["top_distinct_colors"] < 8:
        raise AssertionError(f"The top-screen {phase} view did not render")


def execute(args):
    source_x, source_y = map(int, (args.fixture / "source.txt").read_text().split())
    sd = args.output / "sdmc"
    app = sd / "3ds/min3dstry"
    shutil.copytree(args.fixture, app, ignore=shutil.ignore_patterns("source.txt"))
    sp.stage_direct_startup(sd)
    (app / "native-view.txt").touch()
    if args.frame_perf:
        (app / "frame-perf.txt").touch()

    movie = args.output / "accelerator.ctm"
    # Select the accelerator east of the original core. Cancel the first
    # confirmation, then use the stylus to confirm the same highlighted target.
    buttons = {84: sp.KEY_X, 88: sp.KEY_RIGHT, 111: sp.KEY_B}
    if args.desktop_jar:
        buttons[0] = sp.KEY_X | sp.KEY_Y
    # Repeating the same world pick leaves the cursor on the same tile. The
    # hosted emulator can skip a touch sample while drawing the world.
    write_movie(movie, "new3ds", seconds=780, taps={
        63: (160, 12), 69: (288, 120), 73: (288, 120), 77: (288, 120),
        80: (55, 228), 96: (150, 144),
        104: (150, 64), 118: (150, 64), 127: (242, 125),
    }, buttons=buttons, button_durations={0: 20})

    azahar = sp.az.resolve_azahar_bin(args.azahar)
    if args.portable_profile:
        config = args.portable_profile / "config/qt-config.ini"
        log = args.portable_profile / "log/azahar_log.txt"
    else:
        config, log = sp.az.resolve_azahar_paths(azahar)
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    emulator = rpc = desktop = None
    desktop_log = args.output / "desktop.log"
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        storage = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.write_text(sp.az.patch_qt_config_text((originals[config] or b"").decode("utf-8"), storage),
                          encoding="utf-8")
        emulator, rpc = sp._launch_azahar("new3ds", args.rom, azahar, config, log, movie)
        sp._wait_for_log(log, emulator, r"UPSTREAM_SP_LOADED source=campaign map=Ground_Zero", 135)
        if args.desktop_jar:
            sp._wait_for_log(log, emulator, r"UPSTREAM_HOST_READY version=160\.8 port=6567\b", 40)
            desktop = start_stock_desktop(args, desktop_log)
            sp._wait_for_log(desktop_log, desktop, r"STOCK_DESKTOP_ACCELERATOR_ORIGIN", 36)
        sp._wait_for_log(log, emulator, rf"UPSTREAM_LINKED_WORLD_CURSOR x={source_x} y={source_y}\b", 95)
        sp._wait_for_log(log, emulator, rf"UPSTREAM_NATIVE_INSPECT open={source_x},{source_y}\b", 35)
        sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_INSPECT_ACTIONS", 20)
        sp._wait_for_log(log, emulator, r"UPSTREAM_ACCELERATOR_DEPARTURE planet=serpulo sector=170 cargo=7", 72)
        if args.verify_visuals:
            capture_flight(rpc, args.output, "departure")
            for phase in ("charge", "liftoff"):
                wait_for_phase(log, emulator, rpc, args.output, phase)
        else:
            (args.output / "takeoff.png").write_bytes(rpc.screenshot(res_scale=1))
        arrival = sp._wait_for_log(log, emulator, r"UPSTREAM_ACCELERATOR_ARRIVAL planet=\w+ sector=\d+", 350)
        planet, sector_id = re.findall(r"UPSTREAM_ACCELERATOR_ARRIVAL planet=(\w+) sector=(\d+)", arrival)[-1]
        departure = "UPSTREAM_ACCELERATOR_DEPARTURE "
        if arrival.count(departure) != 1 or (planet, sector_id) == ("serpulo", "170"):
            raise AssertionError("Expected exactly one launch to a different sector")
        flight_log = arrival.partition(departure)[2]
        if args.verify_clouds and "UPSTREAM_WEATHER_TEXTURE name=clouds" not in flight_log:
            raise AssertionError("The stock launch cloud texture was not loaded during the flight")
        if args.verify_command_budget and "UPSTREAM_LINKED_WORLD_COMMANDS buffer=retired" not in flight_log:
            raise AssertionError("The launch replay did not exercise retirement of the GPU command buffer")
        sp._wait_for_log(log, emulator, r"(?s)UPSTREAM_ACCELERATOR_ARRIVAL.*?UPSTREAM_SP_READY", 30)
        deadline = time.monotonic() + 12
        while True:
            landing = rpc.screenshot(res_scale=1)
            if sp.az.inspect_png(landing)["top_distinct_colors"] >= 8:
                (args.output / "landing.png").write_bytes(landing)
                break
            if time.monotonic() >= deadline:
                raise AssertionError("The destination world did not draw after landing")
            time.sleep(0.2)
        if desktop is not None:
            if "UPSTREAM_HOST_TRANSITION keepalive=started" not in flight_log:
                raise AssertionError("The hosted replay did not start the transition keepalive")
            if "UPSTREAM_HOST_TRANSITION world=ready" not in flight_log:
                raise AssertionError("The host did not announce the world after preparing the replacement stream")
            desktop.wait(timeout=55)
            if (desktop.returncode != 0 or "STOCK_DESKTOP_ACCELERATOR_ARRIVAL" not in
                    desktop_log.read_text(encoding="utf-8", errors="replace")):
                raise AssertionError("The stock desktop client did not arrive on the same connection")
        return app / "saves" / f"sector-{planet}-{sector_id}.msav", planet, int(sector_id)
    finally:
        if desktop is not None and desktop.poll() is None:
            desktop.terminate()
            try:
                desktop.wait(timeout=5)
            except subprocess.TimeoutExpired:
                desktop.kill()
                desktop.wait()
        if rpc is not None:
            rpc.close()
        if emulator is not None:
            sp._stop_proc(emulator, azahar)
        if log.is_file():
            shutil.copyfile(log, args.output / "azahar.log")
        for path, original in originals.items():
            if original is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(original)


def verify_stock(args, save, planet, sector_id):
    if re.fullmatch(r"[a-z]+", planet) is None:
        raise ValueError(f"Unexpected stock planet name: {planet}")
    with tempfile.TemporaryDirectory(prefix="m3ds-accelerator-stock-") as temp:
        work = Path(temp)
        shutil.copyfile(save, work / "landing.msav")
        (work / "config").mkdir()
        shutil.copyfile(save.parent.parent / "settings.bin", work / "config/settings.bin")
        script = f"""
            const sector = Packages.mindustry.content.Planets.{planet}.sectors.get({sector_id});
            const file = Packages.arc.files.Fi.get("landing.msav");
            const save = Packages.mindustry.io.SaveIO;
            if (!save.getMeta(file).rules.sector.equals(sector)) throw Error("Wrong sector slot");
            Vars.logic.reset();
            save.load(file, Vars.world.makeSectorContext(sector));
            const core = Vars.state.rules.defaultTeam.core();
            if (String(core.block.name) !== "core-nucleus" || core.items.get(Items.coal) !== 7)
                throw Error("Stock core or launch cargo differs");
            return "UPSTREAM_PC_ACCELERATOR_LANDING";
        """
        stock_console(args.java, args.server, work, " ".join(script.splitlines()), r"UPSTREAM_PC_ACCELERATOR_LANDING")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("rom", "fixture", "server", "output"):
        parser.add_argument(f"--{name}", required=True, type=lambda value: Path(value).resolve())
    parser.add_argument("--portable-profile", type=Path)
    parser.add_argument("--azahar")
    parser.add_argument("--java", default="java")
    parser.add_argument("--javac", default="javac")
    parser.add_argument("--desktop-jar", type=lambda value: Path(value).resolve(),
                        help="Keep the unmodified graphical PC client connected across the launch")
    parser.add_argument("--verify-visuals", action="store_true")
    parser.add_argument("--verify-clouds", action="store_true")
    parser.add_argument("--verify-command-budget", action="store_true")
    parser.add_argument("--frame-perf", action="store_true",
                        help="Log native renderer timings and atlas reuse around the flight")
    args = parser.parse_args()
    if args.desktop_jar:
        with args.desktop_jar.open("rb") as stream:
            if hashlib.file_digest(stream, "sha256").hexdigest() != DESKTOP_SHA256:
                parser.error("Expected the unmodified v160.8 desktop release")
    args.output.mkdir(parents=True)
    verify_stock(args, *execute(args))
    print("UPSTREAM_NATIVE_ACCELERATOR_REPLAY new3ds=true departure=once cargo=7 stock_readback=ok"
          + (" desktop_transition=ok" if args.desktop_jar else ""))


if __name__ == "__main__":
    main()
