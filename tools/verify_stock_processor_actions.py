"""Restart and clear the original processor through its New 3DS editor."""

import argparse
from pathlib import Path

import verify_upstream_singleplayer as sp
from verify_stock_command_orders import replay
from verify_stock_processor_editor import capture_editor, fixture
from verify_upstream_factory_plans import stock_command


TAPS = {
    38: (305, 64), 44: (56, 88), 50: (160, 156), 56: (160, 131), 66: (160, 81),
    76: (305, 64), 82: (56, 88), 88: (160, 156), 94: (160, 131),
    100: (160, 56), 110: (160, 131),
    118: (160, 56), 126: (160, 106), 134: (160, 215),
}
SERVER_CONFIG = """
    var processor = Vars.world.build(74,29);
    var programBefore = String(processor.code);
    var actions = [];
    Events.on(Packages.mindustry.game.EventType.ConfigEvent, cons(event => {
        if (event.tile === processor && event.player !== null) {
            actions.push({
                source: String(processor.code),
                counter: Number(processor.executor.counter.numval),
                links: processor.links.size,
            });
        }
    }));
    'STOCK_PROCESSOR_ACTIONS_RECORDING';
"""
RESULT = """
    const p = Vars.world.build(74,29), canvas = Vars.world.build(78,29);
    if (String(p.code) !== '' || p.executor.instructions.length !== 0
        || p.links.size !== 1 || p.executor.links[0] !== canvas || canvas.getPixel(0) !== 1)
        throw 'Clear readback: source=' + JSON.stringify(String(p.code))
            + ' instructions=' + p.executor.instructions.length + ' links=' + p.links.size
            + ' executorLink=' + String(p.executor.links[0] === canvas) + ' Canvas=' + canvas.getPixel(0)
            + (typeof actions === 'undefined' ? '' : ' events=' + JSON.stringify(actions));
"""
LIVE_RESULT = """
    if (actions.length !== 2 || actions[0].source !== programBefore
        || actions[0].counter !== 0 || actions[0].links !== 1
        || actions[1].source !== '' || actions[1].links !== 1)
        throw 'The stock server did not receive restart then clear';
"""


def prepare_server(server, log):
    stock_command(server, log, "js " + " ".join(SERVER_CONFIG.splitlines()), "STOCK_PROCESSOR_ACTIONS_RECORDING")


def inspect_input(log, emulator, rpc, output):
    sp._wait_for_log(log, emulator, r"UPSTREAM_PROCESSOR_ACTION edit=opened", 110)
    capture_editor(rpc, output / "processor-edit-actions.png", visible_rows=(1, 2), hidden_rows=(3,))
    sp._wait_for_log(log, emulator, r"UPSTREAM_PROCESSOR_ACTION restart=sent", 35)
    sp._wait_for_log(log, emulator, r"UPSTREAM_PROCESSOR_ACTION clear=prompt", 70)
    capture_editor(rpc, output / "processor-clear-confirm.png", visible_rows=(1, 2, 3), hidden_rows=(4,))
    sp._wait_for_log(log, emulator, r"UPSTREAM_PROCESSOR_ACTION clear=cancelled", 35)
    # Confirmation changes the draft. Leaving the editor sends the stock configuration.
    sp._wait_for_log(log, emulator,
                     r"(?s)UPSTREAM_PROCESSOR_ACTION clear=confirmed.*?"
                     r"UPSTREAM_PROCESSOR_EDIT x=74 y=29 bytes=[1-9]\d*\b", 45)


def check_stock(server, log, live):
    marker = "STOCK_PROCESSOR_ACTIONS_RESULT links=unchanged clear=applied"
    script = " ".join((RESULT + (LIVE_RESULT if live else "")).splitlines())
    stock_command(server, log, f'js (() => {{ {script} return "{marker}"; }})()', marker)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16689)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    save = fixture(args)
    for live in (False, True):
        buttons = {0: sp.KEY_X, 166: sp.KEY_START} if live else {151: sp.KEY_SELECT, 166: sp.KEY_START}
        replay(args, "new3ds", save, live, taps=TAPS, buttons=buttons, button_durations={166: 5},
               movie_seconds=177, verify_input=inspect_input,
               read_stock=lambda server, log: check_stock(server, log, live), prepare_server=prepare_server)
        print(f"UPSTREAM_PROCESSOR_ACTIONS model=new3ds live={live} restart=stock clear=stock cancel=preserved")


if __name__ == "__main__":
    main()
