#!/usr/bin/env python3
"""Change a stock campaign Launch Pad destination on New 3DS Azahar."""

import argparse
from pathlib import Path
import re
import shutil
import tempfile

from campaign_settings_fixture import stock_console
from verify_native_linked_camera import capture
from verify_upstream_factory_plans import start_server, stock_command, write_movie
from verify_upstream_live_net import stop, wait_for
import verify_upstream_singleplayer as sp


def prepare_stock(args, app):
    work = args.output / "stock-fixture"
    work.mkdir()
    log = work / "server.log"
    server = start_server(args, work, log)
    try:
        wait_for(log, server, r"Server loaded\.", 30)
        stock_command(server, log, f"config port {args.port}\nhost Glacier survival",
                      rf"Opened a server on port {args.port}\.")
        fixture = """
            const rules = Vars.state.rules, team = rules.defaultTeam, core = team.core();
            const planet = Planets.serpulo, origin = planet.sectors.get(170);
            const previous = planet.sectors.get(64), target = planet.sectors.get(120);
            rules.waves = false;
            for (let x = 3; x <= 6; x++) for (let y = -3; y <= 2; y++) {
                const tile = Vars.world.tile(core.tileX() + x, core.tileY() + y);
                tile.setBlock(Blocks.air);
                tile.setFloor(Blocks.stone);
                tile.setOverlay(Blocks.air);
            }
            Vars.world.tile(core.tileX() + 4, core.tileY() - 1).setBlock(Blocks.launchPad, team);
            const Fi = Packages.arc.files.Fi, SaveIO = Packages.mindustry.io.SaveIO;
            const settings = Packages.arc.Core.settings, saves = Fi.get("config/saves");
            origin.info.destination = previous;
            [previous, target, origin].forEach(sector => {
                rules.sector = sector;
                sector.info.hasCore = true;
                sector.info.wasCaptured = true;
                sector.saveInfo();
                SaveIO.save(saves.child("sector-serpulo-" + sector.id + ".msav"));
            });
            const timestamp = sector => SaveIO.getMeta(saves.child("sector-serpulo-" + sector.id + ".msav")).timestamp;
            if (timestamp(origin) <= timestamp(target)) throw new Error("Origin is not the newest campaign slot");
            planet.setLastSector(origin);
            settings.forceSave();
            return "STOCK_LAUNCH_DESTINATION_READY";
        """
        stock_command(server, log, "js (() => { " + " ".join(fixture.splitlines()) + " })()",
                      "STOCK_LAUNCH_DESTINATION_READY")
    finally:
        stop(server)

    saves = app / "saves"
    saves.mkdir()
    for sector_id in (64, 120, 170):
        name = f"sector-serpulo-{sector_id}.msav"
        shutil.copyfile(work / "config/saves" / name, saves / name)
    shutil.copyfile(work / "config/settings.bin", app / "settings.bin")
    (app / "campaign-select.txt").write_text("0\n", encoding="ascii")


def check_stock(args, app):
    with tempfile.TemporaryDirectory(prefix="m3ds-stock-export-destination-") as folder:
        work = Path(folder)
        config = work / "config"
        config.mkdir()
        shutil.copyfile(app / "settings.bin", config / "settings.bin")
        shutil.copyfile(app / "saves/sector-serpulo-170.msav", config / "origin.msav")
        script = """
            const origin = Planets.serpulo.sectors.get(170);
            const target = Planets.serpulo.sectors.get(120);
            origin.loadInfo();
            const meta = Packages.mindustry.io.SaveIO.getMeta(Packages.arc.files.Fi.get("config/origin.msav"));
            if (origin.info.destination !== target || meta.rules.sector !== origin)
                throw new Error("Wrong persisted destination or active campaign sector");
            return "STOCK_LAUNCH_DESTINATION_REOPENED";
        """
        stock_console(args.java, args.server, work, " ".join(script.splitlines()), "STOCK_LAUNCH_DESTINATION_REOPENED")


def replay(args):
    azahar = sp.az.resolve_azahar_bin(args.azahar)
    if args.portable_profile:
        config = args.portable_profile / "config/qt-config.ini"
        log = args.portable_profile / "log/azahar_log.txt"
    else:
        config, log = sp.az.resolve_azahar_paths(azahar)
    sd = (args.output / "virtual-sd").resolve()
    sp.stage_direct_startup(sd)
    app = sd / "3ds/min3dstry"
    (app / "native-view.txt").touch()
    prepare_stock(args, app)
    movie = args.output / "launch-destination.ctm"
    buttons = {68: sp.KEY_X, 75: sp.KEY_RIGHT, 96: sp.KEY_B, 132: sp.KEY_B, 138: sp.KEY_B,
               145: sp.KEY_START, 152: sp.KEY_UP, 159: sp.KEY_A}
    # At 1× the bottom viewport centres on the core (160, 120) at 16 px/tile.
    taps = {60: (224, 136), 82: (160, 140), 89: (160, 112), 103: (245, 125), 110: (160, 140),
            117: (160, 112), 124: (160, 164), 166: (245, 125)}
    write_movie(movie, "new3ds", taps=taps, buttons=buttons, seconds=182)
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        isolated = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.write_text(sp.az.patch_qt_config_text((originals[config] or b"").decode("utf-8"), isolated),
                          encoding="utf-8")
        emulator, rpc = sp._launch_azahar("new3ds", args.rom, azahar, config, log, movie)
        try:
            sp._wait_for_log(log, emulator, r"UPSTREAM_CAMPAIGN_SELECTED slot=sector-serpulo-170\.msav", 110)
            opened = r"UPSTREAM_NATIVE_CONFIG_OPEN x=85 y=25"
            sp._wait_for_log(log, emulator, opened, 120)
            capture(rpc, args.output / "launch-destination.png", (49, 271), 6)
            chosen = r"UPSTREAM_NATIVE_LAUNCH_DESTINATION planet=serpulo from=170 to=120"
            result = sp._wait_for_log(log, emulator, rf"(?s){opened}.*?{opened}.*?{chosen}", 70)
            if len(re.findall("UPSTREAM_NATIVE_LAUNCH_DESTINATION ", result)) != 1:
                raise AssertionError("Cancel or selection changed the campaign export before Apply")
            sp._wait_for_log(log, emulator, r"UPSTREAM_CAMPAIGN_SAVED slot=sector-serpulo-170\.msav", 70)
            sp._wait_for_log(log, emulator, r"UPSTREAM_SP_EXIT", 30)
        except (AssertionError, RuntimeError, TimeoutError):
            if emulator.poll() is None:
                try:
                    (args.output / "launch-destination-failure.png").write_bytes(rpc.screenshot(res_scale=1))
                except (OSError, RuntimeError, TimeoutError):
                    pass
            raise
        finally:
            rpc.close()
            sp._stop_proc(emulator, azahar)
            if log.is_file():
                shutil.copyfile(log, args.output / "azahar.log")
    finally:
        for path, original in originals.items():
            if original is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(original)

    for sector_id in (64, 120):
        name = f"sector-serpulo-{sector_id}.msav"
        original = args.output / "stock-fixture/config/saves" / name
        if (app / "saves" / name).read_bytes() != original.read_bytes():
            raise AssertionError("The destination picker rewrote an inactive sector save")
    check_stock(args, app)
    print("[PASS] New 3DS chose a same-planet base and stock Java reopened the persisted export route", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--portable-profile", type=Path)
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16716)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    replay(args)


if __name__ == "__main__":
    main()
