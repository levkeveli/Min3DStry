#!/usr/bin/env python3
"""Capture the variant-B HUD comparison scenes on New 3DS Azahar.

Boots the unified v160.8 ROM in Azahar 2126.2 New 3DS mode and records the five
comparison scenes as 400x480 dual-screen PNGs plus RPC perf stats (frame
timings) for each: title, Ground Zero idle, build catalog selection, pause menu
and a stock v160.8 server join. Writes a JSON report next to the PNGs.

Example:
    xvfb-run -a python3 tools/verify_hud_variant_b.py \
        --rom build/variant-b-arm11/upstream-probe.3dsx \
        --server /path/to/server-release.jar \
        --output-dir docs/rendering/evidence/hud-variant-b --model new3ds
"""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import socket
import struct
import subprocess
import sys
import tempfile
import time
from pathlib import Path
from typing import Any, Callable

sys.path.insert(0, str(Path(__file__).resolve().parent))
import verify_azahar as az  # noqa: E402

CTM_REVISION = bytes.fromhex("219d743a1e698101fe1ab8bef43e6563126567308f3a".replace("3a", "3a"))[:20]
CTM_REVISION = bytes.fromhex("219d743a1e698101fe1ab8bef43e6563126c3c27")
CTM_SAMPLES_PER_SECOND = 234

KEY_A = 1 << 0
KEY_B = 1 << 1
KEY_SELECT = 1 << 2
KEY_START = 1 << 3
KEY_DOWN = 1 << 7
KEY_X = 1 << 10

SCENES = ("title", "ground-zero-idle", "build-catalog", "build-selected", "pause", "server-join")


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def write_ctm(path: Path, seconds: int, buttons_at: list[tuple[int, int]],
              taps: list[tuple[int, tuple[int, int]]], hold_x_start: bool = False) -> None:
    """Write an Azahar 2126.2 CTM movie; seconds/buttons are wall-clock seconds."""
    frames = seconds * CTM_SAMPLES_PER_SECOND
    header = struct.pack(
        "<4sQ20sQQ32sIQq156x",
        b"CTM\x1b", 0, CTM_REVISION, 1780000000, 0x4D334453,
        b"Min3DStry HUD variant B capture", 0, frames, 0,
    )
    touch_idle = struct.pack("<B6x", 1)
    with path.open("wb") as movie:
        movie.write(header)
        for frame in range(frames):
            sec = frame // CTM_SAMPLES_PER_SECOND
            buttons = next((mask for start, mask in buttons_at if start <= sec < start + 2), 0)
            if hold_x_start and sec < 6:
                buttons |= KEY_X
            point = next((pt for start, pt in taps if start <= sec < start + 2), None)
            pad = struct.pack("<BHhh", 0, buttons, 0, 0)
            if point:
                touch = struct.pack("<BHHBx", 1, *point, 1)
                movie.write(touch * 2)
            elif buttons:
                movie.write(pad * 2)
            else:
                movie.write(pad + touch_idle)


