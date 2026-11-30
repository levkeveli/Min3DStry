"""Verify the stock Erekir assembler readout in both New 3DS game modes."""

import argparse
import hashlib
from pathlib import Path
import re
import time

import verify_upstream_singleplayer as sp
from verify_stock_command_orders import replay
from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command
from verify_upstream_live_net import SERVER_SHA256, stop


SETUP = """
    const rules = Vars.state.rules, team = rules.defaultTeam, world = Vars.world;
    rules.waves = false;
    rules.fog = false;
    team.core().items.clear();
    world.tile(76, 23).setBlock(Blocks.tankAssembler, team, 0);
    world.tile(86, 23).setBlock(Blocks.tankAssembler, team, 0);
    const assembler = world.build(86, 23), module = Blocks.basicAssemblerModule;
    const intake = world.tile(104, 23);
    if (!assembler.moduleFits(module, intake.worldx(), intake.worldy(), 2))
        throw 'Original module placement rules differ at the fixture intake';
    for (let y = 21; y <= 25; y++) for (let x = 102; x <= 106; x++) {
        const tile = world.tile(x, y);
        if (tile.build !== null) throw 'Module footprint overlapped a stock building';
        if (tile.block() !== Blocks.air) tile.setAir();
        if (!tile.floor().hasSurface()) tile.setFloor(Blocks.basalt);
    }
    intake.setBlock(module, team, 2);
    intake.build.findLink();
    return 'ASSEMBLER_INSPECTION_FIXTURE';
"""

READBACK = """
    const stock = Vars.state.rules.defaultTeam;
    const first = Vars.world.build(76, 23), second = Vars.world.build(86, 23);
    if (stock.core().tileX() !== 81 || stock.core().tileY() !== 26
        || first.block !== Blocks.tankAssembler || second.block !== Blocks.tankAssembler
        || first.team !== stock || second.team !== stock
        || first.unit() !== UnitTypes.vanquish || second.unit() !== UnitTypes.conquer
        || second.modules.size !== 1 || second.modules.first().block !== Blocks.basicAssemblerModule)
        throw 'Stock readback differs from the selected assembler plans';
    return 'ASSEMBLER_INSPECTION_STOCK_READBACK';
"""


def console(server, log, script, marker):
    stock_command(server, log, "js (() => { " + " ".join(script.splitlines()) + " })()", marker)


def read_back(server, log):
    console(server, log, READBACK, "ASSEMBLER_INSPECTION_STOCK_READBACK")


def create_fixture(args):
    path = args.output / "stock-fixture"
    server, log = stock_session(args, path)
    try:
        console(server, log, SETUP, "ASSEMBLER_INSPECTION_FIXTURE")
        read_back(server, log)
        stock_command(server, log, "save assembler-inspection", r"Saved to .*assembler-inspection\.msav")
    finally:
        stop(server)
    return path / "config/saves/assembler-inspection.msav"


def capture_readout(log, emulator, rpc, output, tile_x, unit, modules):
    marker = (rf"UPSTREAM_ASSEMBLER_DRAW tile={tile_x},23 unit={unit} modules={modules} icons={modules} "
              rf"y=(\d+)\b")
    response = sp._wait_for_log(log, emulator, marker, 110)
    y = int(re.search(marker, response).group(1))
    # The stock UI arrow is accent-colored and the rest of the row contains original glyphs.
    points = tuple((x, row) for x in range(48, 185) for row in range(y, y + 19))
    # The first assembler's west outline projects to x=160 in the 16 x 12 Glacier viewport.
    # The second assembler's east-facing assembly area is mostly outside the viewport.
    outline = tuple((x, row) for x in range(157, 164) for row in range(18, 230)
                    if not y - 2 <= row < y + 21) if tile_x == 76 else ()
    stock_accent = (255, 211, 127)
    stock_remove = (229, 84, 84)
    deadline = time.monotonic() + 7
    while True:
        frame = rpc.screenshot(res_scale=1)
        pixels = sp.az.inspect_png(frame, (*points, *outline))["samples"]
        accent = sum(pixels[point] == stock_accent for point in points)
        white = sum(min(pixels[point]) >= 235 for point in points)
        dashes = sum(pixels[point] in (stock_accent, stock_remove) for point in outline)
        if accent >= 2 and white >= 5 and (not outline or dashes >= 12):
            (output / f"{unit}.png").write_bytes(frame)
            return
        if time.monotonic() >= deadline:
            (output / f"{unit}.png").write_bytes(frame)
            raise AssertionError(f"{unit} readout pixels: accent={accent} white={white} outline={dashes}")
        time.sleep(0.2)


def verify_selection(log, emulator, rpc, output):
    for tile_x, unit, modules in ((76, "vanquish", 0), (86, "conquer", 1)):
        sp._wait_for_log(log, emulator, rf"UPSTREAM_ASSEMBLER_SELECT block=tank-assembler tile={tile_x},23\b", 110)
        capture_readout(log, emulator, rpc, output, tile_x, unit, modules)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--rom", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--azahar")
    parser.add_argument("--java", default="java")
    parser.add_argument("--port", type=int, default=16714)
    args = parser.parse_args()
    with args.server.open("rb") as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != SERVER_SHA256:
            raise ValueError("Expected the unmodified v160.8 Java server")
    fixture = create_fixture(args)
    for live in (False, True):
        buttons = {0: sp.KEY_X, 135: sp.KEY_START} if live else {121: sp.KEY_SELECT, 135: sp.KEY_START}
        replay(args, "new3ds", fixture, live, taps={66: (88, 184), 96: (248, 184)},
               buttons=buttons, button_durations={135: 5}, movie_seconds=146,
               verify_input=verify_selection, read_stock=read_back)
        print(f"UPSTREAM_ASSEMBLER_INSPECTION_PASS model=new3ds live={live} plans=vanquish,conquer", flush=True)


if __name__ == "__main__":
    main()
