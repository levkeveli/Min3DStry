"""Replay original unit and turret possession with the stock v160.8 reference."""

import argparse
from pathlib import Path

import verify_upstream_singleplayer as sp
from verify_native_linked_camera import capture
from verify_stock_command_orders import replay
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command
from verify_upstream_live_net import stop


SETUP = (
    'const rules=Vars.state.rules, team=rules.defaultTeam; '
    'rules.waves=false; rules.fog=false; rules.possessionAllowed=true; '
    'const dagger=UnitTypes.dagger.create(team); dagger.set(600,216); dagger.add(); '
    'const tile=Vars.world.tile(78,22); tile.setBlock(Blocks.duo,team,0); '
    'tile.build.handleStack(Items.copper,15,dagger); '
    'tile.build.rotation = 0; '
    'return "POSSESSION_FIXTURE_READY";'
)
RESULT = (
    'const team=Vars.state.rules.defaultTeam, turret=Vars.world.build(78,22); '
    'if (turret === null || turret.block !== Blocks.duo || turret.controlled() || '
    'turret.totalAmmo >= 30 || turret.totalAmmo <= 0) throw "Expected released Duo with ammo consumed by manual fire"; '
    'const angle=turret.sense(Packages.mindustry.logic.LAccess.rotation); '
    'if (!isFinite(angle) || Math.abs(angle - 90) > 5) throw "The released Duo lost its northward aim"; '
    'const dagger=Groups.unit.find(u=>u.type===UnitTypes.dagger && u.team===team); '
    'if(dagger===null || dagger.isPlayer()) throw "Expected released allied Dagger"; '
)
LIVE_RESULT = (
    'const actor=Groups.player.find(p=>String(p.name)==="Min3DStry ARM11"); '
    'if(actor===null || actor.dead() || actor.unit().type!==UnitTypes.gamma || !actor.unit().spawnedByCore) '
    'throw "Expected the ARM11 player to return to the original core unit"; '
)
TAPS = {
    35: (305, 156), 41: (72, 120), 49: (305, 156), 55: (216, 216),
    73: (305, 156), 78: (305, 192),
}
AIM_NORTH = 1 << 6
FIRE = 1 << 9


def create_fixture(args, output):
    server, log = stock_session(args, output)
    try:
        stock_command(server, log, "js (() => { " + SETUP + " })()", "POSSESSION_FIXTURE_READY")
        stock_command(server, log, "save possession", r"Saved to .*possession\.msav")
    finally:
        stop(server)
    return output / "config/saves/possession.msav"


def verify_controls(log, proc, rpc, output):
    sp._wait_for_log(log, proc, r"UPSTREAM_CONTROL_FOCUS target=dagger\b", 90)
    sp._wait_for_log(log, proc, r"UPSTREAM_CONTROL_FOCUS target=duo\b", 45)
    (output / "controlled-duo.png").write_bytes(rpc.screenshot())
    release = r"UPSTREAM_CONTROL_RELEASE\b[\s\S]*UPSTREAM_CONTROL_FOCUS target=gamma\b"
    sp._wait_for_log(log, proc, release, 55)


def read_stock_result(server, log, live):
    script = RESULT + (LIVE_RESULT if live else "") + 'return "STOCK_POSSESSION_RESULT duo=fired release=ok";'
    stock_command(server, log, "js (() => { " + script + " })()", "STOCK_POSSESSION_RESULT duo=fired release=ok")


def replay_native_possession(args, model, fixture):
    # Start on the stock core unit, select the Dagger by touch, then use
    # buttons for Inspect, Actions, More, Take control, and Leave possession.
    taps = {52: (64, 104), 122: (112, 184), 129: (60, 228), 136: (278, 228),
            143: (278, 228), 150: (160, 91), 185: (240, 152), 192: (160, 64),
            201: (288, 228), 229: (160, 118), 278: (240, 125)}
    buttons = {0: sp.KEY_X, 59: sp.KEY_X, 66: sp.KEY_RIGHT, 73: sp.KEY_RIGHT, 80: sp.KEY_A,
               87: sp.KEY_DOWN, 94: sp.KEY_A, 101: sp.KEY_B, 108: sp.KEY_B, 115: sp.KEY_B,
               157: sp.KEY_B, 164: sp.KEY_B, 171: sp.KEY_B, 178: sp.KEY_Y,
               208: sp.KEY_X, 215: sp.KEY_RIGHT, 222: sp.KEY_RIGHT,
               236: sp.KEY_B, 243: sp.KEY_B, 250: sp.KEY_B,
               257: sp.KEY_START, 264: sp.KEY_UP, 271: sp.KEY_A}

    def verify_native(log, proc, rpc, evidence):
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_INSPECT_ACTIONS x=75 y=27\b", 110)
        sp._wait_for_log(log, proc, r"UPSTREAM_CONTROL_FOCUS target=dagger\b", 45)
        sp._wait_for_log(log, proc,
                         r"(?s)UPSTREAM_CONTROL_FOCUS target=dagger.*?UPSTREAM_NATIVE_POSSESSION_RELEASE\b"
                         r".*?UPSTREAM_CONTROL_FOCUS target=gamma\b", 40)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_INSPECT_ACTIONS x=78 y=22\b", 55)
        sp._wait_for_log(log, proc, r"UPSTREAM_CONTROL_FOCUS target=duo\b", 40)
        capture(rpc, evidence / "native-controlled-duo.png", (49, 271), 8)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_TOOL name=PILOT\b", 50)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_PILOT_FIRE live=true\b", 30)
        sp._wait_for_log(log, proc,
                         r"(?s)UPSTREAM_CONTROL_FOCUS target=duo.*?UPSTREAM_NATIVE_POSSESSION_RELEASE\b"
                         r".*?UPSTREAM_CONTROL_FOCUS target=gamma\b", 60)

    replay(args, model, fixture, True, taps=taps, buttons=buttons, movie_seconds=292,
           verify_input=verify_native, read_stock=lambda server, log: read_stock_result(server, log, True),
           native_layout=True, live_ready=r"UPSTREAM_LINKED_WORLD_READY")
    print(f"[PASS] {model}: native Inspect possessed and released the stock Dagger and Duo", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True, help="Unmodified Mindustry v160.8 server JAR")
    parser.add_argument("--java", default="java")
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--fixture", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--model", choices=("new3ds",), action="append")
    parser.add_argument("--port", type=int, default=16648)
    parser.add_argument("--live", action="store_true")
    parser.add_argument("--native-live", action="store_true", help="Exercise the native Inspect and Pilot routes")
    args = parser.parse_args()
    args.output.mkdir(parents=True)
    fixture = args.fixture or create_fixture(args, args.output / "stock-fixture")
    for model in args.model or ("new3ds",):
        if args.native_live:
            replay_native_possession(args, model, fixture)
            continue
        for live in (False, True) if args.live else (False,):
            buttons = ({0: sp.KEY_X, 61: AIM_NORTH, 67: FIRE, 94: sp.KEY_START} if live
                       else {61: AIM_NORTH, 67: FIRE, 87: sp.KEY_SELECT, 94: sp.KEY_START})
            replay(args, model, fixture, live, taps=TAPS, buttons=buttons, verify_input=verify_controls,
                   read_stock=lambda server, log: read_stock_result(server, log, live))
            print(f"UPSTREAM_STOCK_POSSESSION model={model} live={live} dagger=ok duo=fired release=ok", flush=True)


if __name__ == "__main__":
    main()
