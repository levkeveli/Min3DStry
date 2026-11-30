"""Verify installed mod content in the playable New 3DS ROM and original Java."""

import argparse
import json
from pathlib import Path
import shutil

import verify_upstream_singleplayer as sp
from verify_stock_local_mod_content import stage_content
from verify_upstream_factory_plans import start_server, stock_command, write_movie
from verify_upstream_live_net import stop, wait_for


SETUP = """
    const refiner = Vars.content.getByName(ContentType.block, 'fixture-addon-refiner');
    const ore = Vars.content.getByName(ContentType.item, 'fixture-core-ore');
    if (refiner.id !== 447 || ore.id !== 22) throw 'Original installed IDs differ';
    Vars.state.rules.waves = false;
    Vars.state.rules.infiniteResources = false;
    const tile = Vars.world.tile(74,29);
    tile.setBlock(refiner, Vars.state.rules.defaultTeam, 0);
    tile.build.items.add(Items.copper, 2);
    tile.build.items.add(ore, 3);
"""
READBACK = """
    const build = Vars.world.build(74,29);
    const alloy = Vars.content.getByName(ContentType.item, 'fixture-addon-alloy');
    const solvent = Vars.content.getByName(ContentType.liquid, 'fixture-core-solvent');
    if (String(build.block.name) !== 'fixture-addon-refiner' || build.block.id !== 447
        || alloy.id !== 23 || solvent.id !== 11 || build.items.get(alloy) !== 4
        || Math.abs(build.liquids.get(solvent) - 6.75) > 0.0001)
        throw 'The ARM11 save differs from the stock modded recipe';
"""


def install(fixture, directory):
    mods = directory / "mods"
    mods.mkdir(parents=True, exist_ok=True)
    shutil.copytree(fixture / "mods/fixture-core", mods / "fixture-core", dirs_exist_ok=True)
    shutil.copy2(fixture / "mods/fixture-addon.zip", mods / "fixture-addon.zip")


def console(server, log, script, marker):
    code = " ".join(script.splitlines()) + " return " + json.dumps(marker) + ";"
    stock_command(server, log, "js (() => { " + code + " })()", marker)


def boot_server(args, output, fixture, save=None):
    data = output / "config"
    install(fixture, data)
    if save:
        (data / "saves").mkdir(exist_ok=True)
        shutil.copy2(save, data / "saves/result.msav")
    log = output / "server.log"
    server = start_server(args, output, log)
    try:
        wait_for(log, server, r"Server loaded\.", 35)
        world = "load result" if save else "host Glacier survival"
        stock_command(server, log, f"config port {args.port}\n{world}", rf"Opened a server on port {args.port}\.")
    except BaseException:
        stop(server)
        raise
    return server, log


def prepare_save(server, log, path):
    target = json.dumps(path.as_posix())
    save = f"Packages.mindustry.io.SaveIO.save(new Packages.arc.files.Fi({target}));"
    console(server, log, SETUP + save, "STOCK_MOD_STARTUP_FIXTURE")


