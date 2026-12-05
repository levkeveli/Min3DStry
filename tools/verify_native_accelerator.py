#!/usr/bin/env python3
"""Replay a stocked Interplanetary Accelerator on New 3DS Azahar."""

import argparse
from pathlib import Path
import re
import shutil
import tempfile

from campaign_settings_fixture import stock_console
from verify_upstream_factory_plans import write_movie
import verify_upstream_singleplayer as sp


def execute(args):
    source_x, source_y = map(int, (args.fixture / "source.txt").read_text().split())
    sd = args.output / "sdmc"
    app = sd / "3ds/min3dstry"
    shutil.copytree(args.fixture, app, ignore=shutil.ignore_patterns("source.txt"))
    sp.stage_direct_startup(sd)
    (app / "native-view.txt").touch()

    movie = args.output / "accelerator.ctm"
    # Select the accelerator east of the original core. Cancel the first
    # confirmation, then use the stylus to confirm the same highlighted target.
    write_movie(movie, "new3ds", seconds=480, taps={
        65: (160, 12), 73: (288, 120), 80: (55, 228), 96: (150, 144),
        104: (150, 64), 118: (150, 64), 127: (242, 125),
    }, buttons={88: sp.KEY_RIGHT, 111: sp.KEY_B})

    azahar = sp.az.resolve_azahar_bin(args.azahar)
    if args.portable_profile:
        config = args.portable_profile / "config/qt-config.ini"
        log = args.portable_profile / "log/azahar_log.txt"
    else:
        config, log = sp.az.resolve_azahar_paths(azahar)
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    emulator = rpc = None
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        storage = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.write_text(sp.az.patch_qt_config_text((originals[config] or b"").decode("utf-8"), storage),
                          encoding="utf-8")
        emulator, rpc = sp._launch_azahar("new3ds", args.rom, azahar, config, log, movie)
        sp._wait_for_log(log, emulator, r"UPSTREAM_SP_LOADED source=campaign map=Ground_Zero", 135)
        sp._wait_for_log(log, emulator, rf"UPSTREAM_NATIVE_INSPECT open={source_x},{source_y}\b", 95)
        sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_INSPECT_ACTIONS", 20)
        sp._wait_for_log(log, emulator, r"UPSTREAM_ACCELERATOR_DEPARTURE planet=serpulo sector=170 cargo=7", 72)
        if args.verify_visuals:
            for phase in ("charge", "liftoff"):
                sp._wait_for_log(log, emulator, "UPSTREAM_ACCELERATOR_" + phase.upper(), 30)
                png = rpc.screenshot(res_scale=1)
                if sp.az.inspect_png(png)["top_distinct_colors"] < 8:
                    raise AssertionError(f"The top-screen {phase} view did not render")
                (args.output / f"{phase}.png").write_bytes(png)
        else:
            (args.output / "takeoff.png").write_bytes(rpc.screenshot(res_scale=1))
        arrival = sp._wait_for_log(log, emulator, r"UPSTREAM_ACCELERATOR_ARRIVAL planet=\w+ sector=\d+", 350)
        planet, sector_id = re.findall(r"UPSTREAM_ACCELERATOR_ARRIVAL planet=(\w+) sector=(\d+)", arrival)[-1]
        if arrival.count("UPSTREAM_ACCELERATOR_DEPARTURE ") != 1 or (planet, sector_id) == ("serpulo", "170"):
            raise AssertionError("Expected exactly one launch to a different sector")
        sp._wait_for_log(log, emulator, r"(?s)UPSTREAM_ACCELERATOR_ARRIVAL.*?UPSTREAM_SP_READY", 30)
        (args.output / "landing.png").write_bytes(rpc.screenshot(res_scale=1))
        return app / "saves" / f"sector-{planet}-{sector_id}.msav", planet, int(sector_id)
    finally:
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
    parser.add_argument("--verify-visuals", action="store_true")
    args = parser.parse_args()
    args.output.mkdir(parents=True)
    verify_stock(args, *execute(args))
    print("UPSTREAM_NATIVE_ACCELERATOR_REPLAY new3ds=true departure=once cargo=7 stock_readback=ok")


if __name__ == "__main__":
    main()
