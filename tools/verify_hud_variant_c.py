#!/usr/bin/env python3
"""Verify Variant C playable HUD/UI on New 3DS in Azahar across offline and stock-server paths."""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import socket
import struct
import subprocess
import sys
import tempfile
import time
from pathlib import Path
from typing import Any

sys.path.insert(0, str(Path(__file__).resolve().parent))
import verify_azahar as az  # noqa: E402
import verify_upstream_singleplayer as sp  # noqa: E402

KEY_A = 1 << 0
KEY_B = 1 << 1
KEY_SELECT = 1 << 2
KEY_START = 1 << 3
KEY_R = 1 << 8
KEY_L = 1 << 9
KEY_X = 1 << 10
KEY_Y = 1 << 11

FRAME_PERF_RE = re.compile(
    r"UPSTREAM_FRAME_PERF frames=(?P<frames>\d+) from=(?P<from>\d+,\d+) to=(?P<to>\d+,\d+) "
    r"frame_us=(?P<frame_us>\d+) terrain_us=(?P<terrain_us>\d+) bottom_us=(?P<bottom_us>\d+)"
)


def pick_free_port() -> int:
    """Find an unused TCP/UDP port on localhost for the stock headless server."""
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
        s.bind(("127.0.0.1", 0))
        return int(s.getsockname()[1])


def parse_frame_perf(log_text: str) -> list[dict[str, Any]]:
    """Parse UPSTREAM_FRAME_PERF lines from emulated debug output."""
    rows: list[dict[str, Any]] = []
    for m in FRAME_PERF_RE.finditer(log_text):
        frames = max(1, int(m["frames"]))
        frame_us = int(m["frame_us"])
        terrain_us = int(m["terrain_us"])
        bottom_us = int(m["bottom_us"])
        rows.append(
            {
                "frames": frames,
                "from": m["from"],
                "to": m["to"],
                "frame_ms": round(frame_us / frames / 1000.0, 2),
                "terrain_ms": round(terrain_us / frames / 1000.0, 2),
                "bottom_ms": round(bottom_us / frames / 1000.0, 2),
            }
        )
    return rows


def write_ctm(
    path: Path,
    total_seconds: int,
    taps: tuple[tuple[int, tuple[int, int]], ...] = (),
    button_windows: tuple[tuple[int, int, int], ...] = (),
    title: bytes = b"Min3DStry VariantC",
) -> None:
    """Write a New 3DS Azahar CTM replay stream with timestamped button and touch events."""
    frames = total_seconds * sp.CTM_SAMPLES_PER_SECOND
    header = struct.pack(
        "<4sQ20sQQ32sIQq156x",
        b"CTM\x1b",
        0,
        sp.CTM_REVISION,
        1780000000,
        0x4D334453,
        title[:32],
        0,
        frames,
        0,
    )
    touch_idle = struct.pack("<B6x", 1)
    with path.open("wb") as movie:
        movie.write(header)
        for frame in range(frames):
            sec = frame // sp.CTM_SAMPLES_PER_SECOND
            buttons = 0
            for start, end, mask in button_windows:
                if start <= sec < end:
                    buttons |= mask
            point = next((pt for start, pt in taps if start <= sec < start + 1), None)
            pad = struct.pack("<BHhh", 0, buttons, 0, 0)
            if point:
                touch = struct.pack("<BHHBx", 1, *point, 1)
                movie.write(touch * 2)
            elif buttons:
                movie.write(pad * 2)
            else:
                movie.write(pad + touch_idle)
            if frame % 7 in (0, 2, 4):
                movie.write(struct.pack("<BHHBx", 1, *point, 1) if point else pad)


