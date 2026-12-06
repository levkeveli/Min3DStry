"""Replay original building links in v160.8 offline saves and stock multiplayer."""

import argparse
from pathlib import Path
import time

import verify_upstream_singleplayer as sp
from verify_stock_command_orders import replay
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command
from verify_upstream_live_net import stop


SETUP = (
    'const rules=Vars.state.rules, team=rules.defaultTeam; rules.waves=false; rules.fog=false; '
    'const node=Vars.world.tile(74,29), battery=Vars.world.tile(78,29); '
    'const item=Vars.world.tile(74,24), itemReceiver=Vars.world.tile(78,24); '
    'const liquid=Vars.world.tile(84,29), liquidReceiver=Vars.world.tile(88,29); '
    'node.setBlock(Blocks.powerNode,team,0); battery.setBlock(Blocks.battery,team,0); '
    'item.setBlock(Blocks.itemBridge,team,0); itemReceiver.setBlock(Blocks.itemBridge,team,0); '
    'liquid.setBlock(Blocks.bridgeConduit,team,0); liquidReceiver.setBlock(Blocks.bridgeConduit,team,0); '
    'item.build.link=itemReceiver.pos(); '
    'if (node.build.power.links.contains(battery.pos()) || liquid.build.link !== -1) '
    'throw "Power and liquid endpoints must start disconnected"; '
)
RESULT = (
    'const node=Vars.world.build(74,29), battery=Vars.world.build(78,29); '
    'const item=Vars.world.build(74,24), itemReceiver=Vars.world.build(78,24); '
    'const liquid=Vars.world.build(84,29), liquidReceiver=Vars.world.build(88,29); '
    'if (node.block !== Blocks.powerNode || battery.block !== Blocks.battery || '
    '!node.power.links.contains(battery.pos()) || !battery.power.links.contains(node.pos()) || '
    'node.power.graph !== battery.power.graph) throw "Expected the original joined power graph"; '
    'if (item.block !== Blocks.itemBridge || itemReceiver.block !== Blocks.itemBridge || '
    'item.link !== -1) throw "Expected the original item bridge to be disconnected"; '
    'if (liquid.block !== Blocks.bridgeConduit || liquidReceiver.block !== Blocks.bridgeConduit || '
    'liquid.link !== liquidReceiver.pos()) throw "Expected the original conduit bridge to be connected"; '
    'return "STOCK_LINKS_RESULT power=connected item=disconnected liquid=connected";'
)
TAPS = {
    34: (305, 64), 38: (56, 88), 42: (120, 88), 46: (305, 64),
    50: (305, 64), 54: (56, 168), 58: (120, 168), 62: (305, 64),
    66: (305, 64), 70: (216, 88), 74: (280, 88), 78: (305, 64),
    # Reopen the same source after the endpoint tap so the live result waits for both.
    82: (305, 64), 87: (216, 88),
}


# Glacier's default camera follows the core at (81, 26), with 16-pixel tiles.
NATIVE_TAPS = {
    38: (48, 72), 51: (160, 164), 56: (112, 72),
    76: (48, 152), 89: (160, 164), 94: (112, 152), 99: (80, 228),
    114: (208, 72), 127: (160, 164), 132: (272, 72),
    152: (240, 152), 165: (160, 164), 170: (272, 152),
    180: (160, 164), 185: (272, 152), 220: (240, 125),
}
NATIVE_BUTTONS = {
    0: sp.KEY_X, 43: sp.KEY_X, 47: sp.KEY_RIGHT, 61: sp.KEY_A, 66: sp.KEY_B, 71: sp.KEY_B,
    81: sp.KEY_X, 85: sp.KEY_RIGHT, 104: sp.KEY_B, 109: sp.KEY_B,
    119: sp.KEY_X, 123: sp.KEY_RIGHT, 137: sp.KEY_A, 142: sp.KEY_B, 147: sp.KEY_B,
    157: sp.KEY_X, 161: sp.KEY_RIGHT, 175: sp.KEY_B, 190: sp.KEY_A, 195: sp.KEY_B, 200: sp.KEY_B,
    205: sp.KEY_START, 210: sp.KEY_UP, 215: sp.KEY_A,
}
PROCESSOR_SETUP = (
    "Vars.world.tile(86,24).setBlock(Blocks.microProcessor,team); "
    "Vars.world.tile(88,24).setBlock(Blocks.memoryCell,team); "
    "const processor=Vars.world.build(86,24), memory=Vars.world.build(88,24); "
    "const logic=Packages.mindustry.world.blocks.logic.LogicBlock; "
    "processor.configured(null,logic.compress('set keep 7\\nend\\n',new Seq())); "
    "if (!processor.validLink(memory) || processor.links.size !== 0) "
    "throw 'Expected a valid unlinked stock memory target'; "
)
PROCESSOR_RESULT = (
    "const processor=Vars.world.build(86,24), memory=Vars.world.build(88,24); "
    "if (processor.block!==Blocks.microProcessor || processor.links.size!==1 "
    "|| processor.executor.links[0]!==memory || String(processor.code)!==originalProgram) "
    "throw 'Expected the original processor source and one live memory link'; "
    "if (configActions.join(';')!=='74,29;74,24;84,29;86,24') "
    "throw 'Expected one configuration per confirmed source: '+configActions.join(';'); "
)


