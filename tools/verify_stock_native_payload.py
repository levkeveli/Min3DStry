"""Replay native payload pickup, drops, and structure entry on stock v160.8."""

import argparse
from pathlib import Path

import verify_upstream_singleplayer as sp
from verify_stock_command_orders import replay
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command
from verify_upstream_live_net import stop


def stock_readback(server, log, script, marker):
    stock_command(server, log, "js (() => { " + script + " })()", marker + "|Exception|Error:")
    report = log.read_text(encoding="utf-8")
    if marker not in report:
        raise AssertionError(report[-2500:])


def create_fixture(args, directory):
    setup = """
        const rules=Vars.state.rules, team=rules.defaultTeam;
        rules.waves=false; rules.fog=false; rules.possessionAllowed=true;
        function checkTile(x, y) {
            const tile=Vars.world.tile(x,y);
            if (tile==null || tile.block()!==Blocks.air || tile.floor().isLiquid) throw "Invalid fixture tile "+x+","+y;
        }
        checkTile(75,27); checkTile(75,29); checkTile(77,26); checkTile(78,26); checkTile(76,25); checkTile(74,24);
        Vars.world.tile(77,26).setBlock(Blocks.sorter,team,0);
        Vars.world.build(77,26).configured(null, Items.lead);
        Vars.world.tile(74,24).setBlock(Blocks.payloadConveyor,team,0);
        function place(type,x,y,flag) {
            const unit=type.create(team); unit.set(x*8,y*8); unit.flag=flag; unit.add();
            return unit;
        }
        const mega=place(UnitTypes.mega,75,27,41);
        const dagger=place(UnitTypes.dagger,75,29,42);
        const rider=place(UnitTypes.dagger,74,24,43);
        if (!mega.canPickup(Vars.world.build(77,26)) || !mega.canPickup(dagger) ||
            !Vars.world.build(74,24).canControlSelect(rider)) throw "Stock fixture targets are ineligible";
        return "STOCK_NATIVE_PAYLOAD_FIXTURE_READY";
    """
    server, log = stock_session(args, directory)
    try:
        stock_readback(server, log, " ".join(setup.splitlines()), "STOCK_NATIVE_PAYLOAD_FIXTURE_READY")
        stock_command(server, log, "save payload", r"Saved to .*payload\.msav")
    finally:
        stop(server)
    return directory / "config/saves/payload.msav"


def read_stock_drops(server, log):
    script = (
        'const source=Vars.world.tile(77,26), building=Vars.world.build(78,26); '
        'const actor=Groups.player.find(p=>String(p.name)==="Min3DStry ARM11"); '
        'const dagger=Groups.unit.find(u=>u.type===UnitTypes.dagger && u.flag===42); '
        'if(source.block()!==Blocks.air || building==null || building.block!==Blocks.sorter '
        '|| building.config()!==Items.lead) throw "Stock server did not move the configured Sorter"; '
        'if(actor==null || actor.unit().type!==UnitTypes.mega || actor.unit().hasPayload() '
        '|| dagger==null || !dagger.within(608,200,12)) throw "Stock server did not place the marked unit"; '
        'return "STOCK_NATIVE_PAYLOAD_DROPS sorter=lead unit=original cargo=empty";'
    )
    stock_readback(server, log, script, "STOCK_NATIVE_PAYLOAD_DROPS")


def park_rider_before_join(server, log):
    script = (
        'const gate=Vars.world.build(74,24); '
        'const rider=Groups.unit.find(u=>u.type===UnitTypes.dagger && u.flag===43); '
        'if(gate==null || rider==null) throw "The entry fixture changed"; '
        'gate.enabled=false; rider.set(gate); rider.vel.setZero(); '
        'return "STOCK_NATIVE_PAYLOAD_FIXTURE_PARKED";'
    )
    stock_readback(server, log, script, "STOCK_NATIVE_PAYLOAD_FIXTURE_PARKED")


def stage_rider(server, log):
    # A stock conveyor pushes units along its surface while active. Disable
    # this isolated fixture before positioning the rider for the menu inputs.
    script = (
        'const gate=Vars.world.build(74,24); '
        'const actor=Groups.player.find(p=>String(p.name)==="Min3DStry ARM11"); '
        'const rider=Groups.unit.find(u=>u.type===UnitTypes.dagger && u.flag===43); '
        'if(actor==null || rider==null || gate==null || gate.getPayload()!=null) throw "The entry fixture changed"; '
        'gate.enabled=false; rider.set(gate); rider.vel.setZero(); '
        'if(!gate.canControlSelect(rider)) throw "Stock gate cannot receive this rider"; '
        'Packages.mindustry.gen.Call.unitControl(actor,rider); '
        'if(actor.unit()!==rider) throw "The stock server did not assign the entry fixture"; '
        'return "STOCK_NATIVE_PAYLOAD_RIDER_READY";'
    )
    stock_readback(server, log, script, "STOCK_NATIVE_PAYLOAD_RIDER_READY")


def synchronise_rider_position(server, log):
    script = (
        'const gate=Vars.world.build(74,24); '
        'const actor=Groups.player.find(p=>String(p.name)==="Min3DStry ARM11"); '
        'if(actor==null || actor.dead() || actor.unit().flag!==43) throw "The entry rider is not controlled"; '
        'const rider=actor.unit(); rider.set(gate); rider.vel.setZero(); '
        'Packages.mindustry.gen.Call.setPosition(actor.con,gate.x,gate.y); '
        'return "STOCK_NATIVE_PAYLOAD_RIDER_POSITIONED";'
    )
    stock_readback(server, log, script, "STOCK_NATIVE_PAYLOAD_RIDER_POSITIONED")


