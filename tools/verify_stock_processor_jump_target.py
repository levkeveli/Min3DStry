"""Retarget a stock Jump from the touch editor and check its program in stock Java."""

import argparse
import json
from pathlib import Path

import verify_upstream_singleplayer as sp
from verify_stock_command_orders import replay
from verify_stock_processor_editor import SETUP, capture_editor, fixture
from verify_upstream_factory_plans import stock_command

SOURCE = "jump 3 always x false\ngetlink canvas 0\nwrite 6 canvas 0\nend\n"
SETUP = SETUP.replace(
    "return 'STOCK_PROCESSOR_EDITOR_READY';",
    f"p.configured(null,type.compress({json.dumps(SOURCE)},links)); "
    "return 'STOCK_PROCESSOR_EDITOR_READY';",
)
TAPS = {
    38: (305, 64), 44: (56, 88), 50: (160, 156),
    57: (160, 156), 64: (160, 56), 72: (160, 81), 79: (160, 215),
    86: (160, 56), 93: (160, 56), 100: (160, 56), 108: (160, 106),
    116: (160, 215), 124: (160, 56),
}


def inspect_input(log, proc, rpc, output):
    sp._wait_for_log(log, proc, r"UPSTREAM_PROCESSOR_JUMP picker=opened", 100)
    capture_editor(rpc, output / "processor-jump-target.png", visible_rows=(2, 3, 4), hidden_rows=(1,))
    text = sp._wait_for_log(log, proc, r"(?s)UPSTREAM_PROCESSOR_JUMP target=-1.*?"
                            r"UPSTREAM_PROCESSOR_JUMP target=1.*?UPSTREAM_PROCESSOR_EDIT x=74 y=29", 100)
    targets = [line.split("UPSTREAM_PROCESSOR_JUMP target=", 1)[1].strip()
               for line in text.splitlines() if "UPSTREAM_PROCESSOR_JUMP target=" in line]
    if targets != ["-1", "1"]:
        raise AssertionError(f"The rejected self-target or dismissed picker changed the draft: {targets}")


def check_stock(server, log):
    script = f"""
        const p = Vars.world.build(74,29), canvas = Vars.world.build(78,29);
        const assembler = Packages.mindustry.logic.LAssembler;
        const expected = assembler.read({json.dumps(SOURCE)}, false);
        expected.first().destIndex = 1;
        if (String(p.code) !== String(assembler.write(expected))
                || p.links.size !== 1 || p.executor.links[0] !== canvas || canvas.getPixel(0) !== 6)
            throw 'The stock Jump program, link or Canvas output differs';
    """
    marker = "STOCK_PROCESSOR_JUMP target=1 source=exact links=1 canvas=6"
    stock_command(server, log, 'js (() => { ' + " ".join(script.splitlines()) + f' return "{marker}"; }})()', marker)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16693)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    save = fixture(args, SETUP)
    for live in (False, True):
        buttons = {0: sp.KEY_X, 148: sp.KEY_START} if live else {138: sp.KEY_SELECT, 148: sp.KEY_START}
        replay(args, "new3ds", save, live, taps=TAPS, buttons=buttons, button_durations={148: 5},
               movie_seconds=159, verify_input=inspect_input, read_stock=check_stock)
        print(f"UPSTREAM_PROCESSOR_JUMP_REPLAY model=new3ds live={live} target=1 canvas=6", flush=True)


if __name__ == "__main__":
    main()
