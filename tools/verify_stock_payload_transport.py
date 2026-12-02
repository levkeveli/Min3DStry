#!/usr/bin/env python3
"""Reopen the port's Erekir payload transport save in the stock Java release."""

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

    with tempfile.TemporaryDirectory(prefix="m3ds-stock-payload-transport-") as temp:
        root = Path(temp)
        shutil.copyfile(args.save, root / "transport.msav")
        script = """
            const Fi = Packages.arc.files.Fi;
            const SaveIO = Packages.mindustry.io.SaveIO;
            const Blocks = Packages.mindustry.content.Blocks;
            const Items = Packages.mindustry.content.Items;
            const Groups = Packages.mindustry.gen.Groups;
            Vars.logic.reset();
            SaveIO.load(Fi.get('transport.msav'));
            const loader = Groups.build.find(b => b.block === Blocks.payloadLoader);
            const unloader = Groups.build.find(b => b.block === Blocks.payloadUnloader);
            const router = Groups.build.find(b => b.block === Blocks.payloadRouter);
            if (loader == null || loader.payload == null
                || loader.payload.build.items.get(Items.tungsten) !== 8)
                throw 'Stock Java lost the loaded payload in the Payload Loader';
            if (unloader == null || unloader.items.get(Items.tungsten) !== 8)
                throw 'Stock Java lost the Payload Unloader storage';
            if (router == null) throw 'Stock Java lost the Payload Router';
            const refabricator = Groups.build.find(b => b.block === Blocks.tankRefabricator);
            if (refabricator == null || refabricator.payload == null
                || refabricator.payload.unit.type !== Packages.mindustry.content.UnitTypes.locus)
                throw 'Stock Java lost the upgraded Locus payload';
            let decons = 0, refunded = 0;
            Groups.build.each(b => {
                if (b.block === Blocks.smallDeconstructor) {
                    decons++;
                    if (b.items.get(Items.tungsten) === 45 && b.items.get(Items.graphite) === 60) refunded++;
                }
            });
            if (decons !== 2 || refunded !== 2)
                throw 'Stock Java lost the routed deconstructor refunds: ' + decons + "," + refunded;
            return 'STOCK_PAYLOAD_TRANSPORT_SAVE_REOPENED';
        """
        stock_console(args.java, args.server, root, " ".join(script.splitlines()),
                      "STOCK_PAYLOAD_TRANSPORT_SAVE_REOPENED")
    print("Stock v160.8 reopened the loaded container, unloader storage and both routed refunds")


if __name__ == "__main__":
    main()
