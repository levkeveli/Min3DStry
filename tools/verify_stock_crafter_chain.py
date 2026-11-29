#!/usr/bin/env python3
"""Check the original scrap-to-silicon chain in a stock v160.8 Glacier save."""

import argparse
import hashlib
from itertools import count
from pathlib import Path
import re
import time

from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command
from verify_upstream_live_net import SERVER_SHA256, stop, wait_for


SETUP = """
const rules = Vars.state.rules, team = rules.defaultTeam;
rules.waves = false;
rules.fog = false;
rules.lighting = false;
const place = (x, y, block) => Vars.world.tile(x, y).setBlock(block, team, 0);
place(74, 22, Blocks.itemSource);
place(75, 22, Blocks.pulverizer);
place(75, 21, Blocks.powerSource);
place(76, 22, Blocks.conveyor);
place(77, 22, Blocks.conveyor);
place(78, 22, Blocks.siliconSmelter);
place(78, 21, Blocks.itemSource);
place(77, 23, Blocks.powerSource);
place(80, 22, Blocks.conveyor);
place(81, 22, Blocks.conveyor);
place(82, 22, Blocks.container);
return "STOCK_CRAFTER_CHAIN_READY";
"""
STATE_FIELDS = ("tick", "sand", "silicon", "stored", "warmup")


def create_fixture(args):
    output = args.output / "fixture"
    server, log = stock_session(args, output)
    try:
        command = " ".join(SETUP.splitlines())
        stock_command(server, log, "js (() => { " + command + " })()", r"\bSTOCK_CRAFTER_CHAIN_READY\b")
        stock_command(server, log, "save factory-chain", r"Saved to .*factory-chain\.msav")
    finally:
        stop(server)
    return output / "config/saves/factory-chain.msav"


def configure_sources(server, log, phase, scrap, coal):
    stock_command(
        server, log,
        f'js (() => {{ Vars.world.build(74,22).configure({scrap}); '
        f'Vars.world.build(78,21).configure({coal}); return "STOCK_CHAIN_CONFIG_{phase}"; }})()',
        rf"\bSTOCK_CHAIN_CONFIG_{phase}\b",
    )


def read_state(server, log, sequence):
    marker = f"STOCK_CHAIN_SAMPLE_{next(sequence)}"
    fields = " ".join(rf"{field}=(\d+)" for field in STATE_FIELDS)
    pattern = rf"{marker} {fields}\b"
    server.stdin.write(
        'js (() => { const build = (x, y) => Vars.world.build(x, y); '
        'const source = build(75,22), smelter = build(78,22); '
        'if (source.block !== Blocks.pulverizer || smelter.block !== Blocks.siliconSmelter) '
        'throw "Wrong stock crafter layout"; '
        f'return "{marker} tick=" + Vars.state.updateId '
        '+ " sand=" + (build(76,22).items.get(Items.sand) + build(77,22).items.get(Items.sand)) '
        '+ " silicon=" + (build(80,22).items.get(Items.silicon) + build(81,22).items.get(Items.silicon)) '
        '+ " stored=" + build(82,22).items.get(Items.silicon) '
        '+ " warmup=" + Math.round(smelter.warmup*1000); })()\n'
    )
    server.stdin.flush()
    result = re.search(pattern, wait_for(log, server, pattern, 5))
    return dict(zip(STATE_FIELDS, map(int, result.groups())))


def wait_for_state(server, log, sequence, predicate, timeout=25):
    deadline = time.monotonic() + timeout
    while True:
        sample = read_state(server, log, sequence)
        if predicate(sample):
            return sample
        if time.monotonic() >= deadline:
            raise AssertionError(f"Stock chain did not reach its expected state: {sample}")
        time.sleep(0.12)


def verify_stock(args, fixture):
    server, log = stock_session(args, args.output / "stock-result", fixture)
    try:
        sequence = count()
        baseline = read_state(server, log, sequence)
        if any(baseline[field] for field in STATE_FIELDS[1:]):
            raise AssertionError(f"Expected a cold, empty stock chain: {baseline}")
        configure_sources(server, log, "scrap", "Items.scrap", "null")
        buffered = wait_for_state(server, log, sequence, lambda s: s["sand"] > 0)
        if buffered["stored"] or buffered["warmup"]:
            raise AssertionError(f"Smelter operated with only scrap available: {buffered}")
        configure_sources(server, log, "production", "Items.scrap", "Items.coal")
        active = wait_for_state(server, log, sequence, lambda s: s["silicon"] > 0 and s["warmup"] > 0)
        delivered = wait_for_state(server, log, sequence, lambda s: s["stored"] >= 6)
        configure_sources(server, log, "starvation", "null", "null")
        cooled = wait_for_state(server, log, sequence, lambda s: s["warmup"] == s["silicon"] == 0)
        later = wait_for_state(server, log, sequence, lambda s: s["tick"] >= cooled["tick"] + 90)
        if later["stored"] != cooled["stored"] or later["warmup"] != 0:
            raise AssertionError(f"Output continued after starvation: {cooled} to {later}")
        print(f"STOCK_CRAFTER_CHAIN_PASS sand_in_transit={buffered['sand']} "
              f"silicon_in_transit={active['silicon']} stored={delivered['stored']} "
              f"cooled={cooled['stored']} stable_ticks={later['tick'] - cooled['tick']}", flush=True)
    finally:
        stop(server)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16704)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    with args.server.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != SERVER_SHA256:
            raise ValueError("Expected the unmodified v160.8 Java server")
    verify_stock(args, create_fixture(args))


if __name__ == "__main__":
    main()