def create_fixture(args, output):
    server, log = stock_session(args, output)
    try:
        marker = "STOCK_LINKS_FIXTURE_READY"
        setup = SETUP + (PROCESSOR_SETUP if args.native_live else "")
        stock_command(server, log, f'js (() => {{ {setup} return "{marker}"; }})()', marker)
        stock_command(server, log, "save links", r"Saved to .*links\.msav")
    finally:
        stop(server)
    return output / "config/saves/links.msav"


def verify_touch(log, proc, rpc, output):
    sp._wait_for_log(log, proc, r"UPSTREAM_LINK_CONFIG x=74 y=29 block=power-node\b", 90)
    sp._wait_for_log(log, proc, r"UPSTREAM_LINK_CONFIG x=74 y=24 block=bridge-conveyor\b", 35)
    conduit = r"UPSTREAM_LINK_CONFIG x=84 y=29 block=bridge-conduit\b"
    sp._wait_for_log(log, proc, conduit, 35)
    # The 3DS log may arrive before Azahar has presented the selected source.
    point = (256, 328)  # Bottom-screen center of the source conduit cell.
    deadline = time.monotonic() + 6
    while time.monotonic() < deadline:
        screenshot = rpc.screenshot()
        red, green, blue = sp.az.inspect_png(screenshot, (point,))["samples"][point]
        if red > 230 and green > 190 and blue < 130:
            (output / "selected-conduit.png").write_bytes(screenshot)
            break
        time.sleep(0.2)
    else:
        raise AssertionError("The active source conduit was not highlighted on the touch grid")
    sp._wait_for_log(log, proc, conduit + r"[\s\S]*" + conduit, 35)


def read_stock_links(server, log):
    stock_command(server, log, "js (() => { " + RESULT + " })()",
                  "STOCK_LINKS_RESULT power=connected item=disconnected liquid=connected")


def record_native_links(server, log):
    script = """
        var originalProgram=String(Vars.world.build(86,24).code);
        var configActions=[];
        Events.on(Packages.mindustry.game.EventType.ConfigEvent, cons(event => {
            if (event.player !== null && String(event.player.name) === 'Min3DStry ARM11') {
                configActions.push(event.tile.tileX()+','+event.tile.tileY());
            }
        }));
        'STOCK_NATIVE_LINKS_RECORDING';
    """
    stock_command(server, log, "js " + " ".join(script.splitlines()), "STOCK_NATIVE_LINKS_RECORDING")


def verify_native_links(log, proc, rpc, output):
    sp._wait_for_log(log, proc, r"UPSTREAM_NATIVE_LINK_BEGIN x=74 y=29\b", 115)
    sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_CURSOR x=78 y=29\b", 22)
    (output / "power-link-target.png").write_bytes(rpc.screenshot(res_scale=1))
    for source, target in (("74,29", "78,29"), ("74,24", "78,24"), ("84,29", "88,29"), ("86,24", "88,24")):
        sp._wait_for_log(log, proc, rf"UPSTREAM_NATIVE_LINK_CONFIRM source={source} target={target}\b", 95)
    trace = log.read_text(encoding="utf-8")
    if trace.count("UPSTREAM_NATIVE_LINK_BEGIN x=86 y=24") != 2:
        raise AssertionError("Expected the processor target to open for both Cancel and Apply")


def read_native_links(server, log):
    read_stock_links(server, log)
    marker = "STOCK_NATIVE_LOGIC_LINK source=unchanged memory=linked inputs=confirmed-only"
    stock_command(server, log, f'js (() => {{ {PROCESSOR_RESULT} return "{marker}"; }})()', marker)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True, help="Unmodified Mindustry v160.8 server JAR")
    parser.add_argument("--java", default="java")
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--fixture", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--model", choices=("new3ds",), action="append")
    parser.add_argument("--port", type=int, default=16652)
    parser.add_argument("--live", action="store_true")
    parser.add_argument("--native-live", action="store_true", help="Use the native Inspect link workflow")
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    fixture = args.fixture or create_fixture(args, args.output / "stock-fixture")
    if args.native_live:
        replay(args, "new3ds", fixture, True, taps=NATIVE_TAPS, buttons=NATIVE_BUTTONS,
               verify_input=verify_native_links, read_stock=read_native_links, prepare_server=record_native_links,
               native_layout=True, live_ready=r"UPSTREAM_LINKED_WORLD_READY", movie_seconds=235)
        print("[PASS] Stock v160.8 confirmed native power, item, liquid and processor links", flush=True)
        return
    for model in args.model or ("new3ds",):
        for live in (False, True) if args.live else (False,):
            replay(args, model, fixture, live, taps=TAPS, verify_input=verify_touch, read_stock=read_stock_links)
            print(f"UPSTREAM_STOCK_BUILDING_LINKS model={model} live={live} power=ok item=ok liquid=ok", flush=True)


if __name__ == "__main__":
    main()
