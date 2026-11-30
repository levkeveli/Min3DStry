"""Rename a stock World Processor through the New 3DS keyboard and verify Java readback."""

import argparse
import json
from pathlib import Path
import subprocess
import time

import verify_upstream_singleplayer as sp
from verify_stock_command_orders import replay
from verify_stock_processor_editor import SETUP, capture_editor, fixture
from verify_stock_schematic_capture import edit_text
from verify_upstream_factory_plans import stock_command

NAME = "Sector Relay"
PROGRAM = "getlink canvas 0\nwrite 1 canvas 0\nend\n"
SETUP = (
    SETUP.replace("Blocks.microProcessor", "Blocks.worldProcessor")
    .replace("rules.fog=false;",
             "rules.fog=false; rules.allowEditWorldProcessors=true; rules.worldProcessorPlayerLink=true;")
    .replace("return 'STOCK_PROCESSOR_EDITOR_READY';",
             "p.configured(null,'Original'); return 'STOCK_PROCESSOR_EDITOR_READY';")
)
TAPS = {
    38: (305, 64), 44: (56, 88), 50: (160, 156),
    57: (160, 131), 65: (160, 156), 76: (160, 131), 84: (160, 156),
    99: (160, 56), 106: (160, 215),
}


def inspect_input(log, proc, rpc, output):
    sp._wait_for_log(log, proc, r"UPSTREAM_PROCESSOR_ACTION edit=opened", 100)
    capture_editor(rpc, output / "world-processor-name-action.png", visible_rows=(4,))
    sp._wait_for_log(log, proc, r"UPSTREAM_WORLD_PROCESSOR_NAME prompt=true", 55)
    time.sleep(1)
    subprocess.run(["xdotool", "key", "Escape"], check=True, timeout=10)
    sp._wait_for_log(log, proc, r"(?s)UPSTREAM_WORLD_PROCESSOR_NAME cancelled=true.*?"
                     r"UPSTREAM_WORLD_PROCESSOR_NAME prompt=true", 40)
    edit_text(NAME)
    sp._wait_for_log(log, proc, r"UPSTREAM_WORLD_PROCESSOR_NAME applied=true", 30)
    (output / "world-processor-renamed.png").write_bytes(rpc.screenshot(res_scale=1))


def prepare_server(server, log):
    script = """
        var renames = [];
        Events.on(Packages.mindustry.game.EventType.ConfigEvent, cons(event => {
            if (event.tile === Vars.world.build(74,29) && event.player !== null
                    && (typeof event.value === 'string' || event.value instanceof java.lang.String))
                renames.push(String(event.value));
        }));
        'STOCK_WORLD_PROCESSOR_NAME_READY';
    """
    stock_command(server, log, "js " + " ".join(script.splitlines()), "STOCK_WORLD_PROCESSOR_NAME_READY")


def check_stock(server, log, live):
    script = f"""
        const p = Vars.world.build(74,29), canvas = Vars.world.build(78,29);
        if (p.block !== Blocks.worldProcessor || String(p.tag) !== '{NAME}'
                || String(p.code) !== {json.dumps(PROGRAM)}
                || p.links.size !== 1 || p.executor.links[0] !== canvas || canvas.getPixel(0) !== 1)
            throw 'World Processor name, program, link or Canvas differs';
    """
    if live:
        script += f"if (renames.length !== 1 || renames[0] !== '{NAME}') throw 'Expected one accepted name';"
    marker = "STOCK_WORLD_PROCESSOR_NAME tag=exact program=unchanged links=1 canvas=1"
    stock_command(server, log, 'js (() => { ' + " ".join(script.splitlines()) + f' return "{marker}"; }})()', marker)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16691)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    save = fixture(args, SETUP)
    for live in (False, True):
        buttons = {0: sp.KEY_X, 126: sp.KEY_START} if live else {117: sp.KEY_SELECT, 126: sp.KEY_START}
        replay(args, "new3ds", save, live, taps=TAPS, buttons=buttons, button_durations={126: 5},
               movie_seconds=137, verify_input=inspect_input, prepare_server=prepare_server,
               read_stock=lambda server, log: check_stock(server, log, live))
        print(f"UPSTREAM_WORLD_PROCESSOR_REPLAY model=new3ds live={live} cancelled=ok name=stock", flush=True)


if __name__ == "__main__":
    main()
