#!/usr/bin/env python3
"""Stage local mod installations and record the original v160.8 loader's inventory."""

import argparse
import hashlib
from pathlib import Path
import struct
import subprocess
import zipfile

from verify_upstream_live_net import SERVER_SHA256


ROOT = Path(__file__).resolve().parents[1]
PROBE = ROOT / "research/upstream-runtime/src/mod-discovery/java/UpstreamLocalModsProbe.java"
EXPECTED_FIXTURE = [
    "UPSTREAM_LOCAL_MOD\tfixture-addon\tFixture Addon\t2.0\tenabled",
    "UPSTREAM_LOCAL_MOD\tfixture-core\t[accent]Core Fixture\t1.2\tenabled",
    "UPSTREAM_LOCAL_MOD\tmissing-dependency\tMissing Dependency\t0\tmissingDependencies",
    "UPSTREAM_LOCAL_MOD\tdisabled-fixture\tDisabled Fixture\t0\tdisabled",
    "UPSTREAM_LOCAL_MOD_ORDER\tfixture-core",
    "UPSTREAM_LOCAL_MOD_ORDER\tfixture-addon",
    "UPSTREAM_LOCAL_MOD_SERIALIZED\tfixture-addon:2.0",
    "UPSTREAM_LOCAL_MOD_SERIALIZED\tfixture-core:1.2",
    "UPSTREAM_LOCAL_MODS_DONE count=4",
]


def stage(directory):
    mods = directory / "mods"
    mods.mkdir(parents=True)
    core = mods / "fixture-core"
    core.mkdir()
    (core / "mod.hjson").write_text(
        'name: Fixture Core\ndisplayName: "[accent]Core Fixture[]"\nversion: 1.2\n', encoding="utf-8"
    )
    with zipfile.ZipFile(mods / "fixture-addon.zip", "w", zipfile.ZIP_DEFLATED) as archive:
        archive.writestr(
            "release/mod.json",
            '{"name":"Fixture Addon","version":"2.0","dependencies":["fixture-core"]}',
        )
    for folder, fields in (
        ("missing", "name: Missing Dependency\ndependencies: [absent-dependency]\n"),
        ("disabled", "name: Disabled Fixture\n"),
    ):
        path = mods / folder
        path.mkdir()
        (path / "mod.hjson").write_text(fields, encoding="utf-8")
    (mods / "fixture-invalid.zip").write_bytes(b"invalid ZIP")
    (mods / "ignored.txt").write_text("Not a mod package.", encoding="utf-8")

    # Arc Settings writes one UTF key followed by the boolean type and value.
    key = b"mod-disabled-fixture-enabled"
    (directory / "settings.bin").write_bytes(struct.pack(">iH", 1, len(key)) + key + b"\0\0")


def capture_stock(java, server, directory):
    process = subprocess.run(
        [java, "-cp", str(server), str(PROBE), str(directory)],
        text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
    )
    lines = [line for line in process.stdout.splitlines() if line.startswith("UPSTREAM_LOCAL_MOD")]
    if process.returncode or not lines or not lines[-1].startswith("UPSTREAM_LOCAL_MODS_DONE count="):
        raise AssertionError(f"Stock discovery did not finish:\n{process.stdout}")
    return lines


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    with args.server.open("rb") as source:
        if hashlib.file_digest(source, "sha256").hexdigest() != SERVER_SHA256:
            raise ValueError("Expected the unmodified v160.8 Java server")
    fixture = args.output / "fixture"
    empty = args.output / "empty"
    stage(fixture)
    empty.mkdir()
    stock = capture_stock(args.java, args.server, fixture)
    if stock != EXPECTED_FIXTURE:
        raise AssertionError("Unexpected stock inventory:\n" + "\n".join(stock))
    stock_empty = capture_stock(args.java, args.server, empty)
    if stock_empty != ["UPSTREAM_LOCAL_MODS_DONE count=0"]:
        raise AssertionError(f"Unexpected empty inventory: {stock_empty}")
    (args.output / "stock-inventory.txt").write_text("\n".join(stock) + "\n", encoding="utf-8")
    print("\n".join(stock))


if __name__ == "__main__":
    main()
