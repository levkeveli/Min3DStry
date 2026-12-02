#!/usr/bin/env python3
"""Reopen the port's Glacier multi-stage crafter save in the stock Java release."""

import argparse
from pathlib import Path
import shutil
import tempfile

from campaign_settings_fixture import stock_console


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java", default="java")
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--save", type=Path, required=True)
    args = parser.parse_args()

    with tempfile.TemporaryDirectory(prefix="m3ds-stock-crafter-chain-") as temp:
        root = Path(temp)
        shutil.copyfile(args.save, root / "crafter-chain.msav")
        script = """
            const Fi = Packages.arc.files.Fi;
            const SaveIO = Packages.mindustry.io.SaveIO;
            const Blocks = Packages.mindustry.content.Blocks;
            const Items = Packages.mindustry.content.Items;
            const Groups = Packages.mindustry.gen.Groups;
            Vars.logic.reset();
            SaveIO.load(Fi.get('crafter-chain.msav'));
            const pulverizer = Vars.world.build(60, 40);
            const smelter = Vars.world.build(62, 40);
            const container = Vars.world.build(66, 40);
            if (pulverizer == null || pulverizer.block.name !== 'pulverizer'
                || smelter == null || smelter.block.name !== 'silicon-smelter'
                || container == null || container.block.name !== 'reinforced-container')
                throw 'Stock Java lost the Pulverizer, Silicon Smelter or Container';
            if (pulverizer.items.get(Items.scrap) !== 0 || smelter.items.get(Items.sand) !== 0)
                throw 'Stock Java found starved sand or scrap left in the chain';
            if (container.items.get(Items.silicon) !== 10)
                throw 'Stock Java lost the stored silicon: ' + container.items.get(Items.silicon);
            const line = [58, 59, 61, 64, 65];
            for (let i = 0; i < line.length; i++) {
                const x = line[i];
                const tile = Vars.world.tile(x, 40);
                if (tile.block() == null || tile.block().name !== 'conveyor')
                    throw 'Stock Java lost the conveyor at ' + x + ',40';
                const belt = Vars.world.build(x, 40);
                if (belt != null && belt.len > 0)
                    throw 'Stock Java found items left on the starved belt at ' + x + ',40';
            }
            return 'STOCK_CRAFTER_CHAIN_SAVE_REOPENED';
        """
        stock_console(args.java, args.server, root, " ".join(script.splitlines()),
                      "STOCK_CRAFTER_CHAIN_SAVE_REOPENED")
    print("Stock v160.8 reopened the starved Pulverizer -> Silicon Smelter -> Container chain")


if __name__ == "__main__":
    main()