def read_stock_entry(server, log):
    script = (
        'const gate=Vars.world.build(74,24), cargo=gate.getPayload(); '
        'if(cargo==null || cargo.unit.type!==UnitTypes.dagger || cargo.unit.flag!==43 || cargo.unit.isAdded()) '
        'throw "Stock conveyor did not receive the rider"; '
        'return "STOCK_NATIVE_PAYLOAD_ENTRY rider=original";'
    )
    stock_readback(server, log, script, "STOCK_NATIVE_PAYLOAD_ENTRY")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--fixture", type=Path, help="Reuse a verified stock Glacier fixture")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--port", type=int, default=16661)
    parser.add_argument("--entry-only", action="store_true", help="Verify conveyor entry in isolation")
    args = parser.parse_args()

    fixture = args.fixture or create_fixture(args, args.output / "stock-fixture")
    stock_context = None

    def remember_server(server, log):
        nonlocal stock_context
        stock_context = server, log
        park_rider_before_join(server, log)

    def verify_input(log, proc, rpc, output):
        if stock_context is None:
            raise AssertionError("Stock server was not started")
        if args.entry_only:
            sp._wait_for_log(log, proc, r"UPSTREAM_CONTROL_FOCUS target=gamma\b", 110)
        else:
            sp._wait_for_log(log, proc, r"UPSTREAM_CONTROL_FOCUS target=mega\b", 120)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_CAMERA action=CORE factor=1\.0 follow=false", 70)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_INSPECT_ACTIONS x=77 y=26\b", 65)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_PAYLOAD_DROP x=78 y=26\b", 90)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_INSPECT_ACTIONS x=75 y=29\b", 75)
            sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_PAYLOAD_DROP x=76 y=25\b", 90)
            # Let the stock server process the final drop before checking its authoritative state.
            sp._wait_for_log(log, proc, r"(?s)UPSTREAM_NATIVE_PAYLOAD_DROP x=76 y=25.*?UPSTREAM_LIVE_BLOCK_SNAPSHOT", 20)
            read_stock_drops(*stock_context)
        stage_rider(*stock_context)
        sp._wait_for_log(log, proc, r"UPSTREAM_CONTROL_FOCUS target=dagger\b", 40)
        synchronise_rider_position(*stock_context)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_INSPECT_ACTIONS x=74 y=24\b", 65)
        sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_SESSION open=true live=true\b", 90)

    # Possess the Mega, then centre on the core before selecting any payload.
    taps = {
        52: (64, 104), 115: (80, 192), 122: (160, 195),
        # Pick up the configured Sorter by touch, then place it with A.
        136: (96, 120), 143: (60, 228), 150: (278, 228), 157: (278, 228),
        164: (160, 140), 171: (160, 86), 178: (160, 164), 185: (112, 120),
        # The D-pad selects the Dagger pickup. Touch confirms its drop.
        227: (64, 72), 255: (160, 140), 290: (80, 136), 297: (80, 228),
        # Select the conveyor once the stock server assigns the rider.
        332: (48, 152), 367: (160, 140), 374: (160, 190), 423: (240, 125),
    }
    buttons = {
        0: sp.KEY_X, 59: sp.KEY_X, 66: sp.KEY_RIGHT, 73: sp.KEY_RIGHT, 80: sp.KEY_A,
        87: sp.KEY_B, 94: sp.KEY_B, 101: sp.KEY_B, 108: sp.KEY_Y, 129: sp.KEY_B,
        192: sp.KEY_A, 199: sp.KEY_B, 206: sp.KEY_B, 213: sp.KEY_B, 220: sp.KEY_B,
        234: sp.KEY_X, 241: sp.KEY_RIGHT, 248: sp.KEY_RIGHT, 262: sp.KEY_DOWN,
        269: sp.KEY_A, 276: sp.KEY_DOWN, 283: sp.KEY_DOWN, 287: sp.KEY_A,
        304: sp.KEY_B, 311: sp.KEY_B, 318: sp.KEY_B, 325: sp.KEY_B,
        339: sp.KEY_X, 346: sp.KEY_RIGHT, 353: sp.KEY_RIGHT,
        381: sp.KEY_B, 388: sp.KEY_B, 395: sp.KEY_B,
        402: sp.KEY_START, 409: sp.KEY_UP, 416: sp.KEY_A,
    }
    movie_seconds = 438
    if args.entry_only:
        taps = {at - 275: point for at, point in taps.items() if at >= 332}
        taps.update({36: (80, 192), 43: (160, 195)})
        buttons = {at - 275: button for at, button in buttons.items() if at >= 339}
        buttons.update({0: sp.KEY_X, 29: sp.KEY_Y, 50: sp.KEY_B})
        movie_seconds -= 275
    replay(args, "new3ds", fixture, True, taps=taps, buttons=buttons,
           movie_seconds=movie_seconds, verify_input=verify_input, read_stock=read_stock_entry,
           prepare_server=remember_server, native_layout=True, live_ready=r"UPSTREAM_LINKED_WORLD_READY")
    detail = "the original rider entered" if args.entry_only else "the configured Sorter and Dagger dropped, then the rider entered"
    print(f"[PASS] Stock v160.8 confirmed {detail}", flush=True)


if __name__ == "__main__":
    main()