def replay(args, fixture, source, tag):
    output = args.output / tag
    sd = output / "sdmc"
    data = sd / "3ds/min3dstry"
    data.mkdir(parents=True, exist_ok=True)
    if tag != "mismatch":
        install(fixture, data)
    live = tag != "offline"
    save = data / "singleplayer-save.msav"
    if live:
        (data / "server-endpoint.txt").write_text(f"127.0.0.1 {args.port} controls\n", encoding="ascii")
    else:
        shutil.copy2(source, save)
        if not args.from_title:
            sp.stage_direct_startup(sd)
    previous = {path: path.read_bytes() if path.is_file() else None for path in (args.config, args.log)}
    movie = output / "mods.ctm"
    exit_at = 205 if args.from_title and not live else 142
    buttons = {exit_at: sp.KEY_START}
    if live:
        if args.from_title:
            buttons.update({24: sp.KEY_A, 33: sp.KEY_DOWN, 42: sp.KEY_A})
        else:
            buttons[0] = sp.KEY_X
    elif args.from_title:
        # Match the standard title replay: choose Play, move through the four
        # Play entries, and give the modded content time to open the save picker.
        buttons.update({24: sp.KEY_A, 48: sp.KEY_DOWN, 58: sp.KEY_DOWN, 68: sp.KEY_DOWN,
                        78: sp.KEY_A, 108: sp.KEY_A, 185: sp.KEY_SELECT})
    else:
        buttons[122] = sp.KEY_SELECT
    hold = {second: (5 if second == exit_at else 3) for second in buttons if second != 0}
    write_movie(movie, "new3ds", live=live, taps={}, buttons=buttons, seconds=exit_at + 11, button_durations=hold)
    try:
        args.config.parent.mkdir(parents=True, exist_ok=True)
        args.config.write_text(sp.az.patch_qt_config_text((previous[args.config] or b"").decode("utf-8"), {
            "Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"},
        }), encoding="utf-8")
        proc, rpc = sp._launch_azahar("new3ds", args.rom, args.azahar, args.config, args.log, movie)
        try:
            if args.from_title:
                wait_for(args.log, proc, r"UPSTREAM_BOOT mode=title\b", 90)
                if not live:
                    wait_for(args.log, proc, r"UPSTREAM_TITLE_LOAD_SELECTED file=singleplayer-save\.msav", 165)
            if tag == "mismatch":
                text = wait_for(args.log, proc, r"UPSTREAM_LIVE_CONTROLS_KICK .*Incompatible mods!", 130)
                notice = r"UPSTREAM_LIVE_KICK_NOTICE .*Incompatible mods!.*fixture-addon:2\.0.*fixture-core:1\.2"
                text = wait_for(args.log, proc, notice, 35)
                if "UPSTREAM_NETWORK_FRAME" in text:
                    raise AssertionError("A modless client entered the incompatible server")
                (output / "rejected.png").write_bytes(rpc.screenshot(res_scale=1))
            elif live:
                wait_for(args.log, proc, r"UPSTREAM_NETWORK_FRAME unit=\d+", 135)
                (output / "joined.png").write_bytes(rpc.screenshot(res_scale=1))
                wait_for(args.log, proc, r"UPSTREAM_LIVE_CONTROLS_LEFT\b", 90)
            else:
                wait_for(args.log, proc, r"UPSTREAM_SP_READY\b", 130)
                wait_for(args.log, proc, r"UPSTREAM_MOD_ATLAS_FALLBACK region=error", 45)
                wait_for(args.log, proc, r"UPSTREAM_SP_FRAME unit=\d+", 30)
                (output / "offline.png").write_bytes(rpc.screenshot(res_scale=1))
                wait_for(args.log, proc, r"UPSTREAM_SP_SAVED\b", 115)
                wait_for(args.log, proc, r"UPSTREAM_SP_EXIT\b", 45)
        finally:
            rpc.close()
            sp._stop_proc(proc, args.azahar)
            if args.log.is_file():
                shutil.copy2(args.log, output / "azahar.log")
    finally:
        for path, data in previous.items():
            if data is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(data)
    return save


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--output", type=lambda value: Path(value).resolve(), required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16706)
    parser.add_argument("--from-title", action="store_true", help="Use the usual title load and join routes")
    args = parser.parse_args()
    args.azahar = sp.az.resolve_azahar_bin(args.azahar)
    args.config, args.log = sp.az.resolve_azahar_paths(args.azahar)
    fixture = args.output / "fixtures"
    stage_content(fixture)
    seed = args.output / "unprocessed.msav"
    server, log = boot_server(args, args.output / "stock-live", fixture)
    try:
        prepare_save(server, log, seed)
        saved = replay(args, fixture, seed, "offline")
        replay(args, fixture, seed, "match")
        wait_for(log, server, r"Min3DStry ARM11 has connected", 20)
        wait_for(log, server, r"Min3DStry ARM11 has disconnected", 20)
        replay(args, fixture, seed, "mismatch")
    finally:
        stop(server)
    server, log = boot_server(args, args.output / "stock-readback", fixture, saved)
    try:
        console(server, log, READBACK, "STOCK_MODDED_ARM11_SAVE")
    finally:
        stop(server)
    print(f"UPSTREAM_MOD_STARTUP model=new3ds title={args.from_title} save=stock matched=joined mismatch=rejected")


if __name__ == "__main__":
    main()
