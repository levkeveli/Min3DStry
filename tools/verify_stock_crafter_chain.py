#!/usr/bin/env python3
"""Check the original scrap-to-silicon chain in Glacier and on the live New 3DS client."""

import argparse
import hashlib
from itertools import count
from pathlib import Path
import re
import shutil
import time

from verify_stock_command_orders import replay
from verify_stock_inventory_transfer import stock_session
from verify_upstream_campaign_launch import write_input_replay
from verify_upstream_factory_plans import stock_command
import verify_upstream_singleplayer as sp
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
place(82, 22, Blocks.conveyor);
place(83, 22, Blocks.conveyor);
place(84, 22, Blocks.container);
return "STOCK_CRAFTER_CHAIN_READY";
"""
STATE_FIELDS = ("tick", "sand", "silicon", "stored", "warmup")
INTAKE = ("76,22", "77,22")
OUTPUT = ("80,22", "81,22", "82,22", "83,22")
TRACE = re.compile(r"UPSTREAM_CONVEYOR_TRACE frame=(\d+) tile=(\d+,\d+) "
                   r"(?:cargo=(\w[\w-]*) progress=(\d+)|(empty=true))")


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
        '+ " silicon=" + (build(80,22).items.get(Items.silicon) + build(81,22).items.get(Items.silicon) '
        '+ build(82,22).items.get(Items.silicon) + build(83,22).items.get(Items.silicon)) '
        '+ " stored=" + build(84,22).items.get(Items.silicon) '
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


def exercise_chain(server, log, observe=None):
    sequence = count()
    baseline = read_state(server, log, sequence)
    if any(baseline[field] for field in STATE_FIELDS[1:]):
        raise AssertionError(f"Expected a cold, empty stock chain: {baseline}")
    if observe:
        observe("idle")
    configure_sources(server, log, "scrap", "Items.scrap", "null")
    buffered = wait_for_state(server, log, sequence, lambda s: s["sand"] > 0)
    if buffered["stored"] or buffered["warmup"]:
        raise AssertionError(f"Smelter operated with only scrap available: {buffered}")
    if observe:
        observe("intake")
    configure_sources(server, log, "production", "Items.scrap", "Items.coal")
    active = wait_for_state(server, log, sequence, lambda s: s["silicon"] > 0 and s["warmup"] > 0)
    if observe:
        observe("active")
    delivered = wait_for_state(server, log, sequence, lambda s: s["stored"] >= 6)
    configure_sources(server, log, "starvation", "null", "null")
    cooled = wait_for_state(server, log, sequence, lambda s: s["warmup"] == s["silicon"] == 0)
    later = wait_for_state(server, log, sequence, lambda s: s["tick"] >= cooled["tick"] + 90)
    if later["stored"] != cooled["stored"] or later["warmup"] != 0:
        raise AssertionError(f"Output continued after starvation: {cooled} to {later}")
    if observe:
        observe("cooled")
    print(f"STOCK_CRAFTER_CHAIN_PASS sand_in_transit={buffered['sand']} "
          f"silicon_in_transit={active['silicon']} stored={delivered['stored']} "
          f"cooled={cooled['stored']} stable_ticks={later['tick'] - cooled['tick']}", flush=True)


def observe_belts(log, proc, phase, minimum_frame):
    deadline = time.monotonic() + 60
    while time.monotonic() < deadline:
        samples = [match.groups() for match in TRACE.finditer(log.read_text(encoding="utf-8", errors="replace"))
                   if int(match[1]) > minimum_frame]
        if phase in ("idle", "cooled"):
            required = set(INTAKE + OUTPUT if phase == "idle" else OUTPUT)
            empty_by_frame = {}
            for frame, tile, _, _, empty in samples:
                if empty:
                    empty_by_frame.setdefault(int(frame), set()).add(tile)
            complete = [frame for frame, tiles in empty_by_frame.items() if required <= tiles]
            if complete:
                return max(complete)
        else:
            tiles, cargo = (INTAKE, "sand") if phase == "intake" else (OUTPUT, "silicon")
            progress = {tile: {int(position) for _, t, name, position, _ in samples
                               if t == tile and name == cargo} for tile in tiles}
            if all(len(positions) >= 2 for positions in progress.values()):
                last_frame = max(int(frame) for frame, _, _, _, _ in samples)
                print(f"UPSTREAM_CHAIN_BELTS phase={phase} item={cargo} "
                      + " ".join(f"{tile}={len(progress[tile])}" for tile in tiles), flush=True)
                return last_frame
        if proc.poll() is not None:
            raise RuntimeError(f"Azahar exited with status {proc.returncode} during {phase}")
        time.sleep(0.15)
    raise AssertionError(f"Expected live conveyor trace during {phase} after frame {minimum_frame}")


def verify_live(args, server, server_log):
    output = args.output / "new3ds"
    directory = (output / "sdmc/3ds/min3dstry").resolve()
    directory.mkdir(parents=True)
    (directory / "server-endpoint.txt").write_text(f"127.0.0.1 {args.port}\n", encoding="ascii")
    (directory / "conveyor-trace.txt").write_bytes(" ".join(INTAKE + OUTPUT).encode("ascii"))
    movie = output / "factory-chain.ctm"
    # Keep the stationary replay running while the last stock cargo drains into storage.
    write_input_replay(movie, "new3ds", [(0, 6, sp.KEY_X)], 230, b"Min3DStry factory chain")
    emulator = sp.az.resolve_azahar_bin(args.azahar)
    config, log = sp.az.resolve_azahar_paths(emulator)
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    isolated = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": directory.parents[1].as_posix() + "/"}}
    try:
        config.parent.mkdir(parents=True, exist_ok=True)
        config.write_text(sp.az.patch_qt_config_text((originals[config] or b"").decode("utf-8"), isolated),
                          encoding="utf-8")
        proc, rpc = sp._launch_azahar("new3ds", args.rom, emulator, config, log, movie)
        try:
            wait_for(server_log, server, r"Min3DStry ARM11 has connected", 120)
            sp._wait_for_log(log, proc, r"UPSTREAM_NETWORK_FRAME .*left=73 bottom=20 sprites=1", 120)
            count = len(INTAKE + OUTPUT)
            sp._wait_for_log(log, proc, rf"UPSTREAM_CONVEYOR_TRACE_READY tiles={count}\b", 10)
            previous_frame = 0

            def capture(phase):
                nonlocal previous_frame
                if phase == "cooled":
                    text = log.read_text(encoding="utf-8", errors="replace")
                    previous_frame = max((int(match[1]) for match in TRACE.finditer(text)), default=previous_frame)
                previous_frame = observe_belts(log, proc, phase, previous_frame)
                image = rpc.screenshot(res_scale=1)
                if sp.az.inspect_png(image)["top_distinct_colors"] < 8:
                    raise AssertionError(f"Blank factory-chain screenshot during {phase}")
                (output / f"{phase}.png").write_bytes(image)

            exercise_chain(server, server_log, capture)
            print("UPSTREAM_CRAFTER_CHAIN_PASS model=new3ds sand=visible silicon=visible cooled=empty",
                  flush=True)
        finally:
            rpc.close()
            sp._stop_proc(proc, emulator)
            if log.is_file():
                shutil.copyfile(log, output / "azahar.log")
    finally:
        for path, previous in originals.items():
            if previous is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(previous)


def read_handheld_chain_save(server, log):
    # Load and inspect in one original Java console callback before Logic can advance the save.
    stock_command(
        server, log,
        'js (() => { const file = Packages.arc.files.Fi.get("config/saves/inventory.msav"); '
        'Packages.mindustry.io.SaveIO.load(file); '
        'const store = Vars.world.build(84,22); '
        'if (store.block !== Blocks.container) throw "Original Container was lost"; '
        'const silicon = store.items.get(Items.silicon); '
        'if (silicon < 1) throw "Expected silicon produced inside the handheld save, got " + silicon; '
        'return "STOCK_OFFLINE_CHAIN_READBACK silicon=" + silicon; })()',
        r"STOCK_OFFLINE_CHAIN_READBACK silicon=[1-9]\d*\b",
    )


def verify_offline(args, fixture):
    staging = args.output / "active-fixture"
    server, log = stock_session(args, staging, fixture)
    active = staging / "factory-chain-active.msav"
    try:
        stock_command(
            server, log,
            'js (() => { const starting = Vars.world.build(84,22).items.total(); '
            'if (starting > 0) throw "The starting Container had " + starting + " items"; '
            'Vars.world.build(74,22).configure(Items.scrap); '
            'Vars.world.build(78,21).configure(Items.coal); '
            'Packages.mindustry.io.SaveIO.write(Packages.arc.files.Fi.get("factory-chain-active.msav")); '
            'return "STOCK_OFFLINE_CHAIN_READY"; })()',
            r"\bSTOCK_OFFLINE_CHAIN_READY\b",
        )
    finally:
        stop(server)

    def capture_save(azahar_log, proc, rpc, output):
        sp._wait_for_log(azahar_log, proc, r"UPSTREAM_SP_SAVED ", 220)
        image = rpc.screenshot(res_scale=1)
        if sp.az.inspect_png(image)["top_distinct_colors"] < 8:
            raise AssertionError("Blank screenshot after the offline chain save")
        (output / "stock-chain-after-save.png").write_bytes(image)

    buttons = {156: sp.KEY_SELECT, 171: sp.KEY_START}
    replay(args, "new3ds", active, False, taps={}, buttons=buttons, movie_seconds=190,
           verify_input=capture_save, read_stock=read_handheld_chain_save)
    print("UPSTREAM_CRAFTER_CHAIN_PASS model=new3ds mode=offline stock_save=ok", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--rom", type=Path)
    parser.add_argument("--offline", action="store_true")
    parser.add_argument("--azahar")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16704)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if args.offline and not args.rom:
        parser.error("--offline requires --rom")
    with args.server.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != SERVER_SHA256:
            raise ValueError("Expected the unmodified v160.8 Java server")
    fixture = create_fixture(args)
    if args.offline:
        verify_offline(args, fixture)
        return
    server, log = stock_session(args, args.output / "stock-result", fixture)
    try:
        if args.rom:
            verify_live(args, server, log)
        else:
            exercise_chain(server, log)
    finally:
        stop(server)


if __name__ == "__main__":
    main()
