#!/usr/bin/env python3
"""Check stock server map rotation in New 3DS Azahar."""

import argparse
import hashlib
import os
from pathlib import Path
import re
import shutil
import socket
import subprocess
import tempfile
import zipfile
from contextlib import contextmanager

from capture_stock_rotating_server import ROTATE
from stock_embedded_map_assets import capture_map_sprite
from verify_azahar import AzaharRpcClient, patch_qt_config_text
from verify_upstream_live_net import SERVER_SHA256, stop, wait_for, write_controls_replay


INITIAL = r"UPSTREAM_LIVE_NET_WORLD join=1 map=Glacier bytes=\d+"
REPLACEMENT = r"UPSTREAM_LIVE_WORLD_RELOAD map=Ancient Caldera player=(\d+) bytes=\d+ wave=1\b"


def server_command(server, command):
    server.stdin.write(command + "\n")
    server.stdin.flush()


@contextmanager
def prepare_emulator(root, port, atlas, portable_profile):
    if portable_profile is None:
        config = root / "config-home" / "azahar-emu" / "qt-config.ini"
        log = root / "data-home" / "azahar-emu" / "log" / "azahar_log.txt"
    else:
        config = portable_profile / "config/qt-config.ini"
        log = portable_profile / "log/azahar_log.txt"
    sd = root / "virtual-sd"
    data = sd / "3ds/min3dstry"
    for directory in (config.parent, log.parent, data):
        directory.mkdir(parents=True, exist_ok=True)
    (data / "player-name.txt").write_text("Rotation ARM11\n", encoding="utf-8")
    (data / "server-endpoint.txt").write_text(f"127.0.0.1 {port} controls\n", encoding="ascii")
    shutil.copyfile(atlas, data / "sprites.aatls")
    originals = {file: file.read_bytes() if file.is_file() else None for file in (config, log)}
    initial = (originals[config] or b"").decode("utf-8")
    try:
        config.write_text(patch_qt_config_text(initial, {
            "Data Storage": {"use_custom_storage": "true", "use_virtual_sd": "true", "sdmc_directory": sd.as_posix() + "/"},
            "Miscellaneous": {"log_filter": "*:Info Debug.Emulated:Debug Movie:Critical", "check_for_update_on_start": "false"},
            "Debugging": {"instant_debug_log": "true", "enable_rpc_server": "true"},
            "UI": {"firstStart": "false", "confirmClose": "false", "pause_when_in_background": "false"},
            "Renderer": {"graphics_api": "2"},
            "System": {"is_new_3ds": "true"},
            "Layout": {"layout_option": "0", "swap_screen": "false", "upright_screen": "false"},
        }), encoding="utf-8")
        log.write_text("", encoding="utf-8")
        env = dict(os.environ, XDG_CONFIG_HOME=str(root / "config-home"),
                   XDG_DATA_HOME=str(root / "data-home"))
        yield log, env
    finally:
        for file, data in originals.items():
            if data is None:
                file.unlink(missing_ok=True)
            else:
                file.write_bytes(data)