def launch_azahar_new3ds(
    rom_path: Path,
    azahar_bin: str,
    config_path: Path,
    log_path: Path,
    replay_path: Path | None = None,
) -> tuple[subprocess.Popen[bytes], az.AzaharRpcClient]:
    """Launch New 3DS Azahar, handling Flatpak document-portal environments cleanly."""
    if not az._is_flatpak_azahar(azahar_bin):
        return sp._launch_azahar("new3ds", rom_path, azahar_bin, config_path, log_path, replay_path)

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
    original = config_path.read_text(encoding="utf-8") if config_path.exists() else ""
    config_path.parent.mkdir(parents=True, exist_ok=True)
    config_path.write_text(az.patch_qt_config_text(original, overrides), encoding="utf-8")
    log_path.parent.mkdir(parents=True, exist_ok=True)
    log_path.write_text("", encoding="utf-8")

    cmd = ["flatpak", "run", "--no-documents-portal", "org.azahar_emu.Azahar"]
    if replay_path is not None:
        cmd += ["-p", str(replay_path.resolve())]
    cmd.append(str(rom_path.resolve()))
    proc = subprocess.Popen(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    return proc, az.AzaharRpcClient(timeout=2.0, retries=2)


def capture_perf_and_shot(
    rpc: az.AzaharRpcClient, shot_path: Path, sample_secs: float = 1.5
) -> tuple[dict[str, Any], Path]:
    """Reset Azahar perf counters, sample a clean window, and save a PNG screenshot."""
    rpc.perf_stats(reset=True)
    time.sleep(sample_secs)
    perf = rpc.perf_stats(reset=True) or {}
    shot_path.write_bytes(rpc.screenshot())
    return perf, shot_path


def run_title_and_offline(
    rom_path: Path,
    azahar_bin: str,
    config_path: Path,
    log_path: Path,
    sd_dir: Path,
    out_dir: Path,
    timeout: float,
) -> dict[str, Any]:
    """Verify Title + Offline Ground Zero idle, Build Selection, Zoom, Pause, and Save."""
    results: dict[str, Any] = {}
    startup = sd_dir / "startup.txt"
    sd_save = sd_dir / "singleplayer-save.msav"
    endpoint = sd_dir / "server-endpoint.txt"
    perf_flag = sd_dir / "frame-perf.txt"

    # Boot 1: Title screen (no startup.txt)
    if startup.exists():
        startup.unlink()
    if endpoint.exists():
        endpoint.unlink()
    if sd_save.exists():
        sd_save.unlink()
    perf_flag.write_text("1\n", encoding="ascii")

    title_ctm = out_dir / "title.ctm"
    # Hold idle for 18s while Title renders cleanly, then touch Play (160, 42) and exit via B -> B.
    write_ctm(
        title_ctm,
        total_seconds=30,
        taps=((14, (160, 42)),),
        button_windows=((19, 20, KEY_B), (23, 24, KEY_B), (26, 27, KEY_START)),
    )
    proc, rpc = launch_azahar_new3ds(rom_path, azahar_bin, config_path, log_path, title_ctm)
    try:
        sp._wait_for_log(log_path, proc, r"UPSTREAM_INTERFACE_FONT ", timeout)
        time.sleep(1.5)
        title_perf, title_shot = capture_perf_and_shot(rpc, out_dir / "title-new3ds.png", 1.5)
        log_title = sp._wait_for_log(log_path, proc, r"UPSTREAM_SP_EXIT\b", timeout)
    finally:
        rpc.close()
        sp._stop_proc(proc, azahar_bin)
    (out_dir / "title.log").write_text(log_title, encoding="utf-8")
    results["title"] = {"screenshot": str(title_shot), "rpc_perf": title_perf}

    # Boot 2: Direct Ground Zero -> Idle -> Build Selection -> Zoom -> Placement -> Pause -> Save
    startup.write_text("direct\n", encoding="ascii")
    if sd_save.exists():
        sd_save.unlink()
    gz_ctm = out_dir / "ground-zero.ctm"
    t0 = 40
    # Camera starts at left=121, bottom=49 (20x12). Wait cleanly past load before tapping.
    write_ctm(
        gz_ctm,
        total_seconds=t0 + 46,
        taps=(
            (t0 + 6, (168, 19)),   # Open 4x2 BUILD Selection Grid
            (t0 + 13, (44, 66)),   # Select Conveyor slot 0
            (t0 + 17, (105, 226)), # Tap Z- (zoom to 0.5x)
            (t0 + 21, (105, 226)), # Tap Z- (zoom to 0.25x)
            (t0 + 25, (144, 226)), # Tap Zoom label to reset to 1.0x
            (t0 + 28, (200, 114)), # Tap tile on Command Deck grid to place conveyor
            (t0 + 32, (300, 19)),  # Tap PAUSE button
        ),
        button_windows=(
            (t0 + 38, t0 + 39, KEY_X),      # Resume via X
            (t0 + 41, t0 + 42, KEY_SELECT), # Save .msav
            (t0 + 44, t0 + 45, KEY_START),  # Clean exit
        ),
    )
    proc2, rpc2 = launch_azahar_new3ds(rom_path, azahar_bin, config_path, log_path, gz_ctm)
    try:
        sp._wait_for_log(log_path, proc2, r"UPSTREAM_SP_READY ", timeout)
        idle_perf, idle_shot = capture_perf_and_shot(rpc2, out_dir / "ground-zero-idle-new3ds.png", 2.0)

        sp._wait_for_log(log_path, proc2, r"UPSTREAM_CATALOG_PAGE ", timeout)
        build_perf, build_shot = capture_perf_and_shot(rpc2, out_dir / "build-selection-new3ds.png", 1.2)

        sp._wait_for_log(log_path, proc2, r"UPSTREAM_CATALOG_SELECTED ", timeout)
        sp._wait_for_log(log_path, proc2, r"UPSTREAM_CAMERA_ZOOM zoom=0\.25\b", timeout)
        zoom_perf, zoom_shot = capture_perf_and_shot(rpc2, out_dir / "ground-zero-zoom025-new3ds.png", 1.0)

        sp._wait_for_log(log_path, proc2, r"UPSTREAM_PAUSE_MENU open=true\b", timeout)
        pause_perf, pause_shot = capture_perf_and_shot(rpc2, out_dir / "pause-new3ds.png", 1.2)

        sp._wait_for_log(log_path, proc2, r"UPSTREAM_SP_SAVED ", timeout)
        log_gz = sp._wait_for_log(log_path, proc2, r"UPSTREAM_SP_EXIT\b", timeout)
    finally:
        rpc2.close()
        sp._stop_proc(proc2, azahar_bin)
    (out_dir / "ground-zero.log").write_text(log_gz, encoding="utf-8")

    parsed_gz = sp.parse_singleplayer_log(log_gz)
    results["ground_zero_idle"] = {"screenshot": str(idle_shot), "rpc_perf": idle_perf}
    results["build_selection"] = {"screenshot": str(build_shot), "rpc_perf": build_perf}
    results["zoom_025"] = {"screenshot": str(zoom_shot), "rpc_perf": zoom_perf}
    results["pause"] = {"screenshot": str(pause_shot), "rpc_perf": pause_perf}
    results["offline_telemetry"] = {
        "mem": parsed_gz["mem"],
        "built": parsed_gz["built"],
        "saved": parsed_gz["saved"],
        "frame_perf": parse_frame_perf(log_gz),
    }
    return results


ANSI_RE = re.compile(r"\x1b\[[0-9;]*[A-Za-z]")


def wait_server_log(log_path: Path, proc: subprocess.Popen[Any], pattern: str, timeout: float) -> str:
    """Wait until regex matches ANSI-stripped server output."""
    deadline = time.monotonic() + timeout
    clean = ""
    while time.monotonic() < deadline:
        if log_path.exists():
            clean = ANSI_RE.sub("", log_path.read_text(encoding="utf-8", errors="replace"))
            if re.search(pattern, clean):
                return clean
        if proc.poll() is not None:
            raise RuntimeError(f"Stock server exited early ({proc.returncode}):\n{clean[-2000:]}")
        time.sleep(0.1)
    raise TimeoutError(f"Timed out waiting for server pattern {pattern}:\n{clean[-2000:]}")


def run_stock_server_join(
    rom_path: Path,
    server_jar: Path,
    azahar_bin: str,
    config_path: Path,
    log_path: Path,
    sd_dir: Path,
    out_dir: Path,
    timeout: float,
) -> dict[str, Any]:
    """Start unmodified v160.8 server-release.jar and verify Variant C live multiplayer join."""
    port = pick_free_port()
    server_log = out_dir / "stock-server.log"
    endpoint = sd_dir / "server-endpoint.txt"
    startup = sd_dir / "startup.txt"
    if startup.exists():
        startup.unlink()
    endpoint.write_text(f"127.0.0.1 {port}\n", encoding="ascii")

    join_ctm = out_dir / "stock-join.ctm"
    # Hold X during boot (0..3s) to trigger --join directly from server-endpoint.txt,
    # stay live cleanly, and exit at 52s via START.
    write_ctm(
        join_ctm,
        total_seconds=56,
        taps=(),
        button_windows=((0, 3, KEY_X), (52, 54, KEY_START)),
        title=b"Min3DStry VariantC Join",
    )

    with tempfile.TemporaryDirectory(prefix="m3ds-variantc-srv-") as srv_dir, server_log.open("wb") as srv_out:
        server = subprocess.Popen(
            ["java", "-jar", str(server_jar)],
            cwd=srv_dir,
            stdin=subprocess.PIPE,
            stdout=srv_out,
            stderr=subprocess.STDOUT,
            text=True,
        )
        try:
            assert server.stdin is not None
            server.stdin.write(f"config port {port}\nhost Glacier survival\n")
            server.stdin.flush()
            wait_server_log(server_log, server, rf"Opened a server on port {port}\.", 30)

            proc, rpc = launch_azahar_new3ds(rom_path, azahar_bin, config_path, log_path, join_ctm)
            try:
                sp._wait_for_log(log_path, proc, r"UPSTREAM_BOOT mode=join\b", timeout)
                sp._wait_for_log(log_path, proc, r"UPSTREAM_LIVE_CONTROLS_READY unit=\d+", timeout)
                sp._wait_for_log(log_path, proc, r"UPSTREAM_STATUS_HUD ", timeout)
                time.sleep(2.0)
                join_perf, join_shot = capture_perf_and_shot(rpc, out_dir / "stock-server-join-new3ds.png", 2.0)
                log_join = log_path.read_text(encoding="utf-8", errors="replace")
            finally:
                rpc.close()
                sp._stop_proc(proc, azahar_bin)
        finally:
            try:
                if server.poll() is None and server.stdin is not None:
                    server.stdin.write("stop\n")
                    server.stdin.flush()
                    server.wait(timeout=5)
            except Exception:
                server.kill()

    (out_dir / "stock-join.log").write_text(log_join, encoding="utf-8")
    mem = sp.UPSTREAM_MEM_RE.search(log_join)
    return {
        "screenshot": str(join_shot),
        "port": port,
        "rpc_perf": join_perf,
        "mem": {k: int(v) for k, v in mem.groupdict().items()} if mem else None,
        "frame_perf": parse_frame_perf(log_join),
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", type=Path, default=Path("build/variant-c-arm11/upstream-probe.3dsx"))
    parser.add_argument(
        "--server",
        type=Path,
        default=Path("/home/levy/optane-tmp/min3ds-perf-arm11.ZpwSod/server-release.jar"),
    )
    parser.add_argument("--azahar-bin", default=None)
    parser.add_argument("--out-dir", type=Path, default=Path("build/variant-c-azahar"))
    parser.add_argument("--timeout", type=float, default=90.0)
    args = parser.parse_args(argv)

    rom_path = args.rom.resolve()
    if not rom_path.is_file():
        raise FileNotFoundError(f"Missing ROM: {rom_path}")
    azahar_bin = az.resolve_azahar_bin(args.azahar_bin)
    config_path, log_path = az.resolve_azahar_paths(azahar_bin)
    args.out_dir.mkdir(parents=True, exist_ok=True)
    sd_dir = log_path.parent.parent / "sdmc" / "3ds" / "min3dstry"
    sd_dir.mkdir(parents=True, exist_ok=True)

    had_config = config_path.exists()
    original_config = config_path.read_text(encoding="utf-8") if had_config else ""
    watched = [sd_dir / n for n in ("startup.txt", "singleplayer-save.msav", "server-endpoint.txt", "frame-perf.txt")]
    backups = {p: p.read_bytes() if p.is_file() else None for p in watched}

    try:
        offline = run_title_and_offline(rom_path, azahar_bin, config_path, log_path, sd_dir, args.out_dir, args.timeout)
        summary: dict[str, Any] = {
            "rom_path": str(rom_path),
            "rom_sha256": hashlib.sha256(rom_path.read_bytes()).hexdigest(),
            "offline": offline,
        }
        if args.server.is_file():
            summary["stock_server_join"] = run_stock_server_join(
                rom_path, args.server.resolve(), azahar_bin, config_path, log_path, sd_dir, args.out_dir, args.timeout
            )
        else:
            summary["stock_server_join"] = {"skipped": f"Missing {args.server}"}

        (args.out_dir / "summary.json").write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
        print(json.dumps(summary, indent=2))
        return 0
    finally:
        for p, orig in backups.items():
            if orig is None:
                if p.exists():
                    p.unlink()
            else:
                p.write_bytes(orig)
        if had_config:
            config_path.write_text(original_config, encoding="utf-8")
        elif config_path.exists():
            config_path.unlink()


if __name__ == "__main__":
    raise SystemExit(main())
