#!/usr/bin/env python3
"""Stage a declarative content graph and record the pinned Java registry."""

import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import zipfile

from verify_stock_local_mod_discovery import SERVER_SHA256, capture_arm11_log, stage


ROOT = Path(__file__).resolve().parents[1]
PROBE = ROOT / "research/upstream-runtime/src/mod-content/java/UpstreamLocalModContentProbe.java"
STOCK_IDS = "UPSTREAM_MOD_CONTENT_STOCK_IDS unchanged=true hash="
EMPTY = "UPSTREAM_MOD_CONTENT_DONE empty=true"
INSTALLED = "UPSTREAM_MOD_CONTENT_DONE inactive=skipped invalid=rejected"
CONTENT_LINE = re.compile(r"\b(UPSTREAM_MOD_CONTENT_[^\r\n]*)")


def write_content(path, text):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")


def stage_content(directory):
    stage(directory)
    mods = directory / "mods"
    core = mods / "fixture-core/content"
    write_content(core / "items/ore.hjson", "name: Fixture Ore\nhardness: 3\nflammability: 0.25\n")
    write_content(core / "liquids/solvent.hjson", "name: Fixture Solvent\nviscosity: 0.42\n")
    refiner = {
        "type": "GenericCrafter",
        "name": "Fixture Refiner",
        "size": 2,
        "craftTime": 45,
        "category": "crafting",
        "requirements": ["copper/8"],
        "consumes": {"items": ["copper/2", "fixture-core-ore/3"]},
        "outputItem": "alloy/4",
        "outputLiquid": "fixture-core-solvent/0.15",
    }
    with zipfile.ZipFile(mods / "fixture-addon.zip", "a", zipfile.ZIP_DEFLATED) as archive:
        archive.writestr("release/content/items/alloy.json", '{"name":"Fixture Alloy","cost":1.75}')
        archive.writestr("release/content/blocks/refiner.json", json.dumps(refiner))
    for mod in ("missing", "disabled"):
        write_content(mods / mod / "content/items/ignored.json", '{"name":"Must not load"}')
    write_content(mods / "broken/mod.json", '{"name":"Broken Fixture"}')
    write_content(mods / "broken/content/items/invalid.json", '{"name": }')


def capture_stock(java, server, directory, expected_done):
    process = subprocess.run(
        [java, "-cp", str(server), str(PROBE), str(directory)],
        text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=45,
    )
    lines = [line for line in process.stdout.splitlines() if line.startswith("UPSTREAM_MOD_CONTENT_")]
    if process.returncode or not lines or not lines[0].startswith(STOCK_IDS) or lines[-1] != expected_done:
        raise AssertionError(f"Stock content fixture did not finish:\n{process.stdout}")
    return lines


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--rom", type=Path)
    parser.add_argument("--azahar")
    args = parser.parse_args()
    with args.server.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != SERVER_SHA256:
            raise ValueError("Expected the unmodified v160.8 Java server")
    fixture = args.output / "fixture"
    empty = args.output / "empty"
    stage_content(fixture)
    empty.mkdir()
    stock = capture_stock(args.java, args.server, fixture, INSTALLED)
    stock_empty = capture_stock(args.java, args.server, empty, EMPTY)
    if stock[0] != stock_empty[0]:
        raise AssertionError("The stock IDs changed between installed and empty mods")
    (args.output / "stock-content.txt").write_text("\n".join(stock) + "\n", encoding="utf-8")
    (args.output / "stock-empty.txt").write_text("\n".join(stock_empty) + "\n", encoding="utf-8")
    print("\n".join(stock))
    if args.rom:
        done = r"UPSTREAM_MOD_CONTENT_(?:DONE (?:empty=true|inactive=skipped invalid=rejected)|ERROR [^\r\n]+)"
        for name, directory, expected in (("installed", fixture, stock), ("empty", empty, stock_empty)):
            text = capture_arm11_log(args.rom, args.azahar, directory, args.output / name, "mod-content-probe", done)
            actual = CONTENT_LINE.findall(text)
            if actual != expected:
                raise AssertionError(f"ARM11 {name} content registry differs:\n" + "\n".join(actual))
        print("UPSTREAM_MOD_CONTENT_PASS new3ds installed=stock empty=stock")


if __name__ == "__main__":
    main()
