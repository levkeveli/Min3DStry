#!/usr/bin/env python3
"""Verify the native Illuminator and factory forms with a stock v160.8 save."""

import argparse
from pathlib import Path
import re
import shutil
import time

from campaign_settings_fixture import stock_console
from verify_native_linked_camera import capture
from verify_stock_command_orders import replay as replay_stock_client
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


def stock_field_checks(plan, changed):
    expected_color = "0x123456aa" if changed else "0x12345678"
    command_check = "factory.command !== null" if changed else "factory.command !== factory.unit().commands.first()"
    return f"""
        const light = Vars.world.tile(86, 26).build;
        if (light.block !== Blocks.illuminator || Number(light.config()) !== {expected_color})
            throw "Unexpected stock light color " + light.config();
        const factory = Vars.world.tile(90, 26).build;
        if (factory.block !== Blocks.airFactory || factory.currentPlan !== {plan} || {command_check})
            throw "Unexpected stock plan " + factory.currentPlan + " or command " + factory.command;
    """


def verify_save(args, save, plan, changed):
    work = args.output / ("stock-result" if changed else "stock-fixture")
    work.mkdir()
    shutil.copyfile(save, work / "native-forms.msav")
    expected_color = "0x123456aa" if changed else "0x12345678"
    script = f"""
        const file = Packages.arc.files.Fi.get("native-forms.msav");
        if (!SaveIO.isSaveValid(file)) throw "Stock Java rejected the save";
        SaveIO.load(file);
        {stock_field_checks(plan, changed)}
        return "NATIVE_FORM_STOCK_READBACK color={expected_color} plan={plan} changed={str(changed).lower()}";
    """
    stock_console(args.java, args.server, work, " ".join(script.splitlines()), "NATIVE_FORM_STOCK_READBACK")


def form_inputs(reset_index, live=False):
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
    durations = {sec: 0.1 for sec in (147, 153, 159, 165)}
    if live:
        # Select the same factory by touch after leaving Inspect.
        for second in durations:
            del buttons[second]
        durations.clear()
        taps[159] = (304, 120)
        buttons.update({0: sp.KEY_X, stage + 39: sp.KEY_UP, stage + 46: sp.KEY_A})
        taps[stage + 53] = (240, 125)
    else:
        taps[stage + 39] = (160, 86)
    return buttons, taps, stage + (63 if live else 45), durations


def inspect_forms(log, emulator, rpc, output):
    title = tuple((x, y) for y in range(272, 290) for x in range(110, 291))
    for x, name in ((86, "illuminator"), (90, "factory")):
        sp._wait_for_log(log, emulator, rf"UPSTREAM_NATIVE_INSPECT_ACTIONS x={x} y=26", 120)
        time.sleep(1.2)
        actions = sp.az.inspect_png(rpc.screenshot(res_scale=1), title)["samples"]
        sp._wait_for_log(log, emulator, rf"UPSTREAM_NATIVE_CONFIG_OPEN x={x} y=26", 35)
        # The open marker can precede the first Configure frame.
        deadline = time.monotonic() + 5.0
        while sp.az.inspect_png(rpc.screenshot(res_scale=1), title)["samples"] == actions:
            if time.monotonic() >= deadline:
                raise AssertionError(f"Configure for {name} did not replace the Actions heading")
            time.sleep(0.15)
        capture(rpc, output / f"{name}-form.png", (49, 271), 6)
        sp._wait_for_log(log, emulator, rf"UPSTREAM_NATIVE_CONFIG_APPLY x={x} y=26", 105)


def record_live_configurations(server, log):
    script = (
        "var light = Vars.world.build(86,26), factory = Vars.world.build(90,26); "
        "var lightConfigurations = 0, factoryConfigurations = 0; "
        "Events.on(Packages.mindustry.game.EventType.ConfigEvent, cons(event => { "
        "if (event.player == null) return; "
        "if (event.tile === light) lightConfigurations++; "
        "if (event.tile === factory) factoryConfigurations++; "
        "})); 'STOCK_NATIVE_FORMS_RECORDING';"
    )
    stock_command(server, log, "js " + script, "STOCK_NATIVE_FORMS_RECORDING")


def replay_live(args, fixture, plan, reset_index):
    def verify_live(server, log):
        script = stock_field_checks(plan, changed=True) + """
            if (lightConfigurations !== 1 || factoryConfigurations !== 1)
                throw "Unexpected configuration counts: " + lightConfigurations + ", " + factoryConfigurations;
            return "STOCK_LIVE_NATIVE_FORMS_READBACK";
        """
        stock_command(server, log, "js (() => { " + " ".join(script.splitlines()) + " })()",
                      "STOCK_LIVE_NATIVE_FORMS_READBACK")

    buttons, taps, seconds, durations = form_inputs(reset_index, live=True)
    replay_stock_client(args, "new3ds", fixture, True, buttons=buttons, taps=taps,
                        movie_seconds=seconds, button_durations=durations, native_layout=True,
                        live_ready=r"UPSTREAM_LINKED_WORLD_READY", verify_input=inspect_forms,
                        prepare_server=record_live_configurations, read_stock=verify_live)
    print("[PASS] Stock v160.8 received one light color change and one factory command reset from New 3DS")


def replay(args, fixture, plan, reset_index):
    sd = (args.output / "sdmc").resolve()
    app = sd / "3ds/min3dstry"
    app.mkdir(parents=True)
    sp.stage_direct_startup(sd)
    (app / "native-view.txt").touch()
    save = app / "singleplayer-save.msav"
    shutil.copyfile(fixture, save)
    movie = args.output / "native-forms.ctm"
    buttons, taps, seconds, durations = form_inputs(reset_index)
    write_movie(movie, "new3ds", seconds=seconds, buttons=buttons, taps=taps, button_durations=durations)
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
        inspect_forms(log, emulator, rpc, args.output)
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
    parser.add_argument("--live", action="store_true", help="Check both forms on an unmodified v160.8 server")
    args = parser.parse_args()
    if args.live and args.rom is None:
        parser.error("--live requires --rom")
    args.output.mkdir(parents=True)
    fixture, plan, reset_index = create_fixture(args)
    verify_save(args, fixture, plan, changed=False)
    if args.live:
        replay_live(args, fixture, plan, reset_index)
    elif args.rom is not None:
        replay(args, fixture, plan, reset_index)


if __name__ == "__main__":
    main()
