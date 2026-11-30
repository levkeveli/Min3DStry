#!/usr/bin/env python3
"""Verify Caldera's stock Erekir slag-to-surge chain against unmodified Java v160.8."""

import argparse
import hashlib
from itertools import count
from pathlib import Path
import re
import time
import zipfile

import verify_upstream_singleplayer as sp
from verify_stock_command_orders import replay
from verify_stock_live_crafting import capture

from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command
from verify_upstream_live_net import SERVER_SHA256, stop, wait_for


SETUP = """
const rules = Vars.state.rules, team = rules.defaultTeam;
if (Vars.world.width() !== 256 || Vars.world.height() !== 256
        || team.core().tileX() !== 130 || team.core().tileY() !== 32)
    throw "Expected the original Caldera layout";
rules.waves = false;
rules.fog = false;
rules.lighting = false;
const place = (x, y, block, rotation) => {
    const low = -Math.floor((block.size-1)/2), high = Math.floor(block.size/2);
    for (let dx=low; dx<=high; dx++) for (let dy=low; dy<=high; dy++)
        if (Vars.world.tile(x+dx,y+dy).block() !== Blocks.air) throw "Occupied stock fixture tile " + x + "," + y;
    Vars.world.tile(x,y).setBlock(block,team,rotation == null ? 0 : rotation);
};
place(126,28,Blocks.slagHeater,1);
place(129,28,Blocks.surgeCrucible);
place(126,26,Blocks.liquidSource);
place(129,26,Blocks.liquidSource);
place(130,26,Blocks.itemSource);
place(128,26,Blocks.powerSource);
place(131,28,Blocks.armoredDuct);
place(132,28,Blocks.armoredDuct);
place(133,28,Blocks.armoredDuct);
place(134,28,Blocks.reinforcedContainer);
return "STOCK_SURGE_CHAIN_READY";
"""

FEED = """
Vars.world.build(126,26).configure(Liquids.slag);
Vars.world.build(129,26).configure(Liquids.slag);
Vars.world.build(130,26).configure(Items.silicon);
"""
HEAT_CONNECTED = "Vars.world.tile(126,28).setNet(Blocks.slagHeater, Vars.state.rules.defaultTeam, 0);"
FRAME = r"UPSTREAM_NETWORK_FRAME unit=\d+ left=(\d+) bottom=(\d+) sprites=[1-9]\d*"
FIELDS = ("tick", "heater", "heat", "slag", "silicon", "stored", "cargo", "warmup")


def command(server, log, source, marker):
    body = " ".join(source.splitlines())
    stock_command(server, log, f'js (() => {{ {body} return "{marker}"; }})()', marker)


def create(args):
    args.output.mkdir(parents=True, exist_ok=True)
    map_path = args.output / "caldera-stock.msav"
    with zipfile.ZipFile(args.server) as archive:
        map_path.write_bytes(archive.read("maps/default/caldera.msav"))
    directory = args.output / "fixture"
    server, log = stock_session(args, directory, map_path)
    try:
        stock_command(server, log, "js (() => { " + " ".join(SETUP.splitlines()) + " })()",
                      "STOCK_SURGE_CHAIN_READY")
        stock_command(server, log, "save surge-chain", r"Saved to .*surge-chain\.msav")
    finally:
        stop(server)
    return directory / "config/saves/surge-chain.msav"


def sample(server, log, marker):
    pattern = marker + " " + " ".join(rf"{key}=(\d+)" for key in FIELDS)
    script = (
        "const b = (x,y) => Vars.world.build(x,y), c = b(129,28); "
        "if(c.block !== Blocks.surgeCrucible || b(126,28).block !== Blocks.slagHeater "
        "|| b(134,28).block !== Blocks.reinforcedContainer) throw 'Wrong stock production blocks'; "
        f"return '{marker} tick=' + Vars.state.updateId "
        "+ ' heater=' + Math.round(b(126,28).heat * 1000) "
        "+ ' heat=' + Math.round(c.heat * 1000) "
        "+ ' slag=' + Math.round(c.liquids.get(Liquids.slag) * 1000) "
        "+ ' silicon=' + c.items.get(Items.silicon) "
        "+ ' stored=' + b(134,28).items.get(Items.surgeAlloy) "
        "+ ' cargo=' + (b(131,28).items.total() + b(132,28).items.total() + b(133,28).items.total()) "
        "+ ' warmup=' + Math.round(c.warmup * 1000);"
    )
    server.stdin.write(f"js (() => {{ {script} }})()\n")
    server.stdin.flush()
    found = re.search(pattern, wait_for(log, server, pattern, 5))
    return dict(zip(FIELDS, map(int, found.groups())))


def wait_for_sample(server, log, sequence, predicate, timeout=35):
    deadline = time.monotonic() + timeout
    while True:
        state = sample(server, log, f"STOCK_SURGE_SAMPLE_{next(sequence)}")
        if predicate(state):
            return state
        if time.monotonic() >= deadline:
            raise AssertionError(f"Stock surge chain did not reach the expected state: {state}")
        time.sleep(0.15)


