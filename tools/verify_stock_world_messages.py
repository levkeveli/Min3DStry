#!/usr/bin/env python3
"""Verify stock world-processor message presentation and retry semantics on New 3DS."""

import argparse
import hashlib
import json
import time
from pathlib import Path

import verify_upstream_singleplayer as sp
from verify_stock_command_orders import replay
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command
from verify_upstream_live_net import SERVER_SHA256, stop


# Only a client with a unit runs the fixture. The nonblocking calls check the
# shared announcement slot and the separate notification slot. Failed calls
# leave text buffered for each following @wait retry.
PROGRAM = """jump 0 strictEqual @clientUnit null
print "[accent]World signal[]"
message announce 8 announced
print "Retry accepted"
message toast 8 crowded
jump 7 equal crowded 0
end
message toast 8 @wait
print "@back"
message notify 0 notified
jump 12 equal notified 1
end
print "Second notification"
message announce 0 toastBusy
jump 16 equal toastBusy 0
end
message notify 0 notifyBusy
jump 19 equal notifyBusy 0
end
message notify 0 @wait
print "[accent]Mission active[]"
message mission 0 mission
wait 120
jump 22 always 0 0
"""
SETUP = (
    "const rules=Vars.state.rules, team=rules.defaultTeam; rules.waves=false; rules.fog=false; "
    "Vars.world.tile(77,26).setBlock(Blocks.worldProcessor,team); "
    "const p=Vars.world.build(77,26), type=Packages.mindustry.world.blocks.logic.LogicBlock; "
    "const allowWorldProcessors=rules.allowEditWorldProcessors; rules.allowEditWorldProcessors=true; "
    f"const program={json.dumps(PROGRAM)}; "
    "try { p.configured(null,type.compress(program,new Seq())); } "
    "finally { rules.allowEditWorldProcessors=allowWorldProcessors; } "
    "if(String(p.code)!==program || p.executor.instructions.length!==24) "
    "throw 'Incorrect stock processor code or instruction count: '+p.executor.instructions.length; "
    "return 'STOCK_WORLD_MESSAGE_FIXTURE';"
)


def create_fixture(args):
    directory = args.output / "stock-fixture"
    server, log = stock_session(args, directory)
    try:
        stock_command(server, log, "js (() => { " + SETUP + " })()", "STOCK_WORLD_MESSAGE_FIXTURE")
        stock_command(server, log, "save world-messages", r"Saved to .*world-messages\.msav")
    finally:
        stop(server)
    return directory / "config/saves/world-messages.msav"


def read_stock(server, log, live):
    mission = "r.mission!==null && String(r.mission)!==''" if live else "String(r.mission)!=='[accent]Mission active[]'"
    script = (
        "const r=Vars.state.rules,p=Vars.world.build(77,26); "
        f"if(p===null || p.block!==Blocks.worldProcessor || String(p.code)!=={json.dumps(PROGRAM)} "
        f"|| ({mission})) throw 'World message program or stock mission changed'; "
        "return 'STOCK_WORLD_MESSAGE_READBACK';"
    )
    stock_command(server, log, "js (() => { " + script + " })()", "STOCK_WORLD_MESSAGE_READBACK")


def capture_accent(rpc, output, name, xs, ys):
    points = tuple((x, y) for x in xs for y in ys)
    deadline = time.monotonic() + 4
    while True:
        frame = rpc.screenshot(res_scale=1)
        colors = sp.az.inspect_png(frame, points)["samples"].values()
        if sum(r > 180 and 120 <= g < r and b < 170 for r, g, b in colors) >= 10:
            (output / f"{name}.png").write_bytes(frame)
            return
        if time.monotonic() >= deadline:
            (output / f"{name}-failed.png").write_bytes(frame)
            raise AssertionError(f"The {name} did not draw its stock accent text")
        time.sleep(0.15)


def capture(log, proc, rpc, output):
    sp._wait_for_log(log, proc, r"UPSTREAM_WORLD_MESSAGE type=announce text=\[accent\]World signal\[\] font=v160\.8", 60)
    capture_accent(rpc, output, "announcement", range(166, 235), range(111, 131))
    sp._wait_for_log(log, proc, r"UPSTREAM_WORLD_MESSAGE type=toast text=Retry accepted font=v160\.8", 30)
    sp._wait_for_log(log, proc, r"UPSTREAM_WORLD_MESSAGE type=notify text=Back font=v160\.8", 20)
    (output / "toast-notification.png").write_bytes(rpc.screenshot(res_scale=1))
    sp._wait_for_log(log, proc, r"UPSTREAM_WORLD_MESSAGE type=notify text=Second notification font=v160\.8", 20)
    capture_accent(rpc, output, "mission", range(49, 153), range(99, 114))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16693)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    with args.server.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != SERVER_SHA256:
            raise ValueError("Expected the unmodified v160.8 Java server")
    fixture = create_fixture(args)
    for live in (False, True):
        exit_at = 65 if live else 97
        buttons = {0: sp.KEY_X, exit_at: sp.KEY_START} if live else {85: sp.KEY_SELECT, exit_at: sp.KEY_START}
        replay(args, "new3ds", fixture, live, taps={}, buttons=buttons,
               button_durations={exit_at: 5}, movie_seconds=110, verify_input=capture,
               read_stock=lambda server, log: read_stock(server, log, live))
        print(f"UPSTREAM_WORLD_MESSAGES_PASS model=new3ds live={live} retry=ok localization=ok", flush=True)


if __name__ == "__main__":
    main()
