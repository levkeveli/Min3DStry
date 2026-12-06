"""Verify native Inspect rotations and World and Map pings on stock v160.8."""

import argparse
from pathlib import Path
import re

import verify_upstream_singleplayer as sp
from verify_stock_command_orders import replay
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command
from verify_upstream_live_net import stop


def create_fixture(args):
    root = args.output / "stock-fixture"
    server, log = stock_session(args, root)
    try:
        setup = (
            'const rules=Vars.state.rules, team=rules.defaultTeam; rules.waves=false; rules.fog=false; '
            'const tile=Vars.world.tile(84,26); tile.setFloor(Blocks.stone); tile.setOverlay(Blocks.air); '
            'tile.setBlock(Blocks.conveyor,team,1); return "STOCK_INSPECT_ACTION_FIXTURE_READY";'
        )
        stock_command(server, log, "js (() => { " + setup + " })()", "STOCK_INSPECT_ACTION_FIXTURE_READY")
        stock_command(server, log, "save inspect-actions", r"Saved to .*inspect-actions\.msav")
    finally:
        stop(server)
    return root / "config/saves/inspect-actions.msav"


def observe_stock_actions(server, log):
    setup = """
        const ActionType=Packages.mindustry.net.Administration.ActionType;
        Vars.netServer.admins.addActionFilter(a => {
            if (a.player == null || String(a.player.name) !== "Min3DStry ARM11") return true;
            if (a.type === ActionType.rotate) {
                Log.info("STOCK_NATIVE_INSPECT_ROTATE x="+a.tile.x+" y="+a.tile.y+" rotation="+a.rotation);
            } else if (a.type === ActionType.pingLocation) {
                Log.info("STOCK_NATIVE_INSPECT_PING x="+a.pingX+" y="+a.pingY+
                    " text="+(a.pingText == null ? "(none)" : a.pingText));
            }
            return true;
        });
        return "STOCK_INSPECT_ACTION_READBACK_READY";
    """
    stock_command(server, log, "js (() => { " + " ".join(setup.splitlines()) + " })()",
                  "STOCK_INSPECT_ACTION_READBACK_READY")


def verify_inputs(log, proc, rpc, output):
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_INSPECT_ACTIONS x=84 y=26\b", 100)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_ROTATE_REQUEST x=84 y=26 clockwise=false\b", 30)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_ROTATE_REQUEST x=84 y=26 clockwise=true\b", 30)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_PING x=84 y=26\b", 35)
    sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_MAP open=true\b", 55)
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_PING x=82 y=26\b", 30)
    sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_MAP_OPTIONS open=true\b", 25)
    sp._wait_for_log(log, proc, r"(?s)UPSTREAM_LINKED_MAP_OPTIONS open=true.*?UPSTREAM_NATIVE_PING x=82 y=26\b", 45)
    (output / "map-ping-options.png").write_bytes(rpc.screenshot(res_scale=1))


def read_stock_actions(server, log):
    check = (
        'const conveyor=Vars.world.build(84,26); '
        'if(conveyor==null || conveyor.block!==Blocks.conveyor || conveyor.rotation!==1) '
        'throw "The two stock rotation requests did not restore the conveyor"; '
        'return "STOCK_NATIVE_INSPECT_ACTIONS_CONFIRMED";'
    )
    stock_command(server, log, "js (() => { " + check + " })()", "STOCK_NATIVE_INSPECT_ACTIONS_CONFIRMED")
    trace = log.read_text(encoding="utf-8")
    rotations = re.findall(r"STOCK_NATIVE_INSPECT_ROTATE ([^\r\n]+)", trace)
    pings = re.findall(r"STOCK_NATIVE_INSPECT_PING ([^\r\n]+)", trace)
    if rotations != ["x=84 y=26 rotation=0", "x=84 y=26 rotation=1"]:
        raise AssertionError(f"Unexpected rotation actions on the stock server: {rotations}")
    if pings != ["x=672 y=208 text=(none)", "x=656 y=208 text=(none)", "x=656 y=208 text=a"]:
        raise AssertionError(f"Unexpected ping actions on the stock server: {pings}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--azahar")
    parser.add_argument("--port", type=int, default=16664)
    args = parser.parse_args()
    fixture = create_fixture(args)
    taps = {
        52: (208, 120), 80: (160, 112), 87: (278, 228), 94: (160, 164),
        150: (160, 164), 157: (16, 152), 164: (260, 224), 206: (240, 125),
    }
    buttons = {
        0: sp.KEY_X, 59: sp.KEY_X, 66: sp.KEY_RIGHT, 73: sp.KEY_A,
        101: sp.KEY_B, 108: sp.KEY_B, 115: sp.KEY_B,
        122: sp.KEY_SELECT, 129: sp.KEY_RIGHT, 136: sp.KEY_X, 143: sp.KEY_Y,
        171: sp.KEY_B, 178: sp.KEY_B, 185: sp.KEY_START, 192: sp.KEY_UP, 199: sp.KEY_A,
    }
    replay(args, "new3ds", fixture, True, taps=taps, buttons=buttons, movie_seconds=220,
           verify_input=verify_inputs, read_stock=read_stock_actions, prepare_server=observe_stock_actions,
           native_layout=True, live_ready=r"UPSTREAM_LINKED_WORLD_READY")
    print("[PASS] Stock v160.8 accepted both rotations and all three native pings", flush=True)


if __name__ == "__main__":
    main()
