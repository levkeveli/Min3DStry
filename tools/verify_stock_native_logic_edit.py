#!/usr/bin/env python3
"""Verify native processor instruction edits against the stock v160.8 server."""

import argparse
from pathlib import Path
import time

import verify_upstream_singleplayer as sp
from verify_stock_command_orders import replay
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command
from verify_upstream_live_net import stop


SETUP = r"""
    const rules=Vars.state.rules, team=rules.defaultTeam;
    rules.waves=false; rules.fog=false;
    Vars.world.tile(84,25).setBlock(Blocks.microProcessor,team);
    Vars.world.tile(86,25).setBlock(Blocks.memoryCell,team);
    const processor=Vars.world.build(84,25), memory=Vars.world.build(86,25);
    const logic=Packages.mindustry.world.blocks.logic.LogicBlock;
    const links=new Seq();
    links.add(new logic.LogicLink(2,0,'cell1',true));
    processor.configured(null,logic.compress('set x 7\njump 0 always 0 0\nend\n',links));
    if (!processor.validLink(memory) || processor.executor.links[0] !== memory)
        throw 'Invalid stock processor fixture';
    return 'STOCK_NATIVE_LOGIC_EDIT_FIXTURE';
"""

TAPS = {
    44: (208, 136), 62: (160, 139),
    # Open the raw source keyboard and cancel. Inspect live variables before editing.
    68: (160, 112), 80: (160, 190),
    # Instructions, Set, operands, value operand, then append 4 to the existing 7.
    94: (160, 86), 100: (160, 86), 106: (160, 60), 112: (160, 86),
    118: (160, 60), 124: (112, 80), 130: (260, 224),
    # Retarget the Jump from instruction zero to End and apply the two edits.
    154: (160, 112), 160: (160, 86), 166: (160, 138),
    184: (160, 60), 220: (240, 125),
}
BUTTONS = {
    0: sp.KEY_X, 50: sp.KEY_X, 56: sp.KEY_RIGHT,
    74: sp.KEY_B, 88: sp.KEY_B, 136: sp.KEY_B, 142: sp.KEY_B, 148: sp.KEY_B,
    172: sp.KEY_B, 178: sp.KEY_B, 190: sp.KEY_B, 196: sp.KEY_B,
    202: sp.KEY_START, 208: sp.KEY_UP, 214: sp.KEY_A,
}


def create_fixture(args):
    directory = args.output / "stock-fixture"
    server, log = stock_session(args, directory)
    try:
        stock_command(server, log, "js (()=>{" + " ".join(SETUP.splitlines()) + "})()",
                      "STOCK_NATIVE_LOGIC_EDIT_FIXTURE")
        stock_command(server, log, "save logic-edit", r"Saved to .*logic-edit\.msav")
    finally:
        stop(server)
    return directory / "config/saves/logic-edit.msav"


def record_configs(server, log):
    script = """
        var originalProcessor=Vars.world.build(84,25), configCount=0;
        Events.on(Packages.mindustry.game.EventType.ConfigEvent, cons(e=>{
            if (e.tile===originalProcessor && e.player!==null) configCount++;
        }));
        'STOCK_NATIVE_LOGIC_EDIT_RECORDING';
    """
    stock_command(server, log, "js " + " ".join(script.splitlines()), "STOCK_NATIVE_LOGIC_EDIT_RECORDING")


def verify_inputs(log, proc, rpc, output):
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_LOGIC_OPEN x=84 y=25\b", 110)
    # The movie opens Variables 18 seconds after Configure, then exits it eight seconds later.
    time.sleep(21)
    screenshot = rpc.screenshot(res_scale=1)
    if sp.az.inspect_png(screenshot)["bottom_distinct_colors"] < 5:
        raise AssertionError("The native Variables panel did not render")
    (output / "logic-variables.png").write_bytes(screenshot)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_LOGIC_APPLY x=84 y=25\b", 155)


def verify_stock(server, log):
    marker = "STOCK_NATIVE_LOGIC_EDIT operand=74 jump=2 link=preserved applies=1"
    script = r"""
        const p=Vars.world.build(84,25), memory=Vars.world.build(86,25);
        const lines=String(p.code).trim().split(/\r?\n/);
        if (lines.join(';')!=='set x 74;jump 2 always 0 0;end'
                || p.links.size!==1 || p.executor.links[0]!==memory || configCount!==1)
            throw 'Unexpected stock processor source, link, or config count: '+lines+' '+configCount;
    """
    stock_command(server, log, f'js (()=>{{ {" ".join(script.splitlines())} return "{marker}"; }})()', marker)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16665)
    args = parser.parse_args()
    fixture = create_fixture(args)
    replay(args, "new3ds", fixture, True, taps=TAPS, buttons=BUTTONS, movie_seconds=235,
           verify_input=verify_inputs, prepare_server=record_configs, read_stock=verify_stock,
           native_layout=True, live_ready=r"UPSTREAM_LINKED_WORLD_READY")
    print("[PASS] Stock v160.8 read back the operand, jump and original link", flush=True)


if __name__ == "__main__":
    main()
