#!/usr/bin/env python3
"""Check stock Custom Game selection, save, and resume on Azahar in New 3DS mode by default."""

from __future__ import annotations

import argparse
import re
import shutil
import struct
import tempfile
import time
import zipfile
import zlib
from pathlib import Path

import verify_upstream_singleplayer as sp
from campaign_settings_fixture import stock_console
from verify_native_linked_camera import capture
from verify_upstream_factory_plans import write_movie


MAPS = {"caldera": "Ancient_Caldera", "archipelago": "Archipelago"}
INVALID_MAP = "000-preview-missing.msav"


def write_replay(path: Path, model: str, resume: bool, map_file: str) -> None:
    windows = [(0, 25, 1 << 9)]  # Hold L at boot.
    large_map = map_file == "archipelago"
    select_at = 48 if large_map else 33
    save_at = 112 if large_map else 61
    if resume:
        windows.append((select_at, select_at + 2, 1))  # A on Load Game.
    else:
        if large_map:
            windows.append((select_at - 8, select_at - 6, 1 << 7))  # D-pad down from Ancient Caldera.
        windows += [(select_at - 5, select_at - 3, 1 << 4), (select_at, select_at + 2, 1),
                    (save_at, save_at + 2, sp.KEY_SELECT)]
    frames = sp.CTM_SAMPLES_PER_SECOND * (save_at + 11)
    header = struct.pack("<4sQ20sQQ32sIQq156x", b"CTM\x1b", 0, sp.CTM_REVISION, 1780000000,
                         0x4D334453, b"Min3DStry Custom Game", 0, frames, 0)
    touch_idle = struct.pack("<B6x", 1)
    with path.open("wb") as movie:
        movie.write(header)
        for frame in range(frames):
            second = frame // sp.CTM_SAMPLES_PER_SECOND
            buttons = next((mask for start, end, mask in windows if start <= second < end), 0)
            pad = struct.pack("<BHhh", 0, buttons, 0, 0)
            movie.write(pad + (pad if buttons else touch_idle))
            if model == "new3ds" and frame % 7 in (0, 2, 4):
                movie.write(pad)


def verify(model: str, rom: Path, azahar: str, config: Path, log: Path, output: Path,
           timeout: float, map_file: str) -> None:
    save = sp.resolve_sd_save_path(log).with_name("custom-game-save.msav")
    if any(save.with_name("maps").glob("*.msav")):
        raise RuntimeError("Use an Azahar SD directory without user maps for the stock catalog test")
    backup = save.with_name(f"{save.name}-backup.msav")
    legacy = save.with_name("legacy-view.txt")
    backups = {p: p.read_bytes() if p.is_file() else None for p in (config, save, backup, legacy)}
    save.parent.mkdir(parents=True, exist_ok=True)
    save.unlink(missing_ok=True)
    backup.unlink(missing_ok=True)
    try:
        sp.az.stage_legacy_controls(save.parents[2])
        game_fps = {}
        for resume in (False, True):
            stage = "resume" if resume else "play"
            replay = output / f"{model}-{stage}.ctm"
            write_replay(replay, model, resume, map_file)
            proc, rpc = sp._launch_azahar(model, rom, azahar, config, log, replay)
            try:
                sp._wait_for_log(log, proc, r"UPSTREAM_CUSTOM_GAME_MENU maps=18\b", timeout)
                if not resume:
                    time.sleep(2)
                    menu = rpc.screenshot()
                    if sp.az.inspect_png(menu)["top_distinct_colors"] < 8:
                        raise AssertionError(f"{model}: expected a rendered Custom Game menu")
                    (output / f"{model}-menu.png").write_bytes(menu)
                if resume:
                    loaded = rf"UPSTREAM_SP_LOADED source=customgame-save map={MAPS[map_file]}\b"
                else:
                    loaded = rf"UPSTREAM_CUSTOM_GAME_STARTED map={re.escape(map_file)}\.msav mode=sandbox\b"
                sp._wait_for_log(log, proc, loaded, timeout)
                sp._wait_for_log(log, proc, r"UPSTREAM_SP_FRAME ", timeout)
                rpc.perf_stats(reset=True)
                time.sleep(1.5)
                game_fps[stage] = (rpc.perf_stats(reset=True) or {}).get("game_fps", 0)
                shot = rpc.screenshot()
                info = sp.az.inspect_png(shot)
                if min(info["top_distinct_colors"], info["bottom_distinct_colors"]) < 8:
                    raise AssertionError(f"{model} {stage}: expected nonblank world and touch HUD")
                (output / f"{model}-{stage}.png").write_bytes(shot)
                if not resume:
                    sp._wait_for_log(log, proc, r"UPSTREAM_SP_SAVED path=\S*custom-game-save\.msav\b", timeout)
                    if not save.is_file() or not save.stat().st_size:
                        raise AssertionError(f"{model}: the Custom Game save was not written")
                    (output / f"{model}-sandbox.msav").write_bytes(save.read_bytes())
            finally:
                rpc.close()
                sp._stop_proc(proc, azahar)
                trace = log.read_text(encoding="utf-8", errors="replace")
                (output / f"{model}-{stage}.log").write_text(trace, encoding="utf-8")
        print(f"[PASS] {model}: stock maps=18 {MAPS[map_file]} sandbox save=ok resume=ok "
              f"azahar_game_fps={game_fps['play']:.2f}/{game_fps['resume']:.2f}", flush=True)
    finally:
        for path, original in backups.items():
            if original is None:
                path.unlink(missing_ok=True)
            else:
                path.write_bytes(original)


