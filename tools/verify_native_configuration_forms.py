#!/usr/bin/env python3
"""Verify the native Illuminator and factory forms with a stock v160.8 save."""

import argparse
from pathlib import Path
import re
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
            const light = Vars.world.tile(86, 26);
            light.setFloor(Blocks.stone);
            light.setOverlay(Blocks.air);
            light.setBlock(Blocks.illuminator, rules.defaultTeam, 0);
            light.build.configureAny(new Packages.java.lang.Integer(0x12345678));
            const tile = Vars.world.tile(90, 26);
            tile.setBlock(Blocks.airFactory, rules.defaultTeam, 0);
            const factory = tile.build;
            let plan = -1;
            let visiblePlans = 0;
            for (let i = 0; i < factory.block.plans.size; i++) {
                const unit = factory.block.plans.get(i).unit;
                if (!unit.unlockedNow() || unit.isBanned()) continue;
                visiblePlans++;
                if (plan === -1 && unit.allowChangeCommands && unit.commands.size > 1) plan = i;
            }
            if (plan === -1) throw "No configurable air factory plan";
            factory.configureAny(new Packages.java.lang.Integer(plan));
            const commands = factory.unit().commands;
            factory.configureAny(commands.first());
            if (factory.command !== commands.first()) throw "Fixture command failed to configure";
            return "NATIVE_FORM_FIXTURE plan=" + plan + " resetIndex=" + (1 + visiblePlans + commands.size);
        """
        stock_command(server, log, "js (() => { " + " ".join(script.splitlines()) + " })()",
                      r"NATIVE_FORM_FIXTURE plan=\d+ resetIndex=\d+")
        stock_command(server, log, "save native-forms", r"Saved to .*native-forms\.msav")
    finally:
        stop(server)
    match = re.search(r"NATIVE_FORM_FIXTURE plan=(\d+) resetIndex=(\d+)", log.read_text(encoding="utf-8"))
    plan, reset_index = map(int, match.groups())
    return work / "config/saves/native-forms.msav", plan, reset_index


def verify_save(args, save, plan, changed):
    work = args.output / ("stock-result" if changed else "stock-fixture")
    work.mkdir()
    shutil.copyfile(save, work / "native-forms.msav")
    expected_color = "0x123456aa" if changed else "0x12345678"
    command_check = "factory.command !== null" if changed else "factory.command !== factory.unit().commands.first()"
    script = f"""
        const file = Packages.arc.files.Fi.get("native-forms.msav");
        if (!SaveIO.isSaveValid(file)) throw "Stock Java rejected the save";
        SaveIO.load(file);
        const light = Vars.world.tile(86, 26).build;
        if (light.block !== Blocks.illuminator || Number(light.config()) !== {expected_color})
            throw "Unexpected stock light color " + light.config();
        const factory = Vars.world.tile(90, 26).build;
        if (factory.block !== Blocks.airFactory || factory.currentPlan !== {plan} || {command_check})
            throw "Unexpected stock plan " + factory.currentPlan + " or command " + factory.command;
        return "NATIVE_FORM_STOCK_READBACK color={expected_color} plan={plan} changed={str(changed).lower()}";
    """
    stock_console(args.java, args.server, work, " ".join(script.splitlines()), "NATIVE_FORM_STOCK_READBACK")


def make_movie(path, reset_index):
    buttons = {70: sp.KEY_X, 77: sp.KEY_RIGHT, 133: sp.KEY_B, 140: sp.KEY_B,
               147: sp.KEY_RIGHT, 153: sp.KEY_RIGHT, 159: sp.KEY_RIGHT, 165: sp.KEY_RIGHT,
               172: sp.KEY_X, 179: sp.KEY_RIGHT}
    taps = {63: (240, 120), 84: (160, 140), 93: (160, 86),
            100: (138, 224), 106: (138, 224), 112: (16, 150), 118: (16, 150),
            124: (260, 224), 130: (160, 112), 186: (160, 140)}
    page, reset_row = divmod(reset_index, 3)
    for i in range(page):
        buttons[194 + i * 6] = sp.KEY_RIGHT
    stage = 198 + page * 6
    taps[stage] = (160, 86 + reset_row * 26)
    taps[stage + 10] = (160, 112 + reset_row * 26)
    buttons[stage + 17] = sp.KEY_B
    buttons[stage + 24] = sp.KEY_B
    buttons[stage + 31] = sp.KEY_START
    taps[stage + 39] = (160, 86)
    write_movie(path, "new3ds", seconds=stage + 45, buttons=buttons, taps=taps,
                button_durations={sec: 0.1 for sec in (147, 153, 159, 165)})


def replay(args, fixture, plan, reset_index):
    sd = (args.output / "sdmc").resolve()
    app = sd / "3ds/min3dstry"
    app.mkdir(parents=True)
    sp.stage_direct_startup(sd)
    (app / "native-view.txt").touch()
    save = app / "singleplayer-save.msav"
    shutil.copyfile(fixture, save)
    movie = args.output / "native-forms.ctm"
    make_movie(movie, reset_index)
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
        capture(rpc, args.output / "illuminator-form.png", (49, 271), 6)
        sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_CONFIG_APPLY x=86 y=26", 105)
        sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_CONFIG_OPEN x=90 y=26", 120)
        capture(rpc, args.output / "factory-form.png", (49, 271), 6)
        sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_CONFIG_APPLY x=90 y=26", 105)
        sp._wait_for_log(log, emulator, r"UPSTREAM_NATIVE_SESSION saved=true", 65)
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
    verify_save(args, save, plan, changed=True)
    print("[PASS] New 3DS forms changed stock light color and cleared the factory command with the plan preserved")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", type=Path)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--azahar")
    parser.add_argument("--portable-profile", type=Path)
    parser.add_argument("--port", type=int, default=16737)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    args.output.mkdir(parents=True)
    fixture, plan, reset_index = create_fixture(args)
    verify_save(args, fixture, plan, changed=False)
    if args.rom is not None:
        replay(args, fixture, plan, reset_index)


if __name__ == "__main__":
    main()