def exercise(server, log, observe=None):
    sequence = count()
    command(server, log, FEED, "STOCK_SURGE_FEED")
    supplied = wait_for_sample(server, log, sequence,
                               lambda state: state["heater"] == 8000 and state["slag"] > 0 and state["silicon"] >= 3)
    if supplied["heat"] or supplied["stored"] or supplied["warmup"]:
        raise AssertionError(f"The stock crucible ran before heat could reach it: {supplied}")

    if observe:
        observe("cold")

    command(server, log, HEAT_CONNECTED, "STOCK_SURGE_HEAT_CONNECTED")
    running = wait_for_sample(server, log, sequence, lambda state: state["stored"] >= 2)
    if running["heater"] != 8000 or running["heat"] != 8000 or running["warmup"] <= 0:
        raise AssertionError(f"The stock heater did not drive the crucible: {running}")

    if observe:
        observe("active")

    command(server, log, "Vars.world.build(129,26).configure(null);", "STOCK_SURGE_SLAG_CUTOFF")
    drained = wait_for_sample(server, log, sequence,
                              lambda state: state["slag"] == state["warmup"] == state["cargo"] == 0)
    stable = wait_for_sample(server, log, sequence, lambda state: state["tick"] >= drained["tick"] + 90)
    if stable["stored"] != drained["stored"] or stable["heat"] != 8000 or stable["silicon"] < 3:
        raise AssertionError(f"Crucible output did not stop when only its slag ran out: {drained} -> {stable}")
    if observe:
        observe("starved")
    print(f"STOCK_SURGE_CHAIN_PASS heat={stable['heat']} delivered={stable['stored']} "
          f"stable_ticks={stable['tick'] - drained['tick']}", flush=True)


def verify_live(args, fixture):
    stock = None

    def prepare(server, log):
        nonlocal stock
        stock = server, log

    def inspect_input(log, proc, rpc, output):
        text = sp._wait_for_log(log, proc, FRAME, 30)
        left, bottom = map(int, re.search(FRAME, text).groups())
        # The stock 16x12 tile view uses a 20-pixel tile and 40-pixel side margins.
        x = 50 + (129 - left) * 20
        y = 230 - (28 - bottom) * 20
        if not 55 <= x <= 345 or not 20 <= y <= 220:
            raise AssertionError(f"Crucible center is outside the live viewport: {x},{y}")
        points = tuple((x + dx, y + dy) for dx in range(-9, 10, 3) for dy in range(-9, 10, 3))
        cold = None

        def observe(phase):
            nonlocal cold
            destination = output / f"surge-{phase}.png"
            if phase == "cold":
                frame = capture(rpc, destination, lambda image: sp.az.inspect_png(image)["top_distinct_colors"] > 8)
                cold = sp.az.inspect_png(frame, points)["samples"]
            elif phase == "active":
                def warmed(image):
                    pixels = sp.az.inspect_png(image, points)["samples"]
                    return sum(pixels[point][0] >= cold[point][0] + 12 for point in points) >= 5

                capture(rpc, destination, warmed)
            else:
                capture(rpc, destination, lambda image: sp.az.inspect_png(image)["top_distinct_colors"] > 8)

        exercise(*stock, observe=observe)

    def confirm_output(server, log):
        command(server, log,
                "if (Vars.world.build(134,28).items.get(Items.surgeAlloy) < 2) throw 'Missing stock live output';",
                "STOCK_SURGE_LIVE_DELIVERED")

    replay(args, "new3ds", fixture, True, taps={}, buttons={0: sp.KEY_X, 134: sp.KEY_START},
           button_durations={134: 5}, movie_seconds=145, prepare_server=prepare,
           verify_input=inspect_input, read_stock=confirm_output, live_ready=FRAME)
    print("UPSTREAM_SURGE_CHAIN model=new3ds live=stock heat=visible")


def verify_offline(args, fixture):
    staging = args.output / "active-fixture"
    server, log = stock_session(args, staging, fixture)
    try:
        command(server, log, (
            "if (Vars.world.build(134,28).items.total() !== 0) throw 'Initial surge storage must be empty'; "
            + FEED + HEAT_CONNECTED
            + "Packages.mindustry.io.SaveIO.write(Packages.arc.files.Fi.get('surge-active.msav'));"
        ), "STOCK_SURGE_OFFLINE_READY")
    finally:
        stop(server)

    def inspect_input(log, proc, rpc, output):
        sp._wait_for_log(log, proc, r"UPSTREAM_SP_SAVED ", 165)
        capture(rpc, output / "surge-offline.png", lambda image: sp.az.inspect_png(image)["top_distinct_colors"] > 8)

    def read_save(server, log):
        command(server, log, """
            Packages.mindustry.io.SaveIO.load(Packages.arc.files.Fi.get('config/saves/inventory.msav'));
            const store = Vars.world.build(134,28);
            if (store.block !== Blocks.reinforcedContainer || store.items.get(Items.surgeAlloy) < 1)
                throw 'The handheld save contains no surge produced by the stock chain';
        """, "STOCK_SURGE_OFFLINE_READBACK")

    replay(args, "new3ds", staging / "surge-active.msav", False, taps={},
           buttons={76: sp.KEY_SELECT, 87: sp.KEY_START}, button_durations={87: 5},
           movie_seconds=98, verify_input=inspect_input, read_stock=read_save,
           offline_ready=r"UPSTREAM_SP_READY ")
    print("UPSTREAM_SURGE_CHAIN model=new3ds offline=stock_save")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--azahar")
    parser.add_argument("--rom", type=Path)
    parser.add_argument("--port", type=int, default=16738)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    with args.server.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != SERVER_SHA256:
            raise ValueError("Expected the unmodified v160.8 Java server")
    fixture = create(args)
    if args.rom:
        verify_offline(args, fixture)
        verify_live(args, fixture)
        return
    server, log = stock_session(args, args.output / "stock-result", fixture)
    try:
        exercise(server, log)
    finally:
        stop(server)


if __name__ == "__main__":
    main()
