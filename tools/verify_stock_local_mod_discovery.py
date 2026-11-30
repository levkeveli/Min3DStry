#!/usr/bin/env python3
"""Compare local mod discovery with the original v160.8 loader."""

import argparse
import hashlib
from pathlib import Path
import re
import shutil
import struct
import subprocess
import zipfile

import verify_upstream_singleplayer as sp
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
INVENTORY_LINE = re.compile(r"\b(UPSTREAM_LOCAL_MOD[^\r\n]*)")


def stage(directory):
    mods = directory / "mods"
    mods.mkdir(parents=True)
    core = mods / "fixture-core"
    core.mkdir()
    (core / "mod.hjson").write_text(
        'name: Fixture Core\ndisplayName: "[accent]Core Fixture[]"\nversion: 1.2\nminGameVersion: 160.8\n', encoding="utf-8"
    )
    with zipfile.ZipFile(mods / "fixture-addon.zip", "w", zipfile.ZIP_DEFLATED) as archive:
        archive.writestr(
            "release/mod.json",
            '{"name":"Fixture Addon","version":"2.0","minGameVersion":"160.8","dependencies":["fixture-core"]}',
        )
    for folder, fields in (
        ("missing", "name: Missing Dependency\nminGameVersion: 160.8\ndependencies: [absent-dependency]\n"),
        ("disabled", "name: Disabled Fixture\nminGameVersion: 160.8\n"),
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


def capture_arm11_log(rom, azahar, directory, output, probe, done):
    sd = (output / "sdmc").resolve()
    shutil.copytree(directory, sd / "3ds/min3dstry" / probe)
    emulator = sp.az.resolve_azahar_bin(azahar)
    config, log = sp.az.resolve_azahar_paths(emulator)
    originals = {path: path.read_bytes() if path.is_file() else None for path in (config, log)}
    try:
        overrides = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
        config.parent.mkdir(parents=True, exist_ok=True)
        config.write_text(sp.az.patch_qt_config_text((originals[config] or b"").decode(), overrides), encoding="utf-8")
        process, rpc = sp._launch_azahar("new3ds", rom, emulator, config, log)
        try:
            sp._wait_for_log(log, process, r"UPSTREAM_MEMORY appHeap=\d+", 30)
            text = sp._wait_for_log(log, process, done, 45)
            (output / "new3ds-console.png").write_bytes(rpc.screenshot(res_scale=1))
            return text
        finally:
            rpc.close()
            sp._stop_proc(process, emulator)
            if log.is_file():
                shutil.copyfile(log, output / "new3ds.log")
    finally:
        for path, original in originals.items():
            if original is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(original)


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
    if args.rom:
        for name, directory, expected in (("installed", fixture, stock), ("empty", empty, stock_empty)):
            text = capture_arm11_log(args.rom, args.azahar, directory, args.output / name,
                                     "mod-discovery-probe", r"UPSTREAM_LOCAL_MODS_DONE count=\d+")
            actual = INVENTORY_LINE.findall(text)
            if actual != expected:
                raise AssertionError(f"ARM11 {name} inventory differs:\n" + "\n".join(actual))
        print("UPSTREAM_LOCAL_MODS_PASS new3ds installed=stock empty=stock")


if __name__ == "__main__":
    main()