def stage_invalid_custom_map(app: Path, stock_jar: Path) -> None:
    with zipfile.ZipFile(stock_jar) as archive:
        source = zlib.decompress(archive.read("maps/default/caldera.msav"))
    header, _, metadata_length = struct.unpack_from(">4sii", source)
    end_of_metadata = 12 + metadata_length
    if header != b"MSAV" or not 12 < end_of_metadata < len(source):
        raise ValueError("Stock Caldera has an unexpected map header")
    # Preserve enough of the stock map for discovery, but omit the world preview data.
    metadata = source[:end_of_metadata].replace(
        b"\x00\x04name\x00\x0fAncient Caldera", b"\x00\x04name\x00\x0fMissing Preview", 1
    )
    if metadata == source[:end_of_metadata]:
        raise ValueError("Stock Caldera has an unexpected map title")
    maps = app / "maps"
    maps.mkdir()
    (maps / INVALID_MAP).write_bytes(zlib.compress(metadata))


def verify_native(args, azahar: str, config: Path, log: Path) -> None:
    output = args.output_dir
    sd = Path(tempfile.mkdtemp(prefix="native-sd-", dir=output)).resolve()
    root = sd / "3ds/min3dstry"
    root.mkdir(parents=True)
    stage_invalid_custom_map(root, args.server)
    save = root / "custom-game-save.msav"
    original = config.read_bytes() if config.is_file() else None
    storage = {"Data Storage": {"use_custom_storage": "true", "sdmc_directory": sd.as_posix() + "/"}}
    config.parent.mkdir(parents=True, exist_ok=True)
    try:
        config.write_text(sp.az.patch_qt_config_text((original or b"").decode("utf-8"), storage),
                          encoding="utf-8")
        for stage in ("play", "resume"):
            movie = output / f"native-{stage}.ctm"
            # Enter through the default title, with no SD startup or view markers.
            buttons = {24: sp.KEY_A}
            taps = {36: (160, 119)}
            if stage == "play":
                # Dismiss the rejected SD map, then open Caldera, back out, and reopen it with A.
                # Leave room for stock map loading and first-world asset uploads before opening Session.
                buttons.update({58: sp.KEY_A, 96: sp.KEY_B, 108: sp.KEY_A, 139: sp.KEY_A,
                                284: sp.KEY_START, 292: sp.KEY_UP, 300: sp.KEY_A,
                                308: sp.KEY_RIGHT, 316: sp.KEY_A})
                taps.update({69: (160, 64), 83: (160, 90), 125: (160, 116)})
            else:
                taps[66] = (160, 64)
            write_movie(movie, "new3ds", seconds=338 if stage == "play" else 245, taps=taps, buttons=buttons)
            proc, rpc = sp._launch_azahar("new3ds", args.rom, azahar, config, log, movie)
            try:
                sp._wait_for_log(log, proc, r"UPSTREAM_BOOT mode=title\b", 60)
                count = 0 if stage == "play" else 1
                sp._wait_for_log(log, proc, rf"UPSTREAM_NATIVE_CUSTOM_GAME_MENU maps=19 saves={count}\b", 60)
                if stage == "play":
                    capture(rpc, output / "native-map-picker.png", panel_pixel=(49, 271),
                            bottom_color_count=8, title_only=True)
                    sp._wait_for_log(log, proc,
                                     rf"(?s)UPSTREAM_NATIVE_CUSTOM_GAME_MENU maps=19 saves=0\b.*?"
                                     rf"UPSTREAM_CUSTOM_GAME_REJECTED file={re.escape(INVALID_MAP)}\b", 35)
                    capture(rpc, output / "native-invalid-map.png", panel_pixel=(49, 271),
                            bottom_color_count=8, title_only=True)
                    mode = r"UPSTREAM_NATIVE_CUSTOM_GAME_MODES map=caldera\.msav"
                    sp._wait_for_log(log, proc,
                                     rf"(?s)UPSTREAM_CUSTOM_GAME_REJECTED file={re.escape(INVALID_MAP)}\b"
                                     rf".*?UPSTREAM_NATIVE_TITLE_ACTION row=0 input=touch\b"
                                     rf".*?UPSTREAM_NATIVE_TITLE_MENU options=19 pages=4\b"
                                     rf".*?UPSTREAM_NATIVE_TITLE_ACTION row=1 input=touch\b"
                                     rf".*?{mode}.*?{mode}.*?UPSTREAM_NATIVE_TITLE_MENU options=3 pages=1\b", 65)
                    capture(rpc, output / "native-mode-picker.png", panel_pixel=(49, 271),
                            bottom_color_count=8, title_only=True)
                    sp._wait_for_log(log, proc, r"UPSTREAM_CUSTOM_GAME_STARTED map=caldera\.msav mode=sandbox\b", 180)
                    sp._wait_for_log(log, proc, r"UPSTREAM_SP_SAVED path=[^\r\n]*custom-game-save\.msav\b", 190)
                else:
                    sp._wait_for_log(log, proc, r"UPSTREAM_CUSTOM_GAME_SELECTED source=save file=custom-game-save\.msav", 60)
                    sp._wait_for_log(log, proc, r"UPSTREAM_SP_LOADED source=customgame-save map=Ancient_Caldera\b", 155)
                sp._wait_for_log(log, proc, r"UPSTREAM_LINKED_WORLD_PRESENT factor=1\.0", 75)
            finally:
                rpc.close()
                sp._stop_proc(proc, azahar)
                shutil.copyfile(log, output / f"native-{stage}.log")
    finally:
        if original is None:
            config.unlink(missing_ok=True)
        else:
            config.write_bytes(original)

    with tempfile.TemporaryDirectory(prefix="m3ds-native-custom-readback-") as temp:
        readback = Path(temp)
        shutil.copyfile(save, readback / save.name)
        script = """
            const file = Packages.arc.files.Fi.get("custom-game-save.msav");
            const io = Packages.mindustry.io.SaveIO;
            if (!io.isSaveValid(file)) throw new Error("PC rejected the Custom Game save");
            io.load(file);
            if (String(Vars.state.map.name()) !== "Ancient Caldera" ||
                    !Vars.state.rules.infiniteResources || Vars.state.rules.sector != null) {
                throw new Error("PC opened the wrong Custom Game map or rules");
            }
            return "UPSTREAM_PC_NATIVE_CUSTOM_GAME_REOPENED";
        """
        stock_console(args.java, args.server, readback, " ".join(script.splitlines()),
                      "UPSTREAM_PC_NATIVE_CUSTOM_GAME_REOPENED")
        shutil.copyfile(readback / "server.log", output / "native-stock-readback.log")
    print("[PASS] New 3DS Custom Game map focus, stock Sandbox rules and saved-game resume", flush=True)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rom", required=True, type=Path)
    parser.add_argument("--azahar")
    parser.add_argument("--model", choices=("new3ds",))
    parser.add_argument("--map", choices=MAPS, default="caldera")
    parser.add_argument("--native-ui", action="store_true", help="Exercise the lower-screen title picker")
    parser.add_argument("--server", type=Path, help="Unmodified v160.8 server JAR for native save readback")
    parser.add_argument("--java", default="java")
    parser.add_argument("--output-dir", type=Path, default=Path("build/custom-game-emu"))
    parser.add_argument("--timeout", type=float, default=120)
    args = parser.parse_args()
    azahar = sp.az.resolve_azahar_bin(args.azahar)
    config, log = sp.az.resolve_azahar_paths(azahar)
    args.output_dir.mkdir(parents=True, exist_ok=True)
    if args.native_ui:
        if args.server is None or args.map != "caldera":
            parser.error("--native-ui requires --server and uses the stock Caldera map")
        verify_native(args, azahar, config, log)
        return 0
    for model in (args.model,) if args.model else ("new3ds",):
        verify(model, args.rom, azahar, config, log, args.output_dir, args.timeout, args.map)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