def verify_rotation(args, output):
    model, emulator = "new3ds", args.azahar
    output.mkdir(parents=True, exist_ok=True)
    with socket.socket() as reserve:
        reserve.bind(("127.0.0.1", 0))
        port = reserve.getsockname()[1]
    server_log = output / "server.log"
    client_log = output / "client.log"
    with tempfile.TemporaryDirectory(prefix="m3ds-live-rotation-") as work, server_log.open("wb") as terminal:
        root = Path(work)
        with zipfile.ZipFile(args.server) as release:
            (root / "next.msav").write_bytes(release.read("maps/default/caldera.msav"))
        if args.sprite_map is not None:
            maps = root / "config/maps"
            maps.mkdir(parents=True)
            shutil.copyfile(args.sprite_map, maps / "Glacier.msav")
        movie = root / "join.ctm"
        write_controls_replay(movie, model=model, unified_boot=True, stationary=True)
        server = subprocess.Popen([args.java, "-jar", str(args.server)], cwd=root, stdin=subprocess.PIPE,
                                  stdout=terminal, stderr=subprocess.STDOUT, text=True)
        try:
            wait_for(server_log, server, r"Server loaded\.", 30)
            server_command(server, f"config port {port}\nhost Glacier survival")
            wait_for(server_log, server, rf"Opened a server on port {port}\.", 25)
            with prepare_emulator(root, port, args.terrain_atlas, args.portable_profile) as (log, env):
                client = subprocess.Popen([str(emulator), "-p", str(movie), str(args.rom)],
                                          stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, env=env)
                rpc = AzaharRpcClient() if args.sprite_map is not None else None
                try:
                    wait_for(log, client, INITIAL, args.timeout)
                    wait_for(log, client, r"UPSTREAM_LIVE_CONTROLS_READY unit=\d+", args.timeout)
                    if rpc is not None:
                        wait_for(log, client, r"UPSTREAM_LINKED_WORLD_PRESENT factor=1\.0\b", args.timeout)
                        capture_map_sprite(rpc, output / "map-sprite-live.png")
                    wait_for(server_log, server, r"Rotation ARM11.*has connected", 20)
                    server_command(server,
                        'js var rotationPlayer = Groups.player.first(), rotationConnection = rotationPlayer.con; '
                        'var rotationSnapshot = rotationConnection.lastReceivedClientSnapshot; '
                        '"ROTATION_ORIGINAL player=" + rotationPlayer.id;')
                    before = wait_for(server_log, server, r"ROTATION_ORIGINAL player=\d+", 10)
                    player = int(re.search(r"ROTATION_ORIGINAL player=(\d+)", before)[1])
                    server_command(server, "js Call.updateGameOver(Vars.state.rules.waveTeam)")
                    wait_for(log, client, r"UPSTREAM_LIVE_ROUND winner=\d+ won=false wave=1\b", args.timeout)
                    server.stdin.write(ROTATE)
                    server.stdin.flush()
                    after = wait_for(log, client, REPLACEMENT, args.timeout)
                    if int(re.search(REPLACEMENT, after)[1]) != player:
                        raise RuntimeError(f"{model}: replacement map used a different server player ID")
                    server_command(server, "runwave")
                    # Ignore any wave 2 event recorded before the map changed.
                    wait_for(log, client, REPLACEMENT + r"[\s\S]*UPSTREAM_LIVE_CONTROLS_STATE wave=2\b", args.timeout)
                    server_command(server,
                        'js var rotated = Groups.player.first(); '
                        'if (rotated == null || rotated !== rotationPlayer || rotated.con !== rotationConnection '
                        '|| rotated.con.lastReceivedClientSnapshot <= rotationSnapshot '
                        '|| String(Vars.state.map.name()) !== "Ancient Caldera") '
                        'throw "The player, transport, or continuing input snapshots were lost"; '
                        '"ROTATION_CONTINUED player=" + rotated.id;')
                    wait_for(server_log, server, rf"ROTATION_CONTINUED player={player}\b", 10)
                    if rpc is not None:
                        capture_map_sprite(rpc, output / "map-sprite-rotated.png", present=False)
                finally:
                    if rpc is not None:
                        rpc.close()
                    stop(client, str(emulator))
                    shutil.copyfile(log, client_log)
        finally:
            stop(server)
    print(f"{model}: Glacier to Ancient Caldera, same player {player}, wave 2 and continuing input confirmed")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("rom", "server", "terrain-atlas", "azahar", "output"):
        parser.add_argument("--" + name, type=lambda value: Path(value).resolve(), required=True)
    parser.add_argument("--portable-profile", type=Path, help="Azahar portable user directory")
    parser.add_argument("--sprite-map", type=Path, help="Glacier fixture containing the embedded Router sprite")
    parser.add_argument("--java", default="java")
    parser.add_argument("--timeout", type=float, default=160)
    args = parser.parse_args()
    with args.server.open("rb") as archive:
        if hashlib.file_digest(archive, "sha256").hexdigest() != SERVER_SHA256:
            parser.error("Expected the official v160.8 server-release.jar")
    verify_rotation(args, args.output)


if __name__ == "__main__":
    main()
