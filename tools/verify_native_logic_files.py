#!/usr/bin/env python3
"""Replay native SD-card logic import and export against stock Mindustry v160.8."""

import argparse
from pathlib import Path
import time

from verify_stock_command_orders import replay
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command
from verify_upstream_live_net import stop
import verify_upstream_singleplayer as sp


PROGRAM = b"set x 42"
EXISTING = b"set x 17"
SETUP = (
    "const rules=Vars.state.rules, team=rules.defaultTeam; "
    "rules.waves=false; rules.fog=false; rules.allowEditWorldProcessors=true; "
    "Vars.world.tile(84,25).setBlock(Blocks.worldProcessor,team); "
    "const p=Vars.world.build(84,25); "
    "p.configured(null, new Packages.java.lang.String('Gate')); "
    "p.configured(null, Packages.mindustry.world.blocks.logic.LogicBlock.compress('set x 7',new Seq())); "
    "if(String(p.code)!=='set x 7'||String(p.tag)!=='Gate'||!team.core()) throw 'Invalid processor fixture'; "
    "return 'STOCK_LOGIC_FILE_FIXTURE';"
)


def stock_fixture(args):
    directory = args.output / "stock-fixture"
    server, log = stock_session(args, directory)
    try:
        stock_command(server, log, "js (()=>{" + SETUP + "})()", "STOCK_LOGIC_FILE_FIXTURE")
        stock_command(server, log, "save logic-files", r"Saved to .*logic-files\.msav")
    finally:
        stop(server)
    return directory / "config/saves/logic-files.msav"


def setup_sd(app):
    (app / "native-view.txt").touch()
    programs = app / "00-programs"
    programs.mkdir()
    (programs / "input.mlog").write_bytes(PROGRAM)
    (programs / "output.mlog").write_bytes(EXISTING)


def prepare_server(server, log):
    script = (
        "var logicFileProcessor=Vars.world.build(84,25), logicFileWrites=0; "
        "Events.on(Packages.mindustry.game.EventType.ConfigEvent, cons(e=>{ "
        "if(e.tile===logicFileProcessor&&e.player!==null) logicFileWrites++; })); "
        "'STOCK_LOGIC_FILE_RECORDING';"
    )
    stock_command(server, log, "js " + script, "STOCK_LOGIC_FILE_RECORDING")


def read_stock(server, log):
    marker = "STOCK_LOGIC_FILE_RESULT source=exact name=preserved applies=1"
    script = (
        "if(String(logicFileProcessor.code)!=='set x 42'||String(logicFileProcessor.tag)!=='Gate'||logicFileWrites!==1) "
        "throw 'Unexpected processor source, name or packet count: '+logicFileProcessor.code+' '+logicFileWrites; "
        f"return '{marker}';"
    )
    stock_command(server, log, "js (()=>{" + script + "})()", marker)


def inspect(log, proc, rpc, output):
    for mode in ("import", "export"):
        sp._wait_for_log(log, proc, "UPSTREAM_NATIVE_LOGIC_FILE open=" + mode, 120)
        time.sleep(1.2)
        png = rpc.screenshot(res_scale=1)
        if sp.az.inspect_png(png)["bottom_distinct_colors"] < 5:
            raise AssertionError(f"The {mode} browser did not draw on the lower screen")
        (output / f"logic-file-{mode}.png").write_bytes(png)
    file = output / "sdmc/3ds/min3dstry/00-programs/output.mlog"
    if file.read_bytes() != EXISTING:
        raise AssertionError("Opening Export changed the existing file")
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_LOGIC_APPLY x=84 y=25", 110)
    if file.read_bytes() != PROGRAM:
        raise AssertionError("The confirmed SD overwrite differs from the imported source")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--java", default="java")
    parser.add_argument("--portable-profile", type=Path)
    parser.add_argument("--port", type=int, default=16691)
    args = parser.parse_args()
    args.server = args.server.resolve()
    args.output.mkdir(parents=True, exist_ok=True)
    fixture = stock_fixture(args)
    buttons = {
        0: sp.KEY_X, 64: sp.KEY_X, 72: sp.KEY_RIGHT, 88: sp.KEY_RIGHT,
        147: sp.KEY_B, 166: sp.KEY_LEFT, 182: sp.KEY_B, 190: sp.KEY_B,
        201: sp.KEY_START, 208: sp.KEY_UP, 215: sp.KEY_A,
    }
    taps = {
        55: (208, 136), 80: (160, 139),
        96: (160, 112), 104: (160, 86), 112: (160, 86),
        122: (160, 138), 130: (160, 112), 139: (160, 138), 154: (160, 138),
        160: (240, 125), 174: (160, 60), 222: (240, 125),
    }
    replay(args, "new3ds", fixture, True, taps=taps, buttons=buttons, movie_seconds=242, prepare_sd=setup_sd,
           verify_input=inspect, prepare_server=prepare_server, read_stock=read_stock,
           live_ready=r"UPSTREAM_LINKED_WORLD_READY")
    print("UPSTREAM_NATIVE_LOGIC_FILE_REPLAY model=new3ds source=exact export=confirmed applies=1")


if __name__ == "__main__":
    main()
