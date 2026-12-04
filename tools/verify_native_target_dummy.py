#!/usr/bin/env python3
"""Edit all five stock Target Dummy fields on New 3DS and reopen its save in stock Java."""

import argparse
from pathlib import Path
import shutil

from campaign_settings_fixture import stock_console
from verify_native_linked_camera import capture
from verify_upstream_factory_plans import start_server, stock_command, write_movie
from verify_upstream_live_net import stop, wait_for
import verify_upstream_singleplayer as sp


def create_fixture(args):
    work = args.output / "fixture"
    work.mkdir()
    log = work / "server.log"
    server = start_server(args, work, log)
    try:
        wait_for(log, server, r"Server loaded\.", 30)
        stock_command(server, log, f"config port {args.port}\nhost Glacier sandbox",
                      rf"Opened a server on port {args.port}\.")
        script = """
            const rules = Vars.state.rules;
            rules.waves = false;
            const tile = Vars.world.tile(86, 26);
            tile.setFloor(Blocks.stone);
            tile.setOverlay(Blocks.air);
            tile.setBlock(Blocks.targetDummy, rules.defaultTeam, 0);
            const config = tile.build.config();
            config[2] = 7;
            config[4] = Packages.java.lang.Float.floatToIntBits(16);
            tile.build.configureAny(config);
            return "NATIVE_DUMMY_FIXTURE_READY";
        """
        stock_command(server, log, "js (() => { " + " ".join(script.splitlines()) + " })()",
                      "NATIVE_DUMMY_FIXTURE_READY")
        stock_command(server, log, "save target-dummy", r"Saved to .*target-dummy\.msav")
    finally:
        stop(server)
    return work / "config/saves/target-dummy.msav"


def verify_save(args, save):
    work = args.output / "stock-readback"
    work.mkdir()
    shutil.copyfile(save, work / "target-dummy.msav")
    script = """
        const file = Packages.arc.files.Fi.get("target-dummy.msav");
        if (!SaveIO.isSaveValid(file)) throw "Stock Java rejected the save";
        SaveIO.load(file);
        const dummy = Vars.world.tile(86, 26).build;
        if (dummy == null || dummy.block !== Blocks.targetDummy) throw "Expected the stock Target Dummy";
        const config = dummy.config();
        const hitSize = Packages.java.lang.Float.intBitsToFloat(config[4]);
        if (config[0] !== 1 || config[1] !== 1 || config[2] !== 75 ||
            config[3] !== 150 || hitSize !== 18) {
            throw "Unexpected stock configuration " + Packages.java.util.Arrays.toString(config);
        }
        return "NATIVE_DUMMY_STOCK_READBACK";
    """
    stock_console(args.java, args.server, work, " ".join(script.splitlines()), "NATIVE_DUMMY_STOCK_READBACK")


def replay(args, fixture):
    sd = (args.output / "sdmc").resolve()
    app = sd / "3ds/min3dstry"
    app.mkdir(parents=True)
    sp.stage_direct_startup(sd)
    (app / "native-view.txt").touch()
    save = app / "singleplayer-save.msav"
    shutil.copyfile(fixture, save)
    movie = args.output / "target-dummy.ctm"
    write_movie(movie, "new3ds", seconds=245,
                buttons={70: sp.KEY_X, 77: sp.KEY_RIGHT, 127: sp.KEY_RIGHT,
                         216: sp.KEY_B, 224: sp.KEY_B, 232: sp.KEY_START},
                taps={
                    63: (240, 120), 84: (160, 140),
                    93: (160, 86), 100: (160, 112), 108: (160, 138),
                    114: (144, 80), 120: (260, 224),
                    135: (160, 86), 141: (138, 224), 146: (138, 224),
                    151: (138, 224), 156: (138, 224),
                    161: (48, 80), 166: (240, 190), 171: (144, 80), 176: (260, 224),
                    183: (160, 112), 188: (138, 224), 193: (48, 80),
                    198: (144, 80), 203: (260, 224), 210: (160, 138), 240: (160, 86),
                })

    azahar = sp.az.resolve_azahar_bin(args.azahar)
    if args.portable_profile is None:
        config, log = sp.az.resolve_azahar_paths(azahar)
    else:
        config = args.portable_profile / "config/qt-config.ini"
        log = args.portable_profile / "log/azahar_log.txt"
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    emulator = rpc = None
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        storage = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.write_text(sp.az.patch_qt_config_text((originals[config] or b"").decode("utf-8"), storage),
                          encoding="utf-8")
        emulator, rpc = sp._launch_azahar("new3ds", args.rom, azahar, config, log, movie)
        sp._wait_for_log(log, emulator, r"UPSTREAM_LINKED_WORLD_READY", 110)
        sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_CONFIG_OPEN x=86 y=26", 115)
        capture(rpc, args.output / "target-dummy-first-page.png", (49, 271), 6)
        sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_CONFIG_APPLY x=86 y=26", 155)
        sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_SESSION saved=true", 45)
    finally:
        if rpc is not None:
            rpc.close()
        if emulator is not None:
            sp._stop_proc(emulator, azahar)
        if log.is_file():
            shutil.copyfile(log, args.output / "azahar.log")
        for path, data in originals.items():
            if data is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(data)
    verify_save(args, save)
    print("[PASS] New 3DS edited all five Target Dummy fields and stock Java verified the saved values", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--azahar")
    parser.add_argument("--portable-profile", type=Path)
    parser.add_argument("--port", type=int, default=16736)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    args.output.mkdir(parents=True)
    replay(args, create_fixture(args))


if __name__ == "__main__":
    main()
