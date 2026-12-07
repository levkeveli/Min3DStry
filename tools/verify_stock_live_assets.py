#!/usr/bin/env python3
"""Check the stock server asset stream on a New 3DS Azahar join."""

import argparse
import hashlib
from pathlib import Path
import re
import shutil
import socket
import subprocess
import tempfile

from stock_embedded_map_assets import main as stock_embedded_fixture
from verify_stock_live_rotation import prepare_emulator, server_command
from verify_upstream_live_net import SERVER_SHA256, stop, wait_for, write_controls_replay

WORLD = r"UPSTREAM_LIVE_NET_WORLD join=1 map=\S+ bytes=\d+"
REQUIRE = r"UPSTREAM_LIVE_ASSET_REQUIRE total=(\d+) missing=(\d+) cached=(\d+)"
RECEIVED = r"UPSTREAM_LIVE_ASSETS received=(\d+) bytes=(\d+) hash=ok"


def build_fixture(java, server, bundle, target):
    """Write the stock save with embedded assets through the pinned server."""
    stock_embedded_fixture([
        "--java", java,
        "--server", str(server), "--directory", str(target), "--stock-bundle", str(bundle),
    ])


def verify_assets(args, output):
    output.mkdir(parents=True, exist_ok=True)
    with socket.socket() as reserve:
        reserve.bind(("127.0.0.1", 0))
        port = reserve.getsockname()[1]
    server_log = output / "server.log"
    client_log = output / "client.log"
    with tempfile.TemporaryDirectory(prefix="m3ds-live-assets-") as work, server_log.open("wb") as terminal:
        root = Path(work)
        fixture = root / "fixture"
        build_fixture(args.java, args.server, args.stock_bundle, fixture)
        maps = root / "config" / "maps"
        maps.mkdir(parents=True)
        # Upstream names custom maps by file stem, so the fixture must keep the stock name
        # it was saved with (Glacier) or the server would host the built-in map instead.
        shutil.copyfile(fixture / "embedded.msav", maps / "Glacier.msav")
        movie = root / "join.ctm"
        write_controls_replay(movie, model="new3ds", unified_boot=True, stationary=True)
        server = subprocess.Popen([args.java, "-jar", str(args.server)], cwd=root, stdin=subprocess.PIPE,
                                  stdout=terminal, stderr=subprocess.STDOUT, text=True)
        try:
            wait_for(server_log, server, r"Server loaded\.", 30)
            # The fixture keeps the stock map name, so the server lists it as Glacier with
            # its embedded image and bundle assets attached.
            server_command(server, f"config port {port}\nhost Glacier survival")
            wait_for(server_log, server, rf"Opened a server on port {port}\.", 25)
            with prepare_emulator(root, port, args.terrain_atlas, args.portable_profile) as (log, env):
                client = subprocess.Popen([str(args.azahar), "-p", str(movie), str(args.rom)],
                                          stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, env=env)
                try:
                    wait_for(log, client, WORLD, args.timeout)
                    required = wait_for(log, client, REQUIRE, args.timeout)
                    total, missing, cached = (int(value) for value in re.findall(REQUIRE, required)[-1])
                    if total < 1 or missing != total or cached != 0:
                        raise RuntimeError(f"Expected an uncached stock asset request, got {total}/{missing}/{cached}")
                    received = wait_for(log, client, RECEIVED, args.timeout)
                    count, size = (int(value) for value in re.findall(RECEIVED, received)[-1])
                    if count != total or size < 1:
                        raise RuntimeError(f"Asset stream returned {count} assets for {total} requested")
                finally:
                    stop(client, str(args.azahar))
                    shutil.copyfile(log, client_log)
        finally:
            stop(server)
    print(f"UPSTREAM_LIVE_ASSETS_CHECK required={total} received={count} bytes={size} hash=ok",
          flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("rom", "server", "terrain-atlas", "azahar", "output", "stock-bundle"):
        parser.add_argument("--" + name, type=lambda value: Path(value).resolve(), required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--portable-profile", type=Path, help="Azahar portable user directory")
    parser.add_argument("--timeout", type=float, default=160)
    args = parser.parse_args()
    with args.server.open("rb") as archive:
        if hashlib.file_digest(archive, "sha256").hexdigest() != SERVER_SHA256:
            parser.error("Expected the official v160.8 server-release.jar")
    verify_assets(args, args.output)


if __name__ == "__main__":
    main()
