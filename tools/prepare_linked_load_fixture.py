#!/usr/bin/env python3
"""Prepare and reopen a high-load linked World fixture with stock Mindustry v160.8."""

import argparse
import hashlib
from pathlib import Path
import time

from verify_stock_inventory_transfer import stock_session
from verify_upstream_factory_plans import stock_command
from verify_upstream_live_net import stop


STAGE = """
    const rules = Vars.state.rules, team = rules.defaultTeam, enemy = rules.waveTeam;
    rules.teams.get(enemy).unitDamageMultiplier = 0.05;
    rules.teams.get(team).blockHealthMultiplier = 30;
    rules.dropZoneRadius = 16;
    rules.waitEnemies = false;
    const core = team.core(), cx = core.tileX(), cy = core.tileY();
    const at = (x, y) => Vars.world.tile(cx + x, cy + y);
    const install = (x, y, block) => at(x, y).setBlock(block, team, 0);
    for (let y = -20; y <= 24; y++) for (let x = -27; x <= 27; x++) {
        if (Math.abs(x) <= 2 && Math.abs(y) <= 2) continue;
        const tile = at(x, y);
        tile.setBlock(Blocks.air);
        tile.setFloor(Blocks.stone);
        tile.setOverlay(Blocks.air);
    }
    for (let y = 4; y <= 24; y += 2) {
        install(-25, y, Blocks.itemSource);
        at(-25, y).build.configureAny(Items.copper);
        for (let x = -24; x <= 24; x++) install(x, y, Blocks.conveyor);
        install(25, y, Blocks.itemVoid);
        for (let x = -24; x <= 24; x++) {
            at(x, y).build.handleItem(at(x - 1, y).build, Items.copper);
        }
    }
    for (let x = -14; x <= 14; x += 2) {
        install(x, -6, Blocks.duo);
        install(x, -5, Blocks.itemSource);
        const feeder = at(x, -5).build, turret = at(x, -6).build;
        feeder.configureAny(Items.copper);
        for (let i = 0; i < 4; i++) turret.handleItem(feeder, Items.copper);
    }
    rules.spawns.clear();
    for (let x = -12; x <= 12; x += 8) {
        const tile = at(x, -18);
        tile.setOverlay(Blocks.spawn);
        const group = new Packages.mindustry.game.SpawnGroup(UnitTypes.dagger);
        group.spawn = tile.pos();
        group.unitAmount = 12;
        group.max = 12;
        rules.spawns.add(group);
        for (let i = 0; i < 12; i++) {
            UnitTypes.dagger.spawn(enemy, tile.worldx() + (i % 4) * 6, tile.worldy() + Math.floor(i / 4) * 6);
        }
    }
    Vars.spawner.reset();
    rules.waves = true;
    rules.waveTimer = true;
    rules.waveSpacing = 480;
    Vars.state.wavetime = 480;
    return "STOCK_LINKED_LOAD_STAGED";
"""

CHECK = """
    const rules = Vars.state.rules, core = rules.defaultTeam.core();
    const cx = core.tileX(), cy = core.tileY(), at = (x, y) => Vars.world.tile(cx + x, cy + y);
    let belts = 0, turrets = 0;
    for (let y = 4; y <= 24; y += 2) for (let x = -24; x <= 24; x++) {
        const tile = at(x, y);
        if (tile.block() === Blocks.conveyor && tile.build.items.get(Items.copper) > 0) belts++;
    }
    for (let x = -14; x <= 14; x += 2) {
        const tile = at(x, -6);
        if (tile.block() === Blocks.duo && at(x, -5).build.config() === Items.copper) turrets++;
    }
    const enemies = Groups.unit.count(boolf(unit => unit.team === rules.waveTeam && unit.type === UnitTypes.dagger));
    if (belts < 400 || turrets !== 15 || enemies < 24 || !rules.waves || !rules.waveTimer ||
        rules.spawns.size !== 4 || rules.waveSpacing !== 480 || rules.waitEnemies)
        throw new Error("Stock fixture state differs: belts=" + belts + " turrets=" + turrets + " enemies=" + enemies);
    return "STOCK_LINKED_LOAD_REOPENED belts=" + belts + " turrets=" + turrets + " enemies=" + enemies;
"""

SUSTAINED = """
    const rules = Vars.state.rules;
    const enemies = Groups.unit.count(boolf(unit => unit.team === rules.waveTeam));
    const belts = Groups.build.count(boolf(build => build.block === Blocks.conveyor && build.len > 0));
    const turrets = Groups.build.count(boolf(build => build.block === Blocks.duo));
    const shots = Groups.bullet.count(boolf(b => b.owner !== null && b.owner.block === Blocks.duo));
    if (Vars.state.wave < 2 || enemies < 24 || belts < 400 || turrets !== 15 || shots === 0)
        throw new Error("Fixture lost load: wave=" + Vars.state.wave + " enemies=" + enemies
            + " belts=" + belts + " turrets=" + turrets + " shots=" + shots);
    return "STOCK_LINKED_LOAD_SUSTAINED wave=" + Vars.state.wave + " enemies=" + enemies
        + " belts=" + belts + " turrets=" + turrets + " shots=" + shots;
"""

def run_script(server, log, script, expected):
    stock_command(server, log, "js (() => { " + " ".join(script.splitlines()) + " })()", expected)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True, help="Unmodified v160.8 server JAR")
    parser.add_argument("--java", default="java")
    parser.add_argument("--output", type=Path, required=True, help="New directory for the fixture and logs")
    parser.add_argument("--port", type=int, default=16721)
    args = parser.parse_args()
    args.output.mkdir(parents=True)

    server, log = stock_session(args, args.output / "prepare")
    try:
        run_script(server, log, STAGE, r"STOCK_LINKED_LOAD_STAGED")
        stock_command(server, log, "save linked-load", r"Saved to .*linked-load\.msav")
    finally:
        stop(server)

    save = args.output / "prepare/config/saves/linked-load.msav"
    server, log = stock_session(args, args.output / "reopen", save)
    try:
        run_script(server, log, CHECK, r"STOCK_LINKED_LOAD_REOPENED")
        # Allow two later stock waves to run, then check concurrent combat and item flow.
        time.sleep(18)
        run_script(server, log, SUSTAINED, r"STOCK_LINKED_LOAD_SUSTAINED")
    finally:
        stop(server)
    result = args.output / "linked-load.msav"
    data = save.read_bytes()
    result.write_bytes(data)
    print(f"{result.resolve()} SHA-256 {hashlib.sha256(data).hexdigest()}", flush=True)


if __name__ == "__main__":
    main()