def launch_azahar(rom: Path, azahar_bin: str, config: Path, log: Path,
                  replay: Path | None = None) -> tuple[subprocess.Popen[bytes], az.AzaharRpcClient]:
    overrides = {
        "Miscellaneous": {
            "log_filter": "*:Info Debug.Emulated:Debug Movie:Critical",
            "check_for_update_on_start": "false",
        },
        "Debugging": {"enable_rpc_server": "true", "instant_debug_log": "true"},
        "UI": {"firstStart": "false", "confirmClose": "false", "pause_when_in_background": "false"},
        "System": {"is_new_3ds": "true"},
        "Renderer": {"graphics_api": "2"},
        "Data Storage": {"use_virtual_sd": "true"},
        "Layout": {"layout_option": "0", "swap_screen": "false", "upright_screen": "false", "render_3d": "0"},
    }
    original = config.read_text(encoding="utf-8") if config.exists() else ""
    config.parent.mkdir(parents=True, exist_ok=True)
    config.write_text(az.patch_qt_config_text(original, overrides), encoding="utf-8")
    log.parent.mkdir(parents=True, exist_ok=True)
    log.write_text("", encoding="utf-8")
    cmd = [azahar_bin]
    if replay is not None:
        cmd += ["-p", az.to_azahar_cli_path(replay, azahar_bin)]
    cmd.append(az.to_azahar_cli_path(rom, azahar_bin))
    proc = subprocess.Popen(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    return proc, az.AzaharRpcClient(timeout=2.0, retries=2)


def stop_proc(proc: subprocess.Popen[bytes], azahar_bin: str = "") -> None:
    if az._is_flatpak_azahar(azahar_bin) and shutil.which("flatpak"):
        subprocess.run(["flatpak", "kill", "org.azahar_emu.Azahar"],
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=False)
    if proc.poll() is None:
        proc.terminate()
        try:
            proc.wait(timeout=10)
        except subprocess.TimeoutExpired:
            proc.kill()
            proc.wait(timeout=5)
    deadline = time.monotonic() + 5.0
    while time.monotonic() < deadline:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as probe:
            try:
                probe.bind(("127.0.0.1", az.AZAHAR_RPC_PORT))
                return
            except OSError:
                time.sleep(0.1)


def wait_for_log(log: Path, proc: subprocess.Popen[bytes], pattern: str, timeout: float) -> str:
    deadline = time.monotonic() + timeout
    text = ""
    while time.monotonic() < deadline:
        if log.exists():
            text = log.read_text(encoding="utf-8", errors="replace")
            if re.search(pattern, text):
                return text
            if "managed-heap-exhausted" in text or "UPSTREAM_SP_ERROR " in text:
                raise RuntimeError(f"ARM11 failure waiting for {pattern}:\n{text[-2500:]}")
        if proc.poll() is not None:
            text = log.read_text(encoding="utf-8", errors="replace") if log.exists() else text
            raise RuntimeError(f"Azahar exited early ({proc.returncode}) waiting for {pattern}:\n{text[-2500:]}")
        time.sleep(0.1)
    raise TimeoutError(f"Timed out waiting for {pattern}:\n{text[-2500:]}")


def sample_perf(rpc: az.AzaharRpcClient, windows: int = 3, seconds: float = 3.0) -> dict[str, Any]:
    """Collect Azahar RPC perf stats over a few windows; returns frame timings."""
    rpc.perf_stats(reset=True)
    samples = []
    for _ in range(windows):
        time.sleep(seconds)
        stats = rpc.perf_stats(reset=True) or {}
        samples.append({k: stats.get(k) for k in az.PERF_STATS_FIELDS})
    fps = [s["game_fps"] for s in samples if s.get("game_fps")]
    avg_fps = sum(fps) / len(fps) if fps else 0.0
    return {
        "samples": samples,
        "avg_game_fps": round(avg_fps, 3),
        "avg_frame_ms": round(1000.0 / avg_fps, 3) if avg_fps else None,
        "min_game_fps": min(fps) if fps else None,
        "max_game_fps": max(fps) if fps else None,
    }


def screenshot(rpc: az.AzaharRpcClient, destination: Path) -> None:
    shot = rpc.screenshot()
    info = az.inspect_png(shot)
    if (info["width"], info["height"]) != (400, 480):
        raise AssertionError(f"Unexpected screenshot layout: {info['width']}x{info['height']}")
    destination.write_bytes(shot)


def start_stock_server(server_jar: Path, port: int, log_path: Path, java: str = "java") -> subprocess.Popen:
    log_path.parent.mkdir(parents=True, exist_ok=True)
    work = tempfile.mkdtemp(prefix="min3dstry-variant-b-server-")
    terminal = log_path.open("wb")
    server = subprocess.Popen(
        [java, "-jar", str(server_jar)], cwd=work, stdin=subprocess.PIPE,
        stdout=terminal, stderr=subprocess.STDOUT, text=True,
    )
    server.stdin.write(f"config port {port}\nhost Glacier survival\n")
    server.stdin.flush()
    ansi = re.compile(r"\x1b\[[0-9;]*m")
    deadline = time.monotonic() + 30
    while time.monotonic() < deadline:
        if log_path.exists():
            plain = ansi.sub("", log_path.read_text(errors="replace"))
            if re.search(rf"Opened a server on port {port}\.", plain):
                return server
        if server.poll() is not None:
            raise RuntimeError(f"Stock server exited early: {log_path.read_text(errors='replace')[-2000:]}")
        time.sleep(0.2)
    raise TimeoutError(f"Stock server did not open port {port}")


def virtual_sd(log_path: Path) -> Path:
    return log_path.parent.parent / "sdmc"


def run_offline_scenes(rom: Path, azahar_bin: str, config: Path, log: Path, out: Path,
                       timeout: float) -> dict[str, Any]:
    """Boot 1: title. Boot 2: Ground Zero idle, build selection, pause."""
    scenes: dict[str, Any] = {}
    startup = virtual_sd(log) / "3ds/min3dstry/startup.txt"

    # Boot 1: unified title screen (no startup.txt).
    if startup.exists():
        startup.unlink()
    proc, rpc = launch_azahar(rom, azahar_bin, config, log)
    try:
        boot_log = wait_for_log(log, proc, r"UPSTREAM_BOOT mode=title\b", timeout)
        time.sleep(8)
        scenes["title"] = {
            "png": str(out / "new3ds-title.png"),
            "perf": sample_perf(rpc, windows=2, seconds=3.0),
            "log_markers": [line for line in boot_log.splitlines() if line.startswith("UPSTREAM_BOOT")][-1:],
        }
        screenshot(rpc, out / "new3ds-title.png")
    finally:
        rpc.close()
        stop_proc(proc, azahar_bin)
    (out / "new3ds-title.log").write_text(log.read_text(errors="replace"), encoding="utf-8")

    # Boot 2: direct offline Ground Zero with a scripted catalog + pause pass.
    startup.parent.mkdir(parents=True, exist_ok=True)
    startup.write_text("direct\n", encoding="utf-8")
    ctm = out / "new3ds-offline.ctm"
    # Timings are generous: hosted runners can take a while to reach READY.
    t_ready = 45
    write_ctm(
        ctm, seconds=t_ready + 70,
        buttons_at=[
            (t_ready + 30, KEY_X),   # open pause
            (t_ready + 36, KEY_X),   # resume
            (t_ready + 60, KEY_START),  # clean exit
        ],
        taps=[
            (t_ready + 10, (15, 64)),    # List: open the block catalog
            (t_ready + 18, (160, 60)),   # first catalog row: select a block
        ],
    )
    proc, rpc = launch_azahar(rom, azahar_bin, config, log, ctm)
    try:
        wait_for_log(log, proc, r"UPSTREAM_SP_LOADED source=map ", timeout)
        wait_for_log(log, proc, r"UPSTREAM_SP_READY ", timeout)
        time.sleep(6)
        scenes["ground-zero-idle"] = {
            "png": str(out / "new3ds-ground-zero-idle.png"),
            "perf": sample_perf(rpc, windows=3, seconds=3.0),
        }
        screenshot(rpc, out / "new3ds-ground-zero-idle.png")
        wait_for_log(log, proc, r"UPSTREAM_CATALOG_PAGE ", timeout)
        time.sleep(2)
        scenes["build-catalog"] = {"png": str(out / "new3ds-build-catalog.png")}
        screenshot(rpc, out / "new3ds-build-catalog.png")
        wait_for_log(log, proc, r"UPSTREAM_CATALOG_SELECTED ", timeout)
        time.sleep(2)
        scenes["build-selected"] = {"png": str(out / "new3ds-build-selected.png")}
        screenshot(rpc, out / "new3ds-build-selected.png")
        wait_for_log(log, proc, r"UPSTREAM_PAUSE_MENU open=true\b", timeout)
        time.sleep(2)
        scenes["pause"] = {"png": str(out / "new3ds-pause.png")}
        screenshot(rpc, out / "new3ds-pause.png")
        wait_for_log(log, proc, r"UPSTREAM_PAUSE_MENU open=false\b", timeout)
        wait_for_log(log, proc, r"UPSTREAM_SP_EXIT\b", timeout)
    finally:
        rpc.close()
        stop_proc(proc, azahar_bin)
    (out / "new3ds-offline.log").write_text(log.read_text(errors="replace"), encoding="utf-8")
    return scenes


def run_server_join_scene(rom: Path, server_jar: Path, azahar_bin: str, config: Path, log: Path,
                          out: Path, timeout: float, port: int) -> dict[str, Any]:
    endpoint = virtual_sd(log) / "3ds/min3dstry/server-endpoint.txt"
    endpoint.parent.mkdir(parents=True, exist_ok=True)
    # Stock endpoint file format: "<host> <port>" on one line (see verify_upstream_live_net.py).
    endpoint.write_text(f"127.0.0.1 {port}\n", encoding="ascii")
    startup = endpoint.with_name("startup.txt")
    if startup.exists():
        startup.unlink()
    server_log = out / "new3ds-server.log"
    server = start_stock_server(server_jar, port, server_log)
    ctm = out / "new3ds-join.ctm"
    write_ctm(ctm, seconds=120, buttons_at=[(100, KEY_START)], taps=[], hold_x_start=True)
    proc, rpc = launch_azahar(rom, azahar_bin, config, log, ctm)
    try:
        wait_for_log(log, proc, r"UPSTREAM_BOOT mode=join\b", timeout)
        wait_for_log(log, proc, r"UPSTREAM_LIVE_NET_WORLD join=1 map=Glacier ", timeout)
        time.sleep(6)
        scene = {
            "png": str(out / "new3ds-server-join.png"),
            "perf": sample_perf(rpc, windows=3, seconds=3.0),
        }
        screenshot(rpc, out / "new3ds-server-join.png")
        wait_for_log(log, proc, r"UPSTREAM_LIVE_CONTROLS_LEFT|UPSTREAM_LIVE_NET_ERROR|UPSTREAM_SP_EXIT\b", timeout)
        return scene
    finally:
        rpc.close()
        stop_proc(proc, azahar_bin)
        server.terminate()
        try:
            server.wait(timeout=10)
        except subprocess.TimeoutExpired:
            server.kill()
    # unreachable


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", required=True, type=Path)
    parser.add_argument("--server", type=Path, help="stock v160.8 server-release.jar for the join scene")
    parser.add_argument("--azahar", default=None)
    parser.add_argument("--model", choices=("new3ds",), default="new3ds")
    parser.add_argument("--output-dir", type=Path, default=Path("build/hud-variant-b"))
    parser.add_argument("--timeout", type=float, default=180.0)
    parser.add_argument("--port", type=int, default=16569)
    parser.add_argument("--skip-join", action="store_true", help="skip the stock server join scene")
    parser.add_argument("--only-join", action="store_true", help="capture only the stock server join scene")
    args = parser.parse_args()

    rom = args.rom.resolve()
    if not rom.is_file():
        print(f"ROM not found: {rom}", file=sys.stderr)
        return 2
    out = args.output_dir.resolve()
    out.mkdir(parents=True, exist_ok=True)
    azahar_bin = az.resolve_azahar_bin(args.azahar)
    config_path, log_path = az.resolve_azahar_paths(azahar_bin)
    model = args.model or "new3ds"

    head = subprocess.run(["git", "rev-parse", "HEAD"], capture_output=True, text=True,
                          cwd=Path(__file__).resolve().parent.parent).stdout.strip()

    report: dict[str, Any] = {
        "variant": "B",
        "model": model,
        "rom": str(rom),
        "rom_sha256": sha256(rom),
        "git_head": head,
        "scenes": {},
    }
    if not args.only_join:
        scenes = run_offline_scenes(rom, azahar_bin, config_path, log_path, out, args.timeout)
        report["scenes"].update(scenes)
    if not args.skip_join and args.server:
        scene = run_server_join_scene(rom, args.server.resolve(), azahar_bin, config_path, log_path,
                                      out, args.timeout, args.port)
        report["scenes"]["server-join"] = scene
    (out / "new3ds-frame-timings.log").write_text(log_path.read_text(errors="replace"), encoding="utf-8")
    (out / "hud-variant-b-report.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")

    for name in SCENES:
        scene = report["scenes"].get(name)
        if scene:
            perf = scene.get("perf") or {}
            print(f"[CAPTURED] {model}-{name}: {scene['png']} "
                  f"avg_fps={perf.get('avg_game_fps')} frame_ms={perf.get('avg_frame_ms')}")
        else:
            print(f"[MISSING] {model}-{name}")
    print(f"HUD_VARIANT_B_REPORT rom={report['rom']} sha256={report['rom_sha256']} "
          f"head={report['git_head']} scenes={','.join(sorted(report['scenes']))}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
